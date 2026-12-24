package com.ianmusica.android.network

import com.ianmusica.android.domain.MvFilter
import com.ianmusica.android.domain.MvStreamUrls
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [MvProtocol] 的纯解析单测。
 *
 * 只覆盖 JSON → domain 的映射逻辑（不触网、不依赖 Context），
 * 真实接口连通性由灰度与手工验证覆盖。
 */
class MvProtocolParseTest {

    private val protocol = MvProtocol(
        musicuClient = io.mockk.mockk(relaxed = true),
        jsonParser = io.mockk.mockk(relaxed = true),
    )

    // ==================== 列表 ====================

    @Test
    fun `parseMvList 解析 mv_list 并保留关键字段`() {
        val data = JSONObject(
            """
            {"mv_list":[
              {"vid":"v001","name":"晴天","singer_name":"周杰伦","cover_pic":"http://c/1.jpg",
               "duration":269,"playcnt":123456,"pubdate":"2003-07-31","sid":"0039MnYb0qxYhV","isfav":1}
            ]}
            """.trimIndent(),
        )
        val list = protocol.parseMvList(data)
        assertEquals(1, list.size)
        val mv = list[0]
        assertEquals("v001", mv.vid)
        assertEquals("晴天", mv.title)
        assertEquals("周杰伦", mv.artist)
        assertEquals(269, mv.durationSeconds)
        assertEquals(123456L, mv.playCount)
        assertEquals("2003-07-31", mv.publishDate)
        assertEquals("0039MnYb0qxYhV", mv.relatedSongMid)
        assertTrue(mv.isFavorite)
    }

    @Test
    fun `parseMvList 兼容 list 与 vecMv 键名`() {
        val viaList = JSONObject("""{"list":[{"vid":"a","name":"A"}]}""")
        val viaVec = JSONObject("""{"vecMv":[{"vid":"b","name":"B"}]}""")
        assertEquals("a", protocol.parseMvList(viaList).single().vid)
        assertEquals("b", protocol.parseMvList(viaVec).single().vid)
    }

    @Test
    fun `parseMvItem 缺 vid 或标题时丢弃`() {
        assertNull(protocol.parseMvItem(JSONObject("""{"name":"无 vid"}""")))
        assertNull(protocol.parseMvItem(JSONObject("""{"vid":"v","name":""}""")))
    }

    @Test
    fun `parseMvItem singers 数组聚合成斜杠分隔的名字`() {
        val mv = protocol.parseMvItem(
            JSONObject(
                """
                {"vid":"v","name":"合唱","singers":[{"name":"歌手A"},{"name":"歌手B"}]}
                """.trimIndent(),
            ),
        )
        assertEquals("歌手A / 歌手B", mv?.artist)
    }

    @Test
    fun `parseMvItem 只有 singer 单对象时不崩溃`() {
        val mv = protocol.parseMvItem(
            JSONObject("""{"vid":"v","name":"单人","singer":{"name":"独唱"}}"""),
        )
        // singers 是数组时才会聚合；单对象走字符串兜底 → 拿不到名字也不应该抛异常
        assertEquals("v", mv?.vid)
    }

    @Test
    fun `parseMvList 空数组与 null 均返回空列表`() {
        assertTrue(protocol.parseMvList(null).isEmpty())
        assertTrue(protocol.parseMvList(JSONObject("{}")).isEmpty())
        assertTrue(protocol.parseMvList(JSONObject("""{"mv_list":[]}""")).isEmpty())
    }

    // ==================== 详情 ====================

    @Test
    fun `parseMvDetail 按请求顺序重排并补齐上传者信息`() {
        val data = JSONObject(
            """
            {"getinfo":[
              {"vid":"v2","name":"B","desc":"简介B","uploader_nick":"UP-B","uploader_headurl":"http://h/b.jpg"},
              {"vid":"v1","name":"A","desc":"简介A"}
            ]}
            """.trimIndent(),
        )
        val list = protocol.parseMvDetail(data, listOf("v1", "v2"))
        assertEquals(listOf("v1", "v2"), list.map { it.vid })
        assertEquals("简介A", list[0].description)
        assertEquals("UP-B", list[1].uploaderNick)
        assertEquals("https://h/b.jpg", list[1].uploaderAvatarUrl)
    }

