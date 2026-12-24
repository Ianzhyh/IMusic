package com.ianmusica.android.ui.main

import androidx.lifecycle.ViewModel
import com.ianmusica.android.domain.Song
import com.ianmusica.android.network.AlbumArtistJson
import com.ianmusica.android.network.HttpTransport
import com.ianmusica.android.utils.ShareLinkParser
import com.ianmusica.android.utils.ShareTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import javax.inject.Inject

/**
 * 分享链接与外部深链解析器 ViewModel：
 * - 解析 `imusic://` 与全系 `y.qq.com` 分享链接（含 `c6.y.qq.com` 短链多跳重定向与 HTML 兜底）；
 * - 通过高速 `get_song_detail_yqq` 同时支持 `song_mid` 与纯数字 `song_id` 拉取单曲元数据，点开链接即刻直达播放。
 */
@HiltViewModel
class ShareLinkViewModel @Inject constructor(
    private val transport: HttpTransport,
) : ViewModel() {

    suspend fun resolveShareText(rawText: String): ShareTarget? {
        val initial = ShareLinkParser.extractTarget(rawText) ?: return null
        return if (initial is ShareTarget.ShortUrl) {
            ShareLinkParser.resolveShortUrl(initial.url, transport.okHttpClient)
        } else {
            initial
        }
    }

    suspend fun fetchSongByMid(songmid: String): Song? {
        if (songmid.isBlank()) return null
        return fetchSongDetail(
            JSONObject().apply {
                put("song_mid", songmid)
                put("song_type", 0)
            },
        )
    }

    suspend fun fetchSongById(songId: Long): Song? {
        if (songId <= 0L) return null
        return fetchSongDetail(
            JSONObject().apply {
                put("song_id", songId)
                put("song_type", 0)
            },
        )
    }

    private suspend fun fetchSongDetail(param: JSONObject): Song? = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().apply {
                put("comm", JSONObject().apply { put("ct", 24); put("cv", 0) })
                put(
                    "songinfo",
                    JSONObject().apply {
                        put("method", "get_song_detail_yqq")
                        put("module", "music.pf_song_detail_svr")
                        put("param", param)
                    },
                )
            }
            val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val raw = transport.apiService.postMusicuRaw("https://u.y.qq.com/cgi-bin/musicu.fcg", body).string()
            val trackInfo = JSONObject(raw)
                .optJSONObject("songinfo")
                ?.optJSONObject("data")
                ?.optJSONObject("track_info")
            if (trackInfo != null) {
                AlbumArtistJson.parseSong(trackInfo)
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
