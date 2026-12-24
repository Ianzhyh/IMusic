@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.data.repository

import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.data.local.StreamUrlCache
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.network.StreamProtocol
import com.ianmusica.android.network.StreamResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * 针对 [StreamUrlCacheRepository] 的流地址缓存逻辑单元测试。
 */
class StreamUrlCacheRepositoryTest {

    @Test
    fun `getStreamUrl - 缓存未过期时返回缓存且不调用网络`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("high")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)

        val songmid = "song001"
        val mediaMid = "mid001"

        // 缓存条目 fetchedAt 为 5 分钟前（< 15 分钟 TTL）
        val cachedAt = System.currentTimeMillis() - 5L * 60 * 1000
        coEvery {
            dao.getStreamUrlCache(songmid, mediaMid, "high")
        } returns StreamUrlCache(
            songmid = songmid,
            mediaMid = mediaMid,
            url = "http://cached.example/stream",
            quality = "high",
            fetchedAt = cachedAt
        )

        val result = repo.getStreamUrl(songmid, mediaMid)

        assertEquals("http://cached.example/stream", result)

        // 未过期：不应调用网络，也不应写入新缓存
        coVerify(exactly = 0) { streamProtocol.getStreamUrl(any(), any()) }
        coVerify(exactly = 0) { dao.insertStreamUrl(any()) }

        advanceUntilIdle()
    }

    @Test
    fun `getStreamUrl - 缓存缺失时调用网络并写入新缓存`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("high")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)

        val songmid = "song001"
        val mediaMid = "mid001"

        // 缓存未命中
        coEvery { dao.getStreamUrlCache(songmid, mediaMid, "high") } returns null
        // 网络返回新地址（StreamResult 携带 url 与命中音质）
        coEvery { streamProtocol.getStreamUrl(songmid, mediaMid) } returns
            StreamResult("http://fresh.example/stream", AudioQuality.HIGH)

        val result = repo.getStreamUrl(songmid, mediaMid)

        assertEquals("http://fresh.example/stream", result)

        // 应调用网络
        coVerify(exactly = 1) { streamProtocol.getStreamUrl(songmid, mediaMid) }

        // 应写入新缓存条目，且包含正确 URL
        val captured = slot<StreamUrlCache>()
        coVerify { dao.insertStreamUrl(capture(captured)) }
        assertEquals(songmid, captured.captured.songmid)
        assertEquals(mediaMid, captured.captured.mediaMid)
        assertEquals("high", captured.captured.quality)
        assertEquals("http://fresh.example/stream", captured.captured.url)

        advanceUntilIdle()
    }

    @Test
    fun `getStreamUrl - 缓存过期时调用网络并写入新缓存`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("high")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)

        val songmid = "song003"
        val mediaMid = "mid003"
        // 缓存条目 fetchedAt 为 20 分钟前（> 15 分钟 TTL）
        val expiredAt = System.currentTimeMillis() - 20L * 60 * 1000
        coEvery {
            dao.getStreamUrlCache(songmid, mediaMid, "high")
        } returns StreamUrlCache(
            songmid = songmid,
            mediaMid = mediaMid,
            url = "http://expired.example/stream",
            quality = "high",
            fetchedAt = expiredAt
        )
        coEvery { streamProtocol.getStreamUrl(songmid, mediaMid) } returns
            StreamResult("http://fresh.example/stream", AudioQuality.HIGH)

        val result = repo.getStreamUrl(songmid, mediaMid)

        assertEquals("http://fresh.example/stream", result)
        // 过期：应调用网络
        coVerify(exactly = 1) { streamProtocol.getStreamUrl(songmid, mediaMid) }
        // 应写入新缓存
        val captured = slot<StreamUrlCache>()
        coVerify { dao.insertStreamUrl(capture(captured)) }
        assertEquals("http://fresh.example/stream", captured.captured.url)

        advanceUntilIdle()
    }

    @Test
    fun `getStreamUrl - 缓存命中时同步 currentActualQuality 为目标音质`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("lossless")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)

        val songmid = "song004"
        val mediaMid = "mid004"
        val cachedAt = System.currentTimeMillis() - 5L * 60 * 1000
        coEvery {
            dao.getStreamUrlCache(songmid, mediaMid, "lossless")
        } returns StreamUrlCache(
            songmid = songmid,
            mediaMid = mediaMid,
            url = "http://cached.example/stream",
            quality = "lossless",
            fetchedAt = cachedAt
        )

        val initialState = repo.currentActualQuality.value
        // 初始为 LOSSLESS，但缓存命中应再次同步为 LOSSLESS（保持不变）
        assertEquals(AudioQuality.LOSSLESS, initialState)

        repo.getStreamUrl(songmid, mediaMid)

        assertEquals(AudioQuality.LOSSLESS, repo.currentActualQuality.value)

        advanceUntilIdle()
    }

    @Test
    fun `getStreamUrl - 缓存命中时音质为 high 同步为 HIGH`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("high")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)

        val songmid = "song005"
        val mediaMid = "mid005"
        val cachedAt = System.currentTimeMillis() - 5L * 60 * 1000
        coEvery {
            dao.getStreamUrlCache(songmid, mediaMid, "high")
        } returns StreamUrlCache(
            songmid = songmid,
            mediaMid = mediaMid,
            url = "http://cached.example/stream",
            quality = "high",
            fetchedAt = cachedAt
        )

        // 初始为 LOSSLESS（companion 默认），缓存命中后应同步为 HIGH
        assertEquals(AudioQuality.LOSSLESS, repo.currentActualQuality.value)

        repo.getStreamUrl(songmid, mediaMid)

        assertEquals(AudioQuality.HIGH, repo.currentActualQuality.value)

        advanceUntilIdle()
    }

    @Test
    fun `getStreamUrl - 缓存命中时音质为 standard 同步为 STANDARD`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("standard")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)

        val songmid = "song006"
        val mediaMid = "mid006"
        val cachedAt = System.currentTimeMillis() - 5L * 60 * 1000
        coEvery {
            dao.getStreamUrlCache(songmid, mediaMid, "standard")
        } returns StreamUrlCache(
            songmid = songmid,
            mediaMid = mediaMid,
            url = "http://cached.example/stream",
            quality = "standard",
            fetchedAt = cachedAt
        )

        repo.getStreamUrl(songmid, mediaMid)

        assertEquals(AudioQuality.STANDARD, repo.currentActualQuality.value)

        advanceUntilIdle()
    }

    @Test
    fun `getStreamUrl - 网络返回 null url 时不写入缓存`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("high")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)

        val songmid = "song007"
        val mediaMid = "mid007"
        coEvery { dao.getStreamUrlCache(songmid, mediaMid, "high") } returns null
        coEvery { streamProtocol.getStreamUrl(songmid, mediaMid) } returns
            StreamResult(null, AudioQuality.HIGH)

        val result = repo.getStreamUrl(songmid, mediaMid)

        assertEquals(null, result)
        coVerify(exactly = 0) { dao.insertStreamUrl(any()) }

        advanceUntilIdle()
    }

    @Test
    fun `getStreamUrl - mediaMid 为 null 时用 songmid 兜底`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("high")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)

        val songmid = "song008"
        // mediaMid = null，dao 应被以 (songmid, songmid, "high") 调用
        coEvery { dao.getStreamUrlCache(songmid, songmid, "high") } returns null
        coEvery { streamProtocol.getStreamUrl(songmid, null) } returns
            StreamResult("http://fresh.example/stream", AudioQuality.HIGH)

        val result = repo.getStreamUrl(songmid, mediaMid = null)

        assertEquals("http://fresh.example/stream", result)
        coVerify { dao.getStreamUrlCache(songmid, songmid, "high") }

        advanceUntilIdle()
    }

    @Test
    fun `getStreamUrl - 每次调用都触发异步清理过期缓存`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("high")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)

        val songmid = "song009"
        val mediaMid = "mid009"
        coEvery { dao.getStreamUrlCache(songmid, mediaMid, "high") } returns null
        coEvery { streamProtocol.getStreamUrl(songmid, mediaMid) } returns
            StreamResult("http://fresh.example/stream", AudioQuality.HIGH)

        repo.getStreamUrl(songmid, mediaMid)

        // 异步清理应在 advanceUntilIdle 后被调用
        advanceUntilIdle()
        coVerify(exactly = 1) { dao.clearExpiredStreamUrls(any()) }
    }

    @Test
    fun `getStreamUrl - 缓存命中时从真实流地址前缀还原高阶音质而非误降级为标准`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("master")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)

        val cachedAt = System.currentTimeMillis() - 60_000L
        coEvery {
            dao.getStreamUrlCache("song_master", "mid_master", "master")
        } returns StreamUrlCache(
            songmid = "song_master",
            mediaMid = "mid_master",
            url = "https://ws.stream.qqmusic.qq.com/AI00001abc.flac?vkey=123",
            quality = "master",
            fetchedAt = cachedAt,
        )

        val url = repo.getStreamUrl("song_master", "mid_master")

        assertEquals("https://ws.stream.qqmusic.qq.com/AI00001abc.flac?vkey=123", url)
        assertEquals(AudioQuality.MASTER, repo.currentActualQuality.value)
        assertEquals(AudioQuality.MASTER, repo.getActualQuality("song_master"))
        advanceUntilIdle()
    }

    @Test
    fun `getStreamUrl - 降级曲目同时按偏好键与实际键落盘避免重播 100 穿透缓存`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("master")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)

        coEvery { dao.getStreamUrlCache("song_deg", "mid_deg", "master") } returns null
        coEvery { streamProtocol.getStreamUrl("song_deg", "mid_deg") } returns
            StreamResult("https://ws.stream.qqmusic.qq.com/F000001deg.flac?vkey=99", AudioQuality.LOSSLESS)

        val inserted = mutableListOf<StreamUrlCache>()
        coEvery { dao.insertStreamUrl(capture(inserted)) } returns Unit

        val url = repo.getStreamUrl("song_deg", "mid_deg")
        assertEquals("https://ws.stream.qqmusic.qq.com/F000001deg.flac?vkey=99", url)
        assertEquals(AudioQuality.LOSSLESS, repo.getActualQuality("song_deg"))
        assertEquals(setOf("lossless", "master"), inserted.map { it.quality }.toSet())
        advanceUntilIdle()
    }

    @Test
    fun `getStreamUrl - 空串 mediaMid 与 null mediaMid 规范化为同一缓存键且命中 L1 零 Room 查询`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("high")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)

        coEvery { dao.getStreamUrlCache("s_blank", "s_blank", "high") } returns null
        coEvery { streamProtocol.getStreamUrl("s_blank", null) } returns
            StreamResult("https://cdn.example/M500s_blank.mp3?vkey=1", AudioQuality.HIGH)

        // 第一次传 mediaMid = ""（UI 常见情况）
        val first = repo.getStreamUrl("s_blank", mediaMid = "")
        // 第二次传 mediaMid = null（ExoPlayer 占位 URI 常见情况）——必须直接命中 L1 内存缓存
        val second = repo.getStreamUrl("s_blank", mediaMid = null)

        assertEquals("https://cdn.example/M500s_blank.mp3?vkey=1", first)
        assertEquals(first, second)
        coVerify(exactly = 1) { streamProtocol.getStreamUrl("s_blank", null) }
        coVerify(exactly = 1) { dao.getStreamUrlCache("s_blank", "s_blank", "high") }
        advanceUntilIdle()
    }

    @Test
    fun `prefetchStreamUrl 写入缓存但不篡改当前正在播放曲目的 currentActualQuality`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("lossless")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)

        coEvery { dao.getStreamUrlCache(any(), any(), any()) } returns null
        coEvery { streamProtocol.getStreamUrl("next_song", null) } returns
            StreamResult("https://cdn.example/C400next_song.m4a?vkey=2", AudioQuality.STANDARD)

        assertEquals(AudioQuality.LOSSLESS, repo.currentActualQuality.value)
        val prefetched = repo.prefetchStreamUrl("next_song", null)
        assertEquals("https://cdn.example/C400next_song.m4a?vkey=2", prefetched)
        // 预取下一首为标准音质时，不得覆盖当前曲目的无损音质状态
        assertEquals(AudioQuality.LOSSLESS, repo.currentActualQuality.value)
        advanceUntilIdle()
    }

    @Test
    fun `播放与预加载同曲只发一次网络，取消预加载不会取消播放器在等的共享请求`() = runBlocking {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("auto")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val calls = AtomicInteger(0)
        val cancelled = AtomicBoolean(false)
        coEvery { dao.getStreamUrlCache(any(), any(), any()) } returns null
        coEvery { streamProtocol.getStreamUrl("shared_song", "mid") } coAnswers {
            calls.incrementAndGet()
            started.complete(Unit)
            try {
                gate.await()
            } catch (t: Throwable) {
                cancelled.set(true)
                throw t
            }
            StreamResult("https://isure6.stream.qqmusic.qq.com/C600shared.m4a?vkey=ok", AudioQuality.STANDARD, source = com.ianmusica.android.network.StreamSource.XUNHUI)
        }
        val prefetch = launch(Dispatchers.Default) { runCatching { repo.prefetchStreamUrl("shared_song", "mid") } }
        withTimeout(2_000L) { started.await() }
        val foreground = async<String?>(Dispatchers.Default) { repo.getStreamUrl("shared_song", "mid") }
        // 播放器加入共享请求后取消预加载：取消只减引用计数，上游必须继续运行并交付给播放器。
        prefetch.cancelAndJoin()
        gate.complete(Unit)
        val url = withTimeout(2_000L) { foreground.await() }
        assertEquals("https://isure6.stream.qqmusic.qq.com/C600shared.m4a?vkey=ok", url)
        assertEquals(1, calls.get())
        assertFalse(cancelled.get())
        assertEquals(AudioQuality.STANDARD, repo.getActualQuality("shared_song"))
        assertFalse("共享解析刚完成仍处于短暂让路窗口", repo.claimPrefetchLead())
    }

    @Test
    fun `最后一个等待者取消时共享取流才取消，前台取流窗口内预加载主动让路且窗口后恢复`() = runBlocking {
        val dao = mockk<MusicDao>(relaxed = true)
        val streamProtocol = mockk<StreamProtocol>(relaxed = true)
        val prefs = mockk<AppPreferences>(relaxed = true)
        every { prefs.audioQualityStateFlow } returns MutableStateFlow("auto")
        val repo = StreamUrlCacheRepository(dao, streamProtocol, prefs, this)
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        coEvery { dao.getStreamUrlCache(any(), any(), any()) } returns null
        coEvery { streamProtocol.getStreamUrl("cancelled_song", "mid") } coAnswers {
            started.complete(Unit)
            try {
                awaitCancellation()
            } finally {
                cancelled.complete(Unit)
            }
        }
        val request = launch(Dispatchers.Default) { repo.getStreamUrl("cancelled_song", "mid") }
        withTimeout(2_000L) { started.await() }
        assertFalse("前台取流期间应让预加载等待", repo.claimPrefetchLead())
        request.cancelAndJoin()
        withTimeout(2_000L) { cancelled.await() }
        assertFalse("刚结束的前台取流仍有短暂让路窗口", repo.claimPrefetchLead())
        kotlinx.coroutines.delay(StreamUrlCacheRepository.FOREGROUND_PREFETCH_YIELD_MS + 100L)
        assertTrue("前台稳定后应恢复下一首预加载", repo.claimPrefetchLead())
        coEvery { dao.getStreamUrlCache("resumed_song", "mid", "auto") } returns null
        coEvery { streamProtocol.getStreamUrl("resumed_song", "mid") } returns
            StreamResult("https://isure6.stream.qqmusic.qq.com/C600resumed.m4a?vkey=ok", AudioQuality.STANDARD)
        // 单独预取入口自己等待前台窗口结束，不依赖 ViewModel 是否还会再次 scheduleNext。
        val resumed = withTimeout(StreamUrlCacheRepository.FOREGROUND_PREFETCH_YIELD_MS + 1_500L) {
            repo.prefetchStreamUrl("resumed_song", "mid")
        }
        assertEquals("https://isure6.stream.qqmusic.qq.com/C600resumed.m4a?vkey=ok", resumed)
    }
}
