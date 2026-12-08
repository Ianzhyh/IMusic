package com.ianmusica.android.playback.vendor

import com.ianmusica.android.domain.LyricChar
import com.ianmusica.android.domain.LyricLine
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ColorOS `lyricInfo` 载荷里可纯函数验证的部分。
 *
 * 关键约束：时间戳格式、逐字行的 `<起>` 位置、128KB 上限、制作信息行过滤。
 * 任何一项错了，ColorOS 要么不显示歌词，要么显示错位的卡拉 OK。
 */
class ColorOsLyricPayloadTest {

    @Test
    fun `时间戳按毫秒三位输出且负值钳到零`() {
        assertEquals("00:00.000", ColorOsLyricPayload.formatTimestamp(0L))
        assertEquals("00:08.430", ColorOsLyricPayload.formatTimestamp(8_430L))
        assertEquals("01:01.250", ColorOsLyricPayload.formatTimestamp(61_250L))
        assertEquals("59:59.990", ColorOsLyricPayload.formatTimestamp(3_599_990L))
        assertEquals("00:00.000", ColorOsLyricPayload.formatTimestamp(-100L))
    }

    @Test
    fun `逐字行按起止时间包裹每个字`() {
        val line = LyricLine(
            timeMs = 1_000L,
            text = "你好",
            chars = listOf(
                LyricChar(text = "你", startMs = 1_000L, durationMs = 500L),
                LyricChar(text = "好", startMs = 1_500L, durationMs = 500L),
            ),
        )
        assertEquals(
            "[00:01.000]<00:01.000>你<00:01.500>好<00:02.000>\n",
            ColorOsLyricPayload.buildWordLine(line),
        )
    }

    @Test
    fun `没有逐字数据时返回空`() {
        assertNull(ColorOsLyricPayload.buildWordLine(LyricLine(timeMs = 0L, text = "整行")))
        assertNull(
            ColorOsLyricPayload.buildWordLine(
                LyricLine(timeMs = 0L, text = "整行", chars = emptyList())
            )
        )
    }

    @Test
    fun `逐字时间倒流或长度不符时放弃逐字`() {
        val reversed = LyricLine(
            timeMs = 1_000L,
            text = "你好",
            chars = listOf(
                LyricChar("你", 1_500L, 100L),
                LyricChar("好", 1_400L, 100L),
            ),
        )
        assertNull(ColorOsLyricPayload.buildWordLine(reversed))

        val tooLong = LyricLine(
            timeMs = 0L,
            text = "短",
            chars = listOf(
                LyricChar("很长的一段", 0L, 100L),
            ),
        )
        assertNull(ColorOsLyricPayload.buildWordLine(tooLong))
    }

    @Test
    fun `制作信息行被识别`() {
        assertTrue(ColorOsLyricPayload.isCreditLine("作词: 某人"))
        assertTrue(ColorOsLyricPayload.isCreditLine("作曲：某人"))
        assertTrue(ColorOsLyricPayload.isCreditLine("  编曲: 某人"))
        assertFalse(ColorOsLyricPayload.isCreditLine("我爱你"))
        assertFalse(ColorOsLyricPayload.isCreditLine("作词的人"))
    }

    @Test
    fun `空歌词不产生载荷`() {
        assertNull(ColorOsLyricPayload.buildLyricInfo("歌", "人", "id", 1, "pkg", emptyList()))
        assertNull(
            ColorOsLyricPayload.buildLyricInfo(
                "歌", "人", "id", 1, "pkg",
                listOf(LyricLine(0L, "   "), LyricLine(1_000L, "作词: 某人")),
            )
        )
    }

    @Test
    fun `载荷包含 ColorOS 需要的字段`() {
        val json = ColorOsLyricPayload.buildLyricInfo(
            songName = "歌名",
            artist = "艺人",
            songId = "songmid-1",
            generation = 3,
            provider = "com.ianmusica.android",
            lyrics = listOf(LyricLine(1_000L, "第一行"), LyricLine(2_000L, "第二行")),
        )
        assertNotNull(json)
        val obj = JSONObject(json!!)
        assertEquals("歌名", obj.getString("songName"))
        assertEquals("艺人", obj.getString("artist"))
        assertEquals("songmid-1", obj.getString("songId"))
        assertEquals("songmid-1", obj.getString("trackKey"))
        assertEquals(3, obj.getInt("sessionGeneration"))
        assertEquals("com.ianmusica.android", obj.getString("provider"))
        assertEquals("com.ianmusica.android", obj.getString("source"))
        assertEquals(0, obj.getInt("lyricType"))
        assertFalse(obj.getBoolean("noLyric"))
        assertEquals("[00:01.000]第一行\n[00:02.000]第二行\n", obj.getString("lyric"))
        assertFalse(obj.has("rawLyric"))
        assertFalse(obj.has("translationLyric"))
    }

    @Test
    fun `逐字与翻译存在时附带增强字段`() {
        val lyrics = listOf(
            LyricLine(
                timeMs = 1_000L,
                text = "你好",
                chars = listOf(
                    LyricChar("你", 1_000L, 500L),
                    LyricChar("好", 1_500L, 500L),
                ),
                trans = "hello",
            )
        )
        val json = ColorOsLyricPayload.buildLyricInfo("歌", "人", "id", 1, "pkg", lyrics)!!
        val obj = JSONObject(json)
        assertTrue(obj.has("rawLyric"))
        assertEquals("[00:01.000]hello\n", obj.getString("translationLyric"))
    }

    @Test
    fun `超过 128KB 时放弃发送`() {
        val huge = (0 until 20_000).map { LyricLine(it * 10L, "这一行歌词足够长用来撑爆上限") }
        assertNull(ColorOsLyricPayload.buildLyricInfo("歌", "人", "id", 1, "pkg", huge))
    }
}
