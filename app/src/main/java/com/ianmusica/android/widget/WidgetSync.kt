package com.ianmusica.android.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.ianmusica.android.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Widget 状态快照（由调用方从 player 提取） */
data class WidgetState(
    val title: String,
    val artist: String,
    val isPlaying: Boolean
)

/**
 * 收拢 Widget 同步逻辑：封面下载 + PNG 缓存 + Glance 状态更新。
 *
 * key schema 集中在此处，[MusicWidget] 与 [com.ianmusica.android.playback.IanMusicService]
 * 均通过本类 companion 引用，避免双向耦合。
 */
@Singleton
class WidgetSync @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope
) {
    companion object {
        val titleKey = stringPreferencesKey("title")
        val artistKey = stringPreferencesKey("artist")
        val isPlayingKey = booleanPreferencesKey("is_playing")
        val coverPathKey = stringPreferencesKey("album_art_path")

        private const val COVER_CACHE_FILE = "widget_art_cache.png"
        private const val COVER_TEMP_FILE = "widget_art_cache.tmp"
        private const val COVER_SIZE = 300
    }

    @Volatile
    private var syncJob: kotlinx.coroutines.Job? = null
    private val syncGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    /**
     * 推送播放状态到 Widget（单飞取消旧任务 + 独立临时文件，防止并发写坏缓存或旧封面覆盖新曲目）。
     * @param state 已从 player 提取的状态快照
     * @param coverUrl 封面图 URL，null 表示无封面
     */
    fun sync(state: WidgetState, coverUrl: String?) {
        val gen = syncGeneration.incrementAndGet()
        syncJob?.cancel()
        syncJob = scope.launch {
            val localCoverPath = if (coverUrl != null) downloadAndCacheCover(coverUrl, gen) else null
            if (gen != syncGeneration.get()) return@launch
            pushToGlance(state, localCoverPath)
        }
    }

    private suspend fun downloadAndCacheCover(url: String, gen: Long): String? = withContext(Dispatchers.IO) {
        val tempFile = File(context.cacheDir, "${COVER_TEMP_FILE}_$gen")
        try {
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(COVER_SIZE)
                .build()
            val result = context.imageLoader.execute(request)
            if (gen != syncGeneration.get()) return@withContext null
            if (result is SuccessResult) {
                val drawable = result.drawable
                val bitmap = if (drawable is BitmapDrawable) drawable.bitmap else null
                if (bitmap != null) {
                    val cacheFile = File(context.cacheDir, COVER_CACHE_FILE)
                    FileOutputStream(tempFile).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    if (gen != syncGeneration.get()) return@withContext null
                    if (!tempFile.renameTo(cacheFile)) {
                        val backup = File(context.cacheDir, "${COVER_CACHE_FILE}.bak")
                        val moved = if (cacheFile.exists()) cacheFile.renameTo(backup) else false
                        if (!tempFile.renameTo(cacheFile)) {
                            if (moved) backup.renameTo(cacheFile)
                            return@withContext null
                        }
                        if (moved) runCatching { backup.delete() }
                    }
                    return@withContext cacheFile.absolutePath
                }
            }
            null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("WidgetSync", "封面下载失败", e)
            null
        } finally {
            runCatching { if (tempFile.exists()) tempFile.delete() }
        }
    }

    private suspend fun pushToGlance(state: WidgetState, coverPath: String?) = withContext(Dispatchers.Main) {
        val manager = GlanceAppWidgetManager(context)
        manager.getGlanceIds(MusicWidget::class.java).forEach { glanceId ->
            updateAppWidgetState(context, glanceId) { prefs ->
                prefs[titleKey] = state.title
                prefs[artistKey] = state.artist
                prefs[isPlayingKey] = state.isPlaying
                if (coverPath != null) {
                    prefs[coverPathKey] = coverPath
                } else {
                    prefs.remove(coverPathKey)
                }
            }
        }
        MusicWidget().updateAll(context)
    }
}
