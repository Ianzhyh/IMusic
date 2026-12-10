package com.ianmusica.android.data.repository

import com.ianmusica.android.data.local.PendingCloudOpEntity
import com.ianmusica.android.domain.DislikeCategory
import com.ianmusica.android.domain.PendingOpType
import com.ianmusica.android.network.QQUserCloudProtocol
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [PendingCloudOpDispatcher] 的派发映射单测。
 *
 * 这一层把「队列里的字符串」翻译成「具体的云端调用」。翻译错的后果是：
 * 歌单操作打到错的 dirId、不喜欢的分类错位、非法数据让整条队列卡死。
 * 因此每条分支都要钉住「调用参数」与「返回值语义」。
 */
class PendingCloudOpDispatcherTest {

    private val cloud = mockk<QQUserCloudProtocol>(relaxed = true)
    private val dispatcher = PendingCloudOpDispatcher(cloud)

    private fun op(
        type: PendingOpType,
        targetId: String,
        enabled: Boolean = true,
        payload: String = "",
    ) = PendingCloudOpEntity(
        opKey = "${type.name}|$targetId",
        type = type.name,
        targetId = targetId,
        enabled = enabled,
        payload = payload,
    )

    // ==================== 歌单增删 ====================

    @Test
    fun `PLAYLIST_ADD 解析 dirId 与 songmid 并调用 add=true`() = runTest {
        coEvery { cloud.syncPlaylistTracks(any(), any(), any()) } returns true
        val ok = dispatcher.dispatch(op(PendingOpType.PLAYLIST_ADD, "201:mid1"))
        assertTrue(ok)
        coVerify { cloud.syncPlaylistTracks(dirId = 201, songmids = listOf("mid1"), add = true) }
    }

    @Test
    fun `PLAYLIST_REMOVE 调用 add=false`() = runTest {
        coEvery { cloud.syncPlaylistTracks(any(), any(), any()) } returns true
        dispatcher.dispatch(op(PendingOpType.PLAYLIST_REMOVE, "888:mid2", enabled = false))
        coVerify { cloud.syncPlaylistTracks(dirId = 888, songmids = listOf("mid2"), add = false) }
    }

    @Test
    fun `歌单 targetId 格式非法时直接判成功（避免脏数据堵队列）`() = runTest {
        assertTrue(dispatcher.dispatch(op(PendingOpType.PLAYLIST_ADD, "no-colon")))
        assertTrue(dispatcher.dispatch(op(PendingOpType.PLAYLIST_ADD, "abc:mid")))
        assertTrue(dispatcher.dispatch(op(PendingOpType.PLAYLIST_ADD, "201:")))
        coVerify(exactly = 0) { cloud.syncPlaylistTracks(any(), any(), any()) }
    }

    // ==================== 专辑 / 歌单收藏 ====================

    @Test
    fun `ALBUM_FAV 把字符串转成 Long 调用`() = runTest {
        coEvery { cloud.favAlbumCloud(any(), any()) } returns true
        dispatcher.dispatch(op(PendingOpType.ALBUM_FAV, "12345", enabled = true))
        coVerify { cloud.favAlbumCloud(12345L, true) }
    }

    @Test
    fun `ALBUM_FAV 非法 ID 不调用云端`() = runTest {
        assertTrue(dispatcher.dispatch(op(PendingOpType.ALBUM_FAV, "not-a-number")))
        assertTrue(dispatcher.dispatch(op(PendingOpType.ALBUM_FAV, "0")))
        coVerify(exactly = 0) { cloud.favAlbumCloud(any(), any()) }
    }

    @Test
    fun `PLAYLIST_FAV 透传 dissId 与 save`() = runTest {
        coEvery { cloud.favPlaylistCloud(any(), any()) } returns true
        dispatcher.dispatch(op(PendingOpType.PLAYLIST_FAV, "diss123", enabled = false))
        coVerify { cloud.favPlaylistCloud("diss123", false) }
    }

    // ==================== 关注歌手 ====================

    @Test
    fun `ARTIST_FOLLOW 透传 singerMid 与 follow`() = runTest {
        coEvery { cloud.setArtistFollowed(any(), any()) } returns true
        dispatcher.dispatch(op(PendingOpType.ARTIST_FOLLOW, "singerMid1", enabled = true))
        coVerify { cloud.setArtistFollowed("singerMid1", true) }
    }

    // ==================== 不喜欢 ====================

    @Test
    fun `DISLIKE 按 payload 解析分类`() = runTest {
        coEvery { cloud.setDislike(any(), any(), any()) } returns true
        dispatcher.dispatch(op(PendingOpType.DISLIKE, "999", enabled = true, payload = "ARTISTS"))
        coVerify { cloud.setDislike(DislikeCategory.ARTISTS, listOf(999L), dislike = true) }
    }

    @Test
    fun `DISLIKE payload 缺省或非法时按歌曲处理`() = runTest {
        coEvery { cloud.setDislike(any(), any(), any()) } returns true
        dispatcher.dispatch(op(PendingOpType.DISLIKE, "111"))
        coVerify { cloud.setDislike(DislikeCategory.SONGS, listOf(111L), dislike = true) }

        dispatcher.dispatch(op(PendingOpType.DISLIKE, "222", payload = "GARBAGE"))
        coVerify { cloud.setDislike(DislikeCategory.SONGS, listOf(222L), dislike = true) }
    }

    @Test
    fun `DISLIKE 非法目标 ID 不调用云端`() = runTest {
        assertTrue(dispatcher.dispatch(op(PendingOpType.DISLIKE, "abc")))
        coVerify(exactly = 0) { cloud.setDislike(any(), any(), any()) }
    }

    // ==================== 红心兼容 ====================

    @Test
    fun `LIKE 走历史 syncLikeSong`() = runTest {
        coEvery { cloud.syncLikeSong(any(), any()) } returns true
        dispatcher.dispatch(op(PendingOpType.LIKE, "midLike", enabled = false))
        coVerify { cloud.syncLikeSong("midLike", false) }
    }

    // ==================== 失败语义 ====================

    @Test
    fun `云端返回 false 时上抛 false 供调用方重试`() = runTest {
        coEvery { cloud.setArtistFollowed(any(), any()) } returns false
        assertFalse(dispatcher.dispatch(op(PendingOpType.ARTIST_FOLLOW, "mid")))
    }

    @Test
    fun `云端抛异常时返回 false 而不是崩溃`() = runTest {
        coEvery { cloud.favPlaylistCloud(any(), any()) } throws RuntimeException("网络断了")
        assertFalse(dispatcher.dispatch(op(PendingOpType.PLAYLIST_FAV, "diss1")))
    }

    @Test
    fun `未知类型判成功并跳过（旧版本写入的脏数据）`() = runTest {
        val unknown = PendingCloudOpEntity(
            opKey = "LEGACY|x",
            type = "SOME_REMOVED_TYPE",
            targetId = "x",
            enabled = true,
        )
        assertTrue("无法识别的类型必须出队，否则永久占用队列", dispatcher.dispatch(unknown))
    }
}
