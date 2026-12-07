package com.ianmusica.android.playback

import androidx.media3.datasource.cache.SimpleCache
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.io.IOException

class MediaDownloadCacheTest {

    @Test
    fun `构造异常时 cache 为 null 不崩溃`() {
        val result = MediaDownloadCache.createCacheSafely {
            throw IOException("磁盘满")
        }
        assertNull("构造异常时应返回 null", result)
    }

    @Test
    fun `构造成功时 cache 非空`() {
        val mockCache = mockk<SimpleCache>()
        val result = MediaDownloadCache.createCacheSafely {
            mockCache
        }
        assertNotNull("构造成功时应返回非 null", result)
        assertSame(mockCache, result)
    }

    // ---------------------------------------------------------- 清空缓存

    /**
     * 回归：清缓存必须走 Cache API（removeResource），而不是删目录。
     *
     * 之前侧边栏直接 `cacheDir.deleteRecursively()`，会把正在使用的
     * SimpleCache 目录连同它的 SQLite 索引一起删掉，之后播放读缓存就出错。
     */
    @Test
    fun `清空缓存会移除每一个 key 并返回释放的字节数`() {
        val cache = mockk<androidx.media3.datasource.cache.Cache>(relaxed = true)
        io.mockk.every { cache.cacheSpace } returns 5_000_000L
        io.mockk.every { cache.keys } returns mutableSetOf("k1", "k2", "k3")

        val freed = MediaDownloadCache.clearCacheSafely(cache)

        assertEquals(5_000_000L, freed)
        io.mockk.verify(exactly = 1) { cache.removeResource("k1") }
        io.mockk.verify(exactly = 1) { cache.removeResource("k2") }
        io.mockk.verify(exactly = 1) { cache.removeResource("k3") }
    }

    @Test
    fun `单个 key 移除失败不影响其余 key`() {
        val cache = mockk<androidx.media3.datasource.cache.Cache>(relaxed = true)
        io.mockk.every { cache.cacheSpace } returns 100L
        io.mockk.every { cache.keys } returns mutableSetOf("bad", "good")
        io.mockk.every { cache.removeResource("bad") } throws RuntimeException("boom")

        val freed = MediaDownloadCache.clearCacheSafely(cache)

        assertEquals(100L, freed)
        io.mockk.verify(exactly = 1) { cache.removeResource("good") }
    }

    @Test
    fun `cache 为 null 时返回 0 不崩溃`() {
        assertEquals(0L, MediaDownloadCache.clearCacheSafely(null))
    }

    @Test
    fun `读取 cacheSpace 抛异常时返回 0 不崩溃`() {
        val cache = mockk<androidx.media3.datasource.cache.Cache>(relaxed = true)
        io.mockk.every { cache.cacheSpace } throws IllegalStateException("已释放")

        assertEquals(0L, MediaDownloadCache.clearCacheSafely(cache))
    }

    @Test
    fun `没有缓存内容时返回 0`() {
        val cache = mockk<androidx.media3.datasource.cache.Cache>(relaxed = true)
        io.mockk.every { cache.cacheSpace } returns 0L
        io.mockk.every { cache.keys } returns mutableSetOf()

        assertEquals(0L, MediaDownloadCache.clearCacheSafely(cache))
    }
}
