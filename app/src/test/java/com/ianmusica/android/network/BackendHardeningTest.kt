package com.ianmusica.android.network

import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.domain.LocalTrackIds
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.Deflater

/**
 * 后端加固回归单测：
 * - 统一本地曲目 ID 识别（`local_` + `local:`）
 * - Cookie 续期原地保留辅助字段（`openid` / `skey` / `p_skey` / `lskey`）
 * - `ag-1` 明文 JSON 零多余分配直通解析
 * - `PlayDurationReporter.inflate` 正常解压与字典/坏流有界终止
 * - `QqMusicLinkResolver` 并行竞速与连续失败熔断器
 */
class BackendHardeningTest {

    @Test
    fun `LocalTrackIds 同时识别 local_ 与 local 冒号前缀`() {
        assertTrue(LocalTrackIds.isLocalTrackId("local_12345"))
        assertTrue(LocalTrackIds.isLocalTrackId("local:98765"))
        assertFalse(LocalTrackIds.isLocalTrackId("0039MnYb0qxYhV"))
        assertFalse(LocalTrackIds.isLocalTrackId(""))
    }

    @Test
    fun `mergeRefreshedCookie 原地更新新凭证并保留 openid 与 skey 系列`() {
        val existing = "uin=12345; openid=OPEN_ABC; skey=@OLD; p_skey=P_OLD; lskey=L_OLD; qm_keyst=OLD_KEY; refresh_token=OLD_RT"
        val merged = QQUserCloudProtocol.mergeRefreshedCookie(
            existingCookie = existing,
            updates = mapOf(
                "uin" to "12345",
                "qm_keyst" to "NEW_KEY",
                "qqmusic_key" to "NEW_KEY",
                "refresh_token" to "NEW_RT",
            ),
        )
        assertTrue(merged.contains("openid=OPEN_ABC"))
        assertTrue(merged.contains("skey=@OLD"))
        assertTrue(merged.contains("p_skey=P_OLD"))
        assertTrue(merged.contains("lskey=L_OLD"))
        assertTrue(merged.contains("qm_keyst=NEW_KEY"))
        assertTrue(merged.contains("qqmusic_key=NEW_KEY"))
        assertTrue(merged.contains("refresh_token=NEW_RT"))
        assertFalse(merged.contains("OLD_KEY"))
    }

    @Test
    fun `decodeAg1ResponseJson 明文 JSON 直通解析且不出错`() {
        val raw = """  {"code":0,"req_0":{"data":{"ok":true}}}""".toByteArray(Charsets.UTF_8)
        val parsed = QQMusicAg1Crypto.decodeAg1ResponseJson(raw)
        assertNotNull(parsed)
        assertEquals(0, parsed?.optInt("code", -1))
        assertTrue(parsed?.optJSONObject("req_0")?.optJSONObject("data")?.optBoolean("ok") == true)
    }

