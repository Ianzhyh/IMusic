package com.ianmusica.android.network

import com.ianmusica.android.domain.AlbumDetail
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.ArtistRef
import com.ianmusica.android.domain.Song
import org.json.JSONArray
import org.json.JSONObject

/**
 * 专辑 / 歌手接口的纯 JSON 解析。
 *
 * 刻意与网络层分离（只吃 [JSONObject]、不碰 OkHttp），这样可以直接用固定报文做单测，
 * 不需要设备也不需要 mock 网络。
 *
 * 字段名兼容策略与桌面端 `normalizeTencentSong` 一致：腾讯同一份数据在不同接口里
 * 会出现 `songmid`/`mid`/`media_mid`、`albummid`/`album.mid` 等多种写法。
 */
internal object AlbumArtistJson {

    fun albumArtUrl(albummid: String, size: Int): String =
        if (albummid.isNotEmpty()) {
            "https://y.gtimg.cn/music/photo_new/T002R${size}x${size}M000${albummid}.jpg"
        } else {
            ""
        }

    fun artistArtUrl(singermid: String): String =
        if (singermid.isNotEmpty()) {
            "https://y.gtimg.cn/music/photo_new/T001R800x800M000${singermid}.jpg?max_age=2592000"
        } else {
            ""
        }

    /** 把一条腾讯歌曲对象规范化为 [Song]，兼容搜索与专辑详情两种报文形态。 */
    fun parseSong(item: JSONObject): Song? {
        val albumObj = item.optJSONObject("album")
        val songmid = item.optString("songmid").ifEmpty {
            item.optString("mid").ifEmpty {
                item.optString("media_mid")
            }
        }
        if (songmid.isEmpty()) return null

        val albummid = item.optString("albummid").ifEmpty {
            albumObj?.optString("mid").orEmpty().ifEmpty { albumObj?.optString("id").orEmpty() }
        }
        val name = item.optString("songname").ifEmpty {
            item.optString("name").ifEmpty { item.optString("title") }
        }
        val singers = item.optJSONArray("singer")
        val artistRefs = parseArtistRefs(singers)
        val artist = if (artistRefs.isNotEmpty()) {
            artistRefs.joinToString(" / ") { it.name }
        } else {
            joinSingerNames(singers)
        }
        // 主歌手 mid（用于跳转歌手页）
        val firstSingerMid = artistRefs.firstOrNull { it.id.isNotBlank() }?.id
            ?: singers?.optJSONObject(0)?.let { s ->
                s.optString("mid").ifEmpty { s.optString("id") }
            }.orEmpty()

        return Song(
            id = songmid,
            title = name,
            artist = artist,
            albumUrl = albumArtUrl(albummid, 500),
            mediaMid = item.optJSONObject("file")?.optString("media_mid").orEmpty().ifEmpty { songmid },
            interval = item.optInt("interval", 0),
            albumUrlLarge = albumArtUrl(albummid, 800),
            artistId = firstSingerMid,
            artists = artistRefs,
            albumId = albummid
        )
    }

    private fun parseArtistRefs(singers: JSONArray?): List<ArtistRef> {
        if (singers == null || singers.length() == 0) return emptyList()
        val out = ArrayList<ArtistRef>(singers.length())
        val seen = HashSet<String>(singers.length())
        for (i in 0 until singers.length()) {
            val s = singers.optJSONObject(i) ?: continue
            val n = s.optString("name").ifEmpty { s.optString("title") }.trim()
            val mid = s.optString("mid").ifEmpty { s.optString("id") }.trim()
            if (n.isEmpty()) continue
            val key = mid.ifEmpty { n.lowercase() }
            if (seen.add(key)) out += ArtistRef(id = mid, name = n)
        }
        return out
    }

    private fun joinSingerNames(singers: JSONArray?): String {
        if (singers == null || singers.length() == 0) return ""
        val names = mutableListOf<String>()
        for (i in 0 until singers.length()) {
            val s = singers.optJSONObject(i) ?: continue
            val n = s.optString("name").ifEmpty { s.optString("title") }
            if (n.isNotEmpty()) names.add(n)
        }
        return names.joinToString(" / ")
    }

