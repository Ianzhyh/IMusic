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
 * 流媒体 URL 协议：构造多音质 filename 并调用 vkey.GetVkeyServer 取播放地址。
 * songmid→songId 缓存写入 [QQMusicJsonParser]，供 LyricsProtocol 复用。
 */
@Singleton
class StreamProtocol @Inject constructor(
    private val transport: HttpTransport,
    private val appPreferences: AppPreferences,
    private val jsonParser: QQMusicJsonParser
) {
    suspend fun getStreamUrl(songmid: String, mediaMid: String? = null): StreamResult = withContext(Dispatchers.IO) {
        try {
            val uin = jsonParser.extractUin()
            val authst = jsonParser.extractAuthst()
            val guid = (System.currentTimeMillis() % 10000000000).toString()

            val targetQualityStr = appPreferences.audioQualityStateFlow.value
            val targetQuality = when (targetQualityStr) {
                "lossless" -> AudioQuality.LOSSLESS
                "high" -> AudioQuality.HIGH
                else -> AudioQuality.STANDARD
            }

            val detailResponse = transport.apiService.getPlaySingleSong(songmid)
            val songData = detailResponse.data?.firstOrNull() ?: return@withContext StreamResult(null, targetQuality)
            val resolvedMediaMid = songData.file?.mediaMid?.takeIf { it.isNotEmpty() } ?: mediaMid ?: songmid
            songData.id?.let { jsonParser.cacheSongId(songmid, it) }
            val songType = songData.type ?: 0

            val allQualities = AudioQuality.ALL_QUALITIES_DESC
            val qualityList = allQualities.filter { it.level <= targetQuality.level }

            val songmidArr = JSONArray()
            val filenameArr = JSONArray()
            val songtypeArr = JSONArray()
            for (quality in qualityList) {
                songmidArr.put(songmid)
                filenameArr.put("${quality.prefix}${resolvedMediaMid}.${quality.ext}")
                songtypeArr.put(songType)
            }

            val data = JSONObject().apply {
                put("req_0", JSONObject().apply {
                    put("module", "vkey.GetVkeyServer")
                    put("method", "CgiGetVkey")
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
                put("comm", JSONObject().apply {
                    put("uin", uin)
                    put("format", "json")
                    put("ct", 24)
                    put("cv", 0)
                    if (authst.isNotEmpty()) {
                        put("authst", authst)
                        put("tmeLoginType", 2)
                    }
                })
            }
            val response = transport.apiService.getVKey(
                "https://u.y.qq.com/cgi-bin/musicu.fcg",
                data.toString()
            )
            val vkeyData = response.req0?.data
            val sip = vkeyData?.sip?.firstOrNull() ?: return@withContext StreamResult(null, targetQuality)
            val midurlinfoList = vkeyData.midurlinfo ?: return@withContext StreamResult(null, targetQuality)

            for (info in midurlinfoList) {
                val purl = info.purl
                if (!purl.isNullOrEmpty()) {
                    val resolvedQuality = allQualities.find { purl.startsWith(it.prefix) } ?: AudioQuality.STANDARD
                    return@withContext StreamResult("$sip$purl", resolvedQuality)
                }
            }
            StreamResult(null, targetQuality)
        } catch (e: Exception) {
            Log.e("StreamProtocol", "getStreamUrl error", e)
            StreamResult(null, AudioQuality.LOSSLESS)
        }
    }
}
