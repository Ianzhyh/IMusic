package com.ianmusica.android.network

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SheetMusicProtocol] 纯解析单测。
 *
 * 重点回归：上游 `insType` / `scoreType` 是**数字 ID**（实测返回 "3"、"5"），
 * 不是展示文案。之前把它们当兜底字段，导致曲谱列表每行标题下面只显示一个裸数字。
 */
class SheetMusicProtocolParseTest {

    private val protocol = SheetMusicProtocol(musicuClient = io.mockk.mockk(relaxed = true))

    @Test
    fun `parseSheets 解析 result 容器并保留展示文案`() {
        val data = JSONObject(
            """
            {"result":[
              {"scoreMID":"sm1","scoreName":"七里香-周杰伦〖数字简谱〗",
               "insTypeText":"吉他谱","scoreTypeText":"用户上传","picUrl":"http://p/1.jpg","pageNum":3}
            ]}
            """.trimIndent(),
        )
        val sheets = protocol.parseSheets(data)
        assertEquals(1, sheets.size)
        val s = sheets[0]
        assertEquals("sm1", s.scoreMid)
        assertEquals("七里香-周杰伦〖数字简谱〗", s.scoreName)
        assertEquals("吉他谱", s.instrumentType)
        assertEquals("用户上传", s.scoreType)
        assertEquals("https://p/1.jpg", s.previewUrl)
        assertEquals(3, s.pageCount)
    }

    @Test
    fun `parseSheets 对齐上游真实 strInsType_strScoreType_coverURL 且升级 picURLs 为 HTTPS`() {
        val data = JSONObject(
            """
            {"result":[
              {"scoreMID":"sm9","scoreName":"晴天","strInsType":"钢琴谱","strScoreType":"虫虫钢琴",
               "coverURL":"http://y.gtimg.cn/cover.jpg",
               "picURLs":["http://y.gtimg.cn/p1.png","https://y.gtimg.cn/p2.png"],
               "pageNum":2}
            ]}
            """.trimIndent(),
        )
        val s = protocol.parseSheets(data).single()
        assertEquals("钢琴谱", s.instrumentType)
        assertEquals("虫虫钢琴", s.scoreType)
        assertEquals("https://y.gtimg.cn/cover.jpg", s.previewUrl)
        assertEquals(listOf("https://y.gtimg.cn/p1.png", "https://y.gtimg.cn/p2.png"), s.pictureUrls)
        assertEquals("h5", SheetMusicProtocol.h5Comm().getString("platform"))
    }

    @Test
    fun `数字 ID 字段不得被当成展示文案`() {
        // 上游真实形态：只有 insType / scoreType 数字 ID，没有 *_Text 文案字段
        val data = JSONObject(
            """{"result":[{"scoreMID":"sm1","scoreName":"七里香","insType":"3","scoreType":"5"}]}""",
        )
        val s = protocol.parseSheets(data).single()
        assertEquals("insType(\"3\") 是数字 ID，不能当乐器名", "", s.instrumentType)
        assertEquals("scoreType(\"5\") 是数字 ID，不能当来源名", "", s.scoreType)
        assertEquals("pageNum 缺失时应为 0，不能凭空生成", 0, s.pageCount)
    }

    @Test
    fun `parseSheets 兼容 list 与 sheets 键名`() {
        assertEquals(
            "a",
            protocol.parseSheets(JSONObject("""{"list":[{"scoreMID":"a","scoreName":"A"}]}""")).single().scoreMid,
        )
        assertEquals(
            "b",
            protocol.parseSheets(JSONObject("""{"sheets":[{"scoreMID":"b","scoreName":"B"}]}""")).single().scoreMid,
        )
    }

    @Test
    fun `缺 scoreMID 与标题的条目被丢弃`() {
        val data = JSONObject("""{"result":[{"scoreMID":"","scoreName":""},{"scoreName":"只有标题"}]}""")
        val sheets = protocol.parseSheets(data)
        assertEquals("只有标题的行仍可展示（用标题去重）", 1, sheets.size)
        assertEquals("只有标题", sheets.single().scoreName)
    }

    @Test
    fun `空数据与 null 返回空列表`() {
        assertTrue(protocol.parseSheets(null).isEmpty())
        assertTrue(protocol.parseSheets(JSONObject("{}")).isEmpty())
        assertTrue(protocol.parseSheets(JSONObject("""{"result":[]}""")).isEmpty())
    }
}
