package com.ianmusica.android.network

import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.AudioQuality
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        coEvery { mockLinkResolver.resolveWithHints(any(), any(), any(), any(), any(), any(), any()) } returns null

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
                        sip = listOf("https://dl.stream.qqmusic.qq.com/"),
                        midurlinfo = listOf(
                            MidUrlInfo(songmid = "song1", purl = "F000mm1.flac", vkey = "vkey123")
                        )
                    )
                )
            )

        val result = streamProtocol.getStreamUrl("song1")
        assertEquals("https://dl.stream.qqmusic.qq.com/F000mm1.flac", result.url)
        assertEquals(com.ianmusica.android.domain.AudioQuality.LOSSLESS, result.quality)
    }

    @Test
    fun `未登录时解析接口优先于官方 vkey`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns false
        coEvery { mockLinkResolver.resolveWithHints("song1", any(), any(), any(), any()) } returns StreamResult(
            "https://ws.stream.qqmusic.qq.com/F000mm1.flac",
            com.ianmusica.android.domain.AudioQuality.LOSSLESS,
        )

        val result = streamProtocol.getStreamUrl("song1")

        assertEquals("https://ws.stream.qqmusic.qq.com/F000mm1.flac", result.url)
        io.mockk.coVerify(exactly = 0) { mockApiService.getPlaySingleSong(any()) }
    }

    @Test
    fun `已登录时官方地址优先于解析接口`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns true
        coEvery { mockLinkResolver.resolveWithHints(any(), any(), any(), any(), any()) } returns StreamResult(
            "https://ws.stream.qqmusic.qq.com/F000mm1.flac",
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
                        sip = listOf("https://dl.stream.qqmusic.qq.com/"),
                        midurlinfo = listOf(
                            MidUrlInfo(songmid = "song1", purl = "F000mm1.flac", vkey = "vkey123")
                        )
                    )
                )
            )

        val result = streamProtocol.getStreamUrl("song1")

        assertEquals("https://dl.stream.qqmusic.qq.com/F000mm1.flac", result.url)
        io.mockk.coVerify(exactly = 0) { mockLinkResolver.resolveWithHints(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `已登录但官方无地址时走解析兜底`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns true
        coEvery { mockLinkResolver.resolveWithHints("song1", any(), any(), any(), any()) } returns StreamResult(
            "https://ws.stream.qqmusic.qq.com/F000mm1.flac",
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
                        sip = listOf("https://dl.stream.qqmusic.qq.com/"),
                        midurlinfo = listOf(MidUrlInfo(songmid = "song1", purl = "", vkey = ""))
                    )
                )
            )

        val result = streamProtocol.getStreamUrl("song1")

        assertEquals("https://ws.stream.qqmusic.qq.com/F000mm1.flac", result.url)
    }

    @Test
    fun `未登录且解析失败时回落官方 vkey`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns false
        coEvery { mockLinkResolver.resolveWithHints(any(), any(), any(), any(), any(), any(), any()) } returns null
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
                        sip = listOf("https://dl.stream.qqmusic.qq.com/"),
                        midurlinfo = listOf(
                            MidUrlInfo(songmid = "song1", purl = "F000mm1.flac", vkey = "vkey123")
                        )
                    )
                )
            )

        val result = streamProtocol.getStreamUrl("song1")

        assertEquals("https://dl.stream.qqmusic.qq.com/F000mm1.flac", result.url)
    }

    @Test
    fun `已登录但确认非 VIP 时优先直走第三方解析避免多轮官方空跑`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns true
        streamProtocol.isAccountVipHint = false
        coEvery { mockLinkResolver.resolveWithHints("song1", any(), any(), any(), any()) } returns StreamResult(
            "https://ws.stream.qqmusic.qq.com/F005mm1.flac",
            com.ianmusica.android.domain.AudioQuality.LOSSLESS,
        )

        val result = streamProtocol.getStreamUrl("song1")

        assertEquals("https://ws.stream.qqmusic.qq.com/F005mm1.flac", result.url)
        io.mockk.coVerify(exactly = 0) { mockApiService.getPlaySingleSong(any()) }
        io.mockk.coVerify(exactly = 0) { mockApiService.getVKey(any(), any()) }
    }

    @Test
    fun `游客官方仍出有效完整流时立即采用，不被第三方的短试听干扰`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns false
        coEvery { mockLinkResolver.resolveWithHints(any(), any(), any(), any(), any()) } returns StreamResult(
            url = null, quality = AudioQuality.LOSSLESS, trialRejected = true, source = StreamSource.NONE,
        )
        coEvery { mockApiService.getPlaySingleSong(any()) } returns PlaySingleSongResponse(
            code = 0,
            data = listOf(PlaySingleSongData(id = 100, mid = "song1", type = 0, file = PlaySingleSongFile(mediaMid = "mm1"))),
        )
        coEvery { mockApiService.getVKey(any(), any()) } returns MusicuResponse(
            code = 0,
            req0 = MusicuReqResponse(code = 0, data = VkeyData(
                sip = listOf("https://dl.stream.qqmusic.qq.com/"),
                midurlinfo = listOf(MidUrlInfo(songmid = "song1", purl = "F000mm1.flac", vkey = "vkey123")),
            )),
        )

        val result = streamProtocol.getStreamUrl("song1")

        assertEquals("https://dl.stream.qqmusic.qq.com/F000mm1.flac", result.url)
        assertEquals(AudioQuality.LOSSLESS, result.quality)
        assertFalse(result.trialRejected)
        assertEquals(StreamSource.OFFICIAL, result.source)
    }

    @Test
    fun `游客官方只出试听标记或试听文件时拒绝，不把短片段当整曲返回`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns false
        coEvery { mockApiService.getPlaySingleSong(any()) } returns PlaySingleSongResponse(
            code = 0,
            data = listOf(PlaySingleSongData(id = 100, mid = "song1", type = 0, file = PlaySingleSongFile(mediaMid = "mm1"))),
        )
        coEvery { mockApiService.getVKey(any(), any()) } returns MusicuResponse(
            code = 0,
            req0 = MusicuReqResponse(code = 0, data = VkeyData(
                sip = listOf("https://dl.stream.qqmusic.qq.com/"),
                midurlinfo = listOf(
                    MidUrlInfo(songmid = "song1", purl = "O802mm1.ogg", vkey = "trial"),
                    MidUrlInfo(songmid = "song1", purl = "RS0200mm1.flac", vkey = "trial"),
                    MidUrlInfo(songmid = "song1", purl = "M800mm1.mp3", vkey = "trial", isTrial = true),
                ),
            )),
        )

        val result = streamProtocol.getStreamUrl("song1", maxQualityOverride = AudioQuality.VERY_HIGH)

        assertNull(result.url)
        assertTrue(result.trialRejected)
    }

    @Test
    fun `游客本地官方取链仍优先尝试用户默认档，不因新增后备而降级偏好`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns false
        coEvery { mockApiService.getPlaySingleSong(any()) } returns PlaySingleSongResponse(
            code = 0,
            data = listOf(PlaySingleSongData(id = 100, mid = "song1", type = 0, file = PlaySingleSongFile(mediaMid = "mm1", sizeFlac = 20_000_000))),
        )
        coEvery { mockApiService.getVKey(any(), any()) } returns MusicuResponse(
            code = 0,
            req0 = MusicuReqResponse(code = 0, data = VkeyData(
                sip = listOf("https://dl.stream.qqmusic.qq.com/"),
                midurlinfo = listOf(MidUrlInfo(songmid = "song1", purl = "F000mm1.flac", vkey = "vkey123")),
            )),
        )

        val result = streamProtocol.getStreamUrl("song1", maxQualityOverride = AudioQuality.LOSSLESS)

        assertEquals(AudioQuality.LOSSLESS, result.quality)
        assertEquals("https://dl.stream.qqmusic.qq.com/F000mm1.flac", result.url)
    }

    @Test
    fun `自动模式AAC首选命中后不调用主源解析或官方接口`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns false
        every { mockAppPreferences.audioQualityStateFlow } returns MutableStateFlow("auto")
        every { mockJsonParser.expectedDurationMsFor("song1") } returns 303_000L
        coEvery { mockLinkResolver.resolveAuto("song1", any(), any(), 303_000L) } returns StreamResult(
            "https://isure6.stream.qqmusic.qq.com/C600mm1.m4a?vkey=aac", AudioQuality.STANDARD,
            source = com.ianmusica.android.network.StreamSource.XUNHUI,
        )
        val result = streamProtocol.getStreamUrl("song1")
        assertEquals("https://isure6.stream.qqmusic.qq.com/C600mm1.m4a?vkey=aac", result.url)
        assertEquals(AudioQuality.STANDARD, result.quality)
        assertEquals(com.ianmusica.android.network.StreamSource.XUNHUI, result.source)
        assertFalse(result.trialRejected)
        io.mockk.coVerify(exactly = 1) { mockLinkResolver.resolveAuto("song1", null, any(), 303_000L) }
        io.mockk.coVerify(exactly = 0) { mockLinkResolver.resolveWithHints(any(), any(), any(), any(), any()) }
        io.mockk.coVerify(exactly = 0) { mockLinkResolver.resolveWithHints(any(), any(), any(), any(), any(), any(), any()) }
        io.mockk.coVerify(exactly = 0) { mockLinkResolver.resolve(any(), any()) }
        io.mockk.coVerify(exactly = 0) { mockApiService.getPlaySingleSong(any()) }
        io.mockk.coVerify(exactly = 0) { mockApiService.getVKey(any(), any()) }
    }

    @Test
    fun `自动模式游客首选AAC失败后可回退主源高音质，不被旧官方优先路径吞掉`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns false
        every { mockAppPreferences.audioQualityStateFlow } returns MutableStateFlow("auto")
        every { mockJsonParser.expectedDurationMsFor("song1") } returns 303_000L
        coEvery { mockLinkResolver.resolveAuto("song1", any(), any(), 303_000L) } returns StreamResult(
            "https://ws.stream.qqmusic.qq.com/M800mm1.mp3?vkey=hq", AudioQuality.VERY_HIGH,
            source = com.ianmusica.android.network.StreamSource.VKEYS,
        )
        val result = streamProtocol.getStreamUrl("song1")
        assertEquals(AudioQuality.VERY_HIGH, result.quality)
        assertEquals(com.ianmusica.android.network.StreamSource.VKEYS, result.source)
        io.mockk.coVerify(exactly = 1) { mockLinkResolver.resolveAuto("song1", null, any(), 303_000L) }
        io.mockk.coVerify(exactly = 0) { mockLinkResolver.resolveWithHints(any(), any(), any(), any(), any()) }
        io.mockk.coVerify(exactly = 0) { mockLinkResolver.resolveWithHints(any(), any(), any(), any(), any(), any(), any()) }
        io.mockk.coVerify(exactly = 0) { mockApiService.getPlaySingleSong(any()) }
    }

    @Test
    fun `自动模式登录用户也先走AAC首选，成功不调用官方或普通第三方解析`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns true
        streamProtocol.isAccountVipHint = true
        every { mockAppPreferences.audioQualityStateFlow } returns MutableStateFlow("auto")
        every { mockJsonParser.expectedDurationMsFor("song1") } returns 303_000L
        coEvery { mockLinkResolver.resolveAuto("song1", any(), any(), 303_000L) } returns StreamResult(
            "https://isure6.stream.qqmusic.qq.com/C600mm1.m4a?vkey=aac", AudioQuality.STANDARD,
            source = com.ianmusica.android.network.StreamSource.XUNHUI,
        )
        val result = streamProtocol.getStreamUrl("song1")
        assertEquals(AudioQuality.STANDARD, result.quality)
        assertEquals(com.ianmusica.android.network.StreamSource.XUNHUI, result.source)
        io.mockk.coVerify(exactly = 1) { mockLinkResolver.resolveAuto("song1", null, any(), 303_000L) }
        io.mockk.coVerify(exactly = 0) { mockLinkResolver.resolveWithHints(any(), any(), any(), any(), any()) }
        io.mockk.coVerify(exactly = 0) { mockLinkResolver.resolveWithHints(any(), any(), any(), any(), any(), any(), any()) }
        io.mockk.coVerify(exactly = 0) { mockLinkResolver.resolve(any(), any()) }
        io.mockk.coVerify(exactly = 0) { mockApiService.getPlaySingleSong(any()) }
        io.mockk.coVerify(exactly = 0) { mockApiService.getVKey(any(), any()) }
    }

    @Test
    fun `自动模式AAC和回退主源都无整曲时仍可回落官方本地链`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns false
        every { mockAppPreferences.audioQualityStateFlow } returns MutableStateFlow("auto")
        every { mockJsonParser.expectedDurationMsFor("song1") } returns 99_000L
        coEvery { mockLinkResolver.resolveAuto("song1", any(), any(), 99_000L) } returns null
        coEvery { mockApiService.getPlaySingleSong(any()) } returns PlaySingleSongResponse(
            code = 0,
            data = listOf(PlaySingleSongData(id = 100, mid = "song1", type = 0, file = PlaySingleSongFile(mediaMid = "mm1"))),
        )
        coEvery { mockApiService.getVKey(any(), any()) } returns MusicuResponse(
            code = 0,
            req0 = MusicuReqResponse(code = 0, data = VkeyData(
                sip = listOf("https://dl.stream.qqmusic.qq.com/"),
                midurlinfo = listOf(MidUrlInfo(songmid = "song1", purl = "F000mm1.flac", vkey = "vkey123")),
            )),
        )
        val result = streamProtocol.getStreamUrl("song1")
        assertEquals("https://dl.stream.qqmusic.qq.com/F000mm1.flac", result.url)
        assertEquals(AudioQuality.LOSSLESS, result.quality)
        io.mockk.coVerify(exactly = 1) { mockLinkResolver.resolveAuto("song1", null, any(), 99_000L) }
        io.mockk.coVerify(exactly = 0) { mockLinkResolver.resolveWithHints(any(), any(), any(), any(), any()) }
        io.mockk.coVerify(exactly = 0) { mockLinkResolver.resolveWithHints(any(), any(), any(), any(), any(), any(), any()) }
        io.mockk.coVerify(exactly = 1) { mockApiService.getVKey(any(), any()) }
    }

    @Test
    fun `手动指定320k不受自动AAC优先影响，仍先请求解析接口的目标档而非AAC`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns false
        every { mockAppPreferences.audioQualityStateFlow } returns MutableStateFlow("very_high")
        coEvery { mockLinkResolver.resolveWithHints("song1", AudioQuality.VERY_HIGH, any(), any(), any(), any(), any()) } returns StreamResult(
            "https://ws.stream.qqmusic.qq.com/M800mm1.mp3?vkey=hq", AudioQuality.VERY_HIGH,
            source = com.ianmusica.android.network.StreamSource.VKEYS,
        )
        val result = streamProtocol.getStreamUrl("song1")
        assertEquals(AudioQuality.VERY_HIGH, result.quality)
        assertEquals("https://ws.stream.qqmusic.qq.com/M800mm1.mp3?vkey=hq", result.url)
        io.mockk.coVerify(exactly = 1) { mockLinkResolver.resolveWithHints("song1", AudioQuality.VERY_HIGH, any(), any(), any(), any(), any()) }
        io.mockk.coVerify(exactly = 0) { mockLinkResolver.resolveAuto(any(), any(), any(), any()) }
    }

    @Test
    fun `手动换音质不会把AAC或较低档当成所选无损成功交付`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns false
        every { mockAppPreferences.audioQualityStateFlow } returns MutableStateFlow("lossless")
        coEvery {
            mockLinkResolver.resolveWithHints("song1", AudioQuality.LOSSLESS, any(), any(), any(), any(), any())
        } returns StreamResult(
            "https://isure6.stream.qqmusic.qq.com/C600mm1.m4a?vkey=aac", AudioQuality.STANDARD,
            source = com.ianmusica.android.network.StreamSource.XUNHUI,
        )
        val result = streamProtocol.getStreamUrl("song1", maxQualityOverride = AudioQuality.LOSSLESS)
        assertNull("错档链接不能交给播放器冒充无损", result.url)
        assertTrue(result.exhaustedFallback)
        assertEquals(AudioQuality.LOSSLESS, result.quality)
        io.mockk.coVerify(exactly = 1) { mockLinkResolver.resolveWithHints("song1", AudioQuality.LOSSLESS, any(), any(), any(), any(), any()) }
    }

    @Test
    fun `自动模式传递媒体校验得到的真实时长供进度条使用`() = runBlocking {
        every { mockJsonParser.isLoggedIn() } returns false
        every { mockAppPreferences.audioQualityStateFlow } returns MutableStateFlow("auto")
        every { mockJsonParser.expectedDurationMsFor("song1") } returns 303_000L
        coEvery { mockLinkResolver.resolveAuto("song1", any(), any(), 303_000L) } returns StreamResult(
            "https://isure6.stream.qqmusic.qq.com/C600mm1.m4a?vkey=aac", AudioQuality.STANDARD,
            source = com.ianmusica.android.network.StreamSource.XUNHUI, durationMs = 302_500L,
        )
        val result = streamProtocol.getStreamUrl("song1")
        assertEquals(302_500L, result.durationMs)
        assertEquals(AudioQuality.STANDARD, result.quality)
    }
}
