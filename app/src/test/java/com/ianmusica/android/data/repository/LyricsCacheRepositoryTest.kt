@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.data.repository

import com.ianmusica.android.data.local.LyricEntity
import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.network.LyricsProtocol
import com.google.gson.Gson
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 针对 [LyricsCacheRepository] 的歌词缓存逻辑单元测试。
 */
class LyricsCacheRepositoryTest {

    private val gson = Gson()

    @Test
    fun `getLyrics - 缓存超过 7 天 TTL 时立即返回缓存并触发后台刷新`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val lyricsProtocol = mockk<LyricsProtocol>(relaxed = true)
        val repo = LyricsCacheRepository(dao, lyricsProtocol, this)

        val songmid = "song001"

        // 1. 缓存中存在歌词，但 fetchedAt 是 8 天前（超过 7 天 TTL）
        val cachedLyrics = listOf(LyricLine(timeMs = 1000L, text = "cached line"))
        val cachedJson = gson.toJson(cachedLyrics)
        val expiredAt = System.currentTimeMillis() - 8L * 24 * 60 * 60 * 1000
        coEvery { dao.getLyric(songmid) } returns LyricEntity(songmid, cachedJson, expiredAt)

        // 2. 后台刷新会用到的网络层
        val freshLyrics = listOf(LyricLine(timeMs = 2000L, text = "fresh line"))
        coEvery { lyricsProtocol.getLyrics(songmid) } returns freshLyrics

        // 3. 调用：应立即返回缓存（而非 fresh）
        val result = repo.getLyrics(songmid)

        // 4. 让后台刷新协程执行
        advanceUntilIdle()

        assertEquals(cachedLyrics, result)

