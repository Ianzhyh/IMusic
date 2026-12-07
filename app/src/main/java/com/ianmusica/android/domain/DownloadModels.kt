package com.ianmusica.android.domain

import java.io.File

/** 已下载（离线）的歌曲。 */
data class DownloadedSong(
    val songmid: String,
    val title: String,
    val artist: String,
    val albumUrl: String,
    val mediaMid: String,
    val filePath: String,
    val sizeBytes: Long,
    val downloadedAt: Long
)

/**
 * 下载文件的命名与定位。
 *
 * 文件名**只用 songmid**：它已经是稳定的唯一键，而标题里可能含 `/`、`:`、emoji
 * 等文件系统敏感字符，用它命名会踩到非法路径。
 */
object DownloadPaths {

    const val DIR_NAME = "downloads"

    fun fileNameFor(songmid: String): String {
        val safe = songmid
            // 只保留文件系统安全字符（路径分隔符、盘符冒号等一律替换掉）
            .replace(Regex("[^A-Za-z0-9_.-]"), "_")
            // 点号本身合法，但连续点会构成 `..`，一并折叠掉
            .replace(Regex("\\.{2,}"), "_")
            .trimStart('.')
            .ifEmpty { "unknown" }
        return "$safe.audio"
    }

    fun dirFor(filesDir: File): File = File(filesDir, DIR_NAME)

    fun fileFor(filesDir: File, songmid: String): File =
        File(dirFor(filesDir), fileNameFor(songmid))

    /** 下载内容的 `file://` URI，交给播放器直接读取。 */
    fun fileUriFor(path: String): String =
        if (path.startsWith("file://")) path else "file://$path"
}

/** 下载进度换算。 */
object DownloadProgressMath {

    /**
     * 进度比例。
     *
     * @return 0..1；总长度未知（服务端未给 Content-Length）时返回 0，
     *   由 UI 显示为不确定进度而不是 100%。
     */
    fun fraction(bytesRead: Long, totalBytes: Long): Float {
        if (totalBytes <= 0L) return 0f
        if (bytesRead <= 0L) return 0f
        return (bytesRead.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    fun isComplete(bytesRead: Long, totalBytes: Long): Boolean =
        totalBytes > 0L && bytesRead >= totalBytes
}

/** 人类可读的体积（对齐桌面端下载列表的显示）。 */
fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit++
    }
    return if (unit == 0) {
        "${bytes} B"
    } else {
        val rounded = Math.round(value * 10) / 10.0
        "$rounded ${units[unit]}"
    }
}

/**
 * 若该曲已下载，把队列条目指向本地文件。
 *
 * 这一步让已下载的歌曲**完全不经过网络与流媒体缓存**；
 * 未下载时原样返回，行为与之前完全一致。
 */
fun PlaylistItem.withLocalFileIfDownloaded(downloadedPath: String?): PlaylistItem {
    if (downloadedPath.isNullOrBlank()) return this
    return copy(streamUrl = DownloadPaths.fileUriFor(downloadedPath))
}
