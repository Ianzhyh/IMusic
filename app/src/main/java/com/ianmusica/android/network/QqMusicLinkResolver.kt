package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.AudioQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * QQ 音乐第三方解析：官方 vkey 拿不到地址时（未登录 / VIP 歌），用公开解析接口换取 QQ CDN 直链。
 *
 * 只换「地址来源」，曲库仍是 QQ，songmid 不变。
 * 这里使用独立的 OkHttpClient，绝不能复用 HttpTransport.okHttpClient ——
 * 后者会给任意请求追加用户的 QQ Cookie，不能把登录凭据发给第三方。
 */
@Singleton
class QqMusicLinkResolver @Inject constructor() {

    companion object {
        private const val TAG = "QqMusicLinkResolver"
        private const val VKEYS_ENDPOINT = "https://api.vkeys.cn/music/tencent/song/link"
        private const val TANG_ENDPOINT = "https://tang.api.s01s.cn/music_open_api.php"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    /** 解析失败返回 null，由调用方决定继续降级还是报错。 */
    suspend fun resolve(songmid: String, targetQuality: AudioQuality): StreamResult? =
        withContext(Dispatchers.IO) {
            if (songmid.isBlank()) return@withContext null
            resolveWithVkeys(songmid, targetQuality)
                ?: resolveWithTang(songmid, targetQuality)
        }

    private fun resolveWithVkeys(songmid: String, targetQuality: AudioQuality): StreamResult? {
        var consecutiveErrors = 0
        for (qualityId in vkeysQualityWaterfall(targetQuality)) {
            val url = "$VKEYS_ENDPOINT?mid=$songmid&quality=$qualityId"
            val json = runCatching { getJson(url) }.getOrElse { error ->
                Log.w(TAG, "vkeys 请求失败 quality=$qualityId", error)
                consecutiveErrors++
                if (consecutiveErrors >= 2) return null
                continue
            }
            if (json == null) {
                consecutiveErrors++
                if (consecutiveErrors >= 2) return null
                continue
            }
            consecutiveErrors = 0
            if (json.optInt("code", -1) != 0) continue
            val link = json.optJSONObject("data")?.optString("url").orEmpty()
            if (link.startsWith("http")) {
                Log.i(TAG, "vkeys 解析成功 songmid=$songmid quality=$qualityId")
                return StreamResult(link, AudioQuality.fromStreamUrl(link) ?: targetQuality)
            }
        }
        return null
    }

    private fun resolveWithTang(songmid: String, targetQuality: AudioQuality): StreamResult? {
        val json = runCatching { getJson("$TANG_ENDPOINT?mid=$songmid") }.getOrElse { error ->
            Log.w(TAG, "tang 请求失败", error)
            return null
        } ?: return null
        for (field in tangFieldWaterfall(targetQuality)) {
            val link = json.optString(field).orEmpty()
            if (link.startsWith("http")) {
                Log.i(TAG, "tang 解析成功 songmid=$songmid field=$field")
                return StreamResult(link, AudioQuality.fromStreamUrl(link) ?: targetQuality)
            }
        }
        return null
    }

    private fun getJson(url: String): JSONObject? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return null
            return JSONObject(body)
        }
    }

    /** 档位失败时逐级下降直至标准音质，确保高阶音质不可用时仍能自动换档播放。 */
    internal fun vkeysQualityWaterfall(target: AudioQuality): List<Int> = when (target) {
        AudioQuality.DTS_X -> listOf(14, 11, 10, 8, 6, 4)
        AudioQuality.MASTER -> listOf(14, 11, 10, 8, 6, 4)
        AudioQuality.ATMOS_71 -> listOf(13, 11, 10, 8, 6, 4)
        AudioQuality.ATMOS -> listOf(13, 11, 10, 8, 6, 4)
        AudioQuality.ATMOS_DB -> listOf(13, 11, 10, 8, 6, 4)
        AudioQuality.NAC -> listOf(11, 10, 8, 6, 4)
        AudioQuality.HIRES -> listOf(11, 10, 8, 6, 4)
        AudioQuality.OGG_640 -> listOf(10, 8, 6, 4)
        AudioQuality.LOSSLESS -> listOf(10, 8, 6, 4)
        AudioQuality.VERY_HIGH -> listOf(8, 6, 4)
        AudioQuality.HIGH -> listOf(6, 4)
        AudioQuality.STANDARD -> listOf(4, 6)
        AudioQuality.LOW -> listOf(4)
        // 加密档：第三方解析无法解密，直接回落到无损档位尝试。
        AudioQuality.VINYL, AudioQuality.MASTER_ENC, AudioQuality.ATMOS_71_ENC,
        AudioQuality.ATMOS_ENC, AudioQuality.LOSSLESS_ENC, AudioQuality.OGG_640_ENC,
        -> listOf(10, 8, 6, 4)
    }

    private fun tangFieldWaterfall(target: AudioQuality): List<String> = when (target) {
        AudioQuality.DTS_X, AudioQuality.MASTER -> listOf(
            "song_play_url_sq", "song_play_url_pq", "song_play_url_hq", "song_play_url_standard",
        )
        AudioQuality.ATMOS_71, AudioQuality.ATMOS, AudioQuality.ATMOS_DB -> listOf(
            "song_play_url_pq", "song_play_url_sq", "song_play_url_hq", "song_play_url_standard",
        )
        AudioQuality.NAC, AudioQuality.HIRES -> listOf(
            "song_play_url_sq", "song_play_url_pq", "song_play_url_hq", "song_play_url_standard",
        )
        AudioQuality.OGG_640, AudioQuality.LOSSLESS -> listOf(
            "song_play_url_sq", "song_play_url_hq", "song_play_url_standard",
        )
        AudioQuality.VERY_HIGH, AudioQuality.HIGH -> listOf("song_play_url_hq", "song_play_url", "song_play_url_standard")
        AudioQuality.STANDARD -> listOf("song_play_url_standard", "song_play_url_hq")
        AudioQuality.LOW -> listOf("song_play_url_fq", "song_play_url_standard")
        // 加密档：第三方解析只给明文，直接走无损链条。
        AudioQuality.VINYL, AudioQuality.MASTER_ENC, AudioQuality.ATMOS_71_ENC,
        AudioQuality.ATMOS_ENC, AudioQuality.LOSSLESS_ENC, AudioQuality.OGG_640_ENC,
        -> listOf("song_play_url_sq", "song_play_url_hq", "song_play_url_standard")
    }
}
