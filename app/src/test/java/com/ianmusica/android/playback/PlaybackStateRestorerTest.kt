@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.playback

import androidx.media3.common.Player
import com.ianmusica.android.domain.PlaylistItem
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 针对 [PlaybackStateRestorer] 的状态恢复逻辑单测。
 *
 * 覆盖：
 * - restore() 返回 store flow 的 firstOrNull
 * - applyTo 空播放列表返回 false，不触发回调或 player 操作
 * - applyTo positionMs > 0 调用 seekTo
 * - applyTo positionMs == 0 调用 seekToDefaultPosition
 * - applyTo 触发 onPlaylistRestored / onPositionRestored 回调
 * - applyTo 调用 setMediaItems + prepare
 */
class PlaybackStateRestorerTest {

    private fun items(n: Int) = (1..n).map {
        PlaylistItem(songmid = "s$it", title = "Song $it", artist = "A$it", albumUrl = "")
    }

    @Test
    fun `restore - 返回 store flow 的 firstOrNull`() = runTest {
        val store = mockk<PlaybackStateStore>()
        val state = PlaybackStateData(items(2), currentIndex = 1, positionMs = 5000L)
        every { store.playbackStateFlow } returns flowOf(state)

        val restorer = PlaybackStateRestorer(store)
        val result = restorer.restore()

        assertEquals(state, result)
        assertEquals(2, result!!.playlist.size)
        assertEquals(1, result.currentIndex)
        assertEquals(5000L, result.positionMs)
    }

    @Test
    fun `restore - store flow 为空时返回 null`() = runTest {
        val store = mockk<PlaybackStateStore>()
        every { store.playbackStateFlow } returns flowOf(null)

        val restorer = PlaybackStateRestorer(store)
        val result = restorer.restore()

        assertNull(result)
    }

    @Test
    fun `applyTo - 空播放列表返回 false 不触发任何操作`() {
        val store = mockk<PlaybackStateStore>()
        val restorer = PlaybackStateRestorer(store)
        val player = mockk<Player>(relaxed = true)
        val state = PlaybackStateData(playlist = emptyList(), currentIndex = 0, positionMs = 0L)

        var playlistCallbackCalled = false
        var positionCallbackCalled = false

        val result = restorer.applyTo(
            player = player,
            state = state,
            onPlaylistRestored = { playlistCallbackCalled = true },
            onPositionRestored = { positionCallbackCalled = true }
        )

        assertFalse(result)
        assertFalse(playlistCallbackCalled)
        assertFalse(positionCallbackCalled)
        verify(exactly = 0) { player.setMediaItems(any()) }
        verify(exactly = 0) { player.prepare() }
        verify(exactly = 0) { player.seekTo(any(), any()) }
        verify(exactly = 0) { player.seekToDefaultPosition(any()) }
    }

    @Test
    fun `applyTo - positionMs 大于 0 时调用 seekTo`() {
        val store = mockk<PlaybackStateStore>()
        val restorer = PlaybackStateRestorer(store)
        val player = mockk<Player>(relaxed = true)
        val playlist = items(3)
        val state = PlaybackStateData(playlist = playlist, currentIndex = 1, positionMs = 12345L)

        val result = restorer.applyTo(
            player = player,
            state = state,
            onPlaylistRestored = {},
            onPositionRestored = {}
        )

        assertTrue(result)
        verify { player.seekTo(1, 12345L) }
        verify(exactly = 0) { player.seekToDefaultPosition(any()) }
    }

    @Test
    fun `applyTo - positionMs 等于 0 时调用 seekToDefaultPosition`() {
        val store = mockk<PlaybackStateStore>()
        val restorer = PlaybackStateRestorer(store)
        val player = mockk<Player>(relaxed = true)
        val playlist = items(3)
        val state = PlaybackStateData(playlist = playlist, currentIndex = 2, positionMs = 0L)

        val result = restorer.applyTo(
            player = player,
            state = state,
            onPlaylistRestored = {},
            onPositionRestored = {}
        )

        assertTrue(result)
        verify { player.seekToDefaultPosition(2) }
        verify(exactly = 0) { player.seekTo(any(), any()) }
    }

    @Test
    fun `applyTo - 触发 onPlaylistRestored 和 onPositionRestored 回调`() {
        val store = mockk<PlaybackStateStore>()
        val restorer = PlaybackStateRestorer(store)
        val player = mockk<Player>(relaxed = true)
        val playlist = items(2)
        val state = PlaybackStateData(playlist = playlist, currentIndex = 0, positionMs = 999L)

        var restoredPlaylist: List<PlaylistItem>? = null
        var restoredPosition: Long? = null

        restorer.applyTo(
            player = player,
            state = state,
            onPlaylistRestored = { restoredPlaylist = it },
            onPositionRestored = { restoredPosition = it }
        )

        assertEquals(playlist, restoredPlaylist)
        assertEquals(2, restoredPlaylist!!.size)
        assertEquals(999L, restoredPosition)
    }

    @Test
    fun `applyTo - 调用 setMediaItems 和 prepare`() {
        val store = mockk<PlaybackStateStore>()
        val restorer = PlaybackStateRestorer(store)
        val player = mockk<Player>(relaxed = true)
        val playlist = items(3)
        val state = PlaybackStateData(playlist = playlist, currentIndex = 0, positionMs = 0L)

        restorer.applyTo(
            player = player,
            state = state,
            onPlaylistRestored = {},
            onPositionRestored = {}
        )

        verify(exactly = 1) { player.setMediaItems(any()) }
        verify(exactly = 1) { player.prepare() }
    }

    @Test
    fun `applyTo - setMediaItems 收到的列表大小与 playlist 一致`() {
        val store = mockk<PlaybackStateStore>()
        val restorer = PlaybackStateRestorer(store)
        val player = mockk<Player>(relaxed = true)
        val playlist = items(4)
        val state = PlaybackStateData(playlist = playlist, currentIndex = 0, positionMs = 0L)

        restorer.applyTo(
            player = player,
            state = state,
            onPlaylistRestored = {},
            onPositionRestored = {}
        )

        // 验证 setMediaItems 被调用且参数列表大小匹配
        verify {
            player.setMediaItems(match {
                it.size == 4
            })
        }
    }
}
