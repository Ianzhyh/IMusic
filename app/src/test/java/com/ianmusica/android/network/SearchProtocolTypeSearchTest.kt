package com.ianmusica.android.network

import com.ianmusica.android.domain.SearchPage
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * SearchProtocol 的 **CGI 类型搜索**（歌单 / 用户）单元测试。
 *
 * 钉住四类契约：
 * 1. 报文构造 —— `req_0` 必须是
 *    `music.search.SearchCgiService.DoSearchForQQMusicMobile`，参数名是 `page_num` / `searchid` /
 *    `search_type` / `num_per_page`，`page_num` 从 **1** 开始（老接口 `search_for_qq_cp` 没有这些语义）。
 * 2. 响应解析 —— 歌单桶（`item_songlist` / `songlist`）与用户桶（`item_user` / `user`）都要认，
 *    字段名走多别名兜底，产出的 domain 模型复用现有 `PlaylistPreview`。
 * 3. 翻页游标 —— `searchid` 与 `nextpage` 必须回传；`nextpage == -1` 判定为「没有下一页」，
 *    并且**服务端显式 -1 优先于「满页即还有」的推断**。
 * 4. 健壮性 —— 空响应 / 空壳 `req_0` / 传输异常都不能崩，返回空页并保留 `searchId` 便于重试。
 */
class SearchProtocolTypeSearchTest {

    private lateinit var mockTransport: HttpTransport
    private lateinit var mockParser: QQMusicJsonParser
    private lateinit var protocol: SearchProtocol

    @Before
    fun setup() {
        mockTransport = mockk()
        mockParser = mockk()
        // comm 只要求是合法 JSONObject；用真实对象，避免 relaxed mock 里出现非 JSON 值
        every { mockParser.buildCommJson(any(), any(), any(), any()) } returns
            JSONObject("""{"ct":24,"cv":4747474,"format":"json"}""")
        protocol = SearchProtocol(mockTransport, mockParser)
    }

    // ------------------------------------------------------------ 报文构造 / 分页参数

    @Test
    fun `歌单搜索报文走 DoSearchForQQMusicMobile 且 page_num 从 1 开始`() = runTest {
        val payloadSlot = slot<JSONObject>()
        coEvery { mockTransport.postSignedMusicu(capture(payloadSlot)) } returns
            typeSearchResponse(
                items = "[]",
                bucket = "item_songlist",
                nextPage = -1,
            )

        protocol.searchPlaylists("晴天", page = 1, num = 10)

        val req = payloadSlot.captured.getJSONObject("req_0")
        assertEquals("music.search.SearchCgiService", req.getString("module"))
        assertEquals("DoSearchForQQMusicMobile", req.getString("method"))
        val param = req.getJSONObject("param")
        assertEquals("page_num 必须从 1 开始", 1, param.getInt("page_num"))
        assertEquals("search_type=3 表示歌单", 3, param.getInt("search_type"))
        assertEquals(10, param.getInt("num_per_page"))
        assertEquals("晴天", param.getString("query"))
        // 翻页游标与筛选器容器都要带上，否则服务端会退化成综合搜索
        assertTrue("searchid 必须下发", param.getString("searchid").isNotBlank())
        assertTrue("selectors 必须是对象", param.optJSONObject("selectors") != null)
        assertTrue("vec_selectors 必须是数组", param.optJSONArray("vec_selectors") != null)
    }

    @Test
    fun `用户搜索透传 search_type 8 与调用方传入的 searchid 和页码`() = runTest {
        val payloadSlot = slot<JSONObject>()
        coEvery { mockTransport.postSignedMusicu(capture(payloadSlot)) } returns
            typeSearchResponse(items = "[]", bucket = "item_user", nextPage = -1)

        protocol.searchUsers("周杰伦", page = 3, num = 20, searchId = "1234567890")

        val param = payloadSlot.captured.getJSONObject("req_0").getJSONObject("param")
        assertEquals(8, param.getInt("search_type"))
        assertEquals("页码必须原样透传", 3, param.getInt("page_num"))
        assertEquals(20, param.getInt("num_per_page"))
        assertEquals("searchid 必须复用上游会话", "1234567890", param.getString("searchid"))
    }