    /** 专辑曲目列表：优先 `data.getSongInfo`，兼容 `data.list`。 */
    fun parseAlbumSongs(data: JSONObject): List<Song> {
        val arr = data.optJSONArray("getSongInfo")
            ?: data.optJSONArray("list")
            ?: return emptyList()
        val out = mutableListOf<Song>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            parseSong(item)?.let { out.add(it) }
        }
        return out
    }

    /**
     * 专辑详情。
     *
     * @return 无曲目且无名称时返回 null（视为专辑不存在）
     */
    fun parseAlbumDetail(json: JSONObject, albummid: String): AlbumDetail? {
        val data = json.optJSONObject("data") ?: return null
        val songs = parseAlbumSongs(data)
        val albumInfo = data.optJSONObject("getAlbumInfo") ?: JSONObject()
        val companyInfo = data.optJSONObject("getCompanyInfo") ?: data.optJSONObject("company")
        // 名称兜底链：getAlbumInfo.Falbum_name → 曲目首条的 albumname
        val name = albumInfo.optString("Falbum_name").ifEmpty {
            data.optJSONArray("list")?.optJSONObject(0)?.optString("albumname").orEmpty()
        }
        if (songs.isEmpty() && name.isEmpty()) return null

        val firstSongItem = data.optJSONArray("getSongInfo")?.optJSONObject(0)
            ?: data.optJSONArray("list")?.optJSONObject(0)
        val numericAlbumId = sequenceOf(
            albumInfo.optLong("Falbum_id", 0L),
            albumInfo.optLong("albumID", 0L),
            firstSongItem?.optJSONObject("album")?.optLong("id", 0L) ?: 0L,
            firstSongItem?.optLong("albumid", 0L) ?: 0L,
        ).firstOrNull { it > 0L } ?: 0L

        return AlbumDetail(
            id = albummid,
            name = name,
            coverUrl = albumArtUrl(albummid, 800),
            artist = songs.firstOrNull()?.artist.orEmpty(),
            artistId = songs.firstOrNull()?.artistId.orEmpty(),
            date = albumInfo.optString("Fpublic_time"),
            company = companyInfo?.optString("name").orEmpty(),
            desc = data.optJSONObject("getAlbumDesc")?.optString("Falbum_desc").orEmpty().trim(),
            songs = songs,
            numericAlbumId = numericAlbumId,
        )
    }

    /** 歌手名兜底：`data.singer_name`。 */
    fun parseSingerName(json: JSONObject): String =
        json.optJSONObject("data")?.optString("singer_name").orEmpty()

    /** 歌手专辑列表（`fcg_v8_singer_album.fcg`）。 */
    fun parseArtistAlbums(json: JSONObject): List<AlbumPreview> {
        val list = json.optJSONObject("data")?.optJSONArray("list") ?: return emptyList()
        val out = mutableListOf<AlbumPreview>()
        for (i in 0 until list.length()) {
            val a = list.optJSONObject(i) ?: continue
            val mid = a.optString("albumMID").ifEmpty { a.optString("album_mid") }
            if (mid.isEmpty()) continue
            out.add(
                AlbumPreview(
                    id = mid,
                    name = a.optString("albumName").ifEmpty { a.optString("album_name") },
                    coverUrl = albumArtUrl(mid, 500),
                    date = a.optString("pubTime").ifEmpty { a.optString("public_time") }
                )
            )
        }
        return out
    }

    /** 歌手简介：`data` 为字符串；`no supply` 视为无简介。 */
    fun parseArtistDesc(json: JSONObject): String {
        val data = json.opt("data")
        if (data !is String) return ""
        val trimmed = data.trim()
        return if (trimmed == "no supply") "" else trimmed
    }

    /**
     * 从搜索结果里筛出该歌手的歌（对齐桌面端按 singer mid 精确过滤）。
     * 同一 songmid 只保留一次。
     */
    fun parseSearchSongsBySinger(json: JSONObject, singermid: String): List<Song> {
        val list = json.optJSONObject("data")
            ?.optJSONObject("song")
            ?.optJSONArray("list")
            ?: return emptyList()
        val out = mutableListOf<Song>()
        val seen = mutableSetOf<String>()
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val singers = item.optJSONArray("singer")
            val matches = singers != null && (0 until singers.length()).any { idx ->
                val s = singers.optJSONObject(idx) ?: return@any false
                s.optString("mid").ifEmpty { s.optString("id") } == singermid
            }
            if (!matches) continue
            val song = parseSong(item) ?: continue
            if (seen.add(song.id)) out.add(song)
        }
        return out
    }
}
