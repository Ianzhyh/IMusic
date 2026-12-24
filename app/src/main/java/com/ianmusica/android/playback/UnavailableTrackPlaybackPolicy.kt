package com.ianmusica.android.playback

import androidx.media3.common.PlaybackException
import java.io.IOException

/** 自动跳过只属于未登录 / 已确认非会员；会员与权益尚未确认的会话保持原有恢复策略。 */
internal enum class PlaybackAccess {
    GUEST,
    NON_VIP,
    VIP,
    LOGGED_IN_UNCHECKED,
}

internal object UnavailableTrackPolicy {
    private const val MIN_FULL_TRACK_MS = 60_000L
    private const val MAX_PREVIEW_MS = 90_000L

    fun access(loggedIn: Boolean, isVip: Boolean?): PlaybackAccess = when {
        !loggedIn -> PlaybackAccess.GUEST
        isVip == false -> PlaybackAccess.NON_VIP
        isVip == true -> PlaybackAccess.VIP
        else -> PlaybackAccess.LOGGED_IN_UNCHECKED
    }

    fun shouldSkipUnavailable(access: PlaybackAccess): Boolean =
        access == PlaybackAccess.GUEST || access == PlaybackAccess.NON_VIP

    /**
     * 解析失败、试听、CDN 拒绝、无法解码都不是值得等待的瞬时断网。
     * 连接失败 / 超时继续走有界重试，避免离线时把整张歌单误跳过。
     */
    fun shouldSkipPlaybackError(access: PlaybackAccess, errorCode: Int): Boolean {
        if (!shouldSkipUnavailable(access)) return false
        return when (errorCode) {
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
            -> true
            else -> false
        }
    }

    /**
     * 兜底识别没有 is_trial 标记的截断流。只在「曲库时长足够长、实际音频异常短」
     * 时判断，普通短歌、现场片段或曲库未给时长的曲目不参与判断。
     */
    fun isTruncatedPreview(
        access: PlaybackAccess,
        actualDurationMs: Long,
        expectedDurationMs: Long,
    ): Boolean {
        if (!shouldSkipUnavailable(access)) return false
        if (expectedDurationMs < MIN_FULL_TRACK_MS || actualDurationMs <= 0L) return false
        return actualDurationMs <= MAX_PREVIEW_MS &&
            actualDurationMs * 100L <= expectedDurationMs * 55L
    }

}

/** 取流层没有拿到合法整曲地址；由播放错误 cause 链识别，不再走降档或三秒重试。 */
internal class StreamResolutionUnavailableException(val songmid: String) :
    IOException("No complete audio stream available for $songmid")

/**
 * 单次连续跳过链：同一首不重复试，最多跳过 [maxSkips] 首；
 * 只有新曲真实播放进度推进满 [healthyPlaybackDurationMs] 或用户主动选歌才清零。
 */
internal class UnavailableSkipBudget(
    private val maxSkips: Int = DEFAULT_MAX_CONSECUTIVE_SKIPS,
    private val healthyPlaybackDurationMs: Long = DEFAULT_HEALTHY_PLAYBACK_MS,
) {
    var consecutiveSkips: Int = 0
        private set

    private val visited = LinkedHashSet<String>()
    private var progressSongmid: String? = null
    private var progressStartedAtMs: Long = 0L
    private var previousPositionMs: Long = 0L

    val hasActiveStreak: Boolean get() = consecutiveSkips > 0

    /** 返回 false 表示重复命中同一首或已达本次上限，调用方应停止自动跳歌。 */
    fun registerSkip(trackIdentity: String): Boolean {
        if (trackIdentity.isBlank() || !visited.add(trackIdentity)) return false
        if (consecutiveSkips >= maxSkips) {
            visited.remove(trackIdentity)
            return false
        }
        consecutiveSkips++
        resetProgress()
        return true
    }

    /** 用户主动选曲 / 重新发起播放时重置整条链。 */
    fun reset() {
        consecutiveSkips = 0
        visited.clear()
        resetProgress()
    }

    private fun resetProgress() {
        progressSongmid = null
        progressStartedAtMs = 0L
        previousPositionMs = 0L
    }

    /** 返回 true 表示同一首歌在未暂停的状态下，真实推进累计达到健康播放时长。 */
    fun recordHealthyProgress(
        songmid: String,
        positionMs: Long,
        realtimeMs: Long,
        isPlaying: Boolean,
    ): Boolean {
        if (consecutiveSkips == 0) return false
        if (!isPlaying || songmid.isBlank()) {
            resetProgress()
            return false
        }
        if (progressSongmid != songmid || progressStartedAtMs == 0L || positionMs < previousPositionMs) {
            progressSongmid = songmid
            progressStartedAtMs = realtimeMs
            previousPositionMs = positionMs
            return false
        }
        val advanced = positionMs > previousPositionMs
        previousPositionMs = positionMs
        if (advanced && realtimeMs - progressStartedAtMs >= healthyPlaybackDurationMs) {
            reset()
            return true
        }
        return false
    }

    companion object {
        const val DEFAULT_MAX_CONSECUTIVE_SKIPS = 20
        const val DEFAULT_HEALTHY_PLAYBACK_MS = 2_000L
    }
}