    @Test
    fun `PlayDurationReporter inflate 正常解压并在损坏或需字典流上安全退出不死循环`() {
        val reporter = PlayDurationReporter(
            transport = mockk(relaxed = true),
            jsonParser = mockk(relaxed = true),
            qimeiProvider = mockk(relaxed = true),
        )
        val plain = """{"code":0}"""
        val deflater = Deflater()
        deflater.setInput(plain.toByteArray(Charsets.UTF_8))
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(256)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n > 0) out.write(buf, 0, n)
        }
        deflater.end()

        assertEquals(plain, reporter.inflate(out.toByteArray()))

        // 带 FDICT 标志的伪造 zlib 头（0x78 0xBB）：若未检查 needsDictionary() 会死循环
        val dictHeader = byteArrayOf(0x78, 0xBB.toByte(), 0x01, 0x02, 0x03, 0x04)
        val safeResult = reporter.inflate(dictHeader)
        assertEquals("", safeResult)
    }

    @Test
    fun `QqMusicLinkResolver 并行竞速命中且熔断器在连续失败 3 次后短路`() = runTest {
        var nowMs = 1_000L
        val vkeysHits = AtomicInteger(0)
        var failVkeys = false

        val resolver = QqMusicLinkResolver(
            jsonFetcher = { url ->
                if (url.contains("vkeys")) {
                    vkeysHits.incrementAndGet()
                    if (failVkeys) {
                        null
                    } else {
                        JSONObject("""{"code":0,"data":{"url":"https://dl.stream.qqmusic.qq.com/M800test.mp3?vkey=ok"}}""")
                    }
                } else {
                    JSONObject("""{"song_play_url_hq":"https://dl.stream.qqmusic.qq.com/M800tang.mp3?vkey=tang"}""")
                }
            },
            nowMsProvider = { nowMs },
            highQualityGraceWindowMs = 50L,
        )

        val resolved = resolver.resolveWithHints(
            songmid = "003abc",
            targetQuality = AudioQuality.LOSSLESS,
            availableQualities = listOf(AudioQuality.STANDARD, AudioQuality.HIGH, AudioQuality.VERY_HIGH),
        )
        assertNotNull(resolved)
        assertEquals("https://dl.stream.qqmusic.qq.com/M800test.mp3?vkey=ok", resolved?.url)
        assertEquals(AudioQuality.VERY_HIGH, resolved?.quality)

        // 让 vkeys 连续失败直至触发熔断，同时 tang 正常兜底
        failVkeys = true
        repeat(QqMusicLinkResolver.VKEYS_CIRCUIT_BREAKER_THRESHOLD) {
            val fallback = resolver.resolveWithHints(
                songmid = "003abc",
                targetQuality = AudioQuality.VERY_HIGH,
                availableQualities = listOf(AudioQuality.VERY_HIGH),
            )
            assertEquals("https://dl.stream.qqmusic.qq.com/M800tang.mp3?vkey=tang", fallback?.url)
        }
        val hitsAfterTripped = vkeysHits.get()

        // 冷却期内再次解析：vkeys 应被熔断器直接短路，不再被请求
        nowMs += 5_000L
        val duringCooldown = resolver.resolveWithHints(
            songmid = "003abc",
            targetQuality = AudioQuality.VERY_HIGH,
            availableQualities = listOf(AudioQuality.VERY_HIGH),
        )
        assertEquals("https://dl.stream.qqmusic.qq.com/M800tang.mp3?vkey=tang", duringCooldown?.url)
        assertEquals(hitsAfterTripped, vkeysHits.get())
    }

    @Test
    fun `QqMusicLinkResolver 过滤 0kbps 假直链与 12 声道杂音档并经自选档命中真无损`() = runTest {
        val resolver = QqMusicLinkResolver(
            jsonFetcher = { url ->
                when {
                    url.contains("quality=11") ->
                        // 模拟上游对缺 Hi-Res 歌曲返回 0kbps 假直链（实测 HTTP 401）
                        JSONObject("""{"code":0,"data":{"kbps":"0kbps","size":"0B","url":"http://ws.stream.qqmusic.qq.com/RS01fake.flac?vkey=bad"}}""")
                    url.contains("quality=13") ->
                        // 模拟 12 声道 Q003，必须被拦截避免立体声杂音
                        JSONObject("""{"code":0,"data":{"kbps":"1200kbps","url":"https://dl.stream.qqmusic.qq.com/Q003noise.ogg?vkey=q"}}""")
                    url.contains("vkeys") && !url.contains("quality=") ->
                        // 不带 quality 的服务端自选档：直接返回真实 FLAC
                        JSONObject("""{"code":0,"data":{"kbps":"950kbps","size":"28.4MB","url":"https://dl.stream.qqmusic.qq.com/F000real.flac?vkey=ok"}}""")
                    else -> null
                }
            },
            highQualityGraceWindowMs = 50L,
        )

        assertTrue(QqMusicLinkResolver.isZeroQualityPayload(JSONObject("""{"kbps":"0kbps"}""")))
        assertTrue(QqMusicLinkResolver.isZeroQualityPayload(JSONObject("""{"size":"0B"}""")))
        assertFalse(QqMusicLinkResolver.isZeroQualityPayload(JSONObject("""{"kbps":"950kbps","size":"28MB"}""")))

        val resolved = resolver.resolve("003real", AudioQuality.HIRES)
        assertNotNull(resolved)
        assertEquals("https://dl.stream.qqmusic.qq.com/F000real.flac?vkey=ok", resolved?.url)
        assertEquals(AudioQuality.LOSSLESS, resolved?.quality)
    }
}
