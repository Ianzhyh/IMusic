package com.ianmusica.android.playback

import android.content.Context
import android.util.Log
import com.ianmusica.android.data.local.DownloadedSongEntity
import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.DownloadPaths
import com.ianmusica.android.domain.DownloadProgressMath
import com.ianmusica.android.domain.Song
import com.ianmusica.android.network.HttpTransport
import com.ianmusica.android.ui.components.AppToastManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 离线下载（对齐桌面端 `DownloadPanel` 的功能意图）。
 *
 * 与桌面端的差异：
 * - 桌面端用 Tauri 的 Rust 端流式下载，支持 Range 断点续传；
 *   这里用 OkHttp 顺序下载，中断后**重新开始**（不做断点续传）。
 * - 文件存在应用私有目录 `filesDir/downloads/`，卸载即清除，不需要存储权限。
 *
 * 关键设计：下载产物是**普通本地文件**，播放时由 `MediaUriResolver` 走 `file://` 路径，
 * 因此这条链路完全不碰流媒体缓存（`CacheDataSource` / LRU 淘汰），
 * 不会影响在线播放的既有行为。
 */
@Singleton
class SongDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val musicDao: MusicDao,
    private val streamResolver: StreamResolver,
    private val httpTransport: HttpTransport,
    @ApplicationScope private val scope: CoroutineScope
) {

    data class ActiveDownload(
        val songmid: String,
        val title: String,
        val artist: String = "",
        val albumUrl: String = "",
        val fraction: Float,
        val bytesRead: Long,
        val totalBytes: Long
    )

    companion object {
        private const val TAG = "SongDownload"
        private const val BUFFER_SIZE = 64 * 1024
    }

    /** 进行中的下载（songmid → 进度）。 */
    private val _active = MutableStateFlow<Map<String, ActiveDownload>>(emptyMap())
    val active: StateFlow<Map<String, ActiveDownload>> = _active.asStateFlow()

    /** 已下载曲目（songmid → 本地文件路径）。播放时用它把队列条目指向本地文件。 */
    private val _downloadedPaths = MutableStateFlow<Map<String, String>>(emptyMap())
    val downloadedPaths: StateFlow<Map<String, String>> = _downloadedPaths.asStateFlow()

    private val jobs = ConcurrentHashMap<String, Job>()

    init {
        scope.launch { refreshPaths() }
    }

    suspend fun refreshPaths() {
        _downloadedPaths.value = try {
            val rows = musicDao.getDownloadedSongs()
            val valid = LinkedHashMap<String, String>(rows.size)
            rows.forEach { row ->
                // 文件可能被用户/清理工具删掉，或下载目录被清空。
                // 索引若不同步，播放时就会拿到一个指向不存在文件的 file:// URI 而失败，
                // 所以这里顺手把失效记录清掉，保证「索引 = 真实存在的文件」。
                if (File(row.filePath).exists()) {
                    valid[row.songmid] = row.filePath
                } else {
                    Log.w(TAG, "下载文件已丢失，移除索引: ${row.songmid} -> ${row.filePath}")
                    runCatching { musicDao.deleteDownloadedSong(row.songmid) }
                }
            }
            valid
        } catch (e: Exception) {
            Log.w(TAG, "读取下载索引失败", e)
            emptyMap()
        }
    }

    fun isDownloading(songmid: String): Boolean = jobs.containsKey(songmid)

    /** 开始下载。重复调用会被忽略（同一首歌只允许一个任务）。 */
    fun download(song: Song) {
        if (jobs.containsKey(song.id)) return
        jobs[song.id] = scope.launch {
            val tmpFile = File(
                DownloadPaths.dirFor(context.filesDir).apply { mkdirs() },
                DownloadPaths.fileNameFor(song.id) + ".part"
            )
            try {
                val url = streamResolver.resolve(song.id, song.mediaMid.ifEmpty { null })
                    ?: throw IOException("无法解析下载地址")
                val target = DownloadPaths.fileFor(context.filesDir, song.id)

                val request = Request.Builder().url(url).build()
                httpTransport.okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val body = response.body ?: throw IOException("空响应")
                    val total = body.contentLength()

                    body.byteStream().use { input ->
                        FileOutputStream(tmpFile).use { output ->
                            val buffer = ByteArray(BUFFER_SIZE)
                            var read = 0L
                            while (true) {
                                ensureActive()
                                val n = input.read(buffer)
                                if (n <= 0) break
                                output.write(buffer, 0, n)
                                read += n
                                publishProgress(song, read, total)
                            }
                            output.flush()
                        }
                    }
                }

                if (tmpFile.length() <= 0L) throw IOException("下载内容为空")
                if (target.exists()) target.delete()
                if (!tmpFile.renameTo(target)) throw IOException("重命名下载文件失败")

                musicDao.upsertDownloadedSong(
                    DownloadedSongEntity(
                        songmid = song.id,
                        title = song.title,
                        artist = song.artist,
                        albumUrl = song.albumUrl,
                        mediaMid = song.mediaMid,
                        filePath = target.absolutePath,
                        sizeBytes = target.length(),
                        downloadedAt = System.currentTimeMillis()
                    )
                )
                refreshPaths()
                AppToastManager.show("已下载：${song.title}")
            } catch (e: Exception) {
                Log.w(TAG, "下载失败: ${song.id}", e)
                AppToastManager.show("下载失败：${song.title}")
            } finally {
                // 无论成功失败都清掉临时文件，避免残留占空间
                runCatching { if (tmpFile.exists()) tmpFile.delete() }
                _active.update { it - song.id }
                jobs.remove(song.id)
            }
        }
    }

    fun cancel(songmid: String) {
        jobs.remove(songmid)?.cancel()
        _active.update { it - songmid }
    }

    /** 删除已下载的文件与索引。 */
    suspend fun delete(songmid: String) {
        try {
            musicDao.getDownloadedSong(songmid)?.let { entity ->
                runCatching { File(entity.filePath).takeIf { it.exists() }?.delete() }
            }
            musicDao.deleteDownloadedSong(songmid)
            refreshPaths()
        } catch (e: Exception) {
            Log.w(TAG, "删除下载失败: $songmid", e)
        }
    }

    suspend fun clearAll() {
        try {
            musicDao.getDownloadedSongs().forEach { entity ->
                runCatching { File(entity.filePath).takeIf { it.exists() }?.delete() }
            }
            musicDao.clearDownloadedSongs()
            refreshPaths()
        } catch (e: Exception) {
            Log.w(TAG, "清空下载失败", e)
        }
    }

    /** 已下载总占用体积。 */
    suspend fun totalSizeBytes(): Long = try {
        musicDao.getDownloadedSongs().sumOf { it.sizeBytes }
    } catch (e: Exception) {
        0L
    }

    private fun publishProgress(song: Song, bytesRead: Long, totalBytes: Long) {
        _active.update { current ->
            current + (
                song.id to ActiveDownload(
                    songmid = song.id,
                    title = song.title,
                    artist = song.artist,
                    albumUrl = song.albumUrl,
                    fraction = DownloadProgressMath.fraction(bytesRead, totalBytes),
                    bytesRead = bytesRead,
                    totalBytes = totalBytes
                )
                )
        }
    }
}
