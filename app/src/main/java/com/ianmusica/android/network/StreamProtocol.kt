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
 */
data class StreamResult(
    val url: String?,
    val quality: AudioQuality,
    val availableQualities: List<AudioQuality> = AudioQuality.SELECTABLE_TIERS,
    val exhaustedFallback: Boolean = false,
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
    }

    private data class TrackStreamMeta(
        val mediaMid: String,
        val songId: Int,
        val songType: Int,
        val payPlay: Boolean,
        val availableQualities: List<AudioQuality>,
        val cachedAtMs: Long,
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
    ): StreamResult = withContext(Dispatchers.IO) {
        val targetQuality = maxQualityOverride ?: AudioQuality.fromPrefKey(appPreferences.audioQualityStateFlow.value)
        try {
            val loggedIn = jsonParser.isLoggedIn()
            val confirmedNonVip = loggedIn && isAccountVipHint == false
            val preferThirdPartyFirst = !loggedIn || confirmedNonVip
            // 未登录或已确认非 VIP：官方 vkey 对付费曲目/高音质必然无权或仅返 30s 试听，
            // 直接优先走第三方并发竞速（~450ms 直出完整高音质），失败再回落官方 vkey 保障免费/已购曲目。
            if (preferThirdPartyFirst) {
                val cachedHints = synchronized(trackMetaCache) { trackMetaCache[songmid]?.availableQualities }
                val fastResolved = if (!cachedHints.isNullOrEmpty() && cachedHints.size < AudioQuality.SELECTABLE_TIERS.size) {
                    linkResolver.resolveWithHints(songmid, targetQuality, cachedHints)
                } else {
                    linkResolver.resolve(songmid, targetQuality)
                }
                if (!fastResolved?.url.isNullOrBlank()) {
                    return@withContext if (!cachedHints.isNullOrEmpty()) {
                        fastResolved.copy(availableQualities = cachedHints)
                    } else {
                        fastResolved
                    }
                }
            }

            val official = try {
                officialStreamUrl(songmid, mediaMid, targetQuality, allowNonVipParallel = loggedIn && !confirmedNonVip)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "official stream url failed", e)
                null
            }
            if (official?.url != null) return@withContext official
            if (preferThirdPartyFirst) {
                return@withContext (official ?: StreamResult(null, targetQuality)).copy(exhaustedFallback = true)
            }

            // 已登录但官方仍拿不到（例如非会员 VIP 歌或官方接口异常）：若已知本曲精确可用档位则携带提示走并发竞速
            val hints = official?.availableQualities?.takeIf { it.isNotEmpty() }
            val hasSpecificHints = hints != null && hints.size < AudioQuality.SELECTABLE_TIERS.size
            val fallback = if (hasSpecificHints) {
                linkResolver.resolveWithHints(songmid, targetQuality, hints)
            } else {
                linkResolver.resolve(songmid, targetQuality)
            }
            if (!fallback?.url.isNullOrBlank()) {
                return@withContext fallback.copy(
                    availableQualities = hints ?: fallback.availableQualities,
                )
            }
            (official ?: StreamResult(null, targetQuality)).copy(exhaustedFallback = true)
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
    ): StreamResult {
        val uin = jsonParser.extractUin()
        val authst = jsonParser.extractAuthst()
        val guid = (System.currentTimeMillis() % 10000000000).toString()

        val meta = resolveTrackMeta(songmid, mediaMid)
            ?: return StreamResult(null, targetQuality, AudioQuality.SELECTABLE_TIERS)
        val resolvedMediaMid = meta.mediaMid
        val songType = meta.songType
        val availableQualities = meta.availableQualities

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

        val allQualities = AudioQuality.ALL_QUALITIES_DESC
        val qualityList = allQualities.filter { it.playable && !it.encrypted && it.level <= effectiveQuality.level }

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
        if (allowNonVipParallel && meta.payPlay && isAccountVipHint != true) {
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
                    } catch (_: Exception) {
                        StreamResult(null, effectiveQuality, availableQualities)
                    }
                }
                val thirdPartyJob = async {
                    try {
                        linkResolver.resolveWithHints(songmid, effectiveQuality, availableQualities)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
                val officialRes = officialJob.await()
                if (officialRes.url != null) {
                    thirdPartyJob.cancel()
                    return@coroutineScope officialRes
                }
                val thirdRes = thirdPartyJob.await()
                if (thirdRes?.url != null) {
                    return@coroutineScope thirdRes.copy(availableQualities = availableQualities)
                }
                officialRes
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

        for (info in midurlinfoList) {
            val purl = info.purl
            if (!purl.isNullOrEmpty()) {
                val resolvedQuality = AudioQuality.fromStreamUrl(purl)
                    ?: allQualities.find { purl.startsWith(it.prefix) }
                    ?: AudioQuality.STANDARD
                info.vkey?.takeIf { it.isNotBlank() }?.let { v ->
                    synchronized(lastVkeyBySongmid) { lastVkeyBySongmid[info.songmid] = v }
                }
                return StreamResult("$sip$purl", resolvedQuality, availableQualities)
            }
        }
        return StreamResult(null, targetQuality, availableQualities)
    }

    /** 取某首歌最近一次成功取流时缓存的 vkey。 */
    fun cachedVkey(songmid: String): String =
        synchronized(lastVkeyBySongmid) { lastVkeyBySongmid[songmid].orEmpty() }
}
