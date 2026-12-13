package com.ianmusica.android.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject
import java.util.Base64
import java.util.Random

/**
 * [QimeiProvider] 的纯计算部分单测。
 *
 * 只覆盖不依赖 Android Context / Build 的逻辑（IMEI、md5、AES/RSA、灯塔报文、beaconId、私网 IP），
 * 因此在纯 JVM 单测环境（android.jar 为 stub）下可直接运行。
 */
class QimeiProviderTest {

    // ==================== IMEI（Luhn） ====================

    @Test
    fun `generateImei 生成 15 位且通过 Luhn 校验`() {
        repeat(50) {
            val imei = QimeiProvider.generateImei(Random(it.toLong()))
            assertEquals("IMEI 必须 15 位", 15, imei.length)
            assertTrue("IMEI $imei 应通过 Luhn 校验", QimeiProvider.isValidLuhn(imei))
        }
    }

    @Test
    fun `generateImei 同种子可复现`() {
        assertEquals(
            QimeiProvider.generateImei(Random(42L)),
            QimeiProvider.generateImei(Random(42L)),
        )
    }

    @Test
    fun `isValidLuhn 拒绝错误校验位与非法长度`() {
        assertTrue("已知合法 IMEI 应通过", QimeiProvider.isValidLuhn("356938035643809"))
        assertFalse("校验位错误应拒绝", QimeiProvider.isValidLuhn("356938035643808"))
        assertFalse("长度不足应拒绝", QimeiProvider.isValidLuhn("12345"))
        assertFalse("含非数字应拒绝", QimeiProvider.isValidLuhn("49015420323751a"))
    }

    // ==================== md5 ====================

    @Test
    fun `md5 多段拼接等价于整体拼接`() {
        assertEquals(QimeiProvider.md5("abc"), QimeiProvider.md5("a", "b", "c"))
    }

    @Test
    fun `md5 输出 32 位小写 hex`() {
        val value = QimeiProvider.md5("ianmusica")
        assertEquals(32, value.length)
        assertTrue(value.all { it in '0'..'9' || it in 'a'..'f' })
    }

    // ==================== AES / RSA ====================

    @Test
    fun `aesEncrypt 输出按 16 字节对齐且同输入可复现`() {
        val key = "0123456789abcdef".toByteArray(Charsets.UTF_8)
        val first = QimeiProvider.aesEncrypt(key, "hello".toByteArray(Charsets.UTF_8))
        val second = QimeiProvider.aesEncrypt(key, "hello".toByteArray(Charsets.UTF_8))
        assertEquals("5 字节明文 PKCS5 填充后应补齐到 16 字节", 16, first.size)
        assertTrue("同 key 同明文应可复现", first.contentEquals(second))
    }

    @Test
    fun `aesEncrypt 指定 iv 时才与默认 iv 不同`() {
        val key = "0123456789abcdef".toByteArray(Charsets.UTF_8)
        val iv = "abcdef0123456789".toByteArray(Charsets.UTF_8)
        val data = "ianmusica-qimei".toByteArray(Charsets.UTF_8) // 15 字节 → 填充到 16
        val defaultIv = QimeiProvider.aesEncrypt(key, data)
        val customIv = QimeiProvider.aesEncrypt(key, data, iv)
        assertEquals("15 字节明文 PKCS5 填充后恰为 16 字节", 16, defaultIv.size)
        assertEquals(customIv.size, defaultIv.size)
        assertFalse("不同 iv 必须产生不同密文", defaultIv.contentEquals(customIv))
    }

    @Test
    fun `rsaEncrypt 输出 128 字节 RSA-1024 密文`() {
        val out = QimeiProvider.rsaEncrypt("probe".toByteArray(Charsets.UTF_8))
        assertEquals(128, out.size)
    }

    @Test
    fun `calcDeviceToken 稳定且区分输入`() {
        val a = QimeiProvider.calcDeviceToken("device-a")
        val b = QimeiProvider.calcDeviceToken("device-a")
        val c = QimeiProvider.calcDeviceToken("device-b")
        assertEquals("同输入必须稳定", a, b)
        assertNotEquals("不同输入必须不同", a, c)
        assertTrue("输出应为 Base64", runCatching { Base64.getDecoder().decode(a) }.isSuccess)
    }

    // ==================== 私网 IP / beaconId ====================