    @Test
    fun `parseMvDetail 解析上游真实 vid Map 结构并升级封面为 HTTPS`() {
        val data = JSONObject(
            """
            {
              "v2":{"vid":"v2","name":"稻香","cover_pic":"http://y.gtimg.cn/mv2.jpg","uploader_headurl":"http://y.gtimg.cn/u2.jpg"},
              "v1":{"name":"七里香","cover_pic":"http://y.gtimg.cn/mv1.jpg","desc":"经典"}
            }
            """.trimIndent(),
        )
        val list = protocol.parseMvDetail(data, listOf("v1", "v2"))
        assertEquals(listOf("v1", "v2"), list.map { it.vid })
        assertEquals("https://y.gtimg.cn/mv1.jpg", list[0].coverUrl)
        assertEquals("https://y.gtimg.cn/u2.jpg", list[1].uploaderAvatarUrl)
    }

    @Test
    fun `parseMvStreamUrls 解析上游真实 mp4 数组与 freeflow_url 字符串数组并按清晰度降序`() {
        val data = JSONObject(
            """
            {
              "v001":{
                "mp4":[
                  {"code":2000,"filetype":60,"freeflow_url":["http://bad.example/4k.mp4"]},
                  {"code":0,"filetype":30,"freeflow_url":["http://cdn.qq.com/720.mp4"]},
                  {"code":0,"filetype":40,"freeflow_url":[],"url":["http://cdn.qq.com/1080.mp4"]}
                ],
                "hls":[]
              }
            }
            """.trimIndent(),
        )
        val urls = protocol.parseMvStreamUrls(data, "v001")!!
        assertEquals(listOf("https://cdn.qq.com/1080.mp4", "https://cdn.qq.com/720.mp4"), urls.urls)
        assertEquals(listOf("1080P", "720P"), urls.qualities)
        assertEquals("https://cdn.qq.com/1080.mp4", urls.primaryUrl)
        assertEquals("1080P", urls.primaryQuality)
    }

    @Test
    fun `parseMvDetail 未命中的 vid 直接省略`() {
        val data = JSONObject("""{"getinfo":[{"vid":"v1","name":"A"}]}""")
        val list = protocol.parseMvDetail(data, listOf("v1", "missing"))
        assertEquals(1, list.size)
        assertEquals("v1", list.single().vid)
    }

    @Test
    fun `toPreview 保留详情中的展示字段`() {
        val detail = protocol.parseMvDetailItem(
            JSONObject("""{"vid":"v","name":"标题","singer_name":"歌手","duration":200,"cover_pic":"http://c"}"""),
        )!!
        val preview = detail.toPreview(isFavorite = true)
        assertEquals("v", preview.vid)
        assertEquals("标题", preview.title)
        assertEquals("歌手", preview.artist)
        assertEquals(200, preview.durationSeconds)
        assertTrue(preview.isFavorite)
    }

    // ==================== 播放地址 ====================

    @Test
    fun `parseMvStreamUrls 解析 urls 数组并保留清晰度标签`() {
        val data = JSONObject(
            """
            {"getMvinfo":{"mvUrl":{"v001":{"urls":[
              {"url":"https://cdn/1080.mp4","filetype":"1080P"},
              {"url":"https://cdn/720.mp4","height":720}
            ]}}}}
            """.trimIndent(),
        )
        val urls = protocol.parseMvStreamUrls(data, "v001")!!
        assertEquals(listOf("https://cdn/1080.mp4", "https://cdn/720.mp4"), urls.urls)
        assertEquals(listOf("1080P", "720P"), urls.qualities)
        assertEquals("https://cdn/1080.mp4", urls.primaryUrl)
        assertEquals("1080P", urls.primaryQuality)
    }

