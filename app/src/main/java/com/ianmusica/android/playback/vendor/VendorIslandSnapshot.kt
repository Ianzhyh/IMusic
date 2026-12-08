package com.ianmusica.android.playback.vendor

import com.ianmusica.android.domain.LyricLine

/**
 * 各厂商岛共用的单帧状态。
 *
 * adapter 只读快照、不回头查播放器，所以每家厂商看到的歌词与进度完全一致，
 * 也方便在单测里直接构造快照断言负载。
 */
data class VendorIslandSnapshot(
    val mediaId: String,
    val title: String,
    val artist: String,
    val artworkUri: String?,
    val isPlaying: Boolean,
    val isFavorite: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    /** [durationMs] 未就绪（直播 / 缓冲中）时为 0，各 adapter 据此隐藏进度。 */
    val progressPercent: Int,
    /** 当前歌曲的完整歌词，vivo 卡片要写整首 LRC，ColorOS 要写整段 `lyricInfo`。 */
    val lyrics: List<LyricLine>,
    val currentLyric: String,
    val nextLyric: String,
    /** 当前歌词行下标，-1 表示没有歌词或尚未进入第一行。 */
    val lyricIndex: Int,
    /** 单调递增，小米用它防乱序，日志里也用它对齐帧。 */
    val sequence: Long,
    /** 封面取色结果，形如 `#AARRGGBB`。 */
    val accentColorHex: String,
    val elapsedRealtimeMs: Long,
)

/**
 * 在歌词行里按播放位置定位当前行。
 *
 * 歌词行按 [LyricLine.timeMs] 升序排列（[com.ianmusica.android.network.LyricParser] 的输出即如此），
 * 这里用二分而不是线性扫描：部分歌曲有上千行，每秒一帧时线性扫描的开销没有意义。
 */
object LyricCursor {

    /** 最后一行开始时间不晚于 [positionMs] 的下标；空歌词或位置早于首行返回 -1。 */
    fun currentIndex(lyrics: List<LyricLine>, positionMs: Long): Int {
        if (lyrics.isEmpty()) return -1
        if (positionMs < lyrics.first().timeMs) return -1
        var low = 0
        var high = lyrics.lastIndex
        var result = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lyrics[mid].timeMs <= positionMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }

    /** 下一行下标，越界返回 -1。 */
    fun nextIndex(lyrics: List<LyricLine>, currentIndex: Int): Int {
        if (currentIndex < 0) return if (lyrics.isEmpty()) -1 else 0
        return (currentIndex + 1).takeIf { it <= lyrics.lastIndex } ?: -1
    }

    /**
     * 这一行的结束时间。来源没给 [LyricLine.endTimeMs]（为 0）时用下一行开始时间兜底，
     * 末行则返回 [Long.MAX_VALUE]——它一直唱到换歌。
     */
    fun lineEndMs(lyrics: List<LyricLine>, index: Int): Long {
        if (index !in lyrics.indices) return Long.MAX_VALUE
        val explicit = lyrics[index].endTimeMs
        if (explicit > 0L) return explicit
        return lyrics.getOrNull(index + 1)?.timeMs ?: Long.MAX_VALUE
    }

    /** 位置是否落在这一行的唱段内（间奏 / 前奏为 false）。 */
    fun isWithinLine(lyrics: List<LyricLine>, index: Int, positionMs: Long): Boolean {
        if (index !in lyrics.indices) return false
        return positionMs >= lyrics[index].timeMs && positionMs < lineEndMs(lyrics, index)
    }
}
