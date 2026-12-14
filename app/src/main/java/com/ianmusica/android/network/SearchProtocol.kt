package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.ArtistPreview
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
 * 搜索协议：转发到 [HttpTransport.apiService] 并把 network DTO 转换为 domain 模型。
 *
 * 两条通道分工，互不影响：
 *
 * 1. **老接口 `search_for_qq_cp`**（[search] / [searchArtists] / [searchAlbums]）——
 *    单曲不传 `t`、专辑 `t=8`、歌手**不传 `t`** 而是从单曲结果里的 `singer[]` 聚合去重。
 *    为什么歌手要聚合：原来的 `client_search_cp?t=9` 已被腾讯关停（HTTP 500），
 *    而 `search_for_qq_cp?t=9` 实测返回的仍是「单曲 + 专辑」两个区段、**没有 singer 区段**。
 *    单曲结果里每首歌都带 `singer[{mid,name}]`，聚合后正好是「搜这个关键词能搜到作品的歌手」。
 *    **这条路径没有任何分页语义**（`n` 是接口默认值），行为与签名保持不变。
 *
 * 2. **CGI `music.search.SearchCgiService.DoSearchForQQMusicMobile`**（[searchPlaylists] / [searchUsers]）——
 *    走 [HttpTransport.postSignedMusicu] 的 `ag-1` 签名通道，支持 `search_type` 与**真正的分页**：
 *    请求侧 `page_num` 从 1 开始、`searchid` 为会话 ID；响应侧 `meta` 回传
 *    `searchid` / `nextpage` / `sum`，`nextpage == -1` 表示没有下一页。
 *    旧接口没有任何歌单/用户桶，所以新类型**只能**走这条 CGI，不要试图给 `search_for_qq_cp` 加 `t`。
 *
 * 报文形状参考上游 Python SDK 的 `search.py::search_by_type`（只读参考，本仓库为手写 JSON 解析，
 * 字段名一律用多别名 `optJSONArray` / `optString` 兜底）。
 */
