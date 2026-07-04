@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.playback

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ianmusica.android.domain.PlaylistItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlaybackStateStoreTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var store: PlaybackStateStore

    @Before
    fun setup() {
        dataStore = InMemoryPreferencesDataStore()
        store = PlaybackStateStore(dataStore, testScope)
    }

    @Test
    fun `空 DataStore - flow 返回 null`() = runTest(testDispatcher) {
        val state = store.playbackStateFlow.first()
        assertNull("空 DataStore 应返回 null", state)
    }

    @Test
    fun `save 后 flow 能读回相同数据`() = runTest(testDispatcher) {
        val playlist = listOf(
            PlaylistItem("song1", "歌曲1", "歌手1", "cover1", "stream1"),
            PlaylistItem("song2", "歌曲2", "歌手2", "cover2", "stream2")
        )
        store.save(playlist, 1, 12345L)
        advanceUntilIdle()

        val state = store.playbackStateFlow.first()
        assertNotNull("save 后应能读回 state", state)
        assertEquals(2, state!!.playlist.size)
        assertEquals("歌曲1", state.playlist[0].title)
        assertEquals(1, state.currentIndex)
        assertEquals(12345L, state.positionMs)
    }

    @Test
    fun `save 空播放列表后 flow 返回非 null 但列表为空`() = runTest(testDispatcher) {
        store.save(emptyList(), 0, 0L)
        advanceUntilIdle()

        val state = store.playbackStateFlow.first()
        assertNotNull(state)
        assertEquals(0, state!!.playlist.size)
    }

    @Test
    fun `旧格式 - 双竖线分段反序列化`() = runTest(testDispatcher) {
        // 构造旧格式：playlist|||currentIndex|||positionMs
        // 其中 playlist 部分用 ;;; 和 ::: 分隔
        val playlistPart = "song1:::歌曲1:::歌手1:::cover1:::stream1;;;song2:::歌曲2:::歌手2:::cover2:::"
        val oldFormat = "$playlistPart|||1|||5000"
        dataStore.edit { it[stringPreferencesKey("playback_state")] = oldFormat }
        advanceUntilIdle()

        val state = store.playbackStateFlow.first()
        assertNotNull("旧格式应能反序列化", state)
        assertEquals(2, state!!.playlist.size)
        assertEquals("song1", state.playlist[0].songmid)
        assertEquals("歌曲1", state.playlist[0].title)
        assertEquals("歌曲2", state.playlist[1].title)
        assertEquals(1, state.currentIndex)
        assertEquals(5000L, state.positionMs)
    }

    @Test
    fun `旧格式 - 一次性迁移为 JSON 写回`() = runTest(testDispatcher) {
        val playlistPart = "song1:::标题:::歌手:::cover:::stream"
        val oldFormat = "$playlistPart|||0|||1000"
        dataStore.edit { it[stringPreferencesKey("playback_state")] = oldFormat }
        advanceUntilIdle()

        // 第一次读触发迁移
        val firstState = store.playbackStateFlow.first()
        assertNotNull(firstState)
        advanceUntilIdle()

        // 检查 DataStore 中已经被写回新 JSON 格式（以 { 开头）
        val raw = dataStore.data.first()[stringPreferencesKey("playback_state")]
        assertNotNull(raw)
        assertTrue("迁移后应写回 JSON 格式（以 { 开头）", raw!!.startsWith("{"))

        // 第二次读应直接走 JSON 路径，不再触发迁移逻辑
        val secondState = store.playbackStateFlow.first()
        assertNotNull(secondState)
        assertEquals(firstState!!.playlist.size, secondState!!.playlist.size)
        assertEquals(firstState.currentIndex, secondState.currentIndex)
        assertEquals(firstState.positionMs, secondState.positionMs)
    }

    @Test
    fun `旧格式 - 字段不足时返回 null`() = runTest(testDispatcher) {
        // 只有 2 段，不够 3 段
        dataStore.edit { it[stringPreferencesKey("playback_state")] = "abc|||def" }
        advanceUntilIdle()

        val state = store.playbackStateFlow.first()
        assertNull("字段不足应返回 null", state)
    }

    @Test
    fun `旧格式 - 非法数字字段使用默认值`() = runTest(testDispatcher) {
        val oldFormat = "song1:::标题:::歌手:::cover:::|||notANumber|||alsoNotNumber"
        dataStore.edit { it[stringPreferencesKey("playback_state")] = oldFormat }
        advanceUntilIdle()

        val state = store.playbackStateFlow.first()
        assertNotNull(state)
        // toIntOrNull/toLongOrNull 失败时返回 0
        assertEquals(0, state!!.currentIndex)
        assertEquals(0L, state.positionMs)
    }
}