    @Test
    fun `privateIpFor 生成 192_168_x_y 且第三段落在合法区间`() {
        repeat(20) {
            val ip = QimeiProvider.privateIpFor("android-id-$it")
            val parts = ip.split(".")
            assertEquals(4, parts.size)
            assertEquals("192", parts[0])
            assertEquals("168", parts[1])
            assertTrue(parts[2].toInt() in 0..255)
            assertTrue("第四段应为 2..254", parts[3].toInt() in 2..254)
        }
    }

    @Test
    fun `privateIpFor 对同一 androidId 稳定`() {
        assertEquals(
            QimeiProvider.privateIpFor("stable-id"),
            QimeiProvider.privateIpFor("stable-id"),
        )
    }

    @Test
    fun `randomBeaconId 包含 40 段且 k3 为全零固定值`() {
        val beacon = QimeiProvider.randomBeaconId(Random(7L))
        val segments = beacon.trimEnd(';').split(";")
        assertEquals("应产出 40 段 k=v", 40, segments.size)
        assertTrue(segments[0].startsWith("k1:"))
        assertEquals("k3:0000000000000000", segments[2])
        assertTrue("k4 应为 16 位 hex", Regex("^k4:[0-9a-f]{16}$").matches(segments[3]))
        assertTrue("k40 应为纯数字", Regex("^k40:\\d{1,4}$").matches(segments[39]))
    }

    // ==================== 灯塔报文 ====================

    private fun sampleDevice() = QimeiProvider.DeviceFingerprint(
        brand = "Xiaomi",
        manufacturer = "Xiaomi",
        model = "24129RT7CC",
        board = "sun",
        deviceName = "aurora",
        product = "aurora",
        host = "build-host",
        firstApiLevel = 31,
        osRelease = "15",
        osSdk = 35,
        androidId = "0123456789abcdef",
        imei = "356938035643809",
        oz = QimeiProvider.calcDeviceToken("0123456789abcdef"),
        oo = QimeiProvider.calcDeviceToken("24129RT7CC"),
        privateIp = QimeiProvider.privateIpFor("0123456789abcdef"),
        uptime = "2026-12-10 15:00:00",
        procVersion = "Linux version 6.6.0",
        openUdid = "open-udid-1",
        openUdid2 = "open-udid-2",
    )

    @Test
    fun `buildQimeiRequestBody 结构符合灯塔协议`() {
        val body = QimeiProvider.buildQimeiRequestBody(
            device = sampleDevice(),
            cryptKey = "0123456789abcdef",
            nonce = "fedcba9876543210",
            timestampMs = 1_700_000_000_000L,
        )
        assertEquals(0, body.getInt("app"))
        assertEquals(1, body.getInt("os"))
        val params = body.getJSONObject("qimeiParams")
        listOf("key", "params", "time", "nonce", "sign", "extra").forEach {
            assertTrue("缺少字段 $it", params.has(it))
        }
        assertEquals("1700000000", params.getString("time"))
        assertEquals("fedcba9876543210", params.getString("nonce"))
        assertTrue("key 应为 Base64 RSA 密文（128 字节 → 172 字符）", params.getString("key").length >= 172)
    }

    @Test
    fun `buildQimeiRequestBody 的 sign 与上游 md5(key,params,ts_ms,nonce,secret,extra) 一致`() {
        val body = QimeiProvider.buildQimeiRequestBody(
            device = sampleDevice(),
            cryptKey = "0123456789abcdef",
            nonce = "fedcba9876543210",
            timestampMs = 1_700_000_000_000L,
            beaconId = "fixed-beacon",
        )
        val params = body.getJSONObject("qimeiParams")
        // 上游 `req_sign = calc_md5(key, params, str(ts * 1000), nonce, SECRET, EXTRA)`
        val expected = QimeiProvider.md5(
            params.getString("key"),
            params.getString("params"),
            "1700000000000",
            "fedcba9876543210",
            "ZdJqM15EeO2zWc08",
            """{"appKey":"0AND0HD6FE4HY80F"}""",
        )
        assertEquals(expected, params.getString("sign"))
    }

