@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.playback

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.ianmusica.android.domain.PlaylistItem
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * 针对 [PlaybackSessionConnector] 可测部分的单元测试。
 *
 * 跳过 connect 路径（依赖 MediaController.Builder Android 框架类，纯 JVM 单测不可行）。
 * 仅测：
 * - saveState 在 scope 内调用 playbackStateStore.save
 * - release 清理 mediaController（反射注入 mock controller）
 * - release 在 mediaController == null 时不崩
 */
class PlaybackSessionConnectorTest {

    private fun items(n: Int) = (1..n).map {
        PlaylistItem(songmid = "s$it", title = "Song $it", artist = "A$it", albumUrl = "")
    }

    private data class TestHarness(
        val connector: PlaybackSessionConnector,
        val store: PlaybackStateStore
    )

    private fun newHarness(scope: TestScope): TestHarness {
        val context = mockk<Context>(relaxed = true)
        val store = mockk<PlaybackStateStore>(relaxed = true)
        val restorer = mockk<PlaybackStateRestorer>(relaxed = true)
        return TestHarness(
            connector = PlaybackSessionConnector(context, store, restorer, scope),
            store = store
        )
    }

    @Test
    fun `saveState - 在 scope 内调用 playbackStateStore save`() = runTest {
        val harness = newHarness(this)
        val playlist = items(3)
        val index = 1
        val positionMs = 5000L

        harness.connector.saveState(playlist, index, positionMs)
        advanceUntilIdle()

        coVerify { harness.store.save(playlist, index, positionMs) }
    }

    @Test
    fun `saveState - 空播放列表也能正常调用 save`() = runTest {
        val harness = newHarness(this)

        harness.connector.saveState(emptyList(), 0, 0L)
        advanceUntilIdle()

        coVerify { harness.store.save(emptyList(), 0, 0L) }
    }

    @Test
    fun `release - mediaController 不为 null 时调用 removeListener 和 release`() {
        val scope = TestScope()
        val harness = newHarness(scope)
        val mockController = mockk<MediaController>(relaxed = true)
        // 反射注入 mediaController
        val field = PlaybackSessionConnector::class.java.getDeclaredField("mediaController")
        field.isAccessible = true
        field.set(harness.connector, mockController)

        val listener = mockk<Player.Listener>(relaxed = true)

        harness.connector.release(listener)

        verify { mockController.removeListener(listener) }
        verify { mockController.release() }
    }

    @Test
    fun `release - mediaController 为 null 时不崩`() {
        val scope = TestScope()
        val harness = newHarness(scope)
        // 未 connect 直接 release，mediaController 为 null
        val listener = mockk<Player.Listener>(relaxed = true)

        // 不应抛异常
        harness.connector.release(listener)

        // 验证 mediaController 仍为 null
        val field = PlaybackSessionConnector::class.java.getDeclaredField("mediaController")
        field.isAccessible = true
        assertNull(field.get(harness.connector))
    }

    @Test
    fun `release - 多次调用不崩`() {
        val scope = TestScope()
        val harness = newHarness(scope)
        val mockController = mockk<MediaController>(relaxed = true)
        val field = PlaybackSessionConnector::class.java.getDeclaredField("mediaController")
        field.isAccessible = true
        field.set(harness.connector, mockController)

        val listener = mockk<Player.Listener>(relaxed = true)

        harness.connector.release(listener)
        // 第二次 release 时 mediaController 已被置 null，不应崩
        harness.connector.release(listener)

        // controller 的 removeListener 和 release 只被调用一次
        verify(exactly = 1) { mockController.removeListener(listener) }
        verify(exactly = 1) { mockController.release() }
    }
}
