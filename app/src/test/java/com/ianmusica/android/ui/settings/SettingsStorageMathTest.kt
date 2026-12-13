package com.ianmusica.android.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** [AppStorageUsage]、[formatStorageSize] 与 [computeStorageSegmentFractions] 契约单测。 */
class SettingsStorageMathTest {

    @Test
    fun `formatStorageSize 正确格式化 B KB MB GB 边界`() {
        assertEquals("0 B", formatStorageSize(0L))
        assertEquals("0 B", formatStorageSize(-128L))
        assertEquals("512 B", formatStorageSize(512L))
        assertEquals("1 KB", formatStorageSize(1024L))
        assertEquals("12.5 MB", formatStorageSize((12.5 * 1024 * 1024).toLong()))
        assertEquals("1.50 GB", formatStorageSize((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun `AppStorageUsage 聚合字段只将可再生缓存计入 reclaimableBytes`() {
        val usage = AppStorageUsage(
            downloadedBytes = 100_000_000L,
            downloadedCount = 4,
            audioCacheBytes = 25_000_000L,
            imageCacheBytes = 10_000_000L,
            dynamicCoverBytes = 15_000_000L,
            databaseBytes = 2_000_000L,
            loaded = true,
        )
        assertEquals(25_000_000L, usage.visualCacheBytes)
        assertEquals(50_000_000L, usage.reclaimableBytes)
        assertEquals(152_000_000L, usage.totalManagedBytes)
    }

    @Test
    fun `computeStorageSegmentFractions 归一化至 1 且为微小非零段保底可见度`() {
        val zero = computeStorageSegmentFractions(AppStorageUsage())
        assertEquals(listOf(0f, 0f, 0f, 0f), zero)

        val skewed = computeStorageSegmentFractions(
            AppStorageUsage(
                downloadedBytes = 500_000_000L,
                audioCacheBytes = 1_000_000L,
                imageCacheBytes = 0L,
                dynamicCoverBytes = 0L,
                databaseBytes = 500_000L,
            ),
        )
        assertEquals(1f, skewed.sum(), 0.001f)
        assertTrue("音频缓存极小段仍应保持可见宽度", skewed[1] >= 0.03f)
        assertEquals(0f, skewed[2], 0.0001f)
        assertTrue("数据库极小段仍应保持可见宽度", skewed[3] >= 0.03f)
    }
}
