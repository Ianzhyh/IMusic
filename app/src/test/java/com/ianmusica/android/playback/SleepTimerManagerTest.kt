@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.playback

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SleepTimerManagerTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var manager: SleepTimerManager

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        dataStore = InMemoryPreferencesDataStore()
        manager = SleepTimerManager(dataStore, testScope)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `set - 到期后触发 onPause 回调`() = runTest(testDispatcher) {        var paused = false
        manager.set(1) { paused = true }

        advanceTimeBy(59_999)
        assertFalse("到期前不应调用 onPause", paused)

        advanceTimeBy(2)
        assertTrue("到期后应调用 onPause", paused)
    }

    @Test
    fun `cancel - 取消后 onPause 不再触发`() = runTest(testDispatcher) {
        var paused = false
        manager.set(5) { paused = true }

        advanceTimeBy(1_000)
        manager.cancel()

        advanceTimeBy(5 * 60_000)
        assertFalse("取消后不应调用 onPause", paused)
    }

    @Test
    fun `activeFlow - 设置后为非零值，取消后归零`() = runTest(testDispatcher) {
        assertEquals(0L, manager.activeFlow.value)

        manager.set(5) {}
        advanceTimeBy(100)
        assertNotEquals("设置后 activeFlow 应为非零", 0L, manager.activeFlow.value)

        manager.cancel()
        assertEquals("取消后 activeFlow 应归零", 0L, manager.activeFlow.value)
    }

    @Test
    fun `restore - 有有效的未来保存时间时恢复定时器`() = runTest(testDispatcher) {
        val futureEnd = System.currentTimeMillis() + 120_000
        dataStore.edit { it[longPreferencesKey("sleep_timer_end_ms")] = futureEnd }

        var paused = false
        manager.restore { paused = true }

        advanceUntilIdle()
        assertTrue("restore 应恢复定时器并最终触发 onPause", paused)
    }

    @Test
    fun `restore - 保存时间为零时不恢复`() = runTest(testDispatcher) {
        var paused = false
        manager.restore { paused = true }

        advanceUntilIdle()
        assertFalse("保存时间为零时不应恢复", paused)
    }

    @Test
    fun `restore - 保存时间已过期时清除并不恢复`() = runTest(testDispatcher) {
        val pastEnd = System.currentTimeMillis() - 60_000
        dataStore.edit { it[longPreferencesKey("sleep_timer_end_ms")] = pastEnd }

        var paused = false
        manager.restore { paused = true }

        advanceUntilIdle()
        assertFalse("保存时间已过期时不应恢复", paused)
        assertEquals(0L, dataStore.data.first()[longPreferencesKey("sleep_timer_end_ms")] ?: 0L)
    }

    // ---- 「播完整首歌再停止播放」（对齐桌面端睡眠定时的「播完当前歌曲」）----

    @Test
    fun `setPlayUntilEnd - 武装后 playUntilEndFlow 为 true`() = runTest(testDispatcher) {
        assertFalse(manager.playUntilEndFlow.value)

        manager.setPlayUntilEnd()

        assertTrue(manager.playUntilEndFlow.value)
    }

    @Test
    fun `consumePlayUntilEnd - 消费一次后自动解除`() = runTest(testDispatcher) {
        manager.setPlayUntilEnd()

        assertTrue("首次消费应返回 true", manager.consumePlayUntilEnd())
        assertFalse("消费后应自动解除", manager.playUntilEndFlow.value)
        assertFalse("再次消费应返回 false", manager.consumePlayUntilEnd())
    }

    @Test
    fun `consumePlayUntilEnd - 未武装时返回 false`() = runTest(testDispatcher) {
        assertFalse(manager.consumePlayUntilEnd())
    }

    @Test
    fun `cancelPlayUntilEnd - 可主动解除`() = runTest(testDispatcher) {
        manager.setPlayUntilEnd()

        manager.cancelPlayUntilEnd()

        assertFalse(manager.playUntilEndFlow.value)
        assertFalse(manager.consumePlayUntilEnd())
    }

    @Test
    fun `set - 设置分钟定时会与播完整首歌互斥`() = runTest(testDispatcher) {
        manager.setPlayUntilEnd()
        assertTrue(manager.playUntilEndFlow.value)

        manager.set(30) { }

        assertFalse("设置分钟定时后应解除播完整首歌", manager.playUntilEndFlow.value)
    }

    @Test
    fun `setPlayUntilEnd - 武装时会取消分钟定时`() = runTest(testDispatcher) {
        var paused = false
        manager.set(30) { paused = true }
        assertNotEquals(0L, manager.activeFlow.value)

        manager.setPlayUntilEnd()
        advanceTimeBy(31 * 60_000L)
        advanceUntilIdle()

        assertFalse("分钟定时应已被取消", paused)
        assertEquals(0L, manager.activeFlow.value)
        assertTrue(manager.playUntilEndFlow.value)
    }
}
