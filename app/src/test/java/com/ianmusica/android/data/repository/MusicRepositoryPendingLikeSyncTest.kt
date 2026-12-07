package com.ianmusica.android.data.repository

import com.ianmusica.android.data.local.IanMusicDatabase
import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.data.local.PendingLikeSyncEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 待同步红心队列的仓库层语义。
 *
 * 这块逻辑的意义：用户的「喜欢」在弱网 / 未登录 / 凭据过期时必须**落盘而不是丢失**，
 * 登录后自动补推；同时不能让一条永远失败的歌把整个队列堵死，也不能把上一账号的喜欢写进新账号。
 */
class MusicRepositoryPendingLikeSyncTest {

    private val dao = mockk<MusicDao>(relaxed = true)
    private val db = mockk<IanMusicDatabase>(relaxed = true)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val repository = MusicRepository(dao, db, scope)

    @Test
    fun `入队记录 user 意图并清零重试次数`() = runTest {
        val captured = slot<PendingLikeSyncEntity>()
        coEvery { dao.upsertPendingLikeSync(capture(captured)) } returns Unit

        repository.enqueuePendingLikeSync("003abc", liked = true)

        assertEquals("003abc", captured.captured.songmid)
        assertTrue(captured.captured.liked)
        assertEquals("重新点击必须把重试次数清零，否则用户改主意后仍会被旧的失败计数拖垮", 0, captured.captured.attempts)
    }

    @Test
    fun `本地曲目不进队列`() = runTest {
        repository.enqueuePendingLikeSync("local_123", liked = true)
        repository.enqueuePendingLikeSync("", liked = true)

        coVerify(exactly = 0) { dao.upsertPendingLikeSync(any()) }
    }

    @Test
    fun `取消喜欢同样入队`() = runTest {
        val captured = slot<PendingLikeSyncEntity>()
        coEvery { dao.upsertPendingLikeSync(capture(captured)) } returns Unit

        repository.enqueuePendingLikeSync("003abc", liked = false)

        assertFalse(captured.captured.liked)
    }

    @Test
    fun `推送失败累计重试并在超过上限后清出队列`() = runTest {
        repository.bumpPendingLikeSyncAttempt("003abc")

        coVerify(exactly = 1) { dao.bumpPendingLikeSyncAttempt("003abc", any()) }
        coVerify(exactly = 1) { dao.deleteExhaustedPendingLikeSync(MusicRepository.MAX_LIKE_SYNC_ATTEMPTS) }
    }

    @Test
    fun `取批次时按上限过滤已放弃条目`() = runTest {
        coEvery { dao.getPendingLikeSync(any(), any()) } returns emptyList()

        repository.takePendingLikeSync(maxAttempts = 3, limit = 10)

        coVerify(exactly = 1) { dao.getPendingLikeSync(3, 10) }
    }
}
