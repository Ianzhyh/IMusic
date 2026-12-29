package com.ianmusica.android.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 验证 [UnifiedPlaylistMerger.mergeRecentByNewestTimestamp]：
 * - 无时间戳快速路径 O(min(N, K)) 严格保持插入顺序且去重；
 * - 有时间戳路径（含大数据量有界最小堆 O(N log K)）按最新时间戳降序 + 同时间戳按先出现次序排列。
 */
class UnifiedPlaylistMergerTest {

    @Test
    fun `no timestamps preserves insertion order cloud before local without sorting`() {
        val cloud = listOf(TimedSongMid("c1", 0L), TimedSongMid("c2", 0L), TimedSongMid("dup", 0L))
        val local = listOf(TimedSongMid("dup", 0L), TimedSongMid("l1", 0L), TimedSongMid("l2", 0L))

        val merged = UnifiedPlaylistMerger.mergeRecentByNewestTimestamp(cloud, local, maxCount = 4)

        assertEquals(listOf("c1", "c2", "dup", "l1"), merged)
    }

    @Test
    fun `duplicate song takes maximum timestamp across cloud and local`() {
        val cloud = listOf(TimedSongMid("a", 100L), TimedSongMid("b", 300L))
        val local = listOf(TimedSongMid("a", 500L), TimedSongMid("c", 200L))

        val merged = UnifiedPlaylistMerger.mergeRecentByNewestTimestamp(cloud, local, maxCount = 10)

        assertEquals(listOf("a", "b", "c"), merged)
    }

    @Test
    fun `large dataset bounded top-K matches full sort exactly`() {
        val cloud = (1..3000).map { i ->
            // 构造交错与重复时间戳，验证严格平局顺序
            val ts = ((i * 7919) % 1000).toLong()
            TimedSongMid("cloud_$i", ts)
        }
        val local = (1..2000).map { i ->
            val ts = ((i * 104729) % 1000).toLong()
            TimedSongMid("local_$i", ts)
        }

        val top50 = UnifiedPlaylistMerger.mergeRecentByNewestTimestamp(cloud, local, maxCount = 50)
        val allSorted = UnifiedPlaylistMerger.mergeRecentByNewestTimestamp(cloud, local, maxCount = 6000)

        assertEquals(50, top50.size)
        assertEquals(allSorted.take(50), top50)
    }

    @Test
    fun `non-positive maxCount returns empty list`() {
        val cloud = listOf(TimedSongMid("a", 100L))
        assertTrue(UnifiedPlaylistMerger.mergeRecentByNewestTimestamp(cloud, emptyList(), maxCount = 0).isEmpty())
        assertTrue(UnifiedPlaylistMerger.mergeRecentByNewestTimestamp(cloud, emptyList(), maxCount = -5).isEmpty())
    }
}