@Singleton
class SearchProtocol @Inject constructor(
    private val transport: HttpTransport,
    private val jsonParser: QQMusicJsonParser,
) : SearchRepository {

    companion object {
        private const val TAG = "SearchProtocol"

        /** 专辑搜索的 `t` 取值。 */
        private const val TYPE_ALBUM = 8

        /** CGI 类型搜索：歌单（`SearchType.SONGLIST`）。 */
        private const val SEARCH_TYPE_SONGLIST = 3

        /** CGI 类型搜索：用户（`SearchType.USER`）。 */
        private const val SEARCH_TYPE_USER = 8

        /** CGI 类型搜索的每页条数上限（服务端按 `num_per_page` 计费，过大容易被风控）。 */
        private const val MAX_TYPE_SEARCH_NUM = 60

        /**
         * 热搜 / 联想的条数上限。
         *
         * 设为 `Int.MAX_VALUE` 等价于「服务端给多少拿多少」—— 不再在客户端硬砍。
         * 保留常量是为了让 `take()` 的意图显式可读，后续若要限流只改这一处。
         */
        private const val SERVER_ALL = Int.MAX_VALUE

        /** 歌手头像：腾讯的固定图片服务，按 singer mid 拼（500px 高清）。 */
        private fun artistAvatarUrl(singerMid: String): String =
            if (singerMid.isEmpty()) "" else
                "https://y.gtimg.cn/music/photo_new/T001R500x500M000$singerMid.jpg"

        /**
         * 热搜接口要求的会话 ID：高位随机 + 当天毫秒数，
         * 与 [QQMusicApi](https://github.com/L-1124/QQMusicApi) 的 `get_searchID()` 同构。
         */
        private fun newSearchId(): String {
            val high = (1..20).random() * 18014398509481984L
            val mid = (0..4_194_304).random() * 4294967296L
            val timeOfDay = (System.currentTimeMillis() % 86_400_000L)
            return (high + mid + timeOfDay).toString()
        }

        /** 歌单桶的候选字段名（手写解析，多别名兜底）。 */
        private val SONGLIST_BUCKET_KEYS = listOf("item_songlist", "songlist", "v_songlist", "diss_list")

        /** 用户桶的候选字段名。 */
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
                item.optString("hint")
                    .ifBlank { item.optString("hint_hilight") }
                    .replace("<em>", "")
                    .replace("</em>", "")
                    .takeIf { it.isNotBlank() }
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
                item.optString("query")
                    .ifBlank { item.optString("title") }
                    .ifBlank { item.optString("hotkey") }
                    .takeIf { it.isNotBlank() }
            }.distinct().take(SERVER_ALL)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "hotSearchWords 失败", e)
            emptyList()
        }
    }

    override suspend fun search(query: String): List<Song> = runSearch(query, type = null) { response ->
        response.data?.song?.list?.map { it.toDomainModel() } ?: emptyList()
    }

    override suspend fun searchArtists(query: String): List<ArtistPreview> =
        runSearch(query, type = null) { response ->
            response.data?.song?.list
                .orEmpty()
                .flatMap { it.singer.orEmpty() }
                .filter { it.mid.isNotEmpty() }
                .distinctBy { it.mid }
                .map { singer ->
                    ArtistPreview(
                        id = singer.mid,
                        name = singer.name,
                        coverUrl = artistAvatarUrl(singer.mid)
                    )
                }
        }

    override suspend fun searchAlbums(query: String): List<AlbumPreview> =
        runSearch(query, type = TYPE_ALBUM) { response ->
            response.data?.album?.list?.map { it.toDomainModel() }?.filter { it.id.isNotEmpty() }
                ?: emptyList()
        }

    private suspend fun <T> runSearch(
        query: String,
        type: Int?,
        map: (QQMusicSearchResponse) -> List<T>
    ): List<T> {
        return try {
            val response = transport.apiService.search(query, type = type)
            map(response)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "search(type=$type) error: $query", e)
            throw e
        }
    }

    // ------------------------------------------------------------ CGI 类型搜索（可翻页）

    /**
     * 歌单搜索（`search_type=3`，走 `DoSearchForQQMusicMobile`）。
     *
     * @param query 关键词
     * @param page 页码，从 1 开始（小于 1 会被夹到 1）
     * @param num 每页条数，夹在 `1..60`
     * @param searchId 上一次响应的 [SearchPage.searchId]；空串表示新开一次搜索会话
     * @return 条目 + `searchid` / `nextpage` 游标，`nextpage == -1` 时 [SearchPage.hasNext] 为 false
     */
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

    /**
     * 用户搜索（`search_type=8`，走 `DoSearchForQQMusicMobile`）。
     *
     * 参数与返回契约同 [searchPlaylists]。
     */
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

    /** 歌单搜索首页快捷方式：只要条目。 */
    override suspend fun searchPlaylistPreviews(query: String): List<PlaylistPreview> =
        searchPlaylists(query = query).items

    /** 用户搜索首页快捷方式：只要条目。 */
    override suspend fun searchUserPreviews(query: String): List<SearchUserPreview> =
        searchUsers(query = query).items

    /**
     * 组装 `DoSearchForQQMusicMobile` 请求体（`comm` + `req_0`）。
     *
     * 单独抽出来是为了让单测能直接断言 `page_num` / `searchid` / `num_per_page` / `search_type` 的透传，
     * 不必绕过 mock 传输层。
     */
    internal fun buildTypeSearchPayload(
        query: String,
        searchType: Int,
        page: Int,
        num: Int,
        searchId: String,
    ): JSONObject = JSONObject().apply {
        put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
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
                put("highlight", true)
                put("grp", true)
                put("selectors", JSONObject())
                put("vec_selectors", JSONArray())
            })
        })
    }

    /**
     * 解析 `DoSearchForQQMusicMobile` 响应。
     *
     * 报文形状（`meta` 与 `body` 都在 `req_0.data` 下，但也有网关把两者直接摊到 `req_0`）：
     * ```json
     * {"code":0,"req_0":{"code":0,"data":{
     *   "meta":{"searchid":"...","nextpage":2,"perpage":10,"sum":123},
     *   "body":{"item_songlist":[...]} }}}
     * ```
     *
     * @param num 本次请求的每页条数，用于「服务端没给 `nextpage`」时按满页推断是否还有下一页
     */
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
        // 业务码非 0 视为空页（保留 searchid，便于调用方重试同一会话）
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
            SEARCH_TYPE_SONGLIST -> SONGLIST_BUCKET_KEYS
            SEARCH_TYPE_USER -> USER_BUCKET_KEYS
            else -> SONGLIST_BUCKET_KEYS + USER_BUCKET_KEYS
        }
        val items = parseItems(resolveBucket(data, sub, bucketKeys))

        // nextpage：服务端显式给了就以它为准（-1 = 到底）；没给则按「满页即还有」推断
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

    /**
     * 在 `data` / `body` / 内层 `data` 三个容器里找到类型桶。
     *
     * 桶本身既可能是数组，也可能是 `{list:[...]}` 形态（不同网关版本），两种都兜。
     */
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
                (obj.optJSONArray("list")
                    ?: obj.optJSONArray("v_list")
                    ?: obj.optJSONArray("items"))?.let { return it }
            }
        }
        return null
    }

    /** 歌单桶 → [PlaylistPreview]（`id`/`tid`/`dissid`、`title`/`dissname`、`picurl`/`cover` 多别名兜底）。 */
    private fun parsePlaylistBucket(array: JSONArray?): List<PlaylistPreview> {
        if (array == null || array.length() == 0) return emptyList()
        val out = ArrayList<PlaylistPreview>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val basic = item.optJSONObject("basic") ?: item
            val id = basic.stringOf("dissid", "tid", "diss_id", "id")
            val title = basic.stringOf("title", "dissname", "diss_name", "name")
            if (id.isBlank() || title.isBlank()) continue
            val rawCover = basic.stringOf("picurl", "diss_pic", "cover", "logo", "pic_url", "imgurl")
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

    /** 用户桶 → [SearchUserPreview]（`uin`/`enc_uin`、`nick`/`nickname`、`head_url`/`head_pic` 多别名兜底）。 */
    private fun parseUserBucket(array: JSONArray?): List<SearchUserPreview> {
        if (array == null || array.length() == 0) return emptyList()
        val out = ArrayList<SearchUserPreview>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.stringOf("uin", "enc_uin", "encuin", "id")
            val name = item.stringOf("nick", "nickname", "nick_name", "name", "title")
            if (id.isBlank() || name.isBlank()) continue
            val rawAvatar = item.stringOf("head_url", "head_pic", "headurl", "pic", "logo", "avatar")
            out.add(
                SearchUserPreview(
                    id = id,
                    name = name,
                    coverUrl = QqCoverUrlUtils.upgradeCoverUrl(rawAvatar, 500),
                    fansCount = item.longOf("fans_num", "fansNum", "fans", "fan_num"),
                    signature = item.stringOf("signature", "sign", "desc", "introduction"),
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
