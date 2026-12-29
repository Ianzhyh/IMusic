package com.ianmusica.android.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test


class LyricParserTest {

    private lateinit var parser: LyricParser

    @Before
    fun setup() {
        parser = LyricParser()
    }

    @Test
    fun `parse - 所有入参为空时返回空列表`() {
        val result = parser.parse(null, null, null)
        assertTrue("入参全空应返回空列表", result.isEmpty())

        val blankResult = parser.parse("", "", "")
        assertTrue("入参全空白应返回空列表", blankResult.isEmpty())
    }

    @Test
    fun `parse - 纯 LRC 格式正确解析行和时间戳`() {
        // 标准 LRC 格式：[mm:ss.xx] 歌词文本
        val lrc = """
            [00:01.10]第一行歌词
            [00:03.50]第二行歌词
            [00:07.00]第三行歌词
        """.trimIndent()

        val result = parser.parse(null, lrc, null)

        assertEquals("应解析出 3 行", 3, result.size)
        assertEquals(1100L, result[0].timeMs)
        assertEquals("第一行歌词", result[0].text)
        assertEquals(3500L, result[1].timeMs)
        assertEquals("第三行歌词", result[2].text)
        // LRC 格式无字符级时间戳
        assertNull("LRC 行不应有 chars", result[0].chars)
    }

    @Test
    fun `parse - LRC 时间戳无毫秒也能解析`() {
        val lrc = "[01:02]无毫秒时间戳"
        val result = parser.parse(null, lrc, null)

        assertEquals(1, result.size)
        assertEquals(62_000L, result[0].timeMs)
        assertEquals("无毫秒时间戳", result[0].text)
    }

    @Test
    fun `parse - LRC 一行多时间戳展开为多行并按时间排序`() {
        // 同一行有多个时间戳，应展开为多条 LyricLine
        val lrc = "[00:03.00][00:01.00]共享歌词"
        val result = parser.parse(null, lrc, null)

        assertEquals("应展开为 2 行", 2, result.size)
        assertEquals(1000L, result[0].timeMs)
        assertEquals(3000L, result[1].timeMs)
        assertEquals("共享歌词", result[0].text)
        assertEquals("共享歌词", result[1].text)
    }

    @Test
    fun `parse - QRC 格式解析字符级时间戳`() {
        // 标准 QRC 格式：[行起始ms,行持续ms]文本(字符起始ms,字符持续ms)...
        val qrc = "[0,2000]Hello(0,500) World(500,1500)"
        val result = parser.parse(qrc, null, null)

        assertEquals("应解析出 1 行", 1, result.size)
        val line = result[0]
        assertEquals(0L, line.timeMs)
        assertEquals("Hello World", line.text)
        val chars = line.chars
        assertNotNull("QRC 行应有 chars", chars)
        assertEquals("应有 2 个字符级条目", 2, chars!!.size)
        assertEquals("Hello", chars[0].text)
        assertEquals(0L, chars[0].startMs)
        assertEquals(500L, chars[0].durationMs)
        assertEquals(" World", chars[1].text)
        assertEquals(500L, chars[1].startMs)
        assertEquals(1500L, chars[1].durationMs)
    }

    @Test
    fun `parse - QRC 跳过元数据行`() {
        val qrc = """
            [offset:0]
            [1000,2000]实际歌词
        """.trimIndent()

        val result = parser.parse(qrc, null, null)

        assertEquals("应只解析 1 行（跳过 offset 元数据）", 1, result.size)
        assertEquals(1000L, result[0].timeMs)
        assertEquals("实际歌词", result[0].text)
    }

    @Test
    fun `parse - QRC 行尾有未带时间戳的纯文本`() {
        val qrc = "[0,2000]AB(0,100)C无时间戳文本"
        val result = parser.parse(qrc, null, null)

        assertEquals(1, result.size)
        // text 应包含所有文本（已 trim）
        assertTrue("文本应包含 AB", result[0].text.contains("AB"))
        assertTrue("文本应包含无时间戳文本", result[0].text.contains("无时间戳文本"))
    }

    @Test
    fun `parse - 翻译与歌词时间戳精确匹配`() {
        val lrc = """
            [00:01.00]Hello
            [00:03.00]World
        """.trimIndent()
        val trans = """
            [00:01.00]你好
            [00:03.00]世界
        """.trimIndent()

        val result = parser.parse(null, lrc, trans)

        assertEquals(2, result.size)
        assertEquals("你好", result[0].trans)
        assertEquals("世界", result[1].trans)
    }

    @Test
    fun `parse - 翻译时间戳不匹配时取最近邻（容差内）`() {
        // 歌词在 1000ms，翻译在 1100ms（差 100ms，在 2000ms 容差内）
        val lrc = "[00:01.00]Hello"
        val trans = "[00:01.10]你好"

        val result = parser.parse(null, lrc, trans)

        assertEquals(1, result.size)
        assertEquals("你好", result[0].trans)
    }

