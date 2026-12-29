package com.ianmusica.android.playback

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.ianmusica.android.data.local.DownloadedSongEntity
import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.domain.DownloadPaths
import com.ianmusica.android.domain.DownloadProgressMath
import com.ianmusica.android.domain.DownloadResume
import com.ianmusica.android.domain.Song
import com.ianmusica.android.network.HttpTransport
import com.ianmusica.android.ui.components.AppToastManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 离线下载管理器（支持 Range + ETag/Last-Modified 断点续传）：
 * - 通过 [Semaphore]（最多 3 路并发）避免批量下载打满 `Dispatchers.IO` 线程池；
 * - 原子 `putIfAbsent` + 按 `Job` 引用移除，杜绝取消后立刻重下并发写坏同一 `.part` 文件；
 * - 取消下载时立即 `Call.cancel()` 释放阻塞 socket，不再卡 15 秒读超时；
 * - 进度更新按 100ms 节流，消除高频 `StateFlow` Map 拷贝；
 * - HTTP 416 重试改为有界迭代（最多 1 次），杜绝递归栈溢出；
 * - 删除/清空时同步取消在途任务并清理 `.part` 与续传元数据。
 */
@Singleton
class SongDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val musicDao: MusicDao,
    private val streamResolver: StreamResolver,
    private val httpTransport: HttpTransport,
    @ApplicationScope private val scope: CoroutineScope
) {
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
        private const val MAX_CONCURRENT_DOWNLOADS = 3
        private const val PROGRESS_EMIT_INTERVAL_MS = 100L
    }

    /** 进行中的下载（songmid → 进度）。 */
    private val _active = MutableStateFlow<Map<String, ActiveDownload>>(emptyMap())
    val active: StateFlow<Map<String, ActiveDownload>> = _active.asStateFlow()

    /** 已下载曲目（songmid → 本地文件路径）。播放时用它把队列条目指向本地文件。 */
    private val _downloadedPaths = MutableStateFlow<Map<String, String>>(emptyMap())
    val downloadedPaths: StateFlow<Map<String, String>> = _downloadedPaths.asStateFlow()

    private val jobs = ConcurrentHashMap<String, Job>()
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val downloadSemaphore = Semaphore(MAX_CONCURRENT_DOWNLOADS)
    private val refreshPathsMutex = kotlinx.coroutines.sync.Mutex()

    init {
        scope.launch { refreshPaths() }
    }

    suspend fun refreshPaths() = refreshPathsMutex.lock().let {
        try {
            _downloadedPaths.value = try {
                val rows = musicDao.getDownloadedSongs()
                val valid = LinkedHashMap<String, String>(rows.size)
                rows.forEach { row ->
                    if (File(row.filePath).exists()) {
                        valid[row.songmid] = row.filePath
                    } else {
                        Log.w(TAG, "下载文件已丢失，移除索引: ${row.songmid} -> ${row.filePath}")
                        runCatching { musicDao.deleteDownloadedSong(row.songmid) }
                    }
                }
                valid
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "读取下载索引失败", e)
                emptyMap()
            }
        } finally {
            refreshPathsMutex.unlock()
        }
    }

    fun isDownloading(songmid: String): Boolean = jobs.containsKey(songmid)

    /** 开始下载（支持指定音质 [preferredQuality]，未指定时跟随播放偏好）。同一曲目原子防重入。 */
    fun download(song: Song, preferredQuality: AudioQuality? = null) {
        lateinit var currentJob: Job
        currentJob = scope.launch(start = CoroutineStart.LAZY) {
            val dir = DownloadPaths.dirFor(context.filesDir).apply { mkdirs() }
            val tmpFile = File(dir, DownloadPaths.fileNameFor(song.id) + ".part")
            val requestedQualityKey = preferredQuality?.prefKey ?: "auto"
            try {
                // 入队即展示排队中状态，避免并发闸门等待期间界面无反馈
                publishProgress(song, 0L, 0L)
                downloadSemaphore.withPermit {
                    // 切换了目标下载音质时必须作废旧残片与续传校验，避免不同封装/码率的字节错拼
                    val prevQualityKey = prefs.getString(resumeQualityKey(song.id), null)
                    if (prevQualityKey != null && prevQualityKey != requestedQualityKey) {
                        runCatching { if (tmpFile.exists()) tmpFile.delete() }
                        runCatching { prefs.edit().remove(resumeKey(song.id)).apply() }
                    }
                    runCatching { prefs.edit().putString(resumeQualityKey(song.id), requestedQualityKey).apply() }

                    val resolved = streamResolver.resolveForDownload(
                        songmid = song.id,
                        mediaMid = song.mediaMid.ifEmpty { null },
                        preferredQuality = preferredQuality,
                    ) ?: throw IOException("无法解析下载地址")
                    val target = DownloadPaths.fileFor(context.filesDir, song.id)

                    downloadWithResume(song, resolved.url, tmpFile)

                    if (tmpFile.length() <= 0L) throw IOException("下载内容为空")
                    kotlinx.coroutines.currentCoroutineContext().let { ctx ->
                        if (!ctx[kotlinx.coroutines.Job]!!.isActive) throw CancellationException("Download cancelled")
                    }
                    // 原子替换：优先直接 renameTo；仅在目标已存在且 rename 失败时先备份再替换，避免先删后失败丢文件。
                    if (!tmpFile.renameTo(target)) {
                        val backup = File(target.parentFile, target.name + ".bak")
                        val movedOld = if (target.exists()) target.renameTo(backup) else false
                        if (!tmpFile.renameTo(target)) {
                            if (movedOld) backup.renameTo(target)
                            throw IOException("重命名下载文件失败")
                        }
                        if (movedOld) runCatching { backup.delete() }
                    }
                    kotlinx.coroutines.currentCoroutineContext().let { ctx ->
                        if (!ctx[kotlinx.coroutines.Job]!!.isActive) {
                            runCatching { target.delete() }
                            throw CancellationException("Download cancelled")
                        }
                    }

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
                    runCatching {
                        prefs.edit()
                            .remove(resumeKey(song.id))
                            .remove(resumeQualityKey(song.id))
                            .apply()
                    }
                    refreshPaths()
                    val qualityBadge = if (preferredQuality != null && resolved.fellBack) {
                        "${resolved.actualQuality.label} · 自动回退"
                    } else {
                        resolved.actualQuality.label
                    }
                    AppToastManager.show("已下载（$qualityBadge）：${song.title}")
                }
            } catch (e: CancellationException) {
                Log.i(TAG, "下载已取消，保留断点: ${song.id}")
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "下载失败: ${song.id}", e)
                AppToastManager.show("下载失败：${song.title}")
            } finally {
                activeCalls.remove(song.id)
                // 仅当 map 中仍是当前 Job 引用时才移除，防止旧取消任务误删新启动的同名下载任务
                if (jobs.remove(song.id, currentJob)) {
                    _active.update { it - song.id }
                }
            }
        }
        val existing = jobs.putIfAbsent(song.id, currentJob)
        if (existing != null) {
            currentJob.cancel()
            return
        }
        currentJob.start()
    }

    /** 带断点续传与有界 416 重试（最多 1 次重下）的下载主体。 */
    private suspend fun downloadWithResume(song: Song, url: String, tmpFile: File) {
        val client = httpTransport.okHttpClient
        for (attempt in 0..1) {
            val localBytes = if (tmpFile.exists()) tmpFile.length() else 0L
            val validators = readValidators(song.id)

            val startOffset: Long = if (localBytes <= 0L || attempt > 0) {
                0L
            } else {
                val remote = probeRemote(client, url, song.id)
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
                val ifRange = validators.ifRangeValue
                if (ifRange.isNotBlank()) requestBuilder.header("If-Range", ifRange)
            }

            val call = client.newCall(requestBuilder.build())
            activeCalls[song.id] = call
            val cancelHook = currentCoroutineContext()[Job]?.invokeOnCompletion {
                call.cancel()
            }
            try {
                call.execute().use { response ->
                    if (response.code == 416) {
                        val contentRange = response.header("Content-Range")
                        if (DownloadResume.isAlreadyComplete(tmpFile.length(), contentRange)) {
                            Log.i(TAG, "残片已等于远端总长，直接收尾: ${song.id}")
                            publishProgress(song, tmpFile.length(), tmpFile.length())
                            return
                        }
                        runCatching { tmpFile.delete() }
                        runCatching { prefs.edit().remove(resumeKey(song.id)).apply() }
                        if (attempt == 0) {
                            continue
                        }
                        throw IOException("HTTP 416")
                    }
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")

                    val body = response.body ?: throw IOException("空响应")
                    val contentRange = response.header("Content-Range")
                    val resuming = response.code == 206
                    val append = resuming && DownloadResume.isContentRangeAligned(contentRange, startOffset)

                    if (startOffset > 0L && !append) {
                        Log.i(TAG, "服务端未按 Range 响应（code=${response.code}），改为全量重下: ${song.id}")
                        runCatching { if (tmpFile.exists()) tmpFile.delete() }
                    }

                    val total = if (resuming) {
                        DownloadResume.totalFromContentRange(contentRange).takeIf { it > 0L }
                            ?: body.contentLength().takeIf { it > 0L }?.let { startOffset + it }
                            ?: 0L
                    } else {
                        body.contentLength().coerceAtLeast(0L)
                    }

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
                            var lastEmitMs = 0L
                            while (true) {
                                if (!currentCoroutineContext().isActive) throw CancellationException()
                                val n = input.read(buffer)
                                if (n <= 0) break
                                output.write(buffer, 0, n)
                                read += n
                                val nowMs = SystemClock.elapsedRealtime()
                                if (nowMs - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS || (total > 0L && read >= total)) {
                                    lastEmitMs = nowMs
                                    publishProgress(song, read, total)
                                }
                            }
                            output.flush()
                            publishProgress(song, read, total)
                        }
                    }
                    return
                }
            } finally {
                cancelHook?.dispose()
                activeCalls.remove(song.id, call)
            }
        }
    }

    private data class RemoteProbe(
        val validators: DownloadResume.Validators,
        val rangeSupported: Boolean,
    )

    private suspend fun probeRemote(client: OkHttpClient, url: String, songmid: String): RemoteProbe {
        val call = client.newCall(Request.Builder().url(url).head().build())
        activeCalls[songmid] = call
        val cancelHook = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        return try {
            call.execute().use { resp ->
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "HEAD 探测失败，按不支持 Range 处理", e)
            RemoteProbe(DownloadResume.Validators(), false)
        } finally {
            cancelHook?.dispose()
            activeCalls.remove(songmid, call)
        }
    }

    private fun resumeKey(songmid: String): String = "dl_resume_$songmid"

    private fun resumeQualityKey(songmid: String): String = "dl_resume_quality_$songmid"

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

    fun cancel(songmid: String): Job? {
        activeCalls.remove(songmid)?.cancel()
        val job = jobs.remove(songmid)
        job?.cancel()
        _active.update { it - songmid }
        return job
    }

    /** 删除已下载的文件与索引（同步取消并等待在途任务退出后再清理文件与索引，防止复活已删除曲目）。 */
    suspend fun delete(songmid: String) {
        cancel(songmid)?.join()
        try {
            musicDao.getDownloadedSong(songmid)?.let { entity ->
                runCatching { File(entity.filePath).takeIf { it.exists() }?.delete() }
            }
            val dir = DownloadPaths.dirFor(context.filesDir)
            runCatching { File(dir, DownloadPaths.fileNameFor(songmid) + ".part").takeIf { it.exists() }?.delete() }
            runCatching {
                prefs.edit()
                    .remove(resumeKey(songmid))
                    .remove(resumeQualityKey(songmid))
                    .apply()
            }
            musicDao.deleteDownloadedSong(songmid)
            refreshPaths()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "删除下载失败: $songmid", e)
        }
    }

    suspend fun clearAll() {
        jobs.keys.toList().mapNotNull { cancel(it) }.forEach { it.join() }
        try {
            musicDao.getDownloadedSongs().forEach { entity ->
                runCatching { File(entity.filePath).takeIf { it.exists() }?.delete() }
            }
            val dir = DownloadPaths.dirFor(context.filesDir)
            dir.listFiles { f -> f.isFile && f.name.endsWith(".part") }?.forEach {
                runCatching { it.delete() }
            }
            runCatching { prefs.edit().clear().apply() }
            musicDao.clearDownloadedSongs()
            refreshPaths()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "清空下载失败", e)
        }
    }

    /** 已下载总占用体积。 */
    suspend fun totalSizeBytes(): Long = try {
        musicDao.getDownloadedSongs().sumOf { it.sizeBytes }
    } catch (e: CancellationException) {
        throw e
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
