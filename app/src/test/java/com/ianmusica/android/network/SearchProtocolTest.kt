@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.network

import com.google.gson.JsonSyntaxException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * SearchProtocol 单元测试。
 *
 * 两件事：
 * 1. 错误处理契约 —— 网络异常 / JSON 解析失败 / 协程取消都不应被吞掉成 emptyList，
 *    仅当 API 正常返回空结果时才返回 emptyList。
 * 2. 端点契约 —— `client_search_cp` 已被腾讯关停（任何 `t` 都返回 HTTP 500），
 *    现在统一走 `search_for_qq_cp`；歌手搜索不再有独立区段，
 *    改为从单曲结果的 `singer[]` 聚合去重。这里用实测抓到的报文形状钉住这段逻辑。
 */
class SearchProtocolTest {

    private lateinit var mockApiService: QQMusicApiService
    private lateinit var mockTransport: HttpTransport
    private lateinit var searchProtocol: SearchProtocol

    @Before
    fun setup() {
        mockApiService = mockk()
        mockTransport = mockk()
        every { mockTransport.apiService } returns mockApiService
        searchProtocol = SearchProtocol(mockTransport, mockk(relaxed = true))
    }

    /** 5 参形式的打桩（type 默认 null = 不传 t）。 */
    private fun stubSearch(response: QQMusicSearchResponse) {
        coEvery { mockApiService.search(any(), any(), any(), any(), any()) } returns response
    }

    // ------------------------------------------------------------ 错误处理契约

    @Test
    fun `search 网络异常时抛出异常不返回 emptyList`() = runTest {
        coEvery { mockApiService.search(any(), any(), any(), any(), any()) } throws
            IOException("network error")

        val thrown = runCatching { searchProtocol.search("test") }.exceptionOrNull()
        assertTrue("应抛出 IOException,实际为 $thrown", thrown is IOException)
    }

    @Test
    fun `search JSON 解析失败时抛出异常`() = runTest {
        coEvery { mockApiService.search(any(), any(), any(), any(), any()) } throws
            JsonSyntaxException("bad json")

        val thrown = runCatching { searchProtocol.search("test") }.exceptionOrNull()
        assertTrue("应抛出 JsonSyntaxException,实际为 $thrown", thrown is JsonSyntaxException)
    }

    @Test
    fun `search CancellationException 被重新抛出`() = runTest {
        coEvery { mockApiService.search(any(), any(), any(), any(), any()) } throws
            CancellationException("test cancel")

        val thrown = runCatching { searchProtocol.search("test") }.exceptionOrNull()
        assertTrue("应抛出 CancellationException,实际为 $thrown", thrown is CancellationException)
    }

    @Test
    fun `search 正常空结果返回 emptyList`() = runTest {
        stubSearch(QQMusicSearchResponse(code = 0, data = null))
        assertTrue("data 为 null 时应返回 emptyList", searchProtocol.search("test").isEmpty())

        stubSearch(QQMusicSearchResponse(code = 0, data = SearchData(song = SongList(list = emptyList()))))
        assertTrue("list 为空时应返回 emptyList", searchProtocol.search("test").isEmpty())

        stubSearch(QQMusicSearchResponse(code = 0, data = SearchData(song = SongList(list = null))))
        assertTrue("list 为 null 时应返回 emptyList", searchProtocol.search("test").isEmpty())
    }

    // ------------------------------------------------------------ 单曲映射

    @Test
    fun `search 正常有结果时返回 domain 模型列表`() = runTest {
        stubSearch(songResponse())

        val result = searchProtocol.search("周杰伦")

        assertEquals(2, result.size)
        val song = result[0]
        assertEquals("0039MnYb0qxYhV", song.id)
        assertEquals("晴天", song.title)
        assertEquals("周杰伦", song.artist)
        assertEquals(269, song.interval)
        // 歌手/专辑 mid 要带出来，歌手页、专辑页、电台都依赖它
        assertEquals("0025NhlN2yWrP4", song.artistId)
        assertEquals("000MkMni19ClKG", song.albumId)
    }

    @Test
    fun `多位歌手用顿号连接`() = runTest {
        stubSearch(songResponse())

        val second = searchProtocol.search("周杰伦")[1]

        assertTrue("实际: ${second.artist}", second.artist.contains("周杰伦"))
        assertTrue("实际: ${second.artist}", second.artist.contains("五月天 阿信"))
    }

