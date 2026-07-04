package com.ianmusica.android.network

import com.ianmusica.android.data.AppPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * QQ 音乐 JSON 解析与共享状态 helper。
 *
 * 收拢原本散落在 QQMusicProtocol 各方法中的公共 JSON 解析逻辑
 *（singer list、albumMid、comm JSON、cookie 提取）以及 songmid→songId 缓存，
 * 供 [LyricsProtocol]、[StreamProtocol]、[PlaylistProtocol] 共享注入。
 */
@Singleton
class QQMusicJsonParser @Inject constructor(
    private val appPreferences: AppPreferences
) {
    /** songmid → songId 映射缓存，由 StreamProtocol 写入，LyricsProtocol 读取 */
    private val songIdCache = ConcurrentHashMap<String, Int>()

    fun getCachedSongId(songmid: String): Int? = songIdCache[songmid]

    fun cacheSongId(songmid: String, songId: Int) {
        songIdCache[songmid] = songId
    }

    fun buildCommJson() = JSONObject().apply {
        put("g_tk", 5381)
        put("platform", "yqq")
        put("ct", 24)
        put("cv", 0)
    }

    fun extractUin(): String {
        val cookie = appPreferences.cookieStateFlow.value
        val match = Regex("""uin=(\d+)""").find(cookie)
        return match?.groupValues?.get(1) ?: "0"
    }

    fun extractAuthst(): String {
        val cookie = appPreferences.cookieStateFlow.value
        val match = Regex("""qm_keyst=([^;]+)""").find(cookie)
        return match?.groupValues?.get(1) ?: ""
    }

    /** 解析 singer 数组为拼接的名字字符串（"歌手1 / 歌手2"） */
    fun parseSingerNames(singersArr: JSONArray?): String {
        if (singersArr == null || singersArr.length() == 0) return ""
        return (0 until singersArr.length()).joinToString(" / ") {
            singersArr.optJSONObject(it)?.optString("name", "") ?: ""
        }
    }

    /** 解析 singer 数组为 NewSongSinger 列表（兜底 title 字段） */
    fun parseSingerList(singersArr: JSONArray?): List<NewSongSinger> {
        if (singersArr == null) return emptyList()
        val list = mutableListOf<NewSongSinger>()
        for (j in 0 until singersArr.length()) {
            val sg = singersArr.optJSONObject(j) ?: continue
            list.add(NewSongSinger(name = sg.optString("name", sg.optString("title", ""))))
        }
        return list
    }

    /** 统一提取 albumMid：优先 album.mid，兜底 albummid 字段 */
    fun extractAlbumMid(songObj: JSONObject): String {
        return songObj.optJSONObject("album")?.optString("mid", "")?.takeIf { it.isNotEmpty() }
            ?: songObj.optString("albummid", "")
    }
}