    @Test
    fun `parseMvStreamUrls 缺少 urls 数组时按单字段兜底`() {
        val data = JSONObject(
            """{"getMvinfo":{"mvUrl":{"vid":"v","mp4_720p":"https://cdn/720.mp4","freeflow_url":"https://cdn/flow.mp4"}}}""",
        )
        val urls = protocol.parseMvStreamUrls(data, "vid")!!
        assertTrue(urls.urls.contains("https://cdn/720.mp4"))
        assertTrue(urls.urls.contains("https://cdn/flow.mp4"))
        // 单字段兜底按声明顺序（freeflow 先），因此首选是 freeflow
        assertEquals("https://cdn/flow.mp4", urls.primaryUrl)
    }

    @Test
    fun `parseMvStreamUrls 非 http 地址被过滤`() {
        val data = JSONObject(
            """{"mvUrl":{"v":{"urls":[{"url":"ftp://bad/x"},{"url":"https://ok/x.mp4","filetype":"720P"}]}}}""",
        )
        val urls = protocol.parseMvStreamUrls(data, "v")!!
        assertEquals(listOf("https://ok/x.mp4"), urls.urls)
    }

    @Test
    fun `parseMvStreamUrls 全无地址时返回 null`() {
        assertNull(protocol.parseMvStreamUrls(null, "v"))
        assertNull(protocol.parseMvStreamUrls(JSONObject("{}"), "v"))
        assertNull(protocol.parseMvStreamUrls(JSONObject("""{"mvUrl":{"v":{"urls":[]}}}"""), "v"))
    }

    @Test
    fun `MvStreamUrls isEmpty 与 primaryUrl 语义一致`() {
        val empty = MvStreamUrls("v")
        assertTrue(empty.isEmpty)
        assertNull(empty.primaryUrl)
        assertEquals("", empty.primaryQuality)

        val blank = MvStreamUrls("v", urls = listOf("", "https://ok"), qualities = listOf("", "720P"))
        assertFalse(blank.isEmpty)
        assertEquals("https://ok", blank.primaryUrl)
        assertEquals("720P", blank.primaryQuality)
    }

    // ==================== 筛选常量 ====================

    @Test
    fun `MvFilter 取值与上游一致`() {
        assertEquals(15, MvFilter.AREA_ALL)
        assertEquals(8, MvFilter.AREA_MAINLAND)
        assertEquals(7, MvFilter.VERSION_ALL)
        assertEquals(8, MvFilter.VERSION_MV)
        assertEquals(0, MvFilter.ORDER_LATEST)
        assertEquals(1, MvFilter.ORDER_HOT)
    }

    @Test
    fun `SongInsightProtocol parseRelatedMvs 解析关联 MV 并去重与升级 HTTPS`() {
        val insightProtocol = SongInsightProtocol(
            transport = io.mockk.mockk(relaxed = true),
            jsonParser = io.mockk.mockk(relaxed = true),
        )
        val data = JSONObject(
            """
            {"list":[
              {"vid":"v100","title":"晴天 MV","picurl":"http://y.gtimg.cn/mv100.jpg","duration":269,"playcnt":9999,"pubdate":"2003-07-31","singers":[{"name":"周杰伦"}]},
              {"vid":"v100","title":"重复条目"},
              {"vid":"","title":"无效条目"}
            ]}
            """.trimIndent(),
        )
        val list = insightProtocol.parseRelatedMvs(data)
        assertEquals(1, list.size)
        val mv = list[0]
        assertEquals("v100", mv.vid)
        assertEquals("晴天 MV", mv.title)
        assertEquals("周杰伦", mv.artist)
        assertEquals("https://y.gtimg.cn/mv100.jpg", mv.coverUrl)
        assertEquals(269, mv.durationSeconds)
        assertEquals(9999L, mv.playCount)
        assertEquals("2003-07-31", mv.publishDate)
    }
}
