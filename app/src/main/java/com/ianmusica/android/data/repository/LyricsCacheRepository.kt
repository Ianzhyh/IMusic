package com.ianmusica.android.data.repository

import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.ianmusica.android.data.local.LyricEntity
import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.network.LyricsProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 歌词缓存仓库：从 Room 缓存读取歌词，缓存过期时后台刷新；缓存缺失时网络获取并写入。
 */
@Singleton
class LyricsCacheRepository @Inject constructor(
    private val dao: MusicDao,
    private val lyricsProtocol: LyricsProtocol,
    @ApplicationScope private val scope: CoroutineScope
) {
    companion object {
        private const val LYRICS_CACHE_TTL_MS = 7 * 24 * 60 * 60 * 1000L
    }

    private val gson = Gson()

    suspend fun getLyrics(songmid: String): List<LyricLine> {
        val cached = dao.getLyric(songmid)
        if (cached != null) {
            val lyrics = try {
                val type = object : TypeToken<List<LyricLine>>() {}.type
                gson.fromJson<List<LyricLine>>(cached.lyricsJson, type)
            } catch (e: Exception) {
                Log.e("LyricsCacheRepository", "歌词JSON解析失败", e)
                emptyList()
            }
            // 缓存过期：后台刷新
            if (cached.fetchedAt > 0 && System.currentTimeMillis() - cached.fetchedAt > LYRICS_CACHE_TTL_MS) {
                scope.launch { fetchAndCacheLyrics(songmid) }
            }
            return lyrics
        }
        return fetchAndCacheLyrics(songmid)
    }

    private suspend fun fetchAndCacheLyrics(songmid: String): List<LyricLine> {
        val fetched = lyricsProtocol.getLyrics(songmid)
        if (fetched.isNotEmpty()) {
            val json = gson.toJson(fetched)
            dao.insertLyric(LyricEntity(songmid, json, System.currentTimeMillis()))
        }
        return fetched
    }

    /** 清除所有歌词缓存（用于翻译功能修复后强制刷新）。 */
    suspend fun clearLyricsCache() {
        dao.clearAllLyrics()
    }
}
