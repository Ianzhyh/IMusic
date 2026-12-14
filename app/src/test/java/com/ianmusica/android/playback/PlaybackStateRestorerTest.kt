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
import org.junit.Assert.assertNotEquals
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
        verify(exactly = 0) { player.setMediaItems(any(), any<Int>(), any<Long>()) }
        verify(exactly = 0) { player.setMediaItems(any()) }
        verify(exactly = 0) { player.prepare() }
        verify(exactly = 0) { player.seekTo(any(), any()) }
        verify(exactly = 0) { player.seekToDefaultPosition(any()) }
    }

    @Test
    fun `applyTo - positionMs 大于 0 时通过单次 setMediaItems 直达目标曲目与进度`() {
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
        verify(exactly = 1) { player.setMediaItems(match { it.size == 3 }, 1, 12345L) }
        verify(exactly = 1) { player.prepare() }
    }

    @Test
    fun `applyTo - positionMs 等于 0 时通过单次 setMediaItems 直达目标曲目起点`() {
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
        verify(exactly = 1) { player.setMediaItems(match { it.size == 3 }, 2, 0L) }
        verify(exactly = 1) { player.prepare() }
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

        verify(exactly = 1) { player.setMediaItems(any(), 0, 0L) }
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
            }, 0, 0L)
        }
    }

    @Test
    fun `applyTo - 恢复态用占位 URI 而不是过期的签名地址`() {
        val store = mockk<PlaybackStateStore>()
        val restorer = PlaybackStateRestorer(store)
        val player = mockk<Player>(relaxed = true)
        val expiredUrl = "https://dl.stream.qqmusic.qq.com/C400x.m4a?vkey=EXPIRED&guid=1"
        val item = PlaylistItem(
            songmid = "s1",
            title = "Song 1",
            artist = "A1",
            albumUrl = "",
            streamUrl = expiredUrl,
            mediaMid = "mid1"
        )
        val state = PlaybackStateData(playlist = listOf(item), currentIndex = 0, positionMs = 0L)

        restorer.applyTo(
            player = player,
            state = state,
            onPlaylistRestored = {},
            onPositionRestored = {}
        )

        // 关键断言：构建出来的 URI 必须是占位 URI（交给数据源层按 TTL 重新解析），
        // 而不是持久化下来的、早已过期的签名地址。
        val uri = restorer.restoreUriFor(item)
        assertEquals(PlaybackConstants.buildPlaceholderUri("s1", "mid1"), uri)
        assertNotEquals(expiredUrl, uri)
        assertTrue(uri.startsWith(PlaybackConstants.PLACEHOLDER_URI_SCHEME))

        verify(exactly = 1) { player.setMediaItems(any(), 0, 0L) }
        verify(exactly = 1) { player.prepare() }
    }

    @Test
    fun `restoreUriFor - 无 mediaMid 时也能构造占位 URI`() {
        val restorer = PlaybackStateRestorer(mockk(relaxed = true))
        val item = PlaylistItem(
            songmid = "s2",
            title = "T",
            artist = "A",
            albumUrl = "",
            streamUrl = "https://example.com/old.m4a"
        )

        assertEquals("ianmusic://songmid/s2", restorer.restoreUriFor(item))
    }

    @Test
    fun `restoreUriFor - 本地曲目保留 content URI`() {
        val restorer = PlaybackStateRestorer(mockk(relaxed = true))
        val local = "content://media/external/audio/media/9"
        val item = PlaylistItem(
            songmid = "local:9",
            title = "T",
            artist = "A",
            albumUrl = "",
            streamUrl = local
        )

        // 本地文件重启后仍然有效，不能像在线歌曲那样换成占位 URI 去网络解析
        assertEquals(local, restorer.restoreUriFor(item))
    }
}
