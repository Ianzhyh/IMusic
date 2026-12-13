package com.ianmusica.android.playback

import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * 电台选曲：排除当前曲与最近播过的，候选耗尽时返回 null（而不是重播）。
 */
class RadioPickerTest {

    private fun song(id: String) = Song(
        id = id,
        title = "歌 $id",
        artist = "某歌手",
        albumUrl = ""
    )

    @Test
    fun `排除当前曲`() {
        val pool = listOf(song("a"), song("b"))

        val picked = RadioPicker.pick(pool, currentSongmid = "a", recent = emptyList(), random = Random(1))

        assertEquals("b", picked?.id)
    }

    @Test
    fun `排除最近播过的`() {
        val pool = listOf(song("a"), song("b"), song("c"))

        val picked = RadioPicker.pick(
            pool = pool,
            currentSongmid = "a",
            recent = listOf("b"),
            random = Random(1)
        )

        assertEquals("c", picked?.id)
    }

    @Test
    fun `候选耗尽时返回 null`() {
        val pool = listOf(song("a"), song("b"))

        val picked = RadioPicker.pick(
            pool = pool,
            currentSongmid = "a",
            recent = listOf("b"),
            random = Random(1)
        )

        assertNull("没有候选就不该续播", picked)
    }

    @Test
    fun `空池返回 null`() {
        assertNull(RadioPicker.pick(emptyList(), "a", emptyList()))
    }

    @Test
    fun `id 为空的条目被跳过`() {
        val pool = listOf(song(""), song("b"))

        val picked = RadioPicker.pick(pool, currentSongmid = "a", recent = emptyList(), random = Random(1))

        assertEquals("b", picked?.id)
    }

    @Test
    fun `多次随机都落在候选集合内`() {
        val pool = listOf(song("a"), song("b"), song("c"), song("d"))
        val allowed = setOf("b", "c", "d")

        repeat(50) { seed ->
            val picked = RadioPicker.pick(
                pool = pool,
                currentSongmid = "a",
                recent = emptyList(),
                random = Random(seed)
            )
            assertTrue("选出的 ${picked?.id} 应在候选集合内", picked!!.id in allowed)
        }
    }

    @Test
    fun `最近列表里的重复项不影响结果`() {
        val pool = listOf(song("a"), song("b"))

        val picked = RadioPicker.pick(
            pool = pool,
            currentSongmid = "a",
            recent = listOf("b", "b", "b"),
            random = Random(1)
        )

        assertNull(picked)
    }

    @Test
    fun `pickBatch 按 songmid 与标准化歌名歌手双重去重并尊重数量上限`() {
        val pool = listOf(
            Song(id = "s1", title = "晴天", artist = "周杰伦", albumUrl = ""),
            Song(id = "s2", title = " 晴天 ", artist = "周杰伦 / 伴唱", albumUrl = ""),
            Song(id = "s3", title = "七里香", artist = "周杰伦", albumUrl = ""),
            Song(id = "s4", title = "稻香", artist = "周杰伦", albumUrl = ""),
            Song(id = "s5", title = "夜曲", artist = "周杰伦", albumUrl = ""),
            Song(id = "s6", title = "青花瓷", artist = "周杰伦", albumUrl = ""),
        )
        val picked = RadioPicker.pickBatch(
            pool = pool,
            excludedSongmids = setOf("s1"),
            excludedTrackKeys = setOf(RadioPicker.normalizeTrackKey("晴天", "周杰伦")),
            count = 3,
            random = Random(42),
        )
        assertEquals(3, picked.size)
        assertTrue(picked.none { it.id == "s1" || it.id == "s2" })
        assertEquals(3, picked.map { it.id }.toSet().size)
    }

    @Test
    fun `selectSeedTrack 当前为本地曲目时自动回溯队列中最近的在线曲目`() {
        val queue = listOf(
            PlaylistItem(songmid = "online_1", title = "A", artist = "X", albumUrl = ""),
            PlaylistItem(songmid = "local_9", title = "Local", artist = "Y", albumUrl = ""),
        )
        val seed = RadioPicker.selectSeedTrack(queue, currentIndex = 1)
        assertEquals("online_1", seed?.songmid)

        val localOnly = listOf(
            PlaylistItem(songmid = "local_1", title = "Local1", artist = "Y", albumUrl = ""),
        )
        assertNull(RadioPicker.selectSeedTrack(localOnly, currentIndex = 0))
    }
}