        // 5. 后台刷新应调用 insertLyric 写入新数据
        val captured = slot<LyricEntity>()
        coVerify { dao.insertLyric(capture(captured)) }
        assertEquals(songmid, captured.captured.songmid)
        assertTrue("应写入刷新后的歌词", captured.captured.lyricsJson.contains("fresh line"))
    }

    @Test
    fun `getLyrics - 缓存未过期时返回缓存且不调用网络`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val lyricsProtocol = mockk<LyricsProtocol>(relaxed = true)
        val repo = LyricsCacheRepository(dao, lyricsProtocol, this)

        val songmid = "song002"
        val cachedLyrics = listOf(LyricLine(timeMs = 1000L, text = "cached line"))
        val cachedJson = gson.toJson(cachedLyrics)
        // fetchedAt = 当前时间（未过期）
        val freshAt = System.currentTimeMillis()
        coEvery { dao.getLyric(songmid) } returns LyricEntity(songmid, cachedJson, freshAt)

        val result = repo.getLyrics(songmid)

        assertEquals(cachedLyrics, result)
        // 未过期：不调用网络，不写入新缓存
        coVerify(exactly = 0) { lyricsProtocol.getLyrics(any()) }
        coVerify(exactly = 0) { dao.insertLyric(any()) }

        advanceUntilIdle()
    }

    @Test
    fun `getLyrics - 缓存缺失时调用网络并写入新缓存`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val lyricsProtocol = mockk<LyricsProtocol>(relaxed = true)
        val repo = LyricsCacheRepository(dao, lyricsProtocol, this)

        val songmid = "song003"
        coEvery { dao.getLyric(songmid) } returns null
        val freshLyrics = listOf(LyricLine(timeMs = 2000L, text = "fresh line"))
        coEvery { lyricsProtocol.getLyrics(songmid) } returns freshLyrics

        val result = repo.getLyrics(songmid)

        assertEquals(freshLyrics, result)
        coVerify(exactly = 1) { lyricsProtocol.getLyrics(songmid) }

        val captured = slot<LyricEntity>()
        coVerify { dao.insertLyric(capture(captured)) }
        assertEquals(songmid, captured.captured.songmid)
        assertTrue(captured.captured.lyricsJson.contains("fresh line"))

        advanceUntilIdle()
    }

    @Test
    fun `getLyrics - 网络返回空 list 时不写入缓存`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val lyricsProtocol = mockk<LyricsProtocol>(relaxed = true)
        val repo = LyricsCacheRepository(dao, lyricsProtocol, this)

        val songmid = "song004"
        coEvery { dao.getLyric(songmid) } returns null
        coEvery { lyricsProtocol.getLyrics(songmid) } returns emptyList()

        val result = repo.getLyrics(songmid)

        assertEquals(emptyList<LyricLine>(), result)
        coVerify(exactly = 0) { dao.insertLyric(any()) }

        advanceUntilIdle()
    }

    @Test
    fun `getLyrics - 缓存 JSON 解析失败时返回 emptyList 不崩`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val lyricsProtocol = mockk<LyricsProtocol>(relaxed = true)
        val repo = LyricsCacheRepository(dao, lyricsProtocol, this)

        val songmid = "song005"
        // 非法 JSON 字符串
        val badJson = "{ this is not valid json :::"
        // 未过期的 fetchedAt
        val freshAt = System.currentTimeMillis()
        coEvery { dao.getLyric(songmid) } returns LyricEntity(songmid, badJson, freshAt)

        val result = repo.getLyrics(songmid)

        assertEquals(emptyList<LyricLine>(), result)
        // JSON 解析失败时不应触发后台刷新（因为未过期）
        coVerify(exactly = 0) { lyricsProtocol.getLyrics(any()) }

        advanceUntilIdle()
    }

    @Test
    fun `clearLyricsCache - 调用 dao clearAllLyrics`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val lyricsProtocol = mockk<LyricsProtocol>(relaxed = true)
        val repo = LyricsCacheRepository(dao, lyricsProtocol, this)

        repo.clearLyricsCache()

        coVerify(exactly = 1) { dao.clearAllLyrics() }
    }

    @Test
    fun `getLyrics - 缓存残留旧版数字时间戳标签时自动穿透刷新自愈`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val lyricsProtocol = mockk<LyricsProtocol>(relaxed = true)
        val repo = LyricsCacheRepository(dao, lyricsProtocol, this)

        val songmid = "beipan001"
        val corrupted = listOf(LyricLine(timeMs = 0L, text = "背叛 - 曹格 ((2960,370)Gary Cao)"))
        coEvery { dao.getLyric(songmid) } returns LyricEntity(songmid, gson.toJson(corrupted), System.currentTimeMillis())

        val healed = listOf(LyricLine(timeMs = 0L, text = "背叛 - 曹格 (Gary Cao)", endTimeMs = 4130L))
        coEvery { lyricsProtocol.getLyrics(songmid) } returns healed

        val result = repo.getLyrics(songmid)

        assertEquals(healed, result)
        coVerify(exactly = 1) { lyricsProtocol.getLyrics(songmid) }
        coVerify(exactly = 1) { dao.insertLyric(any()) }
    }

    @Test
    fun `getLyrics - Single-Flight 首位调用方被取消时绝不毒化或中断后续等待者`() = runTest {
        val dao = mockk<MusicDao>(relaxed = true)
        val lyricsProtocol = mockk<LyricsProtocol>(relaxed = true)
        val repo = LyricsCacheRepository(dao, lyricsProtocol, this)

        val songmid = "first_song_race"
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val expected = listOf(LyricLine(timeMs = 500L, text = "首曲第一句"))
        coEvery { dao.getLyric(songmid) } returns null
        coEvery { lyricsProtocol.getLyrics(songmid) } coAnswers {
            gate.await()
            expected
        }

        val caller1 = launch { repo.getLyrics(songmid) }
        val caller2 = async { repo.getLyrics(songmid) }
        testScheduler.runCurrent()

        // 模拟首曲 onMediaItemTransition 取消首位调用方
        caller1.cancel()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(expected, caller2.await())
        coVerify(exactly = 1) { lyricsProtocol.getLyrics(songmid) }
    }
}