    @Test
    fun `parse - 翻译时间戳超出容差时不匹配`() {
        // 歌词在 1000ms，翻译在 5000ms（差 4000ms，超过 2000ms 容差）
        val lrc = "[00:01.00]Hello"
        val trans = "[00:05.00]你好"

        val result = parser.parse(null, lrc, trans)

        assertEquals(1, result.size)
        assertNull("超出容差不应匹配翻译", result[0].trans)
    }

    @Test
    fun `parse - 过滤无效翻译`() {
        // // 标记表示无翻译
        val lrc = "[00:01.00]Hello"
        val trans = "[00:01.00]//"

        val result = parser.parse(null, lrc, trans)

        assertEquals(1, result.size)
        assertNull("// 翻译应被过滤", result[0].trans)
    }

    @Test
    fun `parse - 过滤 QQ 音乐版权声明翻译`() {
        val lrc = "[00:01.00]Hello"
        val trans = "[00:01.00]QQ音乐享有本翻译作品的著作权"

        val result = parser.parse(null, lrc, trans)

        assertEquals(1, result.size)
        assertNull("版权声明应被过滤", result[0].trans)
    }

    @Test
    fun `parse - 过滤纯标点翻译`() {
        val lrc = "[00:01.00]Hello"
        val trans = "[00:01.00]..."

        val result = parser.parse(null, lrc, trans)

        assertEquals(1, result.size)
        assertNull("纯标点翻译应被过滤", result[0].trans)
    }

    @Test
    fun `parse - 空白行和仅时间戳行被忽略`() {
        val lrc = """
            [00:01.00]

            [00:02.00]
            [00:03.00]有效歌词
        """.trimIndent()

        val result = parser.parse(null, lrc, null)

        assertEquals("只应有 1 行有效歌词", 1, result.size)
        assertEquals("有效歌词", result[0].text)
    }

    @Test
    fun `parse - QRC 含括号歌词绝不泄漏数字时间戳标签且保留真实 endTimeMs`() {
        val qrc = """
            [0,4130]背(0,300)叛(300,300) - (600,100)曹(700,300)格(1000,300) ((2960,370)Gary(3330,400) Cao)(3730,400)
            [18500,3200]雨(18500,500)不(19000,500)停(19500,500)落(20000,600)下(20600,500)来(21100,600)
        """.trimIndent()

        val result = parser.parse(qrc, null, null)

        assertEquals(2, result.size)
        assertEquals("背叛 - 曹格 (Gary Cao)", result[0].text)
        assertTrue("绝不能残留 (2960,370)", !result[0].text.contains("2960"))
        assertEquals(4130L, result[0].endTimeMs)
        assertEquals(18500L, result[1].timeMs)
        assertEquals(21700L, result[1].endTimeMs)
    }

    @Test
    fun `parse - QRC 双括号无尾标变体也不泄漏数字标`() {
        val qrc = "[0,4000]背(0,300)叛(300,300) ((2960,370)Gary Cao)"
        val result = parser.parse(qrc, null, null)

        assertEquals(1, result.size)
        assertEquals("背叛 (Gary Cao)", result[0].text)
        assertTrue("绝不能残留时间戳", !result[0].text.contains("2960"))
    }

    @Test
    fun `parse - QRC 支持 offset 头部偏移`() {
        val qrc = """
            [offset:500]
            [2000,1500]测(2000,700)试(2700,800)
        """.trimIndent()
        val result = parser.parse(qrc, null, null)
        assertEquals(1, result.size)
        assertEquals(1500L, result[0].timeMs)
        assertEquals(3000L, result[0].endTimeMs)
    }

    @Test
    fun `parse - 纯 LRC 空白时间戳记录上一句结束时间以识别间奏`() {
        val lrc = """
            [00:10.00]第一句
            [00:14.00]
            [00:25.00]间奏后的第二句
        """.trimIndent()
        val result = parser.parse(null, lrc, null)
        assertEquals(2, result.size)
        assertEquals(10_000L, result[0].timeMs)
        assertEquals(14_000L, result[0].endTimeMs)
        assertEquals(25_000L, result[1].timeMs)
    }

    @Test
    fun `parse - XML LyricContent 内含双引号与空格绝不截断后续歌词`() {
        val xml = """<?xml version="1.0" encoding="utf-8"?><QrcInfos><LyricInfo LyricCount="1"><Lyric_1 LyricType="1" LyricContent="[0,2000]She(0,400) said "hello" (400,600)world(1000,500)&#10;[2500,2000]第二句(2500,1000)完整保留(3500,1000)&#10;[5000,1500]结尾(5000,1500)"/></LyricInfo></QrcInfos>"""
        val result = parser.parse(null, xml, null)
        assertEquals(3, result.size)
        assertEquals("""She said "hello" world""", result[0].text)
        assertEquals("第二句完整保留", result[1].text)
        assertEquals("结尾", result[2].text)
    }

