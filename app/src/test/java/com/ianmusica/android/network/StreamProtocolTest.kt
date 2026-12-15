package com.ianmusica.android.network

import com.ianmusica.android.data.AppPreferences
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * StreamProtocol 单元测试。
 *
 * 验证错误处理契约:
 * - CancellationException 必须被重新抛出,保证 withTimeout 等协程取消机制生效
 * - 网络异常 (IOException) 保持现有行为,返回 null url 的 StreamResult
 * - 正常请求返回有效 StreamResult
 *
 * 注意：用 runBlocking 而非 runTest，因为 StreamProtocol 内部使用 withContext(Dispatchers.IO)，
 * runTest 的虚拟时间与真实 IO dispatcher 交互可能导致时序问题。
 */
class StreamProtocolTest {

    private lateinit var mockApiService: QQMusicApiService
    private lateinit var mockTransport: HttpTransport
    private lateinit var mockAppPreferences: AppPreferences
    private lateinit var mockJsonParser: QQMusicJsonParser
    private lateinit var mockLinkResolver: QqMusicLinkResolver
    private lateinit var streamProtocol: StreamProtocol

    @Before
    fun setup() {
        mockApiService = mockk()
        mockTransport = mockk()
        mockAppPreferences = mockk()
        mockJsonParser = mockk(relaxed = true)
        mockLinkResolver = mockk(relaxed = true)

        every { mockTransport.apiService } returns mockApiService
        every { mockAppPreferences.audioQualityStateFlow } returns MutableStateFlow("lossless")
        every { mockJsonParser.extractUin() } returns "123456"
        every { mockJsonParser.extractAuthst() } returns "fake_authst"
        coEvery { mockLinkResolver.resolve(any(), any()) } returns null

        streamProtocol = StreamProtocol(
            mockTransport,
            mockAppPreferences,
            mockJsonParser,
            mockLinkResolver,
            musicuClient = io.mockk.mockk(relaxed = true),
            outputChannelProbe = com.ianmusica.android.audio.OutputChannelProbe(2),
        )
    }

    @Test
    fun `getStreamUrl CancellationException 被重新抛出`() = runBlocking {
        // 直接让 getVKey 抛出 CancellationException，验证 StreamProtocol 的 catch 顺序正确
        // 若 StreamProtocol 误把 CancellationException 当普通 Exception 吞掉，thrown 会是 null
        coEvery { mockApiService.getPlaySingleSong(any()) } returns
            PlaySingleSongResponse(
                code = 0,
                data = listOf(
                    PlaySingleSongData(
                        id = 100,
                        mid = "song1",
                        type = 0,
                        file = PlaySingleSongFile(mediaMid = "mm1")
                    )
                )
            )
        coEvery { mockApiService.getVKey(any(), any()) } throws CancellationException("test cancel")

        var thrown: Throwable? = null
        try {
            streamProtocol.getStreamUrl("song1")
        } catch (e: CancellationException) {
            thrown = e
        }
        assertNotNull("CancellationException 应被重新抛出", thrown)
        assertTrue("异常应为 CancellationException", thrown is CancellationException)
    }

    @Test
    fun `getStreamUrl 网络异常时返回 null url`() = runBlocking {
        coEvery { mockApiService.getPlaySingleSong(any()) } returns
            PlaySingleSongResponse(
                code = 0,
                data = listOf(
                    PlaySingleSongData(
                        id = 100,
                        mid = "song1",
                        type = 0,
                        file = PlaySingleSongFile(mediaMid = "mm1")
                    )
                )
            )
        coEvery { mockApiService.getVKey(any(), any()) } throws IOException("network error")

        val result = streamProtocol.getStreamUrl("song1")
        assertNull("网络异常时应返回 null url", result.url)
    }

    @Test
    fun `getStreamUrl 正常请求返回有效 StreamResult`() = runBlocking {
        coEvery { mockApiService.getPlaySingleSong(any()) } returns
            PlaySingleSongResponse(
                code = 0,
                data = listOf(
                    PlaySingleSongData(
                        id = 100,
                        mid = "song1",
                        type = 0,
                        file = PlaySingleSongFile(mediaMid = "mm1")
                    )
                )
            )
        coEvery { mockApiService.getVKey(any(), any()) } returns
            MusicuResponse(
                code = 0,
                req0 = MusicuReqResponse(
                    code = 0,
                    data = VkeyData(
                        sip = listOf("https://dl.stream.example.com/"),
                        midurlinfo = listOf(
                            MidUrlInfo(songmid = "song1", purl = "F000mm1.flac", vkey = "vkey123")
                        )
                    )
                )
            )

        val result = streamProtocol.getStreamUrl("song1")
        assertEquals("https://dl.stream.example.com/F000mm1.flac", result.url)
        assertEquals(com.ianmusica.android.domain.AudioQuality.LOSSLESS, result.quality)
    }

