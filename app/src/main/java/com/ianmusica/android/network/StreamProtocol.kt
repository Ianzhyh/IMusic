package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.domain.SongQualityAvailability
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * getStreamUrl 的返回结果。
 *
 * @param url 播放地址
 * @param quality 实际命中的音质
 * @param availableQualities 这首歌**实际支持**的音质（由上游 `file.size_*` 推导）；
 *   信息缺失时为全部可选档位。UI 用它过滤音质菜单。
 * @param exhaustedFallback 是否已经完成全档位自动瀑布降级且仍无地址（供播放错误恢复跳过无意义的 9× 逐档重发）。
 * @param trialRejected 多渠道竞争时命中了试听或仅限试听，不能当成可播放地址返回。
 * @param source 实际出链的源，只保留枚举名，日志 / 缓存不落用户信息或票据。
 */
data class StreamResult(
    val url: String?,
    val quality: AudioQuality,
    val availableQualities: List<AudioQuality> = AudioQuality.SELECTABLE_TIERS,
    val exhaustedFallback: Boolean = false,
    val trialRejected: Boolean = false,
    val source: StreamSource = if (url != null) StreamSource.OFFICIAL else StreamSource.NONE,
    /** 已校验媒体容器返回的真实时长（毫秒）；0 表示上游未提供，不猜固定时长。 */
    val durationMs: Long = 0L,
)

/**
 * 流媒体 URL 协议：
 * - 单曲元数据优先直走高速 `u.y.qq.com` `CgiGetTrackInfo`（经 [MusicuClient.postPriority] 绕过首页 6 槽闸门），
 *   一次请求同时拿到 `id` / `type` / `media_mid` / `pay_play` 与完整 `size_new`，并写入有界 L1 缓存（重播/切档 0 元数据 RTT）；
 * - 仅当 `CgiGetTrackInfo` 无有效数据时才回落旧 `c.y.qq.com` `getPlaySingleSong`；
 * - 未登录优先走 [QqMusicLinkResolver] 并发竞速；已登录非 VIP 播付费曲目时并行竞速官方 vkey 与第三方解析，
 *   极大压缩未登录/非 VIP 起播等待。
 */