    @Test
    fun `页码小于 1 时被夹到 1 且每页条数被夹到上限`() = runTest {
        val payloadSlot = slot<JSONObject>()
        coEvery { mockTransport.postSignedMusicu(capture(payloadSlot)) } returns
            typeSearchResponse(items = "[]", bucket = "item_songlist", nextPage = -1)

        protocol.searchPlaylists("x", page = 0, num = 999)

        val param = payloadSlot.captured.getJSONObject("req_0").getJSONObject("param")
        assertEquals(1, param.getInt("page_num"))
        assertEquals("每页条数要夹到 60", 60, param.getInt("num_per_page"))
    }

    // ------------------------------------------------------------ 歌单解析

    @Test
    fun `歌单搜索解析 item_songlist 桶为 PlaylistPreview`() = runTest {
        coEvery { mockTransport.postSignedMusicu(any()) } returns typeSearchResponse(
            bucket = "item_songlist",
            nextPage = 2,
            total = 87,
            items = """
                [
                  {"dissid":"7011264340","dissname":"华语 · 晴天回忆","picurl":"https://qpic.y.qq.com/music_cover/abc/300",
                   "listennum":"12345678","nickname":"音乐小助手"},
                  {"id":"7123456789","title":"周杰伦全曲","cover":"http://y.gtimg.cn/music/photo_new/T002R300x300M000xyz.jpg",
                   "play_cnt":520,"dirtype":1}
                ]
            """.trimIndent(),
        )

        val result = protocol.searchPlaylists("晴天")

        assertEquals(2, result.items.size)
        val first = result.items[0]
        assertEquals("7011264340", first.id)
        assertEquals("华语 · 晴天回忆", first.title)
        assertEquals(12_345_678L, first.playCount)
        // qpic 路径严禁改尺寸数字（会 404），只做 http→https 规范化
        assertTrue("实际: ${first.coverUrl}", first.coverUrl.startsWith("https://qpic.y.qq.com/"))
        assertTrue("实际: ${first.coverUrl}", first.coverUrl.endsWith("/300"))

        val second = result.items[1]
        assertEquals("7123456789", second.id)
        assertEquals("周杰伦全曲", second.title)
        assertEquals(520L, second.playCount)
        // gtimg 走白名单升档：只允许 300/500/800 三挡，请求的 600 会被夹到 500
        assertTrue("实际: ${second.coverUrl}", second.coverUrl.contains("R500x500"))

        assertEquals(87, result.total)
        assertEquals(2, result.nextPage)
        assertTrue(result.hasNext)
    }

    @Test
    fun `歌单搜索兼容 songlist 别名与 list 包壳两种桶形态`() = runTest {
        coEvery { mockTransport.postSignedMusicu(any()) } returns JSONObject(
            """
            {
              "code": 0,
              "req_0": {
                "code": 0,
                "data": {
                  "meta": {"searchid": "555", "nextpage": -1, "sum": 1},
                  "body": {
                    "songlist": {
                      "list": [
                        {"tid": 9001, "name": "老网关形态歌单", "logo": "", "access_num": 30}
                      ]
                    }
                  }
                }
              }
            }
            """.trimIndent(),
        )

        val result = protocol.searchPlaylists("q")

        assertEquals(1, result.items.size)
        assertEquals("9001", result.items[0].id)
        assertEquals("老网关形态歌单", result.items[0].title)
        assertEquals(30L, result.items[0].playCount)
        assertEquals("555", result.searchId)
    }

    @Test
    fun `歌单条目缺 id 或标题时被丢弃`() = runTest {
        coEvery { mockTransport.postSignedMusicu(any()) } returns typeSearchResponse(
            bucket = "item_songlist",
            nextPage = -1,
            items = """
                [
                  {"dissname":"没有 id"},
                  {"dissid":"8001"},
                  {"dissid":"8002","dissname":"正常歌单"}
                ]
            """.trimIndent(),
        )

        val result = protocol.searchPlaylists("q")

        assertEquals(1, result.items.size)
        assertEquals("8002", result.items[0].id)
    }

