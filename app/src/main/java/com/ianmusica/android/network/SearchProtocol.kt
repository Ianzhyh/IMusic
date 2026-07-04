package com.ianmusica.android.network

import com.ianmusica.android.domain.SearchRepository
import com.ianmusica.android.domain.Song
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 搜索协议：转发到 [HttpTransport.apiService] 并把 network DTO 转换为 domain 模型。
 */
@Singleton
class SearchProtocol @Inject constructor(
    private val transport: HttpTransport
) : SearchRepository {
    override suspend fun search(query: String): List<Song> {
        val response = transport.apiService.search(query)
        return response.data?.song?.list?.map { it.toDomainModel() } ?: emptyList()
    }
}
