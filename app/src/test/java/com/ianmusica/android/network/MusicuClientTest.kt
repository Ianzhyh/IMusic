package com.ianmusica.android.network

import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject

/**
 * [MusicuClient] 的纯逻辑单测。
 *
 * 只覆盖不触网的契约：请求体拼装、异常语义分级、退避上界、枚举取值。
 * 真实传输路径依赖 OkHttp + QimeiProvider.device（需 Android Context），
 * 由 androidTest 与线上灰度覆盖。
 */
class MusicuClientTest {

    // ==================== 请求体拼装 ====================

    @Test
    fun `module 生成符合 CGI 协议的三个字段`() {
        val client = newClient()
        val mod = client.module("music.login.LoginServer", "Login") { put("code", "1234") }
        assertEquals("music.login.LoginServer", mod.getString("module"))
        assertEquals("Login", mod.getString("method"))
        val param = mod.getJSONObject("param")
        assertEquals("1234", param.getString("code"))
    }

    @Test
    fun `module 无参数时 param 为空对象而非缺失`() {
        val client = newClient()
        val mod = client.module("music.vkey.GetVkey", "UrlGetVkey")
        assertTrue("param 必须存在（服务端按 schema 校验）", mod.has("param"))
        assertEquals(0, mod.getJSONObject("param").length())
    }

    @Test
    fun `payload 按 req_N 顺序拼装子请求`() {
        val client = newClient()
        val comm = JSONObject().put("ct", 24)
        val body = client.payload(
            comm,
            "req_0" to client.module("m.a", "A"),
            "req_1" to client.module("m.b", "B"),
        )
        assertEquals(24, body.getJSONObject("comm").getInt("ct"))
        assertEquals("m.a", body.getJSONObject("req_0").getString("module"))
        assertEquals("m.b", body.getJSONObject("req_1").getString("module"))
        assertEquals("只应有 comm + req_0 + req_1", 3, body.length())
    }

    // ==================== 异常语义 ====================

    @Test
    fun `4xx 视为客户端错误并拒绝重试`() {
        val e = MusicuClient.MusicuException("HTTP 403", MusicuClient.Channel.SIGNED, 1, statusCode = 403)
        assertTrue(e.isClientError)
        assertFalse("4xx 不应算上游不可用", e.isUpstreamFailure)
    }

    @Test
    fun `5xx 与网络失败视为上游不可用`() {
        val serverError = MusicuClient.MusicuException("HTTP 503", MusicuClient.Channel.PLAIN, 1, statusCode = 503)
        assertFalse(serverError.isClientError)
        assertTrue(serverError.isUpstreamFailure)

        val networkError = MusicuClient.MusicuException("请求超时", MusicuClient.Channel.SIGNED, 1, statusCode = 0)
        assertFalse(networkError.isClientError)
        assertTrue("statusCode=0 表示未拿到 HTTP 状态，属上游不可用", networkError.isUpstreamFailure)
    }

    @Test
    fun `异常携带 channel 与 attempts 便于归因`() {
        val e = MusicuClient.MusicuException("boom", MusicuClient.Channel.SIGNED, 3, statusCode = 500)
        assertEquals(MusicuClient.Channel.SIGNED, e.channel)
        assertEquals(3, e.attempts)
    }

    // ==================== 枚举与常量 ====================

    @Test
    fun `超时档位按读_重读_写递增`() {
        assertTrue(
            "写操作读超时必须最宽，否则写被误判失败会重复写",
            MusicuClient.TimeoutTier.WRITE.readSeconds > MusicuClient.TimeoutTier.READ.readSeconds,
        )
        assertTrue(
            MusicuClient.TimeoutTier.READ_HEAVY.readSeconds > MusicuClient.TimeoutTier.READ.readSeconds,
        )
        assertEquals(3, MusicuClient.TimeoutTier.entries.size)
    }

    @Test
    fun `并发上限与重试次数为期望常量`() {
        assertEquals(6, MusicuClient.DEFAULT_MAX_CONCURRENCY)
        assertEquals(2, MusicuClient.DEFAULT_MAX_RETRIES)
        assertEquals("https://u.y.qq.com/cgi-bin/musicu.fcg", MusicuClient.MUSICU_URL)
    }

    @Test
    fun `通道枚举只有签名与明文两种`() {
        assertEquals(2, MusicuClient.Channel.entries.size)
        assertEquals("SIGNED", MusicuClient.Channel.SIGNED.name)
        assertEquals("PLAIN", MusicuClient.Channel.PLAIN.name)
    }

    @Test
    fun `CancellationException 必须直接透传而不被重试循环吞掉`() = kotlinx.coroutines.test.runTest {
        val transport = mockk<HttpTransport>(relaxed = true)
        io.mockk.coEvery { transport.postSignedMusicu(any()) } throws
            kotlinx.coroutines.CancellationException("cancelled")
        val client = MusicuClient(transport = transport, qimeiProvider = null)
        var caughtCancel = false
        try {
            client.post(JSONObject(), channel = MusicuClient.Channel.SIGNED, tier = MusicuClient.TimeoutTier.READ)
        } catch (_: kotlinx.coroutines.CancellationException) {
            caughtCancel = true
        }
        assertTrue("CancellationException 必须透传", caughtCancel)
        io.mockk.coVerify(exactly = 1) { transport.postSignedMusicu(any()) }
    }

    private fun newClient(): MusicuClient =
        MusicuClient(transport = mockk(relaxed = true), qimeiProvider = mockk(relaxed = true))
}
