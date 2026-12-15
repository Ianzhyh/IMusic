package com.ianmusica.android.playback

import android.content.Context
import android.util.Log
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.PlaylistItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 预加载下一首歌的封面图，使切歌时封面立即可见（同 URL 去重，避免频繁 updateState 重复提交请求）。
 */
@Singleton
class CoverPrefetcher @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope
) {
    @Volatile
    private var lastPrefetchedUrl: String = ""

    fun prefetch(playlist: List<PlaylistItem>, currentIndex: Int) {
        if (playlist.isEmpty() || currentIndex < 0 || currentIndex >= playlist.size - 1) return
        prefetchItem(playlist[currentIndex + 1])
    }

    fun prefetchItem(item: PlaylistItem?) {
        val coverUrl = item?.albumUrl.orEmpty()
        if (coverUrl.isBlank() || coverUrl == lastPrefetchedUrl) return
        lastPrefetchedUrl = coverUrl

        scope.launch {
            try {
                val request = ImageRequest.Builder(context)
                    .data(coverUrl)
                    .size(800, 800)
                    .precision(Precision.INEXACT)
                    .memoryCacheKey("${coverUrl}_800")
                    .build()
                context.imageLoader.execute(request)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 预加载失败不影响正常播放
                Log.w("CoverPrefetcher", "预加载封面失败", e)
            }
        }
    }
}
