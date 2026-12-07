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

    fun resetSkipCounter() {
        consecutiveSkips = 0
    }

    companion object {
        const val NETWORK_RETRY_DELAY_MS = 3000L
        const val MAX_CONSECUTIVE_SKIPS = 5
    }
}
