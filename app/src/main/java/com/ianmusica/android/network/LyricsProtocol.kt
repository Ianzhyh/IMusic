package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.LocalTrackIds
import com.ianmusica.android.domain.LyricLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 歌词协议：多通道完整获取歌词（支持 `GetPlayLyricInfo` 直传 `songMid` / `songID`，
 * 当主接口为空或疑似残缺时自动回退至经典 `fcg_query_lyric_new.fcg` Base64 LRC 并择优合并）。
 */
@Singleton
class LyricsProtocol @Inject constructor(
    private val transport: HttpTransport,
    private val lyricParser: LyricParser,
    private val jsonParser: QQMusicJsonParser
) {
    companion object {
        private const val TAG = "LyricsProtocol"
        private const val MIN_COMPLETE_LYRIC_LINES = 5
    }

    suspend fun getLyrics(songmid: String): List<LyricLine> = withContext(Dispatchers.IO) {
        if (songmid.isBlank() || LocalTrackIds.isLocalTrackId(songmid)) return@withContext emptyList()
        try {
            val cachedSongId = jsonParser.getCachedSongId(songmid)
            var primary = fetchPlayLyricInfo(songmid = songmid, songId = cachedSongId)

            // 未命中缓存 songId 且直传 songMid 结果不足时，补查一次单曲详情获取数字 songId 再试并写回缓存
            if (primary.size < MIN_COMPLETE_LYRIC_LINES && cachedSongId == null) {
                val resolvedSongId = try {
                    transport.apiService.getPlaySingleSong(songmid).data?.firstOrNull()?.id
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (resolvedSongId != null && resolvedSongId > 0) {
                    jsonParser.cacheSongId(songmid, resolvedSongId)
                    val byId = fetchPlayLyricInfo(songmid = songmid, songId = resolvedSongId)
                    primary = lyricParser.chooseRicherLyrics(primary, byId)
                }
            }

            // 经典 LRC 兜底：防止部分老歌/纯 LRC 曲目在 PlayLyricInfo 中缺词或仅返回版权头
            if (primary.size < MIN_COMPLETE_LYRIC_LINES) {
                val classic = fetchClassicLrcFallback(songmid)
                primary = lyricParser.chooseRicherLyrics(primary, classic)
            }
            primary
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "getLyrics error songmid=$songmid", e)
            fetchClassicLrcFallback(songmid)
        }
    }

    suspend fun getLyrics(songmid: String, songId: Int): List<LyricLine> = withContext(Dispatchers.IO) {
        if (LocalTrackIds.isLocalTrackId(songmid)) return@withContext emptyList()
        try {
            var primary = fetchPlayLyricInfo(songmid = songmid, songId = songId.takeIf { it > 0 })
            if (primary.size < MIN_COMPLETE_LYRIC_LINES && songmid.isNotBlank()) {
                val classic = fetchClassicLrcFallback(songmid)
                primary = lyricParser.chooseRicherLyrics(primary, classic)
            }
            primary
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "getLyrics error songId=$songId", e)
            if (songmid.isNotBlank()) {
                fetchClassicLrcFallback(songmid)
            } else {
                emptyList()
            }
        }
    }

    private suspend fun fetchPlayLyricInfo(songmid: String, songId: Int?): List<LyricLine> {
        val data = JSONObject().apply {
            put("comm", JSONObject().apply {
                put("ct", "19")
                put("cv", "1859")
                put("uin", "0")
            })
            put("req", JSONObject().apply {
                put("module", "music.musichallSong.PlayLyricInfo")
                put("method", "GetPlayLyricInfo")
                put("param", JSONObject().apply {
                    put("format", "json")
                    put("crypt", 1)
                    put("ct", 19)
                    put("cv", 1873)
                    put("interval", 0)
                    put("lrc_t", 0)
                    put("qrc", 1)
                    put("qrc_t", 0)
                    put("roma", 1)
                    put("roma_t", 0)
                    if (songId != null && songId > 0) {
                        put("songID", songId)
                    }
                    if (songmid.isNotBlank()) {
                        put("songMid", songmid)
                    }
                    put("trans", 1)
                    put("trans_t", 0)
                    put("type", if (songId != null && songId > 0) -1 else 1)
                })
            })
        }

        val response = transport.apiService.getLyric(
            "https://u.y.qq.com/cgi-bin/musicu.fcg",
            data.toString()
        )
        val lyricData = response.req?.data ?: return emptyList()

        return lyricParser.parse(
            qrcRaw = lyricData.qrcString,
            lyricRaw = lyricData.lyric,
            transRaw = lyricData.trans,
            romaRaw = lyricData.roma,
        )
    }

    private suspend fun fetchClassicLrcFallback(songmid: String): List<LyricLine> {
        if (songmid.isBlank() || LocalTrackIds.isLocalTrackId(songmid)) return emptyList()
        return try {
            val raw = transport.apiService.getClassicLyricRaw(songmid).string()
            val jsonStart = raw.indexOf('{')
            val jsonEnd = raw.lastIndexOf('}')
            if (jsonStart < 0 || jsonEnd <= jsonStart) return emptyList()
            val obj = JSONObject(raw.substring(jsonStart, jsonEnd + 1))
            val lyricB64 = obj.optString("lyric", "")
            val transB64 = obj.optString("trans", "")
            if (lyricB64.isBlank()) return emptyList()
            lyricParser.parse(qrcRaw = null, lyricRaw = lyricB64, transRaw = transB64)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "经典 LRC 兜底跳过 songmid=$songmid: ${e.message}")
            emptyList()
        }
    }
}