@Singleton
class StreamProtocol @Inject constructor(
    private val transport: HttpTransport,
    private val appPreferences: AppPreferences,
    private val jsonParser: QQMusicJsonParser,
    private val linkResolver: QqMusicLinkResolver,
    private val musicuClient: MusicuClient = MusicuClient(transport),
    private val outputChannelProbe: com.ianmusica.android.audio.OutputChannelProbe,
) {
    companion object {
        private const val TAG = "StreamProtocol"
        private const val MAX_META_CACHE_ENTRIES = 256
        private const val MAX_VKEY_CACHE_ENTRIES = 256
        private const val META_CACHE_TTL_MS = 30 * 60 * 1000L
        /** 官方已确认只出试听时，给在途后备源一个短暂机会，避免权益异常时整首误跳过。 */
        internal const val TRIAL_FALLBACK_GRACE_MS = 150L
    }

    /** 返回当前音频输出设备最大声道数（用于隐藏设备不支持的空间音频 7.1 等档位）。 */
    fun currentOutputChannels(): Int = outputChannelProbe.currentOutputChannels()

    private data class TrackStreamMeta(
        val mediaMid: String,
        val songId: Int,
        val songType: Int,
        val payPlay: Boolean,
        val availableQualities: List<AudioQuality>,
        val cachedAtMs: Long,
        val catalogDurationMs: Long = 0L,
    )

    private val trackMetaCache = object : LinkedHashMap<String, TrackStreamMeta>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TrackStreamMeta>?): Boolean =
            size > MAX_META_CACHE_ENTRIES
    }

    /** 最近一次成功取流时返回的 vkey（有界 LRU，供听歌流水上报回查）。 */
    private val lastVkeyBySongmid = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_VKEY_CACHE_ENTRIES
    }

    /** 由账号仓库同步写入当前登录态是否拥有有效 VIP；非 VIP 播付费歌时并行竞速第三方解析。 */
    @Volatile
    var isAccountVipHint: Boolean? = null

    fun clearMetaCache() {
        synchronized(trackMetaCache) { trackMetaCache.clear() }
    }

    suspend fun getStreamUrl(
        songmid: String,
        mediaMid: String? = null,
        maxQualityOverride: AudioQuality? = null,
        strictTarget: Boolean = false,
    ): StreamResult = withContext(Dispatchers.IO) {
        // 用户刚换档时 DataStore 的异步回显可能晚于点击；优先使用同步选择快照，防止仍按旧档取流。
        val rawPreference = runCatching { appPreferences.activeAudioQualityFlow.value }.getOrNull()
            ?: appPreferences.audioQualityStateFlow.value
        val autoMode = maxQualityOverride == null && AudioQuality.isAutoPreference(rawPreference)
        val targetQuality = maxQualityOverride ?: if (autoMode) AudioQuality.LOSSLESS else AudioQuality.fromPrefKey(rawPreference)
        // 手动选无损/高品质/标准 AAC 时绝不拿低一档或自动 AAC 冒充切换成功。
        // 目标档不可得就明确返回无流，由播放器保留当前音频与旧铭牌。
        // 手动覆盖目标档位时默认严格核验，杜绝低档位/AAC 冒充所选无损；显式传 strictTarget 同样严格校验。
        val strictManualTarget = strictTarget || maxQualityOverride != null
        fun manualMismatchOrFallback(result: StreamResult): StreamResult {
            if (!strictManualTarget) return result
            val actual = AudioQuality.fromStreamUrl(result.url)
            val accepted = result.url != null && actual == targetQuality && result.source != StreamSource.NONE &&
                !result.trialRejected && result.quality == targetQuality
            return if (accepted) result else StreamResult(
                url = null,
                quality = targetQuality,
                availableQualities = result.availableQualities,
                exhaustedFallback = true,
                trialRejected = result.trialRejected,
                source = StreamSource.NONE,
            )
        }
        try {
            val loggedIn = jsonParser.isLoggedIn()
            val confirmedNonVip = loggedIn && isAccountVipHint == false
            val preferThirdPartyFirst = !loggedIn || confirmedNonVip
            var resolverTrialRejected = false
            // 未登录或已确认非 VIP：官方 vkey 对付费曲目/高音质必然无权或仅返 30s 试听，
            // 直接优先走第三方并发竞速（~450ms 直出完整高音质），失败再回落官方 vkey 保障免费/已购曲目。
            // 自动模式对游客、非会员和登录用户都一致：先走 AAC 首选，成功就立即返回；
            // AAC 不可用时 resolveAuto 会回退一轮主源，仍无完整流才继续下面的官方链。
            if (autoMode || preferThirdPartyFirst) {
                val cached = synchronized(trackMetaCache) { trackMetaCache[songmid] }
                val cachedHints = cached?.availableQualities
                val fastResolved = if (autoMode) {
                    // 自动模式 AAC 优先：先取完整 AAC，命中立即播放；AAC 不可用时 resolver 才回退主源高音质。
                    linkResolver.resolveAuto(
                        songmid,
                        cachedHints,
                        resolvedMediaMid = mediaMid,
                        expectedDurationMs = cached?.catalogDurationMs ?: jsonParser.expectedDurationMsFor(songmid),
                    )
                } else if (!cachedHints.isNullOrEmpty() && cachedHints.size < AudioQuality.SELECTABLE_TIERS.size) {
                    linkResolver.resolveWithHints(
                        songmid, targetQuality, cachedHints, resolvedMediaMid = mediaMid,
                        expectedDurationMs = cached?.catalogDurationMs ?: jsonParser.expectedDurationMsFor(songmid),
                        strictTarget = strictManualTarget,
                    )
                } else {
                    linkResolver.resolveWithHints(
                        songmid, targetQuality, null, resolvedMediaMid = mediaMid,
                        expectedDurationMs = cached?.catalogDurationMs ?: jsonParser.expectedDurationMsFor(songmid),
                        strictTarget = strictManualTarget,
                    )
                }
                if (!fastResolved?.url.isNullOrBlank() && (!strictManualTarget ||
                        (fastResolved.quality == targetQuality && AudioQuality.fromStreamUrl(fastResolved.url) == targetQuality))
                ) {
                    return@withContext manualMismatchOrFallback(if (!cachedHints.isNullOrEmpty()) {
                        fastResolved.copy(availableQualities = cachedHints, trialRejected = false)
                    } else {
                        fastResolved
                    })
                }
                resolverTrialRejected = fastResolved?.trialRejected == true
            }

            val official = try {
                officialStreamUrl(
                    songmid,
                    mediaMid,
                    targetQuality,
                    allowNonVipParallel = loggedIn && !autoMode,
                    preferCompleteFallback = autoMode,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "official stream url failed", e)
                null
            }
            if (strictManualTarget) {
                // 官方 vkey 可能按请求列表返回较低档，不能直接当成用户指定的档位。
                // 已登录用户的官方优先路径没拿到同档位时，再用第三方严格同档兜底一次。
                val exactOfficial = official?.takeIf {
                    it.url != null && !it.trialRejected && it.source == StreamSource.OFFICIAL &&
                        AudioQuality.fromStreamUrl(it.url) == targetQuality
                }
                if (exactOfficial != null) return@withContext manualMismatchOrFallback(exactOfficial)
                if (!preferThirdPartyFirst) {
                    val hints = official?.availableQualities?.takeIf { it.isNotEmpty() }
                    val strictFallback = linkResolver.resolveWithHints(
                        songmid, targetQuality, hints, resolvedMediaMid = mediaMid,
                        expectedDurationMs = jsonParser.expectedDurationMsFor(songmid),
                        strictTarget = true,
                    )
                    if (!strictFallback?.url.isNullOrBlank()) {
                        return@withContext manualMismatchOrFallback(strictFallback.copy(
                            availableQualities = hints ?: strictFallback.availableQualities,
                            trialRejected = false,
                        ))
                    }
                }
                return@withContext manualMismatchOrFallback(
                    StreamResult(
                        url = null, quality = targetQuality, exhaustedFallback = true,
                        trialRejected = resolverTrialRejected || official?.trialRejected == true,
                        source = StreamSource.NONE,
                    ),
                )
            }
            if (official?.trialRejected == true) {
                return@withContext official.copy(exhaustedFallback = true, trialRejected = resolverTrialRejected || official.trialRejected)
            }
            if (official?.url != null) return@withContext manualMismatchOrFallback(official)
            if (preferThirdPartyFirst || autoMode) {
                return@withContext (official ?: StreamResult(null, targetQuality)).copy(
                    exhaustedFallback = true,
                    trialRejected = resolverTrialRejected,
                )
            }

            // 已登录但官方仍拿不到（例如非会员 VIP 歌或官方接口异常）：携带官方目录提示走一轮有界主源竞速。
            val hints = official?.availableQualities?.takeIf { it.isNotEmpty() }
            val fallback = linkResolver.resolveWithHints(
                songmid, targetQuality, hints, resolvedMediaMid = mediaMid,
                expectedDurationMs = jsonParser.expectedDurationMsFor(songmid),
                strictTarget = strictManualTarget,
            )
            if (!fallback?.url.isNullOrBlank()) {
                return@withContext manualMismatchOrFallback(fallback.copy(
                    availableQualities = hints ?: fallback.availableQualities,
                    trialRejected = false,
                ))
            }
            (official ?: StreamResult(null, targetQuality)).copy(
                exhaustedFallback = true,
                trialRejected = official?.trialRejected == true || fallback?.trialRejected == true,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "getStreamUrl error", e)
            StreamResult(null, targetQuality, exhaustedFallback = true)
        }
    }

    /**
     * 经高优通道一次拉取 `CgiGetTrackInfo`：同时拿到 `id` / `type` / `media_mid` / `pay.pay_play` 与完整 `size_new`。
     * 失败时透传 [CancellationException]，其他异常返回 null 由调用方回落 `getPlaySingleSong`。
     */
    private suspend fun fetchAndroidTrackMeta(songmid: String): TrackStreamMeta? {
        val cachedSongType = jsonParser.getCachedSongType(songmid) ?: 0
        return try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildAndroidCommJson())
                put("req_0", JSONObject().apply {
                    put("module", "music.trackInfo.UniformRuleCtrl")
                    put("method", "CgiGetTrackInfo")
                    put("param", JSONObject().apply {
                        put("mids", JSONArray().put(songmid))
                        put("types", JSONArray().put(cachedSongType))
                    })
                })
            }
            val root = musicuClient.postPriority(payload)
            val data = root.optJSONObject("req_0")?.optJSONObject("data") ?: return null
            val track = data.optJSONArray("tracks")?.optJSONObject(0)
                ?: data.optJSONArray("track_info")?.optJSONObject(0)
                ?: return null
            val file = track.optJSONObject("file") ?: return null
            val resolvedMediaMid = file.optString("media_mid", "").trim()
            if (resolvedMediaMid.isEmpty()) return null

            val songId = track.optInt("id", 0)
            val songType = track.optInt("type", cachedSongType)
            val payPlay = track.optJSONObject("pay")?.optInt("pay_play", 0) == 1
            val catalogDurationMs = track.optLong("interval", 0L).takeIf { it > 0L }?.also { durationSec ->
                jsonParser.cacheSongDurationSec(songmid, durationSec)
            }?.times(1000L) ?: 0L
            val newArr = file.optJSONArray("size_new")
            val sizes = SongQualityAvailability.FileSizes(
                size24aac = file.optInt("size_24aac", 0),
                size48aac = file.optInt("size_48aac", 0),
                size96aac = file.optInt("size_96aac", 0),
                size128mp3 = file.optInt("size_128mp3", 0),
                size320mp3 = file.optInt("size_320mp3", 0),
                sizeFlac = file.optInt("size_flac", 0),
                sizeHires = file.optInt("size_hires", 0),
                sizeDolby = file.optInt("size_dolby", 0),
                sizeDts = file.optInt("size_dts", 0),
                sizeNew = if (newArr == null) emptyList() else (0 until newArr.length()).map { newArr.optInt(it, 0) },
            )
            TrackStreamMeta(
                mediaMid = resolvedMediaMid,
                songId = songId,
                songType = songType,
                payPlay = payPlay,
                availableQualities = SongQualityAvailability.availableQualities(sizes),
                cachedAtMs = System.currentTimeMillis(),
                catalogDurationMs = catalogDurationMs,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Android track meta 获取失败，回落 Web 详情: $songmid", e)
            null
        }
    }

    private suspend fun resolveTrackMeta(songmid: String, fallbackMediaMid: String?): TrackStreamMeta? {
        val now = System.currentTimeMillis()
        val cached = synchronized(trackMetaCache) { trackMetaCache[songmid] }
        if (cached != null && now - cached.cachedAtMs < META_CACHE_TTL_MS) {
            return cached
        }

        // 1. 优先单次 CgiGetTrackInfo（高速 u.y.qq.com + 完整 size_new，免去旧 c.y.qq.com 往返）
        val androidMeta = fetchAndroidTrackMeta(songmid)
        if (androidMeta != null) {
            if (androidMeta.songId > 0) {
                jsonParser.cacheSongId(songmid, androidMeta.songId, androidMeta.songType)
            }
            synchronized(trackMetaCache) { trackMetaCache[songmid] = androidMeta }
            return androidMeta
        }

        // 2. 兜底 Web 单曲详情（兼容旧链路与单测桩）
        val detailResponse = transport.apiService.getPlaySingleSong(songmid)
        val songData = detailResponse.data?.firstOrNull() ?: return null
        val resolvedMediaMid = songData.file?.mediaMid?.takeIf { it.isNotEmpty() }
            ?: fallbackMediaMid?.takeIf { it.isNotBlank() }
            ?: songmid
        val songId = songData.id ?: 0
        val songType = songData.type ?: 0
        if (songId > 0) {
            jsonParser.cacheSongId(songmid, songId, songType)
        }
        val webSizes = songData.file?.toSizes() ?: SongQualityAvailability.FileSizes()
        val webMeta = TrackStreamMeta(
            mediaMid = resolvedMediaMid,
            songId = songId,
            songType = songType,
            payPlay = false,
            availableQualities = SongQualityAvailability.availableQualities(webSizes),
            cachedAtMs = now,
        )
        synchronized(trackMetaCache) { trackMetaCache[songmid] = webMeta }
        return webMeta
    }

    private suspend fun officialStreamUrl(
        songmid: String,
        mediaMid: String?,
        targetQuality: AudioQuality,
        allowNonVipParallel: Boolean,
        preferCompleteFallback: Boolean = false,
    ): StreamResult {
        val uin = jsonParser.extractUin()
        val authst = jsonParser.extractAuthst()
        val guid = (System.currentTimeMillis() % 10000000000).toString()

        val meta = resolveTrackMeta(songmid, mediaMid)
            ?: return StreamResult(null, targetQuality, AudioQuality.SELECTABLE_TIERS)
        val resolvedMediaMid = meta.mediaMid
        val songType = meta.songType
        val availableQualities = meta.availableQualities
        val catalogExpectedDurationMs = jsonParser.expectedDurationMsFor(songmid)

        val deviceChannels = outputChannelProbe.currentOutputChannels()
        val deviceCapable = AudioQuality.clampToDeviceCapability(targetQuality, deviceChannels)
        if (deviceCapable != targetQuality) {
            Log.i(
                TAG,
                "音质 ${targetQuality.label} 需要 ${targetQuality.channels} 声道，" +
                    "设备仅 $deviceChannels 声道输出，自动降级为 ${deviceCapable.label}",
            )
        }
        val effectiveQuality = SongQualityAvailability.clampToAvailable(deviceCapable, availableQualities)
        val effectiveAllowNonVipParallel = allowNonVipParallel && !preferCompleteFallback

        val allQualities = AudioQuality.ALL_QUALITIES_DESC
        val qualityList = allQualities.filter {
            it.playable && !it.encrypted && it.level <= effectiveQuality.level
        }.let { requested ->
            if (!preferCompleteFallback) requested
            else {
                // 自动模式：优先请求无损 / 320k / 标准完整档，不使用只请求某一档的错误假设；
                // 若官方只给试听，先换下一完整档，仍无则外层由后备出链。
                val ordered = listOf(AudioQuality.LOSSLESS, AudioQuality.VERY_HIGH, AudioQuality.HIGH, AudioQuality.STANDARD)
                ordered.filter { q -> requested.any { it.level == q.level } }.ifEmpty { requested }
            }
        }

        val songmidArr = JSONArray()
        val filenameArr = JSONArray()
        val songtypeArr = JSONArray()
        for (quality in qualityList) {
            songmidArr.put(songmid)
            filenameArr.put("${quality.prefix}${resolvedMediaMid}.${quality.ext}")
            songtypeArr.put(songType)
        }

        val useHighTierModule = effectiveQuality.level > AudioQuality.LOSSLESS.level && authst.isNotEmpty()
        val moduleName = if (useHighTierModule) "music.vkey.GetVkey" else "vkey.GetVkeyServer"
        val methodName = if (useHighTierModule) "UrlGetVkey" else "CgiGetVkey"

        // 已登录但尚未确认拥有 VIP（冷启动资料加载前或非会员）且本曲为付费曲目：
        // 并发启动第三方竞速，避免官方 vkey 落空后再白等一轮 RTT
        if (effectiveAllowNonVipParallel && meta.payPlay && isAccountVipHint != true) {
            return coroutineScope {
                val officialJob = async {
                    try {
                        requestVkeyWithFallback(
                            useHighTierModule, moduleName, methodName,
                            guid, uin, authst, songmidArr, filenameArr, songtypeArr,
                            allQualities, effectiveQuality, availableQualities,
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        StreamResult(null, effectiveQuality, availableQualities)
                    }
                }
                val thirdPartyJob = async {
                    try {
                        linkResolver.resolveWithHints(
                            songmid,
                            effectiveQuality,
                            availableQualities,
                            resolvedMediaMid = resolvedMediaMid,
                            expectedDurationMs = catalogExpectedDurationMs,
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                }
                val officialRes = officialJob.await()
                if (officialRes.url != null) {
                    thirdPartyJob.cancel()
                    return@coroutineScope officialRes
                }
                if (officialRes.trialRejected) {
                    // 官方只给试听时给在途后备一个短宽限；命中完整流就切，否则保留试听拒绝。
                    val thirdRes = try {
                        withTimeoutOrNull(TRIAL_FALLBACK_GRACE_MS) { thirdPartyJob.await() }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    if (thirdRes?.url != null) {
                        return@coroutineScope thirdRes.copy(availableQualities = availableQualities, trialRejected = false)
                    }
                    if (!thirdPartyJob.isCompleted) thirdPartyJob.cancel()
                    return@coroutineScope officialRes.copy(trialRejected = true)
                }
                val thirdRes = thirdPartyJob.await()
                if (thirdRes?.url != null) {
                    return@coroutineScope thirdRes.copy(availableQualities = availableQualities, trialRejected = false)
                }
                if (thirdRes?.trialRejected == true) {
                    officialRes.copy(trialRejected = true)
                } else {
                    officialRes
                }
            }
        }

        return requestVkeyWithFallback(
            useHighTierModule, moduleName, methodName,
            guid, uin, authst, songmidArr, filenameArr, songtypeArr,
            allQualities, effectiveQuality, availableQualities,
        )
    }

    private suspend fun requestVkeyWithFallback(
        useHighTierModule: Boolean,
        moduleName: String,
        methodName: String,
        guid: String,
        uin: String,
        authst: String,
        songmidArr: JSONArray,
        filenameArr: JSONArray,
        songtypeArr: JSONArray,
        allQualities: List<AudioQuality>,
        targetQuality: AudioQuality,
        availableQualities: List<AudioQuality>,
    ): StreamResult {
        val result = requestVkey(
            moduleName = moduleName,
            methodName = methodName,
            guid = guid,
            uin = uin,
            authst = authst,
            songmidArr = songmidArr,
            filenameArr = filenameArr,
            songtypeArr = songtypeArr,
            allQualities = allQualities,
            targetQuality = targetQuality,
            availableQualities = availableQualities,
        )
        if (result.url != null || !useHighTierModule) return result

        return requestVkey(
            moduleName = "vkey.GetVkeyServer",
            methodName = "CgiGetVkey",
            guid = guid,
            uin = uin,
            authst = authst,
            songmidArr = songmidArr,
            filenameArr = filenameArr,
            songtypeArr = songtypeArr,
            allQualities = allQualities,
            targetQuality = targetQuality,
            availableQualities = availableQualities,
        )
    }

    private suspend fun requestVkey(
        moduleName: String,
        methodName: String,
        guid: String,
        uin: String,
        authst: String,
        songmidArr: JSONArray,
        filenameArr: JSONArray,
        songtypeArr: JSONArray,
        allQualities: List<AudioQuality>,
        targetQuality: AudioQuality,
        availableQualities: List<AudioQuality>,
    ): StreamResult {
        val data = JSONObject().apply {
            put("req_0", JSONObject().apply {
                put("module", moduleName)
                put("method", methodName)
                put("param", JSONObject().apply {
                    put("guid", guid)
                    put("songmid", songmidArr)
                    put("filename", filenameArr)
                    put("songtype", songtypeArr)
                    put("uin", uin)
                    put("loginflag", 1)
                    put("platform", "20")
                })
            })
            put("comm", jsonParser.buildCommJson().apply {
                if (authst.isNotEmpty() && !has("authst")) {
                    put("authst", authst)
                    put("tmeLoginType", jsonParser.extractLoginType())
                }
            })
        }
        val response = transport.apiService.getVKey(
            "https://u.y.qq.com/cgi-bin/musicu.fcg",
            data.toString()
        )
        val vkeyData = response.req0?.data
        val sip = vkeyData?.sip?.firstOrNull() ?: return StreamResult(null, targetQuality, availableQualities)
        val midurlinfoList = vkeyData.midurlinfo ?: return StreamResult(null, targetQuality, availableQualities)

        var sawTrial = false
        for (info in midurlinfoList) {
            val purl = info.purl
            if (!purl.isNullOrEmpty()) {
                if (purl.startsWith("http", ignoreCase = true)) continue
                if (info.isTrial || info.isTry || AudioStreamCandidate.isTrialFile(purl)) {
                    sawTrial = true
                    continue
                }
                if (!AudioStreamCandidate.acceptsCandidate("$sip$purl", requireOfficialHost = true).accepted) continue
                val resolvedQuality = AudioQuality.fromStreamUrl(purl)
                    ?: allQualities.find { purl.startsWith(it.prefix) }
                    ?: AudioQuality.STANDARD
                info.vkey?.takeIf { it.isNotBlank() }?.let { v ->
                    synchronized(lastVkeyBySongmid) { lastVkeyBySongmid[info.songmid] = v }
                }
                return StreamResult("$sip$purl", resolvedQuality, availableQualities)
            }
        }
        return StreamResult(null, targetQuality, availableQualities, trialRejected = sawTrial)
    }

    /** 取某首歌最近一次成功取流时缓存的 vkey。 */
    fun cachedVkey(songmid: String): String =
        synchronized(lastVkeyBySongmid) { lastVkeyBySongmid[songmid].orEmpty() }

}
