package com.ianmusica.android.playback

import androidx.media3.common.PlaybackException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaybackErrorHandler @Inject constructor() {

    sealed class Action {
        /** 显示错误消息，并在 [delayMs] 后重试当前轨道。 */
        data class Retry(val message: String, val delayMs: Long) : Action()
        /** 显示错误消息，并在 [hasMore] 为 true 时跳到下一首。 */
        data class SkipToNext(val message: String, val hasMore: Boolean) : Action()
        /** 显示错误消息，并停止播放（连续跳过已达上限，避免无限跳歌循环）。 */
        data class Stop(val message: String) : Action()
    }

    private var consecutiveSkips = 0

    fun handle(error: PlaybackException, hasMore: Boolean): Action {
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ->
                Action.Retry(message = "网络错误，正在重试...", delayMs = NETWORK_RETRY_DELAY_MS)

            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED ->
                if (consecutiveSkips >= MAX_CONSECUTIVE_SKIPS) {
                    Action.Stop(message = "连续多首歌曲无法播放，已停止")
                } else {
                    consecutiveSkips++
                    Action.SkipToNext(message = "该歌曲格式不支持，已跳过", hasMore = hasMore)
                }

            else ->
                if (consecutiveSkips >= MAX_CONSECUTIVE_SKIPS) {
                    Action.Stop(message = "连续多次播放出错，已停止")
                } else {
                    consecutiveSkips++
                    Action.SkipToNext(message = "播放出错: ${error.message}", hasMore = hasMore)
                }
        }
    }

    /**
     * 判断当前播放错误是否值得尝试「自动降级换音质」恢复：
     * - 高阶音质解码器初始化/解码失败（例如设备不支持臻品母带/全景声/高码率 FLAC 或 AudioTrack 采样率不支持）；
     * - 媒体容器格式不支持/损坏；
     * - 流地址 HTTP 403/404/410、无效 Content-Type 或流解析失败（该档位不可用或已失效）。
     *
     * 纯断网（`ERROR_CODE_IO_NETWORK_CONNECTION_FAILED` / `TIMEOUT`）不盲目降质，仍走原网络重试策略。
     */
    fun shouldAttemptQualityFallback(errorCode: Int): Boolean = when (errorCode) {
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> true
        else -> false
    }

    fun resetSkipCounter() {
        consecutiveSkips = 0
    }

    companion object {
        const val NETWORK_RETRY_DELAY_MS = 3000L
        const val MAX_CONSECUTIVE_SKIPS = 5
    }
}