    // ------------------------------------------------------------ 用户解析

    @Test
    fun `用户搜索解析 item_user 桶为 SearchUserPreview`() = runTest {
        coEvery { mockTransport.postSignedMusicu(any()) } returns typeSearchResponse(
            bucket = "item_user",
            nextPage = -1,
            total = 3,
            items = """
                [
                  {"uin":"1234567","enc_uin":"ENC_ABC","nick":"听歌的杰迷","head_url":"https://y.gtimg.cn/music/photo_new/T001R150x150M000u1.jpg",
                   "fans_num":"9999","signature":"只听周杰伦"},
                  {"encuin":"ENC_ONLY","nickname":"只有加密uin的","head_pic":"","fan_num":0}
                ]
            """.trimIndent(),
        )

        val result = protocol.searchUsers("周杰伦")

        assertEquals(2, result.items.size)
        val first = result.items[0]
        assertEquals("1234567", first.id)
        assertEquals("听歌的杰迷", first.name)
        assertEquals(9_999L, first.fansCount)
        assertEquals("只听周杰伦", first.signature)
        // 用户头像同样是 gtimg 白名单升档
        assertTrue("实际: ${first.coverUrl}", first.coverUrl.contains("R500x500"))

        val second = result.items[1]
        assertEquals("ENC_ONLY", second.id)
        assertEquals("只有加密uin的", second.name)
        // 用户条目可显式转成歌手卡片模型，ID 语义不被篡改
        assertEquals("ENC_ONLY", second.toArtistPreview().id)
    }

    // ------------------------------------------------------------ 翻页游标

    @Test
    fun `nextpage 为 -1 时判定没有下一页`() = runTest {
        coEvery { mockTransport.postSignedMusicu(any()) } returns typeSearchResponse(
            bucket = "item_songlist",
            nextPage = -1,
            items = playlistItems(count = 10),
        )

        val result = protocol.searchPlaylists("q", num = 10)

        assertEquals("满页也要相信服务端的 -1", 10, result.items.size)
        assertEquals(-1, result.nextPage)
        assertFalse("nextpage=-1 表示到底", result.hasNext)
    }

    @Test
    fun `searchid 与 nextpage 回传给调用方以便连续翻页`() = runTest {
        val payloadSlot = slot<JSONObject>()
        coEvery { mockTransport.postSignedMusicu(capture(payloadSlot)) } returns typeSearchResponse(
            bucket = "item_songlist",
            nextPage = 5,
            items = "[]",
            searchId = "SID_FROM_SERVER",
        )

        val first = protocol.searchPlaylists("q", page = 4)

        assertEquals("SID_FROM_SERVER", first.searchId)
        assertEquals(5, first.nextPage)
        assertTrue(first.hasNext)

        // 用回传的游标翻下一页
        protocol.searchPlaylists("q", page = first.nextPage, searchId = first.searchId)

        val second = payloadSlot.captured.getJSONObject("req_0").getJSONObject("param")
        assertEquals("下一页必须用服务端给的 page", 5, second.getInt("page_num"))
        assertEquals("下一页必须复用同一 searchid", "SID_FROM_SERVER", second.getString("searchid"))
    }

    @Test
    fun `服务端没给 nextpage 时按满页推断还有下一页`() = runTest {
        coEvery { mockTransport.postSignedMusicu(any()) } returns JSONObject(
            """
            {"code":0,"req_0":{"code":0,"data":{"meta":{"searchid":"9","sum":40},
             "body":{"item_user":${userItems(count = 10)}}}}}
            """.trimIndent(),
        )

        val result = protocol.searchUsers("q", page = 1, num = 10)

        assertEquals(10, result.items.size)
        assertEquals("满页且无 nextpage → 推断下一页为 2", 2, result.nextPage)
        assertTrue(result.hasNext)
    }

    // ------------------------------------------------------------ 健壮性

