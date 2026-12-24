package com.ianmusica.android.network

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress

/**
 * 用本机回环 HTTP 服务验证真实 OkHttp 的 Range 读法；这是媒体校验器逻辑，不访问公网或第三方。
 * 服务端严格返回请求的字节区间，body 的长度就是本段长度，因此 206 短响应不会被误判为截断 EOF。
 */
class XunhuiRangeValidationTest {
    private lateinit var server: HttpServer
    private lateinit var base: String
    private val total = 250_000
    private var mode = "good"
    private val payload = ByteArray(total)

    @Before
    fun setUp() {
        // 合成一个足以走真实 Range 路径的 MP4：ftyp + moov(mvhd 时长为 250 秒) + mdat 填充。
        put32(payload, 0, 32)
        "ftyp".toByteArray().copyInto(payload, 4)
        val moovOffset = 32
        val moovSize = 64_000
        val moov = ByteArray(moovSize)
        put32(moov, 0, moovSize.toLong())
        "moov".toByteArray().copyInto(moov, 4)
        put32(moov, 8, 108)
        "mvhd".toByteArray().copyInto(moov, 12)
        // v0 mvhd：version+flags(4)、creation(4)、modification(4)、timescale(4)、duration(4)
        // 相对 "mvhd" 起点偏移为 +16/+20；相对 moov 起点为 28/32。
        put32(moov, 28, 90_000)
        put32(moov, 32, 22_500_000)
        moov.copyInto(payload, moovOffset)
        val mdatOffset = moovOffset + moovSize
        put32(payload, mdatOffset, (total - mdatOffset).toLong())
        "mdat".toByteArray().copyInto(payload, mdatOffset + 4)
        for (i in mdatOffset + 8 until total) payload[i] = ((i * 13 + 11) and 0x3f).toByte()

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/C600002LVx9W3tbVPn.m4a") { exchange ->
            val range = exchange.requestHeaders.getFirst("Range").orEmpty()
            val match = Regex("bytes=(\\d+)-(\\d+)").matchEntire(range)
            if (match == null || mode == "ignored") {
                exchange.sendResponseHeaders(if (mode == "ignored") 200 else 416, if (mode == "ignored") payload.size.toLong() else -1)
                if (mode == "ignored") exchange.responseBody.use { it.write(payload) }
            } else {
                val from = match.groupValues[1].toInt().coerceIn(0, total - 1)
                val to = match.groupValues[2].toInt().coerceIn(from, total - 1)
                val slice = payload.copyOfRange(from, to + 1)
                if (mode == "badRange") exchange.sendResponseHeaders(200, slice.size.toLong())
                else {
                    exchange.responseHeaders.add("Content-Range", "bytes $from-$to/$total")
                    exchange.sendResponseHeaders(206, slice.size.toLong())
                }
                exchange.responseBody.use { it.write(slice) }
            }
            exchange.close()
        }
        server.start()
        base = "http://127.0.0.1:${server.address.port}/C600002LVx9W3tbVPn.m4a?token=test"
    }

    private fun put32(b: ByteArray, offset: Int, v: Long) {
        for (i in 0..3) b[offset + i] = (v ushr (24 - 8 * i)).toByte()
    }

    @After
    fun tearDown() { server.stop(0) }

    @Test
    fun `真实 Range 小响应通过完整性校验，篡改响应与不可解析头被拒绝`() = runBlocking {
        val r = QqMusicLinkResolver(jsonFetcher = { null })
        assertTrue(r.validateBackupMedia(base, "002LVx9W3tbVPn", null, null, 250_000L))
        assertFalse(r.validateBackupMedia("$base&type=html", "002LVx9W3tbVPn", null, null, 300_000L))
        mode = "ignored"
        assertFalse(r.validateBackupMedia(base, "002LVx9W3tbVPn", null, null, 300_000L))
        mode = "badRange"
        assertFalse(r.validateBackupMedia(base, "002LVx9W3tbVPn", null, null, 300_000L))
        mode = "good"
    }

    @Test
    fun `AAC解析成功会携带已校验的真实mvhd时长供进度条兜底`() = runBlocking {
        // 通过真实的 Range 校验路径验证解析出的媒体时长；API 响应在测试内固定，不访问公网。
        val r = QqMusicLinkResolver(jsonFetcher = { null })
        assertEquals(250_000L, r.validateBackupMediaDuration(base, "002LVx9W3tbVPn", null, null, 250_000L))
    }
}
