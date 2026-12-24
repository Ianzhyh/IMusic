package com.ianmusica.android.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnavailableSkipPolicyTest {
    @Test
    fun `游客和已确认非VIP才自动跳过，VIP和权益未确认不复用这条策略`() {
        assertEquals(PlaybackAccess.GUEST, UnavailableTrackPolicy.access(false, null))
        assertEquals(PlaybackAccess.GUEST, UnavailableTrackPolicy.access(false, true))
        assertEquals(PlaybackAccess.NON_VIP, UnavailableTrackPolicy.access(true, false))
        assertEquals(PlaybackAccess.VIP, UnavailableTrackPolicy.access(true, true))
        assertEquals(PlaybackAccess.LOGGED_IN_UNCHECKED, UnavailableTrackPolicy.access(true, null))
        assertTrue(UnavailableTrackPolicy.shouldSkipUnavailable(PlaybackAccess.GUEST))
        assertTrue(UnavailableTrackPolicy.shouldSkipUnavailable(PlaybackAccess.NON_VIP))
        assertFalse(UnavailableTrackPolicy.shouldSkipUnavailable(PlaybackAccess.VIP))
        assertFalse(UnavailableTrackPolicy.shouldSkipUnavailable(PlaybackAccess.LOGGED_IN_UNCHECKED))
    }

    @Test
    fun `无完整流或不可解码可跳，瞬时网络和未知资源缺失不盲目跳整单`() {
        val codes = listOf(
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
        )
        codes.forEach { assertTrue("$it", UnavailableTrackPolicy.shouldSkipPlaybackError(PlaybackAccess.GUEST, it)) }
        val transient = listOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )
        transient.forEach { assertFalse(UnavailableTrackPolicy.shouldSkipPlaybackError(PlaybackAccess.GUEST, it)) }
        assertFalse(UnavailableTrackPolicy.shouldSkipPlaybackError(PlaybackAccess.VIP, PlaybackException.ERROR_CODE_DECODING_FAILED))
    }

    @Test
    fun `只拒绝曲库长歌实际异常短的试听，短歌和未知时长不受影响`() {
        for (access in listOf(PlaybackAccess.GUEST, PlaybackAccess.NON_VIP)) {
            assertTrue(UnavailableTrackPolicy.isTruncatedPreview(access, actualDurationMs = 30_000L, expectedDurationMs = 269_000L))
            assertFalse(UnavailableTrackPolicy.isTruncatedPreview(access, actualDurationMs = 267_000L, expectedDurationMs = 269_000L))
            assertFalse(UnavailableTrackPolicy.isTruncatedPreview(access, actualDurationMs = 30_000L, expectedDurationMs = 0L))
            assertFalse(UnavailableTrackPolicy.isTruncatedPreview(access, actualDurationMs = 30_000L, expectedDurationMs = 41_000L))
        }
        assertFalse(UnavailableTrackPolicy.isTruncatedPreview(PlaybackAccess.VIP, 30_000L, 269_000L))
    }

    @Test
    fun `跳过链去重且有上限，短时播放不恢复健康，暂停和seek不清零`() {
        val budget = UnavailableSkipBudget(maxSkips = 2, healthyPlaybackDurationMs = 2_000L)
        assertTrue(budget.registerSkip("s1"))
        assertFalse("同一首不能重复跳", budget.registerSkip("s1"))
        assertTrue(budget.registerSkip("s2"))
        assertFalse(budget.registerSkip("s3"))
        assertEquals(2, budget.consecutiveSkips)
        assertTrue(budget.hasActiveStreak)
        assertFalse(budget.recordHealthyProgress("s2", 0L, 0L, true))
        assertFalse(budget.recordHealthyProgress("s2", 1_500L, 1_500L, true))
        assertFalse(budget.recordHealthyProgress("s2", 2_000L, 2_000L, false))
        budget.recordHealthyProgress("s2", 1_000L, 2_100L, true)
        budget.recordHealthyProgress("s2", 1_900L, 2_300L, true)
        assertEquals(2, budget.consecutiveSkips)
        // 暂停不等于恢复健康；恢复后继续真实推进才清零。
        assertFalse(budget.recordHealthyProgress("s2", 2_100L, 3_100L, false))
        // 暂停使健康计时重来，恢复后不过早清零；继续真实播放超过 2 秒才清零。
        assertFalse(budget.recordHealthyProgress("s2", 2_200L, 3_150L, true))
        assertTrue(budget.recordHealthyProgress("s2", 4_300L, 5_300L, true))
        assertEquals(0, budget.consecutiveSkips)
        assertFalse(budget.hasActiveStreak)
        assertTrue("健康清零后重新选同一首可以", budget.registerSkip("s1"))
        budget.reset()
        assertEquals(0, budget.consecutiveSkips)
    }

    @Test
    fun `新成功样本重置连续失败，重复失败熔断并冷却恢复`() {
        var clock = 0L
        val h = com.ianmusica.android.network.StreamSourceHealth({ clock }, 3, 1_000L)
        repeat(2) { h.recordFailure() }
        h.recordSuccess()
        h.recordFailure()
        h.recordFailure()
        assertFalse(h.isOpen())
        clock = 10L
        h.recordFailure()
        assertTrue(h.isOpen())
        h.recordSuccess()
        assertTrue(h.isOpen())
        clock = 1_011L
        h.recordSuccess()
        assertFalse(h.isOpen())
        assertEquals(0, h.snapshot().consecutiveFailures)
    }
}
