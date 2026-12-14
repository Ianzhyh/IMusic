package com.ianmusica.android.playback

import android.util.Log
import com.ianmusica.android.data.repository.LyricsCacheRepository
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.LyricLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 加载并预取歌词。
 *
 * - [loadFor] 同步加载当前歌曲歌词（调用方负责切线程）。
 * - [prefetch] 异步预取下一首歌词到 Room 缓存，不阻塞播放。
 */
@Singleton
class LyricsLoader @Inject constructor(
    private val lyricsCacheRepository: LyricsCacheRepository,
    @ApplicationScope private val scope: CoroutineScope
) {
    suspend fun loadFor(songmid: String): List<LyricLine> {
        if (songmid.isEmpty()) return emptyList()
        return try {
            lyricsCacheRepository.getLyrics(songmid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "加载歌词失败: $songmid", e)
            emptyList()
        }
    }

    fun prefetch(songmid: String) {
        if (songmid.isEmpty()) return
        scope.launch {
            try {
                lyricsCacheRepository.getLyrics(songmid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "预取歌词失败: $songmid", e)
            }
        }
    }

    private companion object {
        const val TAG = "LyricsLoader"
    }
}
