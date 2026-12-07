package com.ianmusica.android.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 针对 [PlaybackErrorHandler] 的错误分类与连续跳过上限单测。
 *
 * 设计要点：
 * - 验证错误码到 Action 的映射（网络错误 Retry，解码错误 SkipToNext）。
 * - 验证连续跳过上限：达到 [PlaybackErrorHandler.MAX_CONSECUTIVE_SKIPS] 后返回 Stop，避免无限跳歌循环。
 * - 验证网络错误 Retry 不增加跳过计数。
 * - 验证 resetSkipCounter 能重置计数，恢复跳过能力。
 */
class PlaybackErrorHandlerTest {

    private lateinit var handler: PlaybackErrorHandler

    @Before
    fun setup() {
        handler = PlaybackErrorHandler()
    }

    private fun errorWithCode(code: Int): PlaybackException {
        // PlaybackException 公共构造函数: (message, cause, errorCode)
        return PlaybackException("test error", null, code)
    }

    @Test
    fun `网络错误返回 Retry`() {
        val error = errorWithCode(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        val action = handler.handle(error, hasMore = true)

        assertTrue("网络错误应返回 Retry，实际: $action", action is PlaybackErrorHandler.Action.Retry)
    }

    @Test
    fun `解码初始化失败返回 SkipToNext`() {
        val error = errorWithCode(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)
        val action = handler.handle(error, hasMore = true)

        assertTrue("DECODER_INIT_FAILED 应返回 SkipToNext，实际: $action", action is PlaybackErrorHandler.Action.SkipToNext)
    }

    @Test
    fun `解码失败返回 SkipToNext`() {
        val error = errorWithCode(PlaybackException.ERROR_CODE_DECODING_FAILED)
        val action = handler.handle(error, hasMore = true)

        assertTrue("DECODING_FAILED 应返回 SkipToNext，实际: $action", action is PlaybackErrorHandler.Action.SkipToNext)
    }

    @Test
    fun `连续跳过 5 次后返回 Stop`() {
        val error = errorWithCode(PlaybackException.ERROR_CODE_DECODING_FAILED)

        // 前 5 次返回 SkipToNext
        repeat(PlaybackErrorHandler.MAX_CONSECUTIVE_SKIPS) { index ->
            val action = handler.handle(error, hasMore = true)
            assertTrue(
                "第 ${index + 1} 次应返回 SkipToNext，实际: $action",
                action is PlaybackErrorHandler.Action.SkipToNext
            )
        }

        // 第 6 次应返回 Stop，不再跳歌
        val action = handler.handle(error, hasMore = true)
        assertTrue("连续跳过 ${PlaybackErrorHandler.MAX_CONSECUTIVE_SKIPS} 次后应返回 Stop，实际: $action", action is PlaybackErrorHandler.Action.Stop)
    }

    @Test
    fun `网络错误 Retry 不增加跳过计数`() {
        val networkError = errorWithCode(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        val decodeError = errorWithCode(PlaybackException.ERROR_CODE_DECODING_FAILED)

        // 触发若干次网络错误重试
        repeat(3) {
            handler.handle(networkError, hasMore = true)
        }

        // 紧接着的解码错误仍应是 SkipToNext（计数未被网络错误累加）
        val action = handler.handle(decodeError, hasMore = true)
        assertTrue("网络错误 Retry 不应增加跳过计数，解码错误仍应返回 SkipToNext，实际: $action", action is PlaybackErrorHandler.Action.SkipToNext)
    }

    @Test
    fun `重置计数器后可继续跳过`() {
        val error = errorWithCode(PlaybackException.ERROR_CODE_DECODING_FAILED)

        // 跳到上限
        repeat(PlaybackErrorHandler.MAX_CONSECUTIVE_SKIPS) {
            handler.handle(error, hasMore = true)
        }
        // 此时已到上限，下一次返回 Stop
        val stopAction = handler.handle(error, hasMore = true)
        assertTrue(stopAction is PlaybackErrorHandler.Action.Stop)

        // 重置计数器
        handler.resetSkipCounter()

        // 重置后应能再次 SkipToNext
        val action = handler.handle(error, hasMore = true)
        assertTrue("resetSkipCounter 后应能继续跳过，实际: $action", action is PlaybackErrorHandler.Action.SkipToNext)
    }
}
