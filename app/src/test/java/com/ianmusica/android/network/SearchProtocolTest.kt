@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.network

import com.google.gson.JsonSyntaxException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * SearchProtocol 单元测试：
 * 1. 默认优先走官方新版签名 Android CGI `DoSearchForQQMusicMobile`（彻底绕开老接口 `search_for_qq_cp` HTTP 500）；
 * 2. 覆盖单曲 / 歌手 / 专辑 / MV / 歌词全部真实桶解析与 `<em>` 高亮标签清洗；
 * 3. 现代签名通道失败时依次走 `do_search_v2` → `search_for_qq_cp` 兜底，全部失败时向外抛出异常供 UI 重试。
 */
class SearchProtocolTest {

    private lateinit var mockApiService: QQMusicApiService
    private lateinit var mockTransport: HttpTransport
    private lateinit var mockParser: QQMusicJsonParser
    private lateinit var searchProtocol: SearchProtocol

    @Before
    fun setup() {
        mockApiService = mockk()
        mockTransport = mockk()
        mockParser = mockk(relaxed = true)
        every { mockTransport.apiService } returns mockApiService
        every { mockParser.buildAndroidCommJson(any(), any(), any()) } returns
            JSONObject("""{"ct":11,"cv":13020508,"v":13020508,"tmeAppID":"qqmusic"}""")
        searchProtocol = SearchProtocol(mockTransport, mockParser)
    }

    private fun stubSignedMusicu(response: JSONObject) {
        coEvery { mockTransport.postSignedMusicu(any()) } returns response
    }

    // ------------------------------------------------------------ 错误处理契约

    @Test
    fun `search 现代与老通道均网络异常时抛出异常不返回 emptyList`() = runTest {
        coEvery { mockTransport.postSignedMusicu(any()) } throws IOException("network error")
        coEvery { mockApiService.search(any(), any(), any(), any(), any()) } throws IOException("legacy 500")

        val thrown = runCatching { searchProtocol.search("test") }.exceptionOrNull()
        assertTrue("应抛出 IOException,实际为 $thrown", thrown is IOException)
    }

