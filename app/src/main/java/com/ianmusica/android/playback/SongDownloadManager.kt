package com.ianmusica.android.playback

import android.content.Context
import android.util.Log
import com.ianmusica.android.data.local.DownloadedSongEntity
import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.DownloadPaths
import com.ianmusica.android.domain.DownloadResume
import com.ianmusica.android.domain.DownloadProgressMath
import com.ianmusica.android.domain.Song
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.network.HttpTransport
import com.ianmusica.android.ui.components.AppToastManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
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
    /**
     * 断点续传元信息存储。
     *
     * 单独一个 SharedPreferences 而不是塞进 DataStore：下载路径是高频小块读写，
     * 且与用户设置无关，不应触发 DataStore 的全量偏好反序列化。
     */
    private val prefs by lazy { context.getSharedPreferences("ianmusic_download", Context.MODE_PRIVATE) }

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
            val dir = DownloadPaths.dirFor(context.filesDir).apply { mkdirs() }
            val tmpFile = File(dir, DownloadPaths.fileNameFor(song.id) + ".part")
            try {
                val url = streamResolver.resolve(song.id, song.mediaMid.ifEmpty { null })
                    ?: throw IOException("无法解析下载地址")
                val target = DownloadPaths.fileFor(context.filesDir, song.id)

                downloadWithResume(song, url, tmpFile)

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
                // 成功后清掉续传记录，避免下次误用已作废的 validators。
                runCatching { prefs.edit().remove(resumeKey(song.id)).apply() }
                refreshPaths()
                AppToastManager.show("已下载：${song.title}")
            } catch (e: kotlinx.coroutines.CancellationException) {
                // 用户取消：**保留** .part 与续传记录，下次接着下。
                Log.i(TAG, "下载已取消，保留断点: ${song.id}")
                _active.update { it - song.id }
                jobs.remove(song.id)
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "下载失败: ${song.id}", e)
                // 失败也保留断点：网络抖动导致的失败应当能续，而不是白下几个 MB。
                AppToastManager.show("下载失败：${song.title}")
            } finally {
                _active.update { it - song.id }
                jobs.remove(song.id)
            }
        }
    }

    /**
     * 带断点续传的下载主体。
     *
     * 流程：
     * 1. 读本地 `.part` 大小与上次记录的 ETag/Last-Modified；
     * 2. 用 `HEAD` 拿远端长度与 `Accept-Ranges`（拿不到就按不支持 Range 处理）；
     * 3. [DownloadResume.decide] 决定「续传还是重下」——这三步的判断全在纯函数里，
     *    避免把「本地残片与远端是不是同一个文件」这种易错逻辑散落在 IO 代码中；
     * 4. 续传时带 `Range` + `If-Range`；服务端返回 200（忽略 Range）时退化为重下；
     * 5. 416 且残片恰好等于远端总长时，视为「其实已下完」，直接返回。
     */
    private suspend fun downloadWithResume(song: Song, url: String, tmpFile: File) {
        val client = httpTransport.okHttpClient
        val localBytes = if (tmpFile.exists()) tmpFile.length() else 0L
        val validators = readValidators(song.id)

        val startOffset: Long = if (localBytes <= 0L) {
            // 全新下载无需先发一次 HEAD 探测，直接走 GET 拿正文与响应头里的 ETag/Last-Modified。
            0L
        } else {
            val remote = probeRemote(client, url)
            when (
                val decision = DownloadResume.decide(
                    local = DownloadResume.LocalState(bytesOnDisk = localBytes, validators = validators),
                    remote = remote.validators,
                    rangeSupported = remote.rangeSupported,
                )
            ) {
                is DownloadResume.Decision.Restart -> {
                    runCatching { if (tmpFile.exists()) tmpFile.delete() }
                    0L
                }
                is DownloadResume.Decision.Resume -> decision.offset
            }
        }

        val requestBuilder = Request.Builder().url(url)
        if (startOffset > 0L) {
            requestBuilder.header("Range", "bytes=$startOffset-")
            // If-Range 让服务端在文件已变时返回 200 全量，而不是拼接错误数据的 206。
            val ifRange = validators.ifRangeValue
            if (ifRange.isNotBlank()) requestBuilder.header("If-Range", ifRange)
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            if (response.code == 416) {
                val contentRange = response.header("Content-Range")
                if (DownloadResume.isAlreadyComplete(tmpFile.length(), contentRange)) {
                    Log.i(TAG, "残片已等于远端总长，直接收尾: ${song.id}")
                    publishProgress(song, tmpFile.length(), tmpFile.length())
                    return
                }
                // 416 但残片对不上：清掉残片从头下。
                runCatching { tmpFile.delete() }
                wantResumeNotApplied(song, url, tmpFile)
                return
            }
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")

            val body = response.body ?: throw IOException("空响应")
            val contentRange = response.header("Content-Range")
            val resuming = response.code == 206
            val append = resuming && DownloadResume.isContentRangeAligned(contentRange, startOffset)

            // 关键：服务端返回 200 说明它忽略了 Range，此时必须清空残片重写，
            // 否则会把「从 0 开始的完整文件」追加到已有残片后面，产出坏文件。
            if (startOffset > 0L && !append) {
                Log.i(TAG, "服务端未按 Range 响应（code=${response.code}），改为全量重下: ${song.id}")
                runCatching { if (tmpFile.exists()) tmpFile.delete() }
            }

            val total = if (resuming) {
                DownloadResume.totalFromContentRange(contentRange).takeIf { it > 0L }
                    ?: (startOffset + body.contentLength())
            } else {
                body.contentLength()
            }

            // 记录本次响应的 validators —— 下次续传的 If-Range 与身份校验都靠它。
            writeValidators(
                song.id,
                DownloadResume.Validators(
                    etag = response.header("ETag").orEmpty(),
                    lastModified = response.header("Last-Modified").orEmpty(),
                    totalBytes = total,
                ),
            )

            val alreadyOnDisk = if (append) startOffset else 0L
            body.byteStream().use { input ->
                FileOutputStream(tmpFile, /* append = */ append).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var read = alreadyOnDisk
                    while (true) {
                        // 用 currentCoroutineContext().isActive 判断取消：
                        // ensureActive() 需要 CoroutineScope 接收者，而这里是普通 suspend 函数。
                        if (!currentCoroutineContext().isActive) throw kotlinx.coroutines.CancellationException()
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
    }

    /** 远端元信息探测结果。 */
    private data class RemoteProbe(
        val validators: DownloadResume.Validators,
        val rangeSupported: Boolean,
    )

    /**
     * 用 HEAD 探测远端长度与 Range 支持。
     *
     * 探测失败不影响主流程：退回「没有远端信息」由 [DownloadResume.decide]
     * 保守地选择从头下载。
     */
    private fun probeRemote(client: okhttp3.OkHttpClient, url: String): RemoteProbe {
        return try {
            client.newCall(Request.Builder().url(url).head().build()).execute().use { resp ->
                if (!resp.isSuccessful) return RemoteProbe(DownloadResume.Validators(), false)
                val acceptRanges = resp.header("Accept-Ranges").orEmpty()
                RemoteProbe(
                    validators = DownloadResume.Validators(
                        etag = resp.header("ETag").orEmpty(),
                        lastModified = resp.header("Last-Modified").orEmpty(),
                        totalBytes = resp.header("Content-Length")?.toLongOrNull() ?: 0L,
                    ),
                    rangeSupported = acceptRanges.contains("bytes", ignoreCase = true),
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "HEAD 探测失败，按不支持 Range 处理", e)
            RemoteProbe(DownloadResume.Validators(), false)
        }
    }

    /** 416 且残片作废：清空后按全新下载重试一次。 */
    private suspend fun wantResumeNotApplied(song: Song, url: String, tmpFile: File) {
        downloadWithResume(song, url, tmpFile)
    }

    private fun resumeKey(songmid: String): String = "dl_resume_$songmid"

    private fun readValidators(songmid: String): DownloadResume.Validators {
        val raw = prefs.getString(resumeKey(songmid), null) ?: return DownloadResume.Validators()
        return runCatching {
            val parts = raw.split('\u0001')
            DownloadResume.Validators(
                etag = parts.getOrElse(0) { "" },
                lastModified = parts.getOrElse(1) { "" },
                totalBytes = parts.getOrElse(2) { "0" }.toLongOrNull() ?: 0L,
            )
        }.getOrDefault(DownloadResume.Validators())
    }

    private fun writeValidators(songmid: String, validators: DownloadResume.Validators) {
        if (validators.isEmpty && validators.totalBytes <= 0L) return
        val raw = listOf(
            validators.etag,
            validators.lastModified,
            validators.totalBytes.toString(),
        ).joinToString("\u0001")
        runCatching { prefs.edit().putString(resumeKey(songmid), raw).apply() }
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
