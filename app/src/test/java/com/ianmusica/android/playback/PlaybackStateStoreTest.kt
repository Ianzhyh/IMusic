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
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * [PlaybackStateStore] 的编解码测试。
 *
 * 背景：release 包曾因 Gson + R8 泛型签名被剥掉而抛
 * `ClassCastException: LinkedTreeMap cannot be cast to PlaylistItem`（启动即闪退）。
 * 现在改为手写 JSON，这里逐项锁定三种格式的兼容性。
 */
class PlaybackStateStoreTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var store: PlaybackStateStore

    private val key = stringPreferencesKey("playback_state")

    @Before
    fun setup() {
        dataStore = InMemoryPreferencesDataStore()
        store = PlaybackStateStore(dataStore, testScope)
    }

    // ==================== 基本读写 ====================

    @Test
    fun `空 DataStore - flow 返回 null`() = runTest(testDispatcher) {
        assertNull(store.playbackStateFlow.first())
    }

    @Test
    fun `save 后 flow 能读回相同数据`() = runTest(testDispatcher) {
        val playlist = listOf(
            PlaylistItem("song1", "歌曲1", "歌手1", "cover1", "stream1"),
            PlaylistItem("song2", "歌曲2", "歌手2", "cover2", "stream2"),
        )
        store.save(playlist, 1, 12345L)

        val state = store.playbackStateFlow.first()
        assertNotNull(state)
        assertEquals(playlist, state!!.playlist)
        assertEquals(1, state.currentIndex)
        assertEquals(12345L, state.positionMs)
    }

    @Test
    fun `save 后能读回全部字段含可选字段`() = runTest(testDispatcher) {
        val item = PlaylistItem(
            songmid = "mid1",
            title = "标题",
            artist = "歌手",
            albumUrl = "https://img/1.jpg",
            streamUrl = "",
            mediaMid = "media1",
            playCount = 7,
            artistId = "singer1",
        )
        store.save(listOf(item), 0, 999L)

        val state = store.playbackStateFlow.first()
        assertEquals(listOf(item), state!!.playlist)
    }

    @Test
    fun `save 空播放列表后 flow 返回非 null 但列表为空`() = runTest(testDispatcher) {
        store.save(emptyList(), 0, 0L)
        val state = store.playbackStateFlow.first()
        assertNotNull(state)
        assertEquals(0, state!!.playlist.size)
    }

    // ==================== 崩溃回归：不再出现 LinkedTreeMap ====================

    @Test
    fun `JSON 反序列化结果必须是 PlaylistItem 而不是 LinkedTreeMap`() = runTest(testDispatcher) {
        store.save(
            listOf(PlaylistItem("m1", "t1", "a1", "c1"), PlaylistItem("m2", "t2", "a2", "c2")),
            1,
            500L,
        )

        val state = store.playbackStateFlow.first()!!
        // 崩溃现场就是这个强转失败；这里显式断言元素真实类型
        state.playlist.forEach { item ->
            assertTrue("元素应为 PlaylistItem，实际 ${item::class.simpleName}", item is PlaylistItem)
        }
        assertEquals("t1", state.playlist[0].title)
        assertEquals("c2", state.playlist[1].albumUrl)
    }

    // ==================== 混淆格式兼容（上一版 release 写出的数据） ====================

    @Test
    fun `旧版本混淆 key 的 JSON 仍可读取`() = runTest(testDispatcher) {
        // PlaybackStateData -> a/b/c；PlaylistItem -> a..h
        val obfuscated = """
            {"a":[{"a":"mid1","b":"标题1","c":"歌手1","d":"cover1","e":"","f":"media1","g":3,"h":"singer1"},
                  {"a":"mid2","b":"标题2","c":"歌手2","d":"cover2","e":"","g":0,"h":""}],
             "b":1,"c":4200}
        """.trimIndent()
        dataStore.edit { it[key] = obfuscated }

        val state = store.playbackStateFlow.first()
        assertNotNull("混淆格式必须仍可解析", state)
        assertEquals(2, state!!.playlist.size)
        assertEquals("mid1", state.playlist[0].songmid)
        assertEquals("标题1", state.playlist[0].title)
        assertEquals("media1", state.playlist[0].mediaMid)
        assertEquals(3, state.playlist[0].playCount)
        assertEquals("singer1", state.playlist[0].artistId)
        assertEquals("mid2", state.playlist[1].songmid)
        assertEquals(1, state.currentIndex)
        assertEquals(4200L, state.positionMs)
    }

    @Test
    fun `混淆格式被标记为需要迁移`() {
        val obfuscated = """{"a":[{"a":"mid1","b":"t"}],"b":0,"c":0}"""
        assertTrue(store.needsMigration(obfuscated))
    }

    @Test
    fun `新格式不需要迁移`() {
        val fresh = store.encode(listOf(PlaylistItem("m", "t", "a", "c")), 0, 0L)
        assertFalse(store.needsMigration(fresh))
    }

    @Test
    fun `分隔符格式需要迁移`() {
        assertTrue(store.needsMigration("m:::t:::a:::c|||0|||0"))
    }

    // ==================== 旧分隔符格式 ====================

    @Test
    fun `旧格式 - 双竖线分段反序列化`() = runTest(testDispatcher) {
        val playlistPart = "song1:::歌曲1:::歌手1:::cover1:::stream1;;;song2:::歌曲2:::歌手2:::cover2:::"
        dataStore.edit { it[key] = "$playlistPart|||1|||5000" }

        val state = store.playbackStateFlow.first()
        assertNotNull(state)
        assertEquals(2, state!!.playlist.size)
        assertEquals("song1", state.playlist[0].songmid)
        assertEquals("歌曲1", state.playlist[0].title)
        assertEquals("stream1", state.playlist[0].streamUrl)
        assertEquals("歌曲2", state.playlist[1].title)
        assertEquals(1, state.currentIndex)
        assertEquals(5000L, state.positionMs)
    }

    @Test
    fun `旧格式 - 读取后自动迁移为 JSON 写回`() = runTest(testDispatcher) {
        dataStore.edit { it[key] = "song1:::标题:::歌手:::cover:::stream|||0|||1000" }

        val first = store.playbackStateFlow.first()
        assertNotNull(first)
        testScope.testScheduler.advanceUntilIdle()

        val raw = dataStore.data.first()[key]
        assertNotNull(raw)
        assertTrue("迁移后应写回新 JSON（含 playlist 键）", raw!!.contains("\"playlist\""))

        val second = store.playbackStateFlow.first()
        assertEquals(first!!.playlist, second!!.playlist)
        assertEquals(first.currentIndex, second.currentIndex)
        assertEquals(first.positionMs, second.positionMs)
    }

    @Test
    fun `旧格式 - 字段不足时返回 null`() = runTest(testDispatcher) {
        dataStore.edit { it[key] = "abc|||def" }
        assertNull(store.playbackStateFlow.first())
    }

    @Test
    fun `旧格式 - 非法数字字段使用默认值`() = runTest(testDispatcher) {
        dataStore.edit { it[key] = "song1:::标题:::歌手:::cover:::|||notANumber|||alsoNotNumber" }

        val state = store.playbackStateFlow.first()
        assertNotNull(state)
        assertEquals(0, state!!.currentIndex)
        assertEquals(0L, state.positionMs)
    }

    // ==================== 损坏数据不崩溃 ====================

    @Test
    fun `非法 JSON 返回 null 而不是抛异常`() = runTest(testDispatcher) {
        dataStore.edit { it[key] = "{ this is not json :::" }
        assertNull(store.playbackStateFlow.first())
    }

    @Test
    fun `JSON 缺少 songmid 的条目被丢弃`() = runTest(testDispatcher) {
        dataStore.edit {
            it[key] = """{"playlist":[{"title":"无 mid"},{"songmid":"ok","title":"有 mid"}],"currentIndex":5,"positionMs":0}"""
        }

        val state = store.playbackStateFlow.first()
        assertNotNull(state)
        assertEquals(1, state!!.playlist.size)
        assertEquals("ok", state.playlist[0].songmid)
        // currentIndex 超出范围时被钳制到最后一个下标
        assertEquals(0, state.currentIndex)
    }

    @Test
    fun `负数 currentIndex 被钳制为 0`() = runTest(testDispatcher) {
        dataStore.edit {
            it[key] = """{"playlist":[{"songmid":"a"}],"currentIndex":-3,"positionMs":-100}"""
        }

        val state = store.playbackStateFlow.first()!!
        assertEquals(0, state.currentIndex)
        assertEquals(0L, state.positionMs)
    }

    @Test
    fun `playlist 字段不是数组时降级为空列表`() = runTest(testDispatcher) {
        dataStore.edit { it[key] = """{"playlist":"oops","currentIndex":0,"positionMs":0}""" }

        val state = store.playbackStateFlow.first()
        assertNotNull(state)
        assertEquals(0, state!!.playlist.size)
    }
}
