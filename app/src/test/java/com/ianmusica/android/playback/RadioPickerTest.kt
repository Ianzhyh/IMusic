package com.ianmusica.android.playback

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
}