    @Test
    fun `parse - XML 包裹普通 LRC(LyricType=0)自动走 LRC 解析不丢行`() {
        val xmlLrc = """<?xml version="1.0" encoding="utf-8"?><QrcInfos><LyricInfo LyricCount="1"><Lyric_1 LyricType="0" LyricContent="[00:01.00]第一行普通歌词&#10;[0:05.50]一位分钟也兼容&#10;[00:10.00]第三行"/></LyricInfo></QrcInfos>"""
        val result = parser.parse(null, xmlLrc, null)
        assertEquals(3, result.size)
        assertEquals(1_000L, result[0].timeMs)
        assertEquals(5_500L, result[1].timeMs)
        assertEquals("一位分钟也兼容", result[1].text)
    }

    @Test
    fun `parse - 残缺 QRC 自动回退更完整的 Base64 LRC`() {
        val truncatedQrc = "[0,1000]仅(0,500)一行(500,500)"
        val fullLrc = """
            [00:01.00]第一句
            [00:05.00]第二句
            [00:09.00]第三句
            [00:13.00]第四句
            [00:17.00]第五句
        """.trimIndent()
        val fullLrcB64 = java.util.Base64.getEncoder().encodeToString(fullLrc.toByteArray(Charsets.UTF_8))
        val result = parser.parse(qrcRaw = truncatedQrc, lyricRaw = fullLrcB64, transRaw = null)
        assertEquals(5, result.size)
        assertEquals("第五句", result.last().text)
    }

    @Test
    fun `parse - 粤语 QRC 逐字注音(roma)精确对齐并过滤 AI 声明头`() {
        val qrc = """
            [0,9610]光(0,1201)辉(1201,1201)岁(2402,1201)月(3603,1201)
            [28833,3345]钟(28833,193)声(29026,177)响(29203,190)起(29393,210)
        """.trimIndent()
        val roma = """
            [0,9610]以(0,739)下(739,739)音(1478,739)译(2217,739)标(2956,739)注(3695,739)由(4434,739)A(5173,739)I(5912,739)工(6651,739)具(7390,739)生(8129,739)产(8868,739)
            [28833,3345]zong (28833,193)sing (29026,177)hoeng (29203,190)hei (29393,210)
        """.trimIndent()

        val result = parser.parse(qrcRaw = qrc, lyricRaw = null, transRaw = null, romaRaw = roma)
        assertEquals(2, result.size)

        // 第一行的 AI 声明头必须被过滤
        assertNull(result[0].roma)
        assertTrue(result[0].chars.orEmpty().all { it.phonetic == null })

        // 第二行粤语逐字精确 1:1 顶标注音 + 整行 roma
        val line = result[1]
        assertEquals("zong sing hoeng hei", line.roma)
        val chars = line.chars!!
        assertEquals(listOf("zong", "sing", "hoeng", "hei"), chars.map { it.phonetic })
    }

    @Test
    fun `parse - 日语单汉字多音拍 roma 自动合并到对应汉字`() {
        val qrc = "[1547,1151]夢(1547,377)な(1924,223)ら(2147,164)ば(2312,386)"
        val roma = "[1547,1151]yu (1547,223)me (1771,152)na (1924,223)ra (2147,164)ba (2312,386)"

        val result = parser.parse(qrcRaw = qrc, lyricRaw = null, transRaw = null, romaRaw = roma)
        assertEquals(1, result.size)
        val chars = result[0].chars!!
        assertEquals("yume", chars[0].phonetic)
        assertEquals("na", chars[1].phonetic)
        assertEquals("ra", chars[2].phonetic)
        assertEquals("ba", chars[3].phonetic)
    }

    @Test
    fun `parse - 纯 LRC 歌词正确附加整行粤语注音`() {
        val lrc = "[00:28.83]钟声响起归家的讯号"
        val roma = "[00:28.83]zong sing hoeng hei guai ga di sun hou"

        val result = parser.parse(qrcRaw = null, lyricRaw = lrc, transRaw = null, romaRaw = roma)
        assertEquals(1, result.size)
        assertEquals("zong sing hoeng hei guai ga di sun hou", result[0].roma)
    }

    @Test
    fun `parse - 乱序翻译时间戳经二分查找仍精准匹配最近行`() {
        val qrc = """
            [1000,1000]First(1000,1000)
            [5000,1000]Second(5000,1000)
            [9000,1000]Third(9000,1000)
        """.trimIndent()
        val trans = """
            [00:09.05]第三行翻译
            [00:01.02]第一行翻译
            [00:04.95]第二行翻译
        """.trimIndent()

        val result = parser.parse(qrcRaw = qrc, lyricRaw = null, transRaw = trans, romaRaw = null)
        assertEquals(3, result.size)
        assertEquals("第一行翻译", result[0].trans)
        assertEquals("第二行翻译", result[1].trans)
        assertEquals("第三行翻译", result[2].trans)
    }
}
