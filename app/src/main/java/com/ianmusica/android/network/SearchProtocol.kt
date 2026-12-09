package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.ArtistPreview
import com.ianmusica.android.domain.SearchRepository
import com.ianmusica.android.domain.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 搜索协议：转发到 [HttpTransport.apiService] 并把 network DTO 转换为 domain 模型。
 *
 * 三种类型都走 `search_for_qq_cp`：
 * - 单曲：不传 `t`
 * - 专辑：`t=8`
 * - 歌手：**不传 `t`**，而是从单曲结果里的 `singer[]` 聚合去重。
 *
 * 为什么歌手要聚合：原来的 `client_search_cp?t=9` 已被腾讯关停（HTTP 500），
 * 而 `search_for_qq_cp?t=9` 实测返回的仍是「单曲 + 专辑」两个区段、**没有 singer 区段**。
 * 单曲结果里每首歌都带 `singer[{mid,name}]`，聚合后正好是「搜这个关键词能搜到作品的歌手」，
 * 语义上比一个独立歌手索引更贴合「搜索」这个场景。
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
    }

    override suspend fun suggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        runCatching {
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
            val items = data?.optJSONArray("items") ?: return@runCatching emptyList()
            (0 until items.length()).mapNotNull { index ->
                val item = items.optJSONObject(index) ?: return@mapNotNull null
                item.optString("hint")
                    .ifBlank { item.optString("hint_hilight") }
                    .replace("<em>", "")
                    .replace("</em>", "")
                    .takeIf { it.isNotBlank() }
            }.distinct().take(SERVER_ALL)
        }.onFailure {
            Log.w(TAG, "suggestions 失败: $query", it)
        }.getOrDefault(emptyList())
    }

    override suspend fun hotSearchWords(): List<String> = withContext(Dispatchers.IO) {
        runCatching {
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
            val array = data?.optJSONArray("vec_hotkey") ?: return@runCatching emptyList()
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                item.optString("query")
                    .ifBlank { item.optString("title") }
                    .ifBlank { item.optString("hotkey") }
                    .takeIf { it.isNotBlank() }
            }.distinct().take(SERVER_ALL)
        }.onFailure {
            Log.w(TAG, "hotSearchWords 失败", it)
        }.getOrDefault(emptyList())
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
}
