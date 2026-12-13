package com.ianmusica.android.network

import io.mockk.mockk
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [LyricEnhanceProtocol] 对齐 `QQMusicApi/models/lyric.py` 上游真实字段的纯解析回归测试。
 */
class LyricEnhanceProtocolTest {

    private val protocol = LyricEnhanceProtocol(
        musicuClient = mockk(relaxed = true),
        jsonParser = mockk(relaxed = true),
    )

    @Test
    fun `parseMultiStyle 解析上游 lyrics 数组与 styleName 并自动调用解密器`() {
        val data = JSONObject(
            """
            {
              "lyrics": [
                {"style": 1, "styleName": "诗意译文", "lyric": "AABBCCDDEEFF00112233445566778899"},
                {"style": 2, "styleName": "粤语译文", "lyric": "[00:01.00]普通明文翻译"}
              ]
            }
            """.trimIndent(),
        )
        val result = protocol.parseMultiStyle(data) { raw ->
            if (raw.startsWith("AABB")) "[00:01.00]已解密诗意译文" else raw
        }
        assertEquals(2, result.size)
        assertEquals("1", result[0].styleId)
        assertEquals("诗意译文", result[0].styleName)
        assertEquals("[00:01.00]已解密诗意译文", result[0].lyricText)
        assertEquals("2", result[1].styleId)
        assertEquals("粤语译文", result[1].styleName)
        assertEquals("[00:01.00]普通明文翻译", result[1].lyricText)
    }

    @Test
    fun `parseHasAiDict 错误码不得被误判为存在词典`() {
        assertFalse("仅返回错误码 code=10001 时必须为 false", protocol.parseHasAiDict(JSONObject("""{"code":10001}""")))
        assertFalse("空对象必须为 false", protocol.parseHasAiDict(JSONObject("{}")))
        assertTrue(protocol.parseHasAiDict(JSONObject("""{"exists":true}""")))
        assertFalse(protocol.parseHasAiDict(JSONObject("""{"exists":false}""")))
    }

    @Test
    fun `parseHasSingingAnnotations 识别上游布尔字段 hasSingingAnnotationsLyric`() {
        assertTrue(protocol.parseHasSingingAnnotations(JSONObject("""{"hasSingingAnnotationsLyric":true}""")))
        assertFalse(protocol.parseHasSingingAnnotations(JSONObject("""{"hasSingingAnnotationsLyric":false}""")))
        assertFalse(protocol.parseHasSingingAnnotations(JSONObject("{}")))
    }

    @Test
    fun `parseAiDict 解析上游 dictList 与 phrase_explain_lyric_timestamp`() {
        val data = JSONObject(
            """
            {
              "dictList": [
                {
                  "phrase": "青花瓷",
                  "explain": "釉下彩瓷器名品",
                  "lyric_text": "素胚勾勒出青花笔锋浓转淡",
                  "trans_lyric_text": "",
                  "lyric_timestamp": "01:02.50"
                }
              ]
            }
            """.trimIndent(),
        )
        val entries = protocol.parseAiDict(data)
        assertEquals(1, entries.size)
        assertEquals("青花瓷", entries[0].word)
        assertEquals("釉下彩瓷器名品", entries[0].meaning)
        assertEquals(62_500L, entries[0].startMs)
    }

    @Test
    fun `LyricParser applyTranslationOverlay 瞬时叠加多风格翻译且保留原词时间戳`() {
        val parser = LyricParser()
        val base = listOf(
            com.ianmusica.android.domain.LyricLine(timeMs = 1_000L, text = "Hello world", trans = "你好世界"),
            com.ianmusica.android.domain.LyricLine(timeMs = 5_000L, text = "Good night", trans = "晚安"),
        )
        val poetic = "[00:01.00]初见尘世\n[00:05.00]星河入梦"
        val overlaid = parser.applyTranslationOverlay(base, poetic)
        assertEquals(2, overlaid.size)
        assertEquals("Hello world", overlaid[0].text)
        assertEquals("初见尘世", overlaid[0].trans)
        assertEquals("星河入梦", overlaid[1].trans)
    }
}
