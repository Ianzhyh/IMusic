package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.ArtistPreview
import com.ianmusica.android.domain.SearchRepository
import com.ianmusica.android.domain.Song
import kotlinx.coroutines.CancellationException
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
    private val transport: HttpTransport
) : SearchRepository {

    companion object {
        private const val TAG = "SearchProtocol"

        /** 专辑搜索的 `t` 取值。 */
        private const val TYPE_ALBUM = 8

        /** 歌手头像：腾讯的固定图片服务，按 singer mid 拼（500px 高清）。 */
        private fun artistAvatarUrl(singerMid: String): String =
            if (singerMid.isEmpty()) "" else
                "https://y.gtimg.cn/music/photo_new/T001R500x500M000$singerMid.jpg"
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