    @Test
    fun `未登录时解析接口优先于官方 vkey`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns false
        coEvery { mockLinkResolver.resolve("song1", any()) } returns StreamResult(
            "https://third.example.com/F000mm1.flac",
            com.ianmusica.android.domain.AudioQuality.LOSSLESS,
        )

        val result = streamProtocol.getStreamUrl("song1")

        assertEquals("https://third.example.com/F000mm1.flac", result.url)
        io.mockk.coVerify(exactly = 0) { mockApiService.getPlaySingleSong(any()) }
    }

    @Test
    fun `已登录时官方地址优先于解析接口`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns true
        coEvery { mockLinkResolver.resolve(any(), any()) } returns StreamResult(
            "https://third.example.com/F000mm1.flac",
            com.ianmusica.android.domain.AudioQuality.LOSSLESS,
        )
        coEvery { mockApiService.getPlaySingleSong(any()) } returns
            PlaySingleSongResponse(
                code = 0,
                data = listOf(
                    PlaySingleSongData(
                        id = 100,
                        mid = "song1",
                        type = 0,
                        file = PlaySingleSongFile(mediaMid = "mm1")
                    )
                )
            )
        coEvery { mockApiService.getVKey(any(), any()) } returns
            MusicuResponse(
                code = 0,
                req0 = MusicuReqResponse(
                    code = 0,
                    data = VkeyData(
                        sip = listOf("https://dl.stream.example.com/"),
                        midurlinfo = listOf(
                            MidUrlInfo(songmid = "song1", purl = "F000mm1.flac", vkey = "vkey123")
                        )
                    )
                )
            )

        val result = streamProtocol.getStreamUrl("song1")

        assertEquals("https://dl.stream.example.com/F000mm1.flac", result.url)
        io.mockk.coVerify(exactly = 0) { mockLinkResolver.resolve(any(), any()) }
    }

    @Test
    fun `已登录但官方无地址时走解析兜底`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns true
        coEvery { mockLinkResolver.resolve("song1", any()) } returns StreamResult(
            "https://third.example.com/F000mm1.flac",
            com.ianmusica.android.domain.AudioQuality.LOSSLESS,
        )
        coEvery { mockApiService.getPlaySingleSong(any()) } returns
            PlaySingleSongResponse(
                code = 0,
                data = listOf(
                    PlaySingleSongData(
                        id = 100,
                        mid = "song1",
                        type = 0,
                        file = PlaySingleSongFile(mediaMid = "mm1")
                    )
                )
            )
        coEvery { mockApiService.getVKey(any(), any()) } returns
            MusicuResponse(
                code = 0,
                req0 = MusicuReqResponse(
                    code = 0,
                    data = VkeyData(
                        sip = listOf("https://dl.stream.example.com/"),
                        midurlinfo = listOf(MidUrlInfo(songmid = "song1", purl = "", vkey = ""))
                    )
                )
            )

        val result = streamProtocol.getStreamUrl("song1")

        assertEquals("https://third.example.com/F000mm1.flac", result.url)
    }

    @Test
    fun `未登录且解析失败时回落官方 vkey`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns false
        coEvery { mockLinkResolver.resolve(any(), any()) } returns null
        coEvery { mockApiService.getPlaySingleSong(any()) } returns
            PlaySingleSongResponse(
                code = 0,
                data = listOf(
                    PlaySingleSongData(
                        id = 100,
                        mid = "song1",
                        type = 0,
                        file = PlaySingleSongFile(mediaMid = "mm1")
                    )
                )
            )
        coEvery { mockApiService.getVKey(any(), any()) } returns
            MusicuResponse(
                code = 0,
                req0 = MusicuReqResponse(
                    code = 0,
                    data = VkeyData(
                        sip = listOf("https://dl.stream.example.com/"),
                        midurlinfo = listOf(
                            MidUrlInfo(songmid = "song1", purl = "F000mm1.flac", vkey = "vkey123")
                        )
                    )
                )
            )

        val result = streamProtocol.getStreamUrl("song1")

        assertEquals("https://dl.stream.example.com/F000mm1.flac", result.url)
    }

    @Test
    fun `已登录但确认非 VIP 时优先直走第三方解析避免多轮官方空跑`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns true
        streamProtocol.isAccountVipHint = false
        coEvery { mockLinkResolver.resolve("song1", any()) } returns StreamResult(
            "https://third.example.com/F000mm1.flac",
            com.ianmusica.android.domain.AudioQuality.LOSSLESS,
        )

        val result = streamProtocol.getStreamUrl("song1")

        assertEquals("https://third.example.com/F000mm1.flac", result.url)
        io.mockk.coVerify(exactly = 0) { mockApiService.getPlaySingleSong(any()) }
        io.mockk.coVerify(exactly = 0) { mockApiService.getVKey(any(), any()) }
    }
}
