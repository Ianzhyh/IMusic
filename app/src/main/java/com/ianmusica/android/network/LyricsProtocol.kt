package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.LyricLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 歌词协议：获取歌词的两种路径（通过 songmid 或直接 songId）。
 *
 * 歌词解析委托给 [LyricParser]，传输委托给 [HttpTransport]。
 * songmid→songId 缓存由 [QQMusicJsonParser] 持有，[StreamProtocol] 写入，本类读取以减少一次 detail 调用。
 */
@Singleton
class LyricsProtocol @Inject constructor(
    private val transport: HttpTransport,
    private val lyricParser: LyricParser,
    private val jsonParser: QQMusicJsonParser
) {
    suspend fun getLyrics(songmid: String): List<LyricLine> = withContext(Dispatchers.IO) {
        try {
            val cachedSongId = jsonParser.getCachedSongId(songmid)
            if (cachedSongId != null) {
                fetchLyricsBySongId(cachedSongId)
            } else {
                val detailResponse = transport.apiService.getPlaySingleSong(songmid)
                val songData = detailResponse.data?.firstOrNull() ?: return@withContext emptyList()
                val songId = songData.id ?: return@withContext emptyList()
                fetchLyricsBySongId(songId)
            }
        } catch (e: Exception) {
            Log.e("LyricsProtocol", "getLyrics error", e)
            emptyList()
        }
    }

    suspend fun getLyrics(songmid: String, songId: Int): List<LyricLine> = withContext(Dispatchers.IO) {
        try {
            fetchLyricsBySongId(songId)
        } catch (e: Exception) {
            Log.e("LyricsProtocol", "getLyrics error", e)
            emptyList()
        }
    }

    private suspend fun fetchLyricsBySongId(songId: Int): List<LyricLine> {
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
                    put("songID", songId)
                    put("trans", 1)
                    put("trans_t", 0)
                    put("type", -1)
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
            transRaw = lyricData.trans
        )
    }
}
