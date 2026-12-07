package com.ianmusica.android.playback

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Before
import org.junit.Test

/**
 * 针对 [IanMusicForwardingPlayer] 的循环模式空队列安全行为单测。
 *
 * 关注点：
 * - 空队列 + 循环模式下，seekToNext/seekToPrevious 不应调用 seekTo(0)（会导致 ExoPlayer 异常）
 * - 非空队列 + 循环模式下，seekToNext 应正常委托给底层 player
 */
@OptIn(UnstableApi::class)
class IanMusicForwardingPlayerTest {

    private lateinit var exoPlayer: ExoPlayer
    private lateinit var forwardingPlayer: IanMusicForwardingPlayer

    @Before
    fun setup() {
        exoPlayer = mockk(relaxed = true)
        forwardingPlayer = IanMusicForwardingPlayer(exoPlayer)
    }

    @Test
    fun `空队列循环模式 seekToNext 不崩溃`() {
        // 空队列 + REPEAT_MODE_ALL
        every { exoPlayer.mediaItemCount } returns 0
        every { exoPlayer.repeatMode } returns Player.REPEAT_MODE_ALL
        every { exoPlayer.hasNextMediaItem() } returns false
        // 模拟 ExoPlayer 空队列时 seekTo 的异常行为
        every { exoPlayer.seekTo(any<Long>()) } throws IllegalStateException("空队列不应 seekTo")

        // 调用 seekToNextMediaItem 不应抛异常（bug 存在时会触发 seekTo(0) 抛异常）
        forwardingPlayer.seekToNextMediaItem()

        // 额外验证：空队列时不应调用 seekTo(long)
        verify(exactly = 0) { exoPlayer.seekTo(any<Long>()) }
    }

    @Test
    fun `空队列循环模式 seekToPrevious 不崩溃`() {
        every { exoPlayer.mediaItemCount } returns 0
        every { exoPlayer.repeatMode } returns Player.REPEAT_MODE_ALL
        every { exoPlayer.hasPreviousMediaItem() } returns false
        every { exoPlayer.seekTo(any<Long>()) } throws IllegalStateException("空队列不应 seekTo")

        // 调用 seekToPreviousMediaItem 不应抛异常
        forwardingPlayer.seekToPreviousMediaItem()

        verify(exactly = 0) { exoPlayer.seekTo(any<Long>()) }
    }

    @Test
    fun `非空队列循环模式 seekToNext 正常跳转`() {
        every { exoPlayer.mediaItemCount } returns 3
        every { exoPlayer.repeatMode } returns Player.REPEAT_MODE_ALL
        every { exoPlayer.hasNextMediaItem() } returns true

        forwardingPlayer.seekToNextMediaItem()

        // 非空队列应正常委托给底层 player.seekToNextMediaItem()
        verify(exactly = 1) { exoPlayer.seekToNextMediaItem() }
    }
}
