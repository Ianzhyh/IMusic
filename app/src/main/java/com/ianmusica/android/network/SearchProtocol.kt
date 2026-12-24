package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.ArtistPreview
import com.ianmusica.android.domain.LyricSearchMatch
import com.ianmusica.android.domain.MvPreview
import com.ianmusica.android.domain.PlaylistPreview
import com.ianmusica.android.domain.SearchPage
import com.ianmusica.android.domain.SearchRepository
import com.ianmusica.android.domain.SearchUserPreview
import com.ianmusica.android.domain.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 搜索协议：统一优先走官方新版签名 Android CGI
 * `music.search.SearchCgiService.DoSearchForQQMusicMobile`（经 [HttpTransport.postSignedMusicu]），
 * 彻底根治老旧 `c.y.qq.com/soso/fcgi-bin/search_for_qq_cp` 灰度下线返回 HTTP 500 的问题，
 * 并原生支持全部真实可搜类型：
 * - 单曲（`search_type=0`）—— 附加 `music.adaptor.SearchAdaptor.do_search_v2` 二级现代兜底；
 * - 歌手（`search_type=1`）—— 直取原生 `singer` 桶（含真实单曲数/专辑数/高清头像）；
 * - 专辑（`search_type=2`）—— 直取原生 `item_album` 桶；
 * - 歌单（`search_type=3`）—— 直取 `item_songlist` 桶（支持真分页）；
 * - MV（`search_type=4`）—— 直取 `item_mv` 桶；
 * - 歌词（`search_type=7`）—— 按歌词片段反查歌曲并保留命中歌词摘要；
 * - 用户（`search_type=8`）—— 直取 `item_user` 桶（支持真分页）。
 *
 * 仅在现代签名通道全部异常时，单曲/歌手/专辑才尝试老接口 `search_for_qq_cp` 作最后兜底。
 */