    @Test
    fun `search 老接口 HTTP 500 时现代签名通道依然正常返回结果`() = runTest {
        coEvery { mockApiService.search(any(), any(), any(), any(), any()) } throws IOException("HTTP 500")
        stubSignedMusicu(mobileSongResponse())

        val result = searchProtocol.search("周杰伦")

        assertEquals(2, result.size)
        assertEquals("0039MnYb0qxYhV", result[0].id)
        coVerify(exactly = 0) { mockApiService.search(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `search 现代通道异常时自动回退老接口，解析异常仍向上抛出`() = runTest {
        coEvery { mockTransport.postSignedMusicu(any()) } throws IOException("signed down")
        coEvery { mockApiService.search(any(), any(), any(), any(), any()) } throws JsonSyntaxException("bad json")

        val thrown = runCatching { searchProtocol.search("test") }.exceptionOrNull()
        assertTrue("应抛出异常,实际为 $thrown", thrown is Exception)
    }

    @Test
    fun `search CancellationException 被重新抛出`() = runTest {
        coEvery { mockTransport.postSignedMusicu(any()) } throws CancellationException("test cancel")

        val thrown = runCatching { searchProtocol.search("test") }.exceptionOrNull()
        assertTrue("应抛出 CancellationException,实际为 $thrown", thrown is CancellationException)
    }

    @Test
    fun `search 正常空结果返回 emptyList`() = runTest {
        stubSignedMusicu(JSONObject("""{"code":0,"req_0":{"code":0,"data":{"body":{"item_song":[]}}}}"""))
        assertTrue(searchProtocol.search("test").isEmpty())
    }

    // ------------------------------------------------------------ 单曲 / 歌手 / 专辑 / MV / 歌词

    @Test
    fun `search 走 DoSearchForQQMusicMobile 解析单曲并清洗 em 标签`() = runTest {
        val payloadSlot = slot<JSONObject>()
        coEvery { mockTransport.postSignedMusicu(capture(payloadSlot)) } returns mobileSongResponse()

        val result = searchProtocol.search("周杰伦")

        val comm = payloadSlot.captured.getJSONObject("comm")
        assertEquals("11", comm.getString("ct"))
        val param = payloadSlot.captured.getJSONObject("req_0").getJSONObject("param")
        assertEquals(0, param.getInt("search_type"))
        assertEquals(1, param.getInt("highlight"))
        assertEquals(1, param.getInt("grp"))

        assertEquals(2, result.size)
        val song = result[0]
        assertEquals("0039MnYb0qxYhV", song.id)
        assertEquals("晴天", song.title)
        assertEquals("周杰伦", song.artist)
        assertEquals(269, song.interval)
        assertEquals("0025NhlN2yWrP4", song.artistId)
        assertEquals("000MkMni19ClKG", song.albumId)
        assertEquals("HR", song.qualityBadge)
        assertTrue(song.isVip)
        assertTrue(result[1].artist.contains("周杰伦"))
        assertTrue(result[1].artist.contains("五月天 阿信"))
    }

    @Test
    fun `歌手搜索直取原生 singer 桶含真实曲目与专辑数`() = runTest {
        stubSignedMusicu(
            JSONObject(
                """
                {"code":0,"req_0":{"code":0,"data":{"body":{"singer":[
                  {"singerMID":"0025NhlN2yWrP4","singerName":"<em>周杰伦</em>",
                   "singerPic":"http://y.gtimg.cn/music/photo_new/T001R150x150M0000025NhlN2yWrP4_11.jpg",
                   "songNum":1012,"albumNum":43},
                  {"singerMID":"","singerName":"无MID"}
                ]}}}}
                """.trimIndent(),
            ),
        )

        val artists = searchProtocol.searchArtists("周杰伦")

        assertEquals(1, artists.size)
        assertEquals("0025NhlN2yWrP4", artists[0].id)
        assertEquals("周杰伦", artists[0].name)
        assertEquals(1012, artists[0].songCount)
        assertEquals(43, artists[0].albumCount)
        assertTrue(artists[0].coverUrl.startsWith("https://"))
    }

    @Test
    fun `专辑搜索直取原生 item_album 桶并过滤空 mid`() = runTest {
        stubSignedMusicu(
            JSONObject(
                """
                {"code":0,"req_0":{"code":0,"data":{"body":{"item_album":[
                  {"albummid":"0041WVfh2vtlJE","name":"太阳之子",
                   "pic":"http://y.gtimg.cn/music/photo_new/T002R180x180M0000041WVfh2vtlJE_1.jpg",
                   "publish_date":"2026-03-25",
                   "singer_list":[{"mid":"0025NhlN2yWrP4","name":"周杰伦"}]},
                  {"albummid":"","name":"无 mid"}
                ]}}}}
                """.trimIndent(),
            ),
        )

        val albums = searchProtocol.searchAlbums("周杰伦")

        assertEquals(1, albums.size)
        assertEquals("0041WVfh2vtlJE", albums[0].id)
        assertEquals("太阳之子", albums[0].name)
        assertEquals("周杰伦", albums[0].artist)
        assertEquals("0025NhlN2yWrP4", albums[0].artistId)
        assertEquals("2026-03-25", albums[0].date)
    }

    @Test
    fun `MV 搜索与歌词搜索正常解析真实桶`() = runTest {
        stubSignedMusicu(
            JSONObject(
                """
                {"code":0,"req_0":{"code":0,"data":{"body":{"item_mv":[
                  {"vid":"w0026q7f01a","mvname":"<em>晴天</em>","singername":"周杰伦",
                   "pic":"http://y.gtimg.cn/music/photo_new/T015R640x360M10300061J2t0b0PPW.jpg",
                   "duration":317,"play_count":120674195,"publish_date":"2003-07-29"}
                ]}}}}
                """.trimIndent(),
            ),
        )
        val mvs = searchProtocol.searchMvPreviews("晴天")
        assertEquals(1, mvs.size)
        assertEquals("w0026q7f01a", mvs[0].vid)
        assertEquals("晴天", mvs[0].title)
        assertEquals(317, mvs[0].durationSeconds)

        stubSignedMusicu(
            JSONObject(
                """
                {"code":0,"req_0":{"code":0,"data":{"body":{"item_song":[
                  {"mid":"0039MnYb0qxYhV","id":97773,"name":"晴天","interval":269,
                   "singer":[{"mid":"0025NhlN2yWrP4","name":"周杰伦"}],
                   "album":{"mid":"000MkMni19ClKG","name":"叶惠美"},
                   "content":"<em>故事的小黄花</em>\\n从出生那年就飘着"}
                ]}}}}
                """.trimIndent(),
            ),
        )
        val lyrics = searchProtocol.searchLyricMatches("故事的小黄花")
        assertEquals(1, lyrics.size)
        assertEquals("0039MnYb0qxYhV", lyrics[0].song.id)
        assertTrue(lyrics[0].lyricSnippet.contains("故事的小黄花"))
        assertTrue(!lyrics[0].lyricSnippet.contains("<em>"))
    }

    private fun mobileSongResponse() = JSONObject(
        """
        {"code":0,"req_0":{"code":0,"data":{"body":{"item_song":[
          {"mid":"0039MnYb0qxYhV","id":97773,"name":"<em>晴天</em>","interval":269,
           "singer":[{"mid":"0025NhlN2yWrP4","name":"<em>周杰伦</em>"}],
           "album":{"mid":"000MkMni19ClKG","name":"叶惠美"},
           "pay":{"pay_play":1},
           "file":{"media_mid":"0039MnYb0qxYhV","size_hires":45000000}},
          {"mid":"004Z8Ihr0JIu5s","id":237773,"name":"说好不哭","interval":222,
           "singer":[{"mid":"0025NhlN2yWrP4","name":"周杰伦"},{"mid":"001BLpXF2DyJe2","name":"五月天 阿信"}],
           "album":{"mid":"002gBTVk4JEE2T","name":"说好不哭"}}
        ]}}}}
        """.trimIndent(),
    )
}
