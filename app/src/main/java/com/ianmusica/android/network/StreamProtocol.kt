package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.domain.SongQualityAvailability
import kotlinx.coroutines.Dispatchers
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
 */
data class StreamResult(
    val url: String?,
    val quality: AudioQuality,
    val availableQualities: List<AudioQuality> = AudioQuality.SELECTABLE_TIERS,
)

/**
 * 流媒体 URL 协议：构造多音质 filename（支持从 臻品母带 AI00 / 臻品全景声 Q001 / Hi-Res RS01 /
 * 无损 F000 / 极高 M800 / 较高 M500 / 标准 C400 自动降级瀑布流）并调用 vkey 接口取播放地址。
 * 官方 vkey 拿不到地址时（未登录 / VIP 歌）交由 [QqMusicLinkResolver] 走 QQ 第三方解析兜底。
 * songmid→songId 缓存写入 [QQMusicJsonParser]，供歌词和云端收藏复用。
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
    /** 最近一次成功取流时返回的 vkey（songmid → vkey），供听歌流水上报回查。 */
    private val lastVkeyBySongmid = java.util.concurrent.ConcurrentHashMap<String, String>()

    suspend fun getStreamUrl(
        songmid: String,
        mediaMid: String? = null,
        maxQualityOverride: AudioQuality? = null,
    ): StreamResult = withContext(Dispatchers.IO) {
        val targetQuality = maxQualityOverride ?: AudioQuality.fromPrefKey(appPreferences.audioQualityStateFlow.value)
        try {
            val loggedIn = jsonParser.isLoggedIn()
            // 未登录：官方 vkey 必然拿不到 VIP 地址，先走第三方解析，减少一次无效请求
            if (!loggedIn) {
                linkResolver.resolve(songmid, targetQuality)?.let { return@withContext it }
            }

            val official = try {
                officialStreamUrl(songmid, mediaMid, targetQuality)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("StreamProtocol", "official stream url failed", e)
                null
            }
            if (official?.url != null) return@withContext official
            if (!loggedIn) return@withContext official ?: StreamResult(null, targetQuality)

            // 已登录但官方仍拿不到（例如非会员的 VIP 歌或官方接口异常）：兜底解析
            linkResolver.resolve(songmid, targetQuality) ?: official ?: StreamResult(null, targetQuality)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("StreamProtocol", "getStreamUrl error", e)
            StreamResult(null, targetQuality)
        }
    }

    /**
     * 从 Android 通道拿这首歌的完整 `file` 节点。
     *
     * `CgiGetTrackInfo` 是唯一会返回 `size_new`（臻品母带/全景声/OGG640/NAC 等
     * 各档位字节数）的接口；Web 通道的 `get_song_detail_yqq` 与 `fcg_play_single_song`
     * 都不给。
     *
     * 失败时返回空 [SongQualityAvailability.FileSizes]，由 [mergeFileSizes] 取并集，
     * 不影响播放（音质菜单退化为 Web 通道能看到的档位）。
     */
    private suspend fun fetchAndroidFileSizes(
        songmid: String,
        songType: Int,
    ): SongQualityAvailability.FileSizes = withContext(Dispatchers.IO) {
        runCatching {
            val payload = org.json.JSONObject().apply {
                put("comm", jsonParser.buildAndroidCommJson())
                put("req_0", org.json.JSONObject().apply {
                    put("module", "music.trackInfo.UniformRuleCtrl")
                    put("method", "CgiGetTrackInfo")
                    put("param", org.json.JSONObject().apply {
                        put("mids", org.json.JSONArray().put(songmid))
                        put("types", org.json.JSONArray().put(songType))
                    })
                })
            }
            val root = musicuClient.post(
                payload,
                MusicuClient.Channel.PLAIN,
                MusicuClient.TimeoutTier.READ,
            )
            val data = root.optJSONObject("req_0")?.optJSONObject("data")
            val track = data?.optJSONArray("tracks")?.optJSONObject(0)
                ?: data?.optJSONArray("track_info")?.optJSONObject(0)
                ?: return@withContext SongQualityAvailability.FileSizes()
            val file = track.optJSONObject("file") ?: return@withContext SongQualityAvailability.FileSizes()
            val newArr = file.optJSONArray("size_new")
            SongQualityAvailability.FileSizes(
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
        }.onFailure { android.util.Log.w("StreamProtocol", "Android track info 获取失败: $songmid", it) }
            .getOrDefault(SongQualityAvailability.FileSizes())
    }

    /** 两个来源的尺寸按字段取最大值合并（任一来源有该档位即认为可用）。 */
    private fun mergeFileSizes(
        a: SongQualityAvailability.FileSizes,
        b: SongQualityAvailability.FileSizes,
    ): SongQualityAvailability.FileSizes {
        val maxLen = maxOf(a.sizeNew.size, b.sizeNew.size)
        return SongQualityAvailability.FileSizes(
            size24aac = maxOf(a.size24aac, b.size24aac),
            size48aac = maxOf(a.size48aac, b.size48aac),
            size96aac = maxOf(a.size96aac, b.size96aac),
            size128mp3 = maxOf(a.size128mp3, b.size128mp3),
            size320mp3 = maxOf(a.size320mp3, b.size320mp3),
            sizeFlac = maxOf(a.sizeFlac, b.sizeFlac),
            sizeHires = maxOf(a.sizeHires, b.sizeHires),
            sizeDolby = maxOf(a.sizeDolby, b.sizeDolby),
            sizeDts = maxOf(a.sizeDts, b.sizeDts),
            sizeNew = (0 until maxLen).map { i -> maxOf(a.new(i), b.new(i)) },
        )
    }

    private suspend fun officialStreamUrl(
        songmid: String,
        mediaMid: String?,
        targetQuality: AudioQuality,
    ): StreamResult {
        val uin = jsonParser.extractUin()
        val authst = jsonParser.extractAuthst()
        val guid = (System.currentTimeMillis() % 10000000000).toString()

        val detailResponse = transport.apiService.getPlaySingleSong(songmid)
        val songData = detailResponse.data?.firstOrNull()
            ?: return StreamResult(null, targetQuality, AudioQuality.SELECTABLE_TIERS)
        val resolvedMediaMid = songData.file?.mediaMid?.takeIf { it.isNotEmpty() } ?: mediaMid ?: songmid
        songData.id?.let { jsonParser.cacheSongId(songmid, it) }
        val songType = songData.type ?: 0

        // 这首歌实际支持的档位。
        //
        // 关键：Web 通道的 `fcg_play_single_song.fcg`（platform=yqq）**不返回 `size_new`**，
        // 且 `size_dolby` / `size_dts` 恒为 0 —— 实测 file 节点形如
        // `sizeFlac=33571237, sizeDolby=0, sizeDts=0, sizeNew=[]`。
        // 臻品母带 / 全景声 / NAC / OGG640 这些档位只存在于 Android 通道
        // `music.trackInfo.UniformRuleCtrl.CgiGetTrackInfo` 的响应里。
        // 因此这里再补一次 Android 详情，两个来源按字段取最大值合并。
        val webSizes = songData.file?.toSizes() ?: SongQualityAvailability.FileSizes()
        val androidSizes = fetchAndroidFileSizes(songmid, songType)
        val mergedSizes = mergeFileSizes(webSizes, androidSizes)
        val availableQualities = SongQualityAvailability.availableQualities(mergedSizes)
        if (com.ianmusica.android.BuildConfig.DEBUG) {
            android.util.Log.d(
                "StreamProtocol",
                "songmid=$songmid web=$webSizes android=$androidSizes -> $availableQualities",
            )
        }

        // 用户偏好可能高于这首歌的最高档（例如选了全景声但只有 128k）：
        // 先夹到可用档，避免请求注定拿不到地址的 filename 再白等降级。
        // 先按**设备输出声道能力**夹取：7.1 是 12 声道 Ogg Vorbis，
        // 而手机/平板 HAL 只有 2 声道，12→2 降混会出杂音。
        // 接了 HDMI/USB 多声道设备时声道数够，7.1 会正常保留。
        val deviceChannels = outputChannelProbe.currentOutputChannels()
        val deviceCapable = AudioQuality.clampToDeviceCapability(targetQuality, deviceChannels)
        if (deviceCapable != targetQuality) {
            Log.i(
                "StreamProtocol",
                "音质 ${targetQuality.label} 需要 ${targetQuality.channels} 声道，" +
                    "设备仅 $deviceChannels 声道输出，自动降级为 ${deviceCapable.label}",
            )
        }
        // 再按「本曲是否提供该档」夹取
        val effectiveQuality = SongQualityAvailability.clampToAvailable(deviceCapable, availableQualities)
        if (com.ianmusica.android.BuildConfig.DEBUG) {
            android.util.Log.d(
                "StreamProtocol",
                "DEBUG pref=$targetQuality deviceCapable=$deviceCapable available=$availableQualities effective=$effectiveQuality",
            )
        }

        val allQualities = AudioQuality.ALL_QUALITIES_DESC
        // 只在「非加密」档位里按 level 过滤：加密格式需要本地解密才能播，
        // 混进来会让服务端返回 .mflac 直链，ExoPlayer 直接解不出声。
        val qualityList = allQualities.filter { it.playable && !it.encrypted && it.level <= effectiveQuality.level }

        val songmidArr = JSONArray()
        val filenameArr = JSONArray()
        val songtypeArr = JSONArray()
        for (quality in qualityList) {
            songmidArr.put(songmid)
            filenameArr.put("${quality.prefix}${resolvedMediaMid}.${quality.ext}")
            songtypeArr.put(songType)
        }

        // 优先使用高阶音质兼容的 music.vkey.GetVkey.UrlGetVkey（需要登录态），无登录或失败回落 vkey.GetVkeyServer
        val useHighTierModule = effectiveQuality.level > AudioQuality.LOSSLESS.level && authst.isNotEmpty()
        val moduleName = if (useHighTierModule) "music.vkey.GetVkey" else "vkey.GetVkeyServer"
        val methodName = if (useHighTierModule) "UrlGetVkey" else "CgiGetVkey"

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
            targetQuality = effectiveQuality,
            availableQualities = availableQualities,
        )
        if (result.url != null || !useHighTierModule) return result

        // 高阶模块未返回可用地址时自动回落经典 vkey.GetVkeyServer 通道，确保永不播不出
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
            targetQuality = effectiveQuality,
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
                // 缓存 vkey：听歌流水上报（PlayDurationReporter）需要它关联本次播放行为。
                // 只在拿到有效 vkey 时覆盖，避免第三方兜底解析把官方 vkey 冲掉。
                info.vkey?.takeIf { it.isNotBlank() }?.let { lastVkeyBySongmid[info.songmid] = it }
                return StreamResult("$sip$purl", resolvedQuality, availableQualities)
            }
        }
        return StreamResult(null, targetQuality, availableQualities)
    }

    /**
     * 取某首歌最近一次成功取流时缓存的 vkey。
     *
     * 上报听歌流水需要 vkey 关联播放行为，但 vkey 只在取流时返回、有效期很短，
     * 所以播放结束那一刻必须能回查到这里缓存的值。
     */
    fun cachedVkey(songmid: String): String = lastVkeyBySongmid[songmid].orEmpty()
}
