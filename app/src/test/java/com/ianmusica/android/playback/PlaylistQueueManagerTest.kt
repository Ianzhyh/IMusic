@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.playback

import androidx.media3.session.MediaController
import com.ianmusica.android.domain.PlaylistItem
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 针对 [PlaylistQueueManager] 的队列状态机与 MediaController 调用契约单测。
 *
 * 设计要点：
 * - PlaylistQueueManager 只持有 `_playlist` 列表状态，不持有 currentIndex（currentIndex 由 ViewModel 基于 controller.currentMediaItemIndex 维护）。
 * - 因此本测试只验证：(1) _playlist 列表内容正确；(2) controller 方法被正确调用。
 * - 不验证 currentIndex 调整逻辑（那属于 ViewModel 的职责）。
 */
class PlaylistQueueManagerTest {

    private lateinit var scope: TestScope
    private lateinit var controller: MediaController
    private lateinit var manager: PlaylistQueueManager

    @Before
    fun setup() {
        scope = TestScope()
        controller = mockk(relaxed = true)
        manager = PlaylistQueueManager(scope)
    }

    private fun items(n: Int) = (1..n).map {
        PlaylistItem(songmid = "s$it", title = "Song $it", artist = "A$it", albumUrl = "")
    }

    @Test
    fun `setPlaylist 覆盖原队列`() {
        manager.setPlaylist(items(2))
        assertEquals(2, manager.playlist.value.size)

        manager.setPlaylist(items(5))
        assertEquals(5, manager.playlist.value.size)
        assertEquals("s1", manager.playlist.value[0].songmid)
        assertEquals("s5", manager.playlist.value[4].songmid)
    }

    @Test
    fun `setPlaylist 用空列表清空队列`() {
        manager.setPlaylist(items(3))
        manager.setPlaylist(emptyList())
        assertEquals(0, manager.playlist.value.size)
    }

    @Test
    fun `playFromPlaylist 调用 seekToDefaultPosition 并设置 playWhenReady`() {
        manager.setPlaylist(items(3))

        manager.playFromPlaylist(controller, index = 1)

        verify { controller.seekToDefaultPosition(1) }
        verify { controller.playWhenReady = true }
    }

    @Test
    fun `removeFromPlaylist 正常 index 移除项并调用 controller`() {
        manager.setPlaylist(items(3))

        manager.removeFromPlaylist(controller, index = 1)

        val playlist = manager.playlist.value
        assertEquals(2, playlist.size)
        assertEquals("s1", playlist[0].songmid)
        assertEquals("s3", playlist[1].songmid)
        verify { controller.removeMediaItem(1) }
    }

    @Test
    fun `removeFromPlaylist 删除第一项`() {
        manager.setPlaylist(items(3))

        manager.removeFromPlaylist(controller, index = 0)

        val playlist = manager.playlist.value
        assertEquals(2, playlist.size)
        assertEquals("s2", playlist[0].songmid)
        verify { controller.removeMediaItem(0) }
    }

    @Test
    fun `removeFromPlaylist 删除最后一项`() {
        manager.setPlaylist(items(3))

        manager.removeFromPlaylist(controller, index = 2)

        val playlist = manager.playlist.value
        assertEquals(2, playlist.size)
        assertEquals("s2", playlist[1].songmid)
        verify { controller.removeMediaItem(2) }
    }

    @Test
    fun `removeFromPlaylist 越界 index 安全返回不调用 controller`() {
        manager.setPlaylist(items(3))

        manager.removeFromPlaylist(controller, index = 5)

        assertEquals(3, manager.playlist.value.size)
        verify(exactly = 0) { controller.removeMediaItem(any()) }
    }

    @Test
    fun `removeFromPlaylist 负 index 安全返回不调用 controller`() {
        manager.setPlaylist(items(3))

        manager.removeFromPlaylist(controller, index = -1)

        assertEquals(3, manager.playlist.value.size)
        verify(exactly = 0) { controller.removeMediaItem(any()) }
    }

    @Test
    fun `removeFromPlaylist 空队列时安全返回`() {
        manager.setPlaylist(emptyList())

        manager.removeFromPlaylist(controller, index = 0)

        assertEquals(0, manager.playlist.value.size)
        verify(exactly = 0) { controller.removeMediaItem(any()) }
    }

    @Test
    fun `moveInPlaylist 移动项并调用 controller`() {
        manager.setPlaylist(items(3))
        // [s1, s2, s3] → 把 s1 (index 0) 移到末尾 (index 2)
        manager.moveInPlaylist(controller, fromIndex = 0, toIndex = 2)

        val playlist = manager.playlist.value
        assertEquals(3, playlist.size)
        assertEquals("s2", playlist[0].songmid)
        assertEquals("s3", playlist[1].songmid)
        assertEquals("s1", playlist[2].songmid)
        verify { controller.moveMediaItem(0, 2) }
    }

    @Test
    fun `moveInPlaylist 向前移动项`() {
        manager.setPlaylist(items(3))
        // [s1, s2, s3] → 把 s3 (index 2) 移到开头 (index 0)
        manager.moveInPlaylist(controller, fromIndex = 2, toIndex = 0)

        val playlist = manager.playlist.value
        assertEquals(3, playlist.size)
        assertEquals("s3", playlist[0].songmid)
        assertEquals("s1", playlist[1].songmid)
        assertEquals("s2", playlist[2].songmid)
        verify { controller.moveMediaItem(2, 0) }
    }

