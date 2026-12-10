package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.AudioQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** getStreamUrl 的返回结果，包含流地址和实际命中的音质（消除隐式状态侧效） */
data class StreamResult(
    val url: String?,
    val quality: AudioQuality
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
    private val linkResolver: QqMusicLinkResolver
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

    private suspend fun officialStreamUrl(
        songmid: String,
        mediaMid: String?,
        targetQuality: AudioQuality,
    ): StreamResult {
        val uin = jsonParser.extractUin()
        val authst = jsonParser.extractAuthst()
        val guid = (System.currentTimeMillis() % 10000000000).toString()

        val detailResponse = transport.apiService.getPlaySingleSong(songmid)
        val songData = detailResponse.data?.firstOrNull() ?: return StreamResult(null, targetQuality)
        val resolvedMediaMid = songData.file?.mediaMid?.takeIf { it.isNotEmpty() } ?: mediaMid ?: songmid
        songData.id?.let { jsonParser.cacheSongId(songmid, it) }
        val songType = songData.type ?: 0

        val allQualities = AudioQuality.ALL_QUALITIES_DESC
        // 只在「非加密」档位里按 level 过滤：加密格式需要本地解密才能播，
        // 混进来会让服务端返回 .mflac 直链，ExoPlayer 直接解不出声。
        val qualityList = allQualities.filter { !it.encrypted && it.level <= targetQuality.level }

        val songmidArr = JSONArray()
        val filenameArr = JSONArray()
        val songtypeArr = JSONArray()
        for (quality in qualityList) {
            songmidArr.put(songmid)
            filenameArr.put("${quality.prefix}${resolvedMediaMid}.${quality.ext}")
            songtypeArr.put(songType)
        }

        // 优先使用高阶音质兼容的 music.vkey.GetVkey.UrlGetVkey（需要登录态），无登录或失败回落 vkey.GetVkeyServer
        val useHighTierModule = targetQuality.level > AudioQuality.LOSSLESS.level && authst.isNotEmpty()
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
            targetQuality = targetQuality,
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
            targetQuality = targetQuality,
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
        val sip = vkeyData?.sip?.firstOrNull() ?: return StreamResult(null, targetQuality)
        val midurlinfoList = vkeyData.midurlinfo ?: return StreamResult(null, targetQuality)

        for (info in midurlinfoList) {
            val purl = info.purl
            if (!purl.isNullOrEmpty()) {
                val resolvedQuality = AudioQuality.fromStreamUrl(purl)
                    ?: allQualities.find { purl.startsWith(it.prefix) }
                    ?: AudioQuality.STANDARD
                // 缓存 vkey：听歌流水上报（PlayDurationReporter）需要它关联本次播放行为。
                // 只在拿到有效 vkey 时覆盖，避免第三方兜底解析把官方 vkey 冲掉。
                info.vkey?.takeIf { it.isNotBlank() }?.let { lastVkeyBySongmid[info.songmid] = it }
                return StreamResult("$sip$purl", resolvedQuality)
            }
        }
        return StreamResult(null, targetQuality)
    }

    /**
     * 取某首歌最近一次成功取流时缓存的 vkey。
     *
     * 上报听歌流水需要 vkey 关联播放行为，但 vkey 只在取流时返回、有效期很短，
     * 所以播放结束那一刻必须能回查到这里缓存的值。
     */
    fun cachedVkey(songmid: String): String = lastVkeyBySongmid[songmid].orEmpty()
}
