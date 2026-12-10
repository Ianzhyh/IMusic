package com.ianmusica.android.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [PlaybackFailureTracker] 单测。
 *
 * 这一层解决的是「无限跳歌」与「误判恢复」两个真实缺陷：
 * - 坏流会先短暂 PLAYING 再失败，若无条件清零，计数器永远清不掉；
 * - 切歌 / Seek / 预加载都会触发状态回调，不能都当成恢复健康。
 */
class PlaybackFailureTrackerTest {

    private fun tracker(
        max: Int = 5,
        healthyMs: Long = 2_000L,
    ) = PlaybackFailureTracker(max, healthyMs)

    @Test
    fun `连续失败达上限才要求停止`() {
        val t = tracker(max = 3)
        assertFalse(t.recordFailure())
        assertFalse(t.recordFailure())
        assertTrue("第 3 次失败应停止", t.recordFailure())
    }

    @Test
    fun `短暂 PLAYING 不算恢复健康`() {
        val t = tracker(max = 5, healthyMs = 2_000L)
        t.recordFailure()
        t.recordFailure()
        // 播放 500ms 就再次失败：不足健康时长，计数不应清零
        t.recordProgress("song1", positionMs = 0L, realtimeMs = 0L, isPlaying = true)
        t.recordProgress("song1", positionMs = 500L, realtimeMs = 500L, isPlaying = true)
        assertEquals("不到 2s 不应清零", 2, t.consecutiveFailures)
        t.recordFailure()
        assertEquals(3, t.consecutiveFailures)
    }

    @Test
    fun `连续播放超过健康时长才清零`() {
        val t = tracker(max = 5, healthyMs = 2_000L)
        t.recordFailure()
        t.recordFailure()
        assertEquals(2, t.consecutiveFailures)

        t.recordProgress("song1", 0L, 0L, isPlaying = true)
        t.recordProgress("song1", 1_000L, 1_000L, isPlaying = true)
        assertEquals("1s 还不够", 2, t.consecutiveFailures)

        val justRecovered = t.recordProgress("song1", 2_100L, 2_100L, isPlaying = true)
        assertTrue("超过 2s 应确认健康", justRecovered)
        assertEquals(0, t.consecutiveFailures)
    }

    @Test
    fun `进度回退视为重新计时（Seek 不算健康播放）`() {
        val t = tracker(max = 5, healthyMs = 2_000L)
        t.recordFailure()
        t.recordProgress("song1", 0L, 0L, isPlaying = true)
        t.recordProgress("song1", 1_800L, 1_800L, isPlaying = true)
        // Seek 回到 1000ms：进度回退，应重新计时而不是立刻健康
        t.recordProgress("song1", 1_000L, 1_900L, isPlaying = true)
        assertEquals("Seek 后不应立即清零", 1, t.consecutiveFailures)
    }

    @Test
    fun `暂停不会清零失败计数`() {
        val t = tracker()
        t.recordFailure()
        t.recordFailure()
        t.recordProgress("song1", 5_000L, 5_000L, isPlaying = false)
        assertEquals("暂停不等于恢复健康", 2, t.consecutiveFailures)
    }

    @Test
    fun `零失败时进度回调无事发生`() {
        val t = tracker()
        assertFalse(t.recordProgress("song1", 0L, 0L, isPlaying = true))
        assertFalse(t.recordProgress("song1", 5_000L, 5_000L, isPlaying = true))
        assertEquals(0, t.consecutiveFailures)
    }

    @Test
    fun `自动跳过不清零，用户主动切歌才清零`() {
        val t = tracker()
        t.recordFailure()
        t.recordFailure()

        t.onMediaItemTransition("song2", isAutomaticSkip = true)
        assertEquals("自动跳过属于失败链的一部分", 2, t.consecutiveFailures)

        t.onMediaItemTransition("song3", isAutomaticSkip = false)
        assertEquals("用户主动切歌才清零", 0, t.consecutiveFailures)
    }

    @Test
    fun `reset 无条件清零`() {
        val t = tracker()
        repeat(3) { t.recordFailure() }
        t.reset()
        assertEquals(0, t.consecutiveFailures)
    }

    @Test
    fun `换歌后健康计时从头开始`() {
        val t = tracker(healthyMs = 2_000L)
        t.recordFailure()
        t.recordProgress("song1", 0L, 0L, isPlaying = true)
        t.recordProgress("song1", 1_500L, 1_500L, isPlaying = true)
        // 换到 song2：计时重置
        t.recordProgress("song2", 0L, 1_600L, isPlaying = true)
        assertFalse(
            "新曲目还未满健康时长",
            t.recordProgress("song2", 500L, 2_000L, isPlaying = true),
        )
        assertEquals(1, t.consecutiveFailures)
    }
}