    @Test
    fun `moveInPlaylist from 等于 to 时不变但调用 controller`() {
        manager.setPlaylist(items(3))

        manager.moveInPlaylist(controller, fromIndex = 1, toIndex = 1)

        val playlist = manager.playlist.value
        assertEquals(3, playlist.size)
        assertEquals("s1", playlist[0].songmid)
        assertEquals("s2", playlist[1].songmid)
        assertEquals("s3", playlist[2].songmid)
        // 源码未对 from==to 早退，仍调用 controller
        verify { controller.moveMediaItem(1, 1) }
    }

    @Test
    fun `moveInPlaylist 越界 fromIndex 安全返回`() {
        manager.setPlaylist(items(3))

        manager.moveInPlaylist(controller, fromIndex = 5, toIndex = 1)

        assertEquals(3, manager.playlist.value.size)
        assertEquals("s1", manager.playlist.value[0].songmid)
        verify(exactly = 0) { controller.moveMediaItem(any(), any()) }
    }

    @Test
    fun `moveInPlaylist 越界 toIndex 安全返回`() {
        manager.setPlaylist(items(3))

        manager.moveInPlaylist(controller, fromIndex = 0, toIndex = 5)

        assertEquals(3, manager.playlist.value.size)
        verify(exactly = 0) { controller.moveMediaItem(any(), any()) }
    }

    @Test
    fun `addToPlaylist 插入到末尾`() {
        manager.setPlaylist(items(3))
        val newSongs = listOf(PlaylistItem("s4", "Song 4", "A4", ""))

        manager.addToPlaylist(controller, newSongs, index = 3)

        val playlist = manager.playlist.value
        assertEquals(4, playlist.size)
        assertEquals("s4", playlist[3].songmid)
        verify { controller.addMediaItems(3, any()) }
    }

    @Test
    fun `addToPlaylist 插入到中间`() {
        manager.setPlaylist(items(3))
        val newSongs = listOf(PlaylistItem("s4", "Song 4", "A4", ""))

        manager.addToPlaylist(controller, newSongs, index = 1)

        val playlist = manager.playlist.value
        assertEquals(4, playlist.size)
        assertEquals("s1", playlist[0].songmid)
        assertEquals("s4", playlist[1].songmid)
        assertEquals("s2", playlist[2].songmid)
        verify { controller.addMediaItems(1, any()) }
    }

    @Test
    fun `addToPlaylist 插入到开头`() {
        manager.setPlaylist(items(3))
        val newSongs = listOf(PlaylistItem("s0", "Song 0", "A0", ""))

        manager.addToPlaylist(controller, newSongs, index = 0)

        val playlist = manager.playlist.value
        assertEquals(4, playlist.size)
        assertEquals("s0", playlist[0].songmid)
        verify { controller.addMediaItems(0, any()) }
    }

    @Test
    fun `addToPlaylist 越界大 index 被 clamp 到末尾`() {
        manager.setPlaylist(items(3))
        val newSongs = listOf(PlaylistItem("s4", "Song 4", "A4", ""))

        manager.addToPlaylist(controller, newSongs, index = 100)

        val playlist = manager.playlist.value
        assertEquals(4, playlist.size)
        assertEquals("s4", playlist[3].songmid)
        verify { controller.addMediaItems(3, any()) }
    }

    @Test
    fun `addToPlaylist 越界小 index 被 clamp 到开头`() {
        manager.setPlaylist(items(3))
        val newSongs = listOf(PlaylistItem("s0", "Song 0", "A0", ""))

        manager.addToPlaylist(controller, newSongs, index = -5)

        val playlist = manager.playlist.value
        assertEquals(4, playlist.size)
        assertEquals("s0", playlist[0].songmid)
        verify { controller.addMediaItems(0, any()) }
    }

    @Test
    fun `addToPlaylist 空队列时插入`() {
        manager.setPlaylist(emptyList())
        val newSongs = listOf(PlaylistItem("s1", "Song 1", "A1", ""))

        manager.addToPlaylist(controller, newSongs, index = 0)

        val playlist = manager.playlist.value
        assertEquals(1, playlist.size)
        assertEquals("s1", playlist[0].songmid)
        verify { controller.addMediaItems(0, any()) }
    }

    @Test
    fun `addToPlaylist 批量插入多个歌曲`() {
        manager.setPlaylist(items(2))
        val newSongs = listOf(
            PlaylistItem("s3", "Song 3", "A3", ""),
            PlaylistItem("s4", "Song 4", "A4", ""),
            PlaylistItem("s5", "Song 5", "A5", "")
        )

        manager.addToPlaylist(controller, newSongs, index = 1)

        val playlist = manager.playlist.value
        assertEquals(5, playlist.size)
        assertEquals("s1", playlist[0].songmid)
        assertEquals("s3", playlist[1].songmid)
        assertEquals("s4", playlist[2].songmid)
        assertEquals("s5", playlist[3].songmid)
        assertEquals("s2", playlist[4].songmid)
    }

    @Test
    fun `playlist StateFlow 发射最新值`() {
        // 初始为空
        assertEquals(0, manager.playlist.value.size)

        // setPlaylist 后发射新值
        manager.setPlaylist(items(2))
        assertEquals(2, manager.playlist.value.size)

        // removeFromPlaylist 后发射更新
        manager.removeFromPlaylist(controller, 0)
        assertEquals(1, manager.playlist.value.size)

        // addToPlaylist 后发射更新
        manager.addToPlaylist(controller, listOf(PlaylistItem("s3", "Song 3", "A3", "")), 0)
        assertEquals(2, manager.playlist.value.size)
        assertTrue(manager.playlist.value.any { it.songmid == "s3" })
    }
}
