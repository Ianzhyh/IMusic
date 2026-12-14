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

    @Test
    fun `buildCacheKey 忽略易过期查询参数且严格区分不同歌曲与不同音质前缀`() {
        val urlV1 = "https://dl.stream.qqmusic.qq.com/F000001abc.flac?vkey=AAA&guid=111"
        val urlV2 = "https://aqqmusic.tc.qq.com/F000001abc.flac?vkey=BBB&guid=222"
        val urlMp3 = "https://dl.stream.qqmusic.qq.com/M500001abc.mp3?vkey=CCC"
        val thirdPartyA = "https://third.cdn.example/play.mp3?token=1"
        val thirdPartyB = "https://third.cdn.example/play.mp3?token=2"

        // 同一首曲目、同一音质文件仅 vkey/CDN 域名变化时必须命中同一缓存键
        assertEquals(
            MediaDownloadCache.buildCacheKey("songA", urlV1),
            MediaDownloadCache.buildCacheKey("songA", urlV2),
        )
        // 切换音质（FLAC → MP3）必须产出不同缓存键，避免读到旧音质缓存
        org.junit.Assert.assertNotEquals(
            MediaDownloadCache.buildCacheKey("songA", urlV1),
            MediaDownloadCache.buildCacheKey("songA", urlMp3),
        )
        // 不同歌曲共用通用文件名 play.mp3 时绝不能串歌撞键
        org.junit.Assert.assertNotEquals(
            MediaDownloadCache.buildCacheKey("songA", thirdPartyA),
            MediaDownloadCache.buildCacheKey("songB", thirdPartyB),
        )
    }
}