@Singleton
class SearchProtocol @Inject constructor(
    private val transport: HttpTransport,
    private val jsonParser: QQMusicJsonParser,
) : SearchRepository {

    companion object {
        private const val TAG = "SearchProtocol"

        /** 老接口专辑搜索的 `t` 取值（最后兜底用）。 */
        private const val TYPE_ALBUM = 8

        /** CGI 类型搜索编码（对齐 QQ 音乐 Android 协议）。 */
        private const val SEARCH_TYPE_SONG = 0
        private const val SEARCH_TYPE_SINGER = 1
        private const val SEARCH_TYPE_ALBUM = 2
        private const val SEARCH_TYPE_SONGLIST = 3
        private const val SEARCH_TYPE_MV = 4
        private const val SEARCH_TYPE_LYRIC = 7
        private const val SEARCH_TYPE_USER = 8

        /** 单曲/歌手/专辑默认拉取条数。 */
        private const val DEFAULT_MAIN_SEARCH_NUM = 30

        /** CGI 类型搜索的每页条数上限（服务端按 `num_per_page` 计费，过大容易被风控）。 */
        private const val MAX_TYPE_SEARCH_NUM = 60

        /** 热搜 / 联想的条数上限（交由服务端自然返回）。 */
        private const val SERVER_ALL = Int.MAX_VALUE

        /** 歌手头像：腾讯固定图片服务，按 singer mid 拼（500px 高清）。 */
        private fun artistAvatarUrl(singerMid: String): String =
            if (singerMid.isEmpty()) "" else
                "https://y.gtimg.cn/music/photo_new/T001R500x500M000$singerMid.jpg"

        private fun albumCoverUrl(albumMid: String, size: Int = 500): String =
            if (albumMid.isEmpty()) "" else
                "https://y.gtimg.cn/music/photo_new/T002R${size}x${size}M000$albumMid.jpg"

        /**
         * 会话 ID：高位随机 + 当天毫秒数。
         */
        private fun newSearchId(): String {
            val high = (1..20).random() * 18014398509481984L
            val mid = (0..4_194_304).random() * 4294967296L
            val timeOfDay = (System.currentTimeMillis() % 86_400_000L)
            return (high + mid + timeOfDay).toString()
        }

        /** 清洗服务端高亮标签（`<em>...</em>`）与常见 HTML 实体。 */
        internal fun cleanSearchText(raw: String): String {
            if (raw.isEmpty()) return ""
            return raw
                .replace("<em>", "")
                .replace("</em>", "")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ")
                .trim()
        }

        /** 各类型桶的候选字段名（手写解析，多别名兜底）。 */
        private val SONG_BUCKET_KEYS = listOf("item_song", "song", "v_song", "list")
        private val SINGER_BUCKET_KEYS = listOf("singer", "item_singer", "v_singer", "zhida_singer")
        private val ALBUM_BUCKET_KEYS = listOf("item_album", "album", "v_album")
        private val SONGLIST_BUCKET_KEYS = listOf("item_songlist", "songlist", "v_songlist", "diss_list")
        private val MV_BUCKET_KEYS = listOf("item_mv", "mv", "v_mv", "mv_list")
        private val USER_BUCKET_KEYS = listOf("item_user", "user", "v_user", "user_list")
    }

    override suspend fun suggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("smartbox", JSONObject().apply {
                    put("module", "music.smartboxCgi.SmartBoxCgi")
                    put("method", "GetSmartBoxResult")
                    put("param", JSONObject().apply {
                        put("search_id", newSearchId())
                        put("query", query)
                        put("num_per_page", 0)
                        put("page_idx", 0)
                    })
                })
            }
            val data = transport.postSignedMusicu(payload)
                .optJSONObject("smartbox")?.optJSONObject("data")
            val items = data?.optJSONArray("items") ?: return@withContext emptyList()
            (0 until items.length()).mapNotNull { index ->
                val item = items.optJSONObject(index) ?: return@mapNotNull null
                cleanSearchText(
                    item.optString("hint")
                        .ifBlank { item.optString("hint_hilight") },
                ).takeIf { it.isNotBlank() }
            }.distinct().take(SERVER_ALL)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "suggestions 失败: $query", e)
            emptyList()
        }
    }

    override suspend fun hotSearchWords(): List<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("hotkey", JSONObject().apply {
                    put("module", "music.musicsearch.HotkeyService")
                    put("method", "GetHotkeyForQQMusicMobile")
                    put("param", JSONObject().apply { put("search_id", newSearchId()) })
                })
            }
            val data = transport.postSignedMusicu(payload)
                .optJSONObject("hotkey")?.optJSONObject("data")
            val array = data?.optJSONArray("vec_hotkey") ?: return@withContext emptyList()
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                cleanSearchText(
                    item.optString("query")
                        .ifBlank { item.optString("title") }
                        .ifBlank { item.optString("hotkey") },
                ).takeIf { it.isNotBlank() }
            }.distinct().take(SERVER_ALL)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "hotSearchWords 失败", e)
            emptyList()
        }
    }

    override suspend fun search(query: String): List<Song> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val primaryError: Exception? = try {
            val payload = buildTypeSearchPayload(
                query = query,
                searchType = SEARCH_TYPE_SONG,
                page = 1,
                num = DEFAULT_MAIN_SEARCH_NUM,
                searchId = newSearchId(),
            )
            val root = transport.postSignedMusicu(payload)
            val page = parseTypeSearchRoot(root, SEARCH_TYPE_SONG, 1, DEFAULT_MAIN_SEARCH_NUM, "", ::parseSongBucket)
            if (page.items.isNotEmpty() || isCleanZeroCode(root)) {
                return@withContext page.items
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "现代签名歌曲搜索失败，尝试兜底通道: $query", e)
            e
        }

        // 二级现代兜底：SearchAdaptor.do_search_v2
        try {
            val v2Root = transport.postSignedMusicu(buildGeneralSearchPayload(query, DEFAULT_MAIN_SEARCH_NUM))
            val v2Songs = parseTypeSearchRoot(v2Root, SEARCH_TYPE_SONG, 1, DEFAULT_MAIN_SEARCH_NUM, "", ::parseSongBucket).items
            if (v2Songs.isNotEmpty() || isCleanZeroCode(v2Root)) {
                return@withContext v2Songs
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "do_search_v2 歌曲兜底失败: $query", e)
        }

        // 最后兜底：老接口 search_for_qq_cp（若仍未下线则无缝接管；若也失败则抛出真实异常给 UI 展示重试）
        runLegacySearchFallback(query, type = null, primaryError = primaryError) { response ->
            response.data?.song?.list?.map { it.toDomainModel() } ?: emptyList()
        }
    }

    override suspend fun searchArtists(query: String): List<ArtistPreview> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val primaryError: Exception? = try {
            val payload = buildTypeSearchPayload(
                query = query,
                searchType = SEARCH_TYPE_SINGER,
                page = 1,
                num = DEFAULT_MAIN_SEARCH_NUM,
                searchId = newSearchId(),
            )
            val root = transport.postSignedMusicu(payload)
            val page = parseTypeSearchRoot(root, SEARCH_TYPE_SINGER, 1, DEFAULT_MAIN_SEARCH_NUM, "", ::parseSingerBucket)
            if (page.items.isNotEmpty() || isCleanZeroCode(root)) {
                return@withContext page.items
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "现代签名歌手搜索失败，尝试老接口兜底: $query", e)
            e
        }

        runLegacySearchFallback(query, type = null, primaryError = primaryError) { response ->
            response.data?.song?.list
                .orEmpty()
                .flatMap { it.singer.orEmpty() }
                .filter { it.mid.isNotEmpty() }
                .distinctBy { it.mid }
                .map { singer ->
                    ArtistPreview(
                        id = singer.mid,
                        name = singer.name,
                        coverUrl = artistAvatarUrl(singer.mid),
                    )
                }
        }
    }

    override suspend fun searchAlbums(query: String): List<AlbumPreview> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val primaryError: Exception? = try {
            val payload = buildTypeSearchPayload(
                query = query,
                searchType = SEARCH_TYPE_ALBUM,
                page = 1,
                num = DEFAULT_MAIN_SEARCH_NUM,
                searchId = newSearchId(),
            )
            val root = transport.postSignedMusicu(payload)
            val page = parseTypeSearchRoot(root, SEARCH_TYPE_ALBUM, 1, DEFAULT_MAIN_SEARCH_NUM, "", ::parseAlbumBucket)
            if (page.items.isNotEmpty() || isCleanZeroCode(root)) {
                return@withContext page.items
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "现代签名专辑搜索失败，尝试老接口兜底: $query", e)
            e
        }

        runLegacySearchFallback(query, type = TYPE_ALBUM, primaryError = primaryError) { response ->
            response.data?.album?.list?.map { it.toDomainModel() }?.filter { it.id.isNotEmpty() }
                ?: emptyList()
        }
    }

    private suspend fun <T> runLegacySearchFallback(
        query: String,
        type: Int?,
        primaryError: Exception?,
        map: (QQMusicSearchResponse) -> List<T>,
    ): List<T> {
        return try {
            val response = transport.apiService.search(query, type = type)
            map(response)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "search(type=$type) error: $query", e)
            throw primaryError ?: e
        }
    }

    private fun isCleanZeroCode(root: JSONObject): Boolean {
        val sub = root.optJSONObject("req_0") ?: root
        return sub.optInt("code", root.optInt("code", -1)) == 0
    }

    // ------------------------------------------------------------ CGI 类型搜索（可翻页）

    override suspend fun searchPlaylists(
        query: String,
        page: Int,
        num: Int,
        searchId: String,
    ): SearchPage<PlaylistPreview> = searchByType(
        query = query,
        searchType = SEARCH_TYPE_SONGLIST,
        page = page,
        num = num,
        searchId = searchId,
        parseItems = ::parsePlaylistBucket,
    )

    override suspend fun searchMvs(
        query: String,
        page: Int,
        num: Int,
        searchId: String,
    ): SearchPage<MvPreview> = searchByType(
        query = query,
        searchType = SEARCH_TYPE_MV,
        page = page,
        num = num,
        searchId = searchId,
        parseItems = ::parseMvBucket,
    )

    override suspend fun searchLyrics(
        query: String,
        page: Int,
        num: Int,
        searchId: String,
    ): SearchPage<LyricSearchMatch> = searchByType(
        query = query,
        searchType = SEARCH_TYPE_LYRIC,
        page = page,
        num = num,
        searchId = searchId,
        parseItems = ::parseLyricBucket,
    )

    override suspend fun searchUsers(
        query: String,
        page: Int,
        num: Int,
        searchId: String,
    ): SearchPage<SearchUserPreview> = searchByType(
        query = query,
        searchType = SEARCH_TYPE_USER,
        page = page,
        num = num,
        searchId = searchId,
        parseItems = ::parseUserBucket,
    )

    override suspend fun searchPlaylistPreviews(query: String): List<PlaylistPreview> =
        searchPlaylists(query = query, num = 24).items

    override suspend fun searchMvPreviews(query: String): List<MvPreview> =
        searchMvs(query = query, num = 24).items

    override suspend fun searchLyricMatches(query: String): List<LyricSearchMatch> =
        searchLyrics(query = query, num = 24).items

    override suspend fun searchUserPreviews(query: String): List<SearchUserPreview> =
        searchUsers(query = query, num = 20).items

    private fun buildMobileSearchCommJson(): JSONObject {
        val android = runCatching { jsonParser.buildAndroidCommJson() }.getOrNull()
        val base = if (android != null && android.length() > 0) {
            android
        } else {
            jsonParser.buildCommJson(ct = 11, cv = QimeiProvider.APP_VERSION_CODE)
        }
        // 实测 DoSearchForQQMusicMobile 必须使用 Android 字符串 ct="11"，否则单曲搜索会返空桶或 code=2001
        base.put("ct", "11")
        if (!base.has("v")) base.put("v", QimeiProvider.APP_VERSION_CODE)
        if (!base.has("tmeAppID")) base.put("tmeAppID", "qqmusic")
        return base
    }

    /**
     * 组装 `DoSearchForQQMusicMobile` 请求体（Android `comm` + `req_0`）。
     * 实测 `highlight` / `grp` 须传整数 `1`（布尔值在 Android 通道单曲搜索会返回 `code=2001`）。
     */
    internal fun buildTypeSearchPayload(
        query: String,
        searchType: Int,
        page: Int,
        num: Int,
        searchId: String,
    ): JSONObject = JSONObject().apply {
        put("comm", buildMobileSearchCommJson())
        put("req_0", JSONObject().apply {
            put("module", "music.search.SearchCgiService")
            put("method", "DoSearchForQQMusicMobile")
            put("param", JSONObject().apply {
                put("searchid", searchId)
                put("query", query)
                put("search_type", searchType)
                put("num_per_page", num)
                // 分页参数：page_num 从 1 开始（不是 0），服务端按它算偏移
                put("page_num", page)
                put("highlight", 1)
                put("grp", 1)
                put("selectors", JSONObject())
                put("vec_selectors", JSONArray())
            })
        })
    }

    /** 组装 `music.adaptor.SearchAdaptor.do_search_v2` 综合搜索兜底报文。 */
    internal fun buildGeneralSearchPayload(
        query: String,
        num: Int,
    ): JSONObject = JSONObject().apply {
        put("comm", buildMobileSearchCommJson())
        put("req_0", JSONObject().apply {
            put("module", "music.adaptor.SearchAdaptor")
            put("method", "do_search_v2")
            put("param", JSONObject().apply {
                put("searchid", newSearchId())
                put("search_type", 100)
                put("query", query)
                put("page_num", num)
                put("page_id", 1)
                put("highlight", 1)
                put("grp", 1)
            })
        })
    }

    internal fun <T : Any> parseTypeSearchRoot(
        root: JSONObject,
        searchType: Int,
        page: Int,
        num: Int,
        fallbackSearchId: String,
        parseItems: (JSONArray?) -> List<T>,
    ): SearchPage<T> {
        val sub = root.optJSONObject("req_0") ?: root
        val data = sub.optJSONObject("data") ?: sub
        val code = sub.optInt("code", root.optInt("code", 0))
        if (code != 0 && code != -10000 && data.length() == 0) {
            return SearchPage(page = page, searchId = fallbackSearchId)
        }

        val meta = data.optJSONObject("meta") ?: sub.optJSONObject("meta") ?: JSONObject()
        val searchId = meta.optString("searchid", "")
            .ifBlank { meta.optString("search_id", "") }
            .ifBlank { meta.optString("sid", "") }
            .ifBlank { fallbackSearchId }
        val total = meta.optInt("sum", 0)
            .takeIf { it > 0 }
            ?: meta.optInt("total_num", 0).takeIf { it > 0 }
            ?: meta.optInt("totalnum", 0).takeIf { it > 0 }
            ?: meta.optInt("total", 0)

        val bucketKeys = when (searchType) {
            SEARCH_TYPE_SONG, SEARCH_TYPE_LYRIC -> SONG_BUCKET_KEYS
            SEARCH_TYPE_SINGER -> SINGER_BUCKET_KEYS
            SEARCH_TYPE_ALBUM -> ALBUM_BUCKET_KEYS
            SEARCH_TYPE_SONGLIST -> SONGLIST_BUCKET_KEYS
            SEARCH_TYPE_MV -> MV_BUCKET_KEYS
            SEARCH_TYPE_USER -> USER_BUCKET_KEYS
            else -> SONG_BUCKET_KEYS + SONGLIST_BUCKET_KEYS + USER_BUCKET_KEYS
        }
        val items = parseItems(resolveBucket(data, sub, bucketKeys))

        val hasNextField = meta.has("nextpage") || meta.has("next_page")
        val rawNext = if (meta.has("nextpage")) meta.optInt("nextpage", -1) else meta.optInt("next_page", -1)
        val nextPage = if (hasNextField) {
            if (rawNext >= 1) rawNext else -1
        } else {
            if (items.size >= num && items.isNotEmpty()) page + 1 else -1
        }

        return SearchPage(
            items = items,
            page = page,
            searchId = searchId,
            nextPage = nextPage,
            total = total,
        )
    }

    private fun resolveBucket(
        data: JSONObject,
        sub: JSONObject,
        keys: List<String>,
    ): JSONArray? {
        val containers = buildList {
            data.optJSONObject("body")?.let(::add)
            data.optJSONObject("data")?.let(::add)
            sub.optJSONObject("body")?.let(::add)
            add(data)
            add(sub)
        }
        for (container in containers) {
            for (key in keys) {
                container.optJSONArray(key)?.let { return it }
            }
        }
        for (container in containers) {
            for (key in keys) {
                val obj = container.optJSONObject(key) ?: continue
                (obj.optJSONArray("items")
                    ?: obj.optJSONArray("list")
                    ?: obj.optJSONArray("v_list"))?.let { return it }
            }
        }
        return null
    }

    /** 单曲桶 → [Song]（同时回填 songId 缓存、VIP 与 HR/SQ 品质角标）。 */
    private fun parseSongObject(item: JSONObject): Song? {
        val songmid = item.stringOf("mid", "songmid")
        val title = cleanSearchText(item.stringOf("name", "title", "songname"))
        if (songmid.isBlank() || title.isBlank()) return null

        val songId = item.optInt("id", 0)
        val songType = item.optInt("type", 0)
        if (songId > 0) {
            jsonParser.cacheSongId(songmid, songId, songType)
        }

        val singersArr = item.optJSONArray("singer")
        val singerNames = mutableListOf<String>()
        val artistRefs = mutableListOf<com.ianmusica.android.domain.ArtistRef>()
        val seenArtistKeys = HashSet<String>()
        var firstArtistId = ""
        if (singersArr != null) {
            for (i in 0 until singersArr.length()) {
                val s = singersArr.optJSONObject(i) ?: continue
                val n = cleanSearchText(s.stringOf("name", "title"))
                val mid = s.stringOf("mid", "singerMID").trim()
                if (n.isNotBlank()) {
                    singerNames.add(n)
                    val key = mid.ifEmpty { n.lowercase() }
                    if (seenArtistKeys.add(key)) {
                        artistRefs.add(com.ianmusica.android.domain.ArtistRef(id = mid, name = n))
                    }
                }
                if (firstArtistId.isEmpty()) {
                    firstArtistId = mid
                }
            }
        }
        if (artistRefs.isNotEmpty()) {
            jsonParser.cacheSongArtists(songmid, artistRefs)
        }

        val albumObj = item.optJSONObject("album")
        val albumMid = albumObj?.stringOf("mid", "albummid").orEmpty().ifBlank { item.stringOf("albummid") }
        val albumName = cleanSearchText(albumObj?.stringOf("name", "title").orEmpty().ifBlank { item.stringOf("albumname") })
        if (albumMid.isNotBlank()) {
            jsonParser.cacheSongAlbum(songmid, albumMid, albumName)
        }
        val fileObj = item.optJSONObject("file")
        val mediaMid = fileObj?.stringOf("media_mid").orEmpty().ifBlank { songmid }
        val isVip = item.optJSONObject("pay")?.optInt("pay_play", 0) == 1
        val qualityBadge = when {
            (fileObj?.optInt("size_hires", 0) ?: 0) > 0 -> "HR"
            (fileObj?.optInt("size_flac", 0) ?: 0) > 0 -> "SQ"
            else -> ""
        }

        return Song(
            id = songmid,
            title = title,
            artist = singerNames.joinToString("、").ifBlank { "未知歌手" },
            albumUrl = albumCoverUrl(albumMid, 300),
            albumUrlLarge = albumCoverUrl(albumMid, 800),
            mediaMid = mediaMid,
            interval = item.optInt("interval", 0),
            artistId = firstArtistId,
            artists = artistRefs,
            albumId = albumMid,
            albumName = albumName,
            isVip = isVip,
            qualityBadge = qualityBadge,
        )
    }

    private fun parseSongBucket(array: JSONArray?): List<Song> {
        if (array == null || array.length() == 0) return emptyList()
        val out = ArrayList<Song>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            parseSongObject(item)?.let(out::add)
        }
        return out
    }

    /** 歌手桶 → [ArtistPreview]（`singerMID`/`mid`、`singerName`/`name`、`singerPic`/`pic`、`songNum`、`albumNum`）。 */
    private fun parseSingerBucket(array: JSONArray?): List<ArtistPreview> {
        if (array == null || array.length() == 0) return emptyList()
        val out = ArrayList<ArtistPreview>(array.length())
        val seen = HashSet<String>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val mid = item.stringOf("singerMID", "singermid", "mid")
            val name = cleanSearchText(item.stringOf("singerName", "singername", "name", "title"))
            if (mid.isBlank() || name.isBlank() || !seen.add(mid)) continue
            val rawPic = item.stringOf("singerPic", "singerpic", "pic", "head_url")
            val coverUrl = if (rawPic.isNotBlank()) {
                QqCoverUrlUtils.upgradeCoverUrl(rawPic, 500)
            } else {
                artistAvatarUrl(mid)
            }
            out.add(
                ArtistPreview(
                    id = mid,
                    name = name,
                    coverUrl = coverUrl,
                    songCount = item.intOf("songNum", "song_num", "songnum"),
                    albumCount = item.intOf("albumNum", "album_num", "albumnum"),
                ),
            )
        }
        return out
    }

    /** 专辑桶 → [AlbumPreview]（`albummid`/`albumMID`、`name`/`albumName`、`pic`、`publish_date`、`singer_list`）。 */
    private fun parseAlbumBucket(array: JSONArray?): List<AlbumPreview> {
        if (array == null || array.length() == 0) return emptyList()
        val out = ArrayList<AlbumPreview>(array.length())
        val seen = HashSet<String>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val mid = item.stringOf("albummid", "albumMID", "mid")
            val name = cleanSearchText(item.stringOf("name", "albumName", "title"))
            if (mid.isBlank() || name.isBlank() || !seen.add(mid)) continue
            val rawPic = item.stringOf("pic", "albumPic", "cover")
            val coverUrl = if (rawPic.isNotBlank()) {
                QqCoverUrlUtils.upgradeCoverUrl(rawPic, 500)
            } else {
                albumCoverUrl(mid, 500)
            }
            val singerList = item.optJSONArray("singer_list")
            var artistName = ""
            var artistId = item.stringOf("singerMID", "singermid")
            if (singerList != null && singerList.length() > 0) {
                val names = mutableListOf<String>()
                for (i in 0 until singerList.length()) {
                    val s = singerList.optJSONObject(i) ?: continue
                    val n = cleanSearchText(s.stringOf("name", "title"))
                    if (n.isNotBlank()) names.add(n)
                    if (artistId.isEmpty()) artistId = s.stringOf("mid", "singerMID")
                }
                artistName = names.joinToString("、")
            }
            if (artistName.isBlank()) {
                artistName = cleanSearchText(item.stringOf("singerName", "singer"))
            }
            out.add(
                AlbumPreview(
                    id = mid,
                    name = name,
                    coverUrl = coverUrl,
                    date = item.stringOf("publish_date", "publicTime", "time_public"),
                    artist = artistName,
                    artistId = artistId,
                    songCount = item.intOf("song_num", "songNum"),
                ),
            )
        }
        return out
    }

    /** 歌单桶 → [PlaylistPreview]。 */
    private fun parsePlaylistBucket(array: JSONArray?): List<PlaylistPreview> {
        if (array == null || array.length() == 0) return emptyList()
        val out = ArrayList<PlaylistPreview>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val basic = item.optJSONObject("basic") ?: item
            val id = basic.stringOf("dissid", "tid", "diss_id", "id")
            val title = cleanSearchText(basic.stringOf("title", "dissname", "diss_name", "name"))
            if (id.isBlank() || title.isBlank()) continue
            val rawCover = basic.stringOf("imgurl", "picurl", "diss_pic", "cover", "logo", "pic_url")
            val playCount = basic.longOf("listennum", "play_cnt", "playCnt", "access_num", "listen_num")
            out.add(
                PlaylistPreview(
                    id = id,
                    title = title,
                    coverUrl = QqCoverUrlUtils.upgradeCoverUrl(rawCover, 600),
                    playCount = playCount,
                ),
            )
        }
        return out
    }

    /** MV 桶 → [MvPreview]（`vid`/`v_id`、`mvname`/`title`、`pic`、`singername`、`duration`、`play_count`）。 */
    private fun parseMvBucket(array: JSONArray?): List<MvPreview> {
        if (array == null || array.length() == 0) return emptyList()
        val out = ArrayList<MvPreview>(array.length())
        val seen = HashSet<String>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val vid = item.stringOf("vid", "v_id")
            val title = cleanSearchText(item.stringOf("mvname", "mv_name", "title", "name"))
            if (vid.isBlank() || title.isBlank() || !seen.add(vid)) continue
            val artist = cleanSearchText(item.stringOf("singername", "singerName", "singer_name", "uploader_nick"))
            val rawPic = item.stringOf("pic", "mv_pic_url", "cover", "live_pic")
            out.add(
                MvPreview(
                    vid = vid,
                    title = title,
                    artist = artist,
                    coverUrl = QqCoverUrlUtils.upgradeCoverUrl(rawPic, 600),
                    durationSeconds = item.intOf("duration"),
                    playCount = item.longOf("play_count", "playcnt", "listennum"),
                    publishDate = item.stringOf("publish_date", "pubdate"),
                ),
            )
        }
        return out
    }

    /** 歌词搜索桶 → [LyricSearchMatch]（提取真实歌曲及清洗后的命中歌词摘要）。 */
    private fun parseLyricBucket(array: JSONArray?): List<LyricSearchMatch> {
        if (array == null || array.length() == 0) return emptyList()
        val out = ArrayList<LyricSearchMatch>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val song = parseSongObject(item) ?: continue
            val rawContent = item.stringOf("content", "lyric", "desc")
            val cleanedSnippet = cleanSearchText(
                rawContent.replace("\\n", "\n"),
            )
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(4)
                .joinToString("\n")
            out.add(LyricSearchMatch(song = song, lyricSnippet = cleanedSnippet))
        }
        return out
    }

    /** 用户桶 → [SearchUserPreview]。 */
    private fun parseUserBucket(array: JSONArray?): List<SearchUserPreview> {
        if (array == null || array.length() == 0) return emptyList()
        val out = ArrayList<SearchUserPreview>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.stringOf("uin", "enc_uin", "encuin", "id")
            val name = cleanSearchText(item.stringOf("nick", "nickname", "nick_name", "name", "title"))
            if (id.isBlank() || name.isBlank()) continue
            val rawAvatar = item.stringOf("head_url", "head_pic", "headurl", "pic", "logo", "avatar")
            out.add(
                SearchUserPreview(
                    id = id,
                    name = name,
                    coverUrl = QqCoverUrlUtils.upgradeCoverUrl(rawAvatar, 500),
                    fansCount = item.longOf("fans_num", "fansNum", "fans", "fan_num"),
                    signature = cleanSearchText(item.stringOf("signature", "sign", "desc", "introduction", "subtitle")),
                ),
            )
        }
        return out
    }

    private suspend fun <T : Any> searchByType(
        query: String,
        searchType: Int,
        page: Int,
        num: Int,
        searchId: String,
        parseItems: (JSONArray?) -> List<T>,
    ): SearchPage<T> = withContext(Dispatchers.IO) {
        val safePage = page.coerceAtLeast(1)
        val safeNum = num.coerceIn(1, MAX_TYPE_SEARCH_NUM)
        val sid = searchId.ifBlank { newSearchId() }
        if (query.isBlank()) {
            return@withContext SearchPage(page = safePage, searchId = sid)
        }
        runCatching {
            val payload = buildTypeSearchPayload(query, searchType, safePage, safeNum, sid)
            val root = transport.postSignedMusicu(payload)
            parseTypeSearchRoot(root, searchType, safePage, safeNum, sid, parseItems)
        }.onFailure {
            if (it is CancellationException) throw it
            Log.w(TAG, "searchByType(type=$searchType, page=$safePage) 失败: $query", it)
        }.getOrElse {
            SearchPage(page = safePage, searchId = sid)
        }
    }
}

/** 依次尝试多个字段名，返回第一个非空白字符串。 */
private fun JSONObject.stringOf(vararg keys: String): String {
    for (key in keys) {
        val value = optString(key, "")
        if (value.isNotBlank()) return value
    }
    return ""
}

/** 依次尝试多个字段名，返回第一个非零 int（兼容字符串形态的数字）。 */
private fun JSONObject.intOf(vararg keys: String): Int {
    for (key in keys) {
        val raw = opt(key) ?: continue
        val value = when (raw) {
            is Number -> raw.toInt()
            is String -> raw.toIntOrNull() ?: continue
            else -> continue
        }
        if (value != 0) return value
    }
    return 0
}

/** 依次尝试多个字段名，返回第一个非零 long（兼容字符串形态的数字）。 */
private fun JSONObject.longOf(vararg keys: String): Long {
    for (key in keys) {
        val raw = opt(key) ?: continue
        val value = when (raw) {
            is Number -> raw.toLong()
            is String -> raw.toLongOrNull() ?: continue
            else -> continue
        }
        if (value != 0L) return value
    }
    return 0L
}