    @Test
    fun `buildQimeiRequestBody 传入非整秒毫秒时 sign 仍按 ts_seconds 乘 1000 计算`() {
        val body = QimeiProvider.buildQimeiRequestBody(
            device = sampleDevice(),
            cryptKey = "0123456789abcdef",
            nonce = "fedcba9876543210",
            timestampMs = 1_700_000_000_789L,
            beaconId = "fixed-beacon",
        )
        val params = body.getJSONObject("qimeiParams")
        assertEquals("1700000000", params.getString("time"))
        val expected = QimeiProvider.md5(
            params.getString("key"),
            params.getString("params"),
            "1700000000000",
            "fedcba9876543210",
            "ZdJqM15EeO2zWc08",
            """{"appKey":"0AND0HD6FE4HY80F"}""",
        )
        assertEquals("非零毫秒尾部必须截断到整秒再乘 1000 签名", expected, params.getString("sign"))
    }

    @Test
    fun `HttpTransport 仅允许向 QQ 官方域附带 Cookie 凭据`() {
        assertTrue(HttpTransport.isQqCredentialHost("u.y.qq.com"))
        assertTrue(HttpTransport.isQqCredentialHost("aqqmusic.tc.qq.com"))
        assertTrue(HttpTransport.isQqCredentialHost("stream.tencentmusic.com"))
        assertFalse(HttpTransport.isQqCredentialHost("api.vkeys.cn"))
        assertFalse(HttpTransport.isQqCredentialHost("evil-qq.com"))
        assertFalse(HttpTransport.isQqCredentialHost("s01s.cn"))
    }

    @Test
    fun `buildQimeiRequestBody 同输入可复现（beaconId 固定时）`() {
        val args = arrayOf("0123456789abcdef", "fedcba9876543210")
        val a = QimeiProvider.buildQimeiRequestBody(sampleDevice(), args[0], args[1], 1_700_000_000_000L, "b")
        val b = QimeiProvider.buildQimeiRequestBody(sampleDevice(), args[0], args[1], 1_700_000_000_000L, "b")
        assertEquals(
            a.getJSONObject("qimeiParams").getString("params"),
            b.getJSONObject("qimeiParams").getString("params"),
        )
    }

    @Test
    fun `buildQimeiHeaders 的 sign 为 md5(sign_key, ts)`() {
        val headers = QimeiProvider.buildQimeiHeaders(1_700_000_000L)
        assertEquals("api.tencentmusic.com", headers["Host"])
        assertEquals("GetQimei", headers["method"])
        assertEquals("trpc.tme_datasvr.qimeiproxy.QimeiProxy", headers["service"])
        assertEquals("qimei_qq_android", headers["appid"])
        assertEquals("1700000000", headers["timestamp"])
        assertEquals(
            QimeiProvider.md5("qimei_qq_androidpzAuCmaFAaFaHrdakPjLIEqKrGnSOOvH", "1700000000"),
            headers["sign"],
        )
    }

    @Test
    fun `newCryptKey 与 newNonce 为 16 位 hex`() {
        repeat(10) {
            assertTrue(Regex("^[0-9a-f]{16}$").matches(QimeiProvider.newCryptKey()))
            assertTrue(Regex("^[0-9a-f]{16}$").matches(QimeiProvider.newNonce()))
        }
    }

    // ==================== UA / 版本 ====================

    @Test
    fun `userAgent 使用真实系统版本而非写死 14`() {
        val device = sampleDevice()
        assertEquals("QQMusic 20090008(android 15)", device.userAgent)
        assertEquals("15", device.osVersion)
        assertEquals("24129RT7CC", device.phoneType)
    }

    @Test
    fun `缓存在 24 小时内视为新鲜`() {
        // isCacheFresh 依赖实例状态，这里只验证 TTL 常量与语义常量未被改坏。
        assertEquals(86_400L, QimeiProvider.QIMEI_CACHE_TTL_SECONDS)
        assertEquals(20090008, QimeiProvider.APP_VERSION_CODE)
        assertEquals("20.9.0.8", QimeiProvider.APP_VERSION_NAME)
    }

    @Test
    fun `buildPayload 的 reserved 是合法 JSON 字符串`() {
        val body = QimeiProvider.buildQimeiRequestBody(
            sampleDevice(), "0123456789abcdef", "fedcba9876543210", 1_700_000_000_000L,
        )
        // params 是 AES 密文，这里只验证整体结构可序列化并被 Base64 承载
        val raw = body.toString()
        assertTrue(raw.contains("\"qimeiParams\""))
        JSONObject(raw).getJSONObject("qimeiParams").getString("params").let {
            assertTrue("params 应为 Base64", runCatching { Base64.getDecoder().decode(it) }.isSuccess)
        }
    }
}