    @Test
    fun `空响应不崩溃且返回空页`() = runTest {
        coEvery { mockTransport.postSignedMusicu(any()) } returns JSONObject()

        val playlists = protocol.searchPlaylists("q")
        assertTrue(playlists.items.isEmpty())
        assertFalse(playlists.hasNext)
        assertTrue("空响应也要带一个会话 ID 便于重试", playlists.searchId.isNotBlank())

        val users = protocol.searchUsers("q")
        assertTrue(users.items.isEmpty())
        assertFalse(users.hasNext)
    }

    @Test
    fun `req_0 为空壳或业务码非零时返回空页不抛异常`() = runTest {
        coEvery { mockTransport.postSignedMusicu(any()) } returns
            JSONObject("""{"code":0,"req_0":{"code":0}}""")
        assertTrue(protocol.searchPlaylists("q").items.isEmpty())

        coEvery { mockTransport.postSignedMusicu(any()) } returns
            JSONObject("""{"code":0,"req_0":{"code":-1901,"data":{}}}""")
        val failed = protocol.searchUsers("q", searchId = "KEEP_ME")
        assertTrue(failed.items.isEmpty())
        assertEquals("失败时保留会话 ID", "KEEP_ME", failed.searchId)
    }

    @Test
    fun `传输异常被吞成空页而不是让调用方崩溃`() = runTest {
        coEvery { mockTransport.postSignedMusicu(any()) } throws java.io.IOException("network down")

        val result = protocol.searchPlaylists("q", page = 2)

        assertTrue(result.items.isEmpty())
        assertEquals("失败页也要回显页码", 2, result.page)
        assertFalse(result.hasNext)
    }

    @Test
    fun `空关键词不发请求直接返回空页`() = runTest {
        val result = protocol.searchPlaylists("   ")

        assertTrue(result.items.isEmpty())
        coVerify(exactly = 0) { mockTransport.postSignedMusicu(any()) }
    }

    @Test
    fun `单曲与专辑搜索优先走现代签名通道并在异常时回退 search_for_qq_cp`() = runTest {
        val api = mockk<QQMusicApiService>()
        every { mockTransport.apiService } returns api
        coEvery { mockTransport.postSignedMusicu(any()) } throws java.io.IOException("signed down")
        coEvery { api.search(any(), any(), any(), any(), any()) } returns
            QQMusicSearchResponse(code = 0, data = null)

        assertTrue(protocol.search("q").isEmpty())
        assertTrue(protocol.searchAlbums("q").isEmpty())
        coVerify(atLeast = 2) { mockTransport.postSignedMusicu(any()) }
        coVerify(exactly = 1) { api.search("q", any(), any(), any(), 8) }
    }

    // ------------------------------------------------------------ 测试夹具

    /** 构造 `DoSearchForQQMusicMobile` 的响应骨架。 */
    private fun typeSearchResponse(
        items: String,
        bucket: String,
        nextPage: Int,
        total: Int = 0,
        searchId: String = "TEST_SEARCH_ID",
    ): JSONObject = JSONObject(
        """
        {
          "code": 0,
          "req_0": {
            "code": 0,
            "data": {
              "meta": {"searchid": "$searchId", "nextpage": $nextPage, "perpage": 10, "sum": $total},
              "body": {"$bucket": $items}
            }
          }
        }
        """.trimIndent(),
    )

    private fun playlistItems(count: Int): String = (1..count).joinToString(
        prefix = "[",
        postfix = "]",
    ) { index -> """{"dissid":"P$index","dissname":"歌单$index","picurl":"","listennum":$index}""" }

    private fun userItems(count: Int): String = (1..count).joinToString(
        prefix = "[",
        postfix = "]",
    ) { index -> """{"uin":"U$index","nick":"用户$index","head_url":"","fans_num":$index}""" }

    /** 断言空页语义（避免各处重复写三个 assert）。 */
    private fun assertEmptyPage(page: SearchPage<*>) {
        assertTrue(page.items.isEmpty())
        assertFalse(page.hasNext)
        assertNull(page.items.firstOrNull())
    }
}