    // ------------------------------------------------------------ 歌手聚合

    @Test
    fun `歌手搜索从单曲结果聚合去重`() = runTest {
        stubSearch(songResponse())

        val artists = searchProtocol.searchArtists("周杰伦")

        // 周杰伦在两首歌里都出现，应只保留一条
        assertEquals(2, artists.size)
        assertEquals("0025NhlN2yWrP4", artists[0].id)
        assertEquals("周杰伦", artists[0].name)
        assertEquals("001BLpXF2DyJe2", artists[1].id)
        assertEquals("五月天 阿信", artists[1].name)
        // 头像按 singer mid 拼，歌手页/列表直接用
        assertTrue(artists[0].coverUrl.contains("0025NhlN2yWrP4"))
    }

    @Test
    fun `歌手搜索结果里 mid 为空的条目被丢弃`() = runTest {
        stubSearch(
            QQMusicSearchResponse(
                code = 0,
                data = SearchData(
                    song = SongList(
                        list = listOf(
                            QQSong(
                                songname = "x",
                                songmid = "s1",
                                singer = listOf(
                                    QQSinger(name = "无名", mid = ""),
                                    QQSinger(name = "有名", mid = "mid1")
                                )
                            )
                        )
                    )
                )
            )
        )

        val artists = searchProtocol.searchArtists("x")

        assertEquals(1, artists.size)
        assertEquals("mid1", artists[0].id)
    }

    // ------------------------------------------------------------ 专辑映射

    @Test
    fun `专辑搜索映射 PascalCase 字段`() = runTest {
        stubSearch(
            QQMusicSearchResponse(
                code = 0,
                data = SearchData(
                    album = SearchAlbumList(
                        list = listOf(
                            QQSearchAlbum(
                                albumMidUpper = "0041WVfh2vtlJE",
                                albumNameUpper = "太阳之子",
                                singerNameUpper = "周杰伦",
                                singerMidUpper = "0025NhlN2yWrP4",
                                publicTimeUpper = "2026-03-25"
                            )
                        )
                    )
                )
            )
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
    fun `专辑搜索结果里 mid 为空的条目被丢弃`() = runTest {
        stubSearch(
            QQMusicSearchResponse(
                code = 0,
                data = SearchData(
                    album = SearchAlbumList(
                        list = listOf(
                            QQSearchAlbum(albumMidUpper = "", albumNameUpper = "无 mid"),
                            QQSearchAlbum(albumMidUpper = "am1", albumNameUpper = "有 mid")
                        )
                    )
                )
            )
        )

        val albums = searchProtocol.searchAlbums("q")

        assertEquals(1, albums.size)
        assertEquals("am1", albums[0].id)
    }

    // ------------------------------------------------------------ 端点契约

    @Test
    fun `单曲与歌手搜索不传 t 专辑搜索传 8`() = runTest {
        stubSearch(songResponse())

        searchProtocol.search("q")
        searchProtocol.searchArtists("q")
        searchProtocol.searchAlbums("q")

        // 单曲、歌手聚合都不带 t（避免触发已关停的分支）
        coVerify(atLeast = 2) { mockApiService.search("q", any(), any(), any(), null) }
        // 只有专辑带 t=8
        coVerify(exactly = 1) { mockApiService.search("q", any(), any(), any(), 8) }
    }

    /** 实测报文：`search_for_qq_cp` 的单曲区段。 */
    private fun songResponse() = QQMusicSearchResponse(
        code = 0,
        data = SearchData(
            song = SongList(
                list = listOf(
                    QQSong(
                        songname = "晴天",
                        songmid = "0039MnYb0qxYhV",
                        albummid = "000MkMni19ClKG",
                        interval = 269,
                        singer = listOf(QQSinger(name = "周杰伦", mid = "0025NhlN2yWrP4"))
                    ),
                    QQSong(
                        songname = "说好不哭",
                        songmid = "004Z8Ihr0JIu5s",
                        singer = listOf(
                            QQSinger(name = "周杰伦", mid = "0025NhlN2yWrP4"),
                            QQSinger(name = "五月天 阿信", mid = "001BLpXF2DyJe2")
                        )
                    )
                )
            )
        )
    )
}
