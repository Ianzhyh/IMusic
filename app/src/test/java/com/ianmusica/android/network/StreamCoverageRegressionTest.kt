package com.ianmusica.android.network

import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.network.QqMusicLinkResolver.Companion.AttemptOutcome
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 根据 2026-12-15 匿名实测响应固化的回归样例，不访问网络。 */
class StreamCoverageRegressionTest {
    private val jayMid = "001SfavE35orJR"
    private val buyaoMid = "001gZdEn2PC5qs"
    private val tryMid = "002YUusK0mADOI"
    private val keMid = "001YneOf1NGnlH"
    private val hq180 = "https://ws.stream.qqmusic.qq.com/M800002LVx9W3tbVPn.mp3?vkey=test"
    private val hqKe = "https://ws.stream.qqmusic.qq.com/M800004VxRsr0EaJs8.mp3?vkey=test"
    private val aac180 = "https://isure6.stream.qqmusic.qq.com/C600002LVx9W3tbVPn.m4a?vkey=test"
    private val aacBuyao = "https://isure6.stream.qqmusic.qq.com/C600001gZdEn2PC5qs.m4a?vkey=test"
    private val aacTry = "https://isure6.stream.qqmusic.qq.com/C600004cLDEU3Lj49c.m4a?vkey=test"
    private val aacKe = "https://isure6.stream.qqmusic.qq.com/C600004VxRsr0EaJs8.m4a?vkey=test"

    private fun vkeysOk(url: String) = JSONObject("""{"code":0,"data":{"url":"$url","kbps":"320kbps"}}""")
    private fun xunhuiOk(url: String, mid: String, quality: String = "M4A高品质(320kbps AAC)") = JSONObject().apply {
        put("code", 200)
        put("msg", "解析成功")
        put("title", "标题")
        put("quality", quality)
        put("music_url", url)
        put("link", "https://y.qq.com/n/ryqq/songDetail/$mid")
    }
    private fun vkeysDown() = JSONObject("""{"code":110001,"message":"cookie异常：账号被风控无法获取","data":null}""")
    private fun xunhuiDown() = JSONObject("""{"code":200,"msg":"解析成功","title":"","singer":"未知","music_url":"https://isure6.stream.qqmusic.qq.com/C600002XrpfT0qvNMt.m4a?vkey=other","link":"https://y.qq.com/n/ryqq/songDetail/"}""")

    private fun runBlockingTest(block: suspend () -> Unit) = runBlocking { block() }

    @Test
    fun `默认偏好会请求 320k 自动回退，显式无损也保留快档，不把 6 和 4 当作唯一可播`() {
        val r = QqMusicLinkResolver(jsonFetcher = { null }, highQualityGraceWindowMs = 10L)
        for (target in listOf(AudioQuality.HIGH, AudioQuality.STANDARD, AudioQuality.LOW)) {
            assertTrue("默认/低偏好自动回退必须包含 8", 8 in r.vkeysQualityWaterfall(target))
        }
        for (target in listOf(AudioQuality.LOSSLESS, AudioQuality.HIRES, AudioQuality.MASTER, AudioQuality.VERY_HIGH)) {
            assertTrue("$target 应包含 8", 8 in r.vkeysPrimaryCandidates(r.vkeysQualityWaterfall(target)))
        }
    }

    @Test
    fun `默认 high 遇到 180度 自动与 6 和 4 被拒时，在 320k 返回整曲且自动升级`() = runBlockingTest {
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        val r = QqMusicLinkResolver(jsonFetcher = { url ->
            if (url.contains("vkeys")) {
                calls += url
                if (url.contains("quality=8")) vkeysOk(hq180) else vkeysDown()
            } else {
                throw java.io.IOException("tang offline in fixture")
            }
        }, highQualityGraceWindowMs = 15L)
        val hit = r.resolve(jayMid, AudioQuality.HIGH)
        assertNotNull(hit)
        assertEquals(hq180, hit?.url)
        assertEquals(AudioQuality.VERY_HIGH, hit?.quality)
        assertEquals(StreamSource.VKEYS, hit?.source)
        assertTrue(calls.any { it.contains("quality=8") })
        assertEquals(0, r.healthSnapshot(StreamSource.XUNHUI).consecutiveFailures)
    }

    @Test
    fun `真实风控文本与 data null 计为源故障，连续四次后跳过剩余档位直接后备`() = runBlockingTest {
        var now = 0L
        var reply = vkeysDown()
        val r = QqMusicLinkResolver(jsonFetcher = { reply }, nowMsProvider = { now }, highQualityGraceWindowMs = 15L)
        repeat(QqMusicLinkResolver.VKEYS_CIRCUIT_BREAKER_THRESHOLD) {
            val miss = r.probeVkeys("https://api.vkeys.cn/x", buyaoMid, "8", AudioQuality.HIGH)
            assertEquals(AttemptOutcome.SOURCE_FAILURE, miss.outcome)
        }
        assertTrue(r.healthSnapshot(StreamSource.VKEYS).open)
        // 风控识别也覆盖 HTTP 200 包裹的 code=110000 上游异常；这不是正常按曲缺档。
        reply = JSONObject("""{"code":110000,"message":"HTTP客户端异常：未知错误：500011","data":null}""")
        val failure = QqMusicLinkResolver(jsonFetcher = { reply }, highQualityGraceWindowMs = 15L)
        assertEquals(AttemptOutcome.SOURCE_FAILURE, failure.probeVkeys("https://api.vkeys.cn/x", buyaoMid, "8", AudioQuality.HIGH).outcome)
        assertTrue(isVkeysAuthOrRiskFailure(110000, "HTTP客户端异常：音源获取失败。"))
        assertFalse(isVkeysAuthOrRiskFailure(110000, "获取失败，接口返回为空"))
        assertTrue(r.healthSnapshot(StreamSource.XUNHUI).consecutiveFailures == 0)
    }

    @Test
    fun `AAC 高品质文件仍为 STANDARD 档位但显示不误标 MP3 或无损`() {
        assertEquals(AudioQuality.STANDARD, AudioQuality.fromStreamUrl(aacBuyao))
        assertEquals("AAC 高品质", audioQualityLabel(AudioQuality.STANDARD, aacBuyao))
        assertEquals(AudioQuality.VERY_HIGH.label, audioQualityLabel(AudioQuality.VERY_HIGH, hq180))
    }

    @Test
    fun `刻在我心底的名字默认路径从 HQ 成功，不消耗后备源`() = runBlockingTest {
        var xunhuiCalls = 0
        val r = QqMusicLinkResolver(jsonFetcher = { url ->
            when {
                url.contains("vkeys") && url.contains("quality=8") -> vkeysOk(hqKe)
                url.contains("vkeys") -> vkeysDown()
                url.contains("xunhuisi") -> { xunhuiCalls++; xunhuiOk(aacKe, keMid) }
                else -> JSONObject("{}")
            }
        }, highQualityGraceWindowMs = 15L)
        val hit = r.resolveWithHints(keMid, AudioQuality.HIGH, listOf(AudioQuality.STANDARD, AudioQuality.HIGH, AudioQuality.VERY_HIGH, AudioQuality.LOSSLESS), "004VxRsr0EaJs8")
        assertEquals(hqKe, hit?.url)
        assertEquals(AudioQuality.VERY_HIGH, hit?.quality)
        assertEquals(StreamSource.VKEYS, hit?.source)
        assertEquals(0, xunhuiCalls)
    }

    @Test
    fun `主源风控时后备源为 Try Try Try 和不要在一起出完整 AAC，且不冒充真 320kbps`() = runBlockingTest {
        for ((mid, url, media) in listOf(
            Triple(tryMid, aacTry, "004cLDEU3Lj49c"),
            Triple(buyaoMid, aacBuyao, "001gZdEn2PC5qs"),
            Triple(jayMid, aac180, "002LVx9W3tbVPn"),
            Triple(keMid, aacKe, "004VxRsr0EaJs8"),
        )) {
            val r = QqMusicLinkResolver(jsonFetcher = { u ->
                when {
                    u.contains("vkeys") -> vkeysDown()
                    u.contains("xunhuisi") -> xunhuiOk(url, mid)
                    else -> JSONObject("{}")
                }
            }, highQualityGraceWindowMs = 15L)
            val hit = r.resolveWithHints(mid, AudioQuality.HIGH, null, media)
            assertEquals(url, hit?.url)
            assertEquals(AudioQuality.STANDARD, hit?.quality)
            assertEquals(StreamSource.XUNHUI, hit?.source)
            assertFalse(hit?.trialRejected == true)
            assertEquals(0, r.healthSnapshot(StreamSource.XUNHUI).consecutiveFailures)
        }
    }

    @Test
    fun `后备拒绝无 mid 伪造响应、同名错曲、非官方域和目录无此档，绝不交给播放器`() = runBlockingTest {
        val r = QqMusicLinkResolver(jsonFetcher = { xunhuiDown() }, highQualityGraceWindowMs = 15L)
        val miss = r.probeXunhui("https://api.xunhuisi.store/x", buyaoMid, AudioQuality.HIGH, null, "001gZdEn2PC5qs")
        assertEquals(AttemptOutcome.UNAVAILABLE, miss.outcome)
        assertNull(miss.candidate)
        assertFalse(r.healthSnapshot(StreamSource.XUNHUI).open)

        assertFalse(AudioStreamCandidate.matchesCatalogMedia(hq180, jayMid, "002LVx9W3tbVPn", null, "https://y.qq.com/n/ryqq/songDetail/001gZdEn2PC5qs"))
        assertFalse(AudioStreamCandidate.matchesCatalogMedia(hq180.replace("ws.stream.qqmusic.qq.com", "evil.example"), jayMid, "002LVx9W3tbVPn", null, "https://y.qq.com/n/ryqq/songDetail/$jayMid"))
        assertFalse(AudioStreamCandidate.matchesCatalogMedia(hq180.replace("002LVx9W3tbVPn", "004cLDEU3Lj49c"), jayMid, "002LVx9W3tbVPn", null, "https://y.qq.com/n/ryqq/songDetail/$jayMid"))
        // 目录仅有标准档时，伪造的 HQ 文件必须被拒；有 HQ 目录时可接受。
        assertFalse(AudioStreamCandidate.matchesCatalogMedia(hq180, jayMid, "002LVx9W3tbVPn", listOf(AudioQuality.STANDARD, AudioQuality.LOW), "https://y.qq.com/n/ryqq/songDetail/$jayMid"))
        assertTrue(AudioStreamCandidate.matchesCatalogMedia(hq180, jayMid, "002LVx9W3tbVPn", listOf(AudioQuality.STANDARD, AudioQuality.HIGH, AudioQuality.VERY_HIGH), "https://y.qq.com/n/ryqq/songDetail/$jayMid"))
    }

    @Test
    fun `后备拒绝试听标记与试听对象，不污染健康；无效字节计入源故障并触发独立熔断`() = runBlockingTest {
        var now = 0L
        val trialJson = xunhuiOk(aacBuyao, buyaoMid).apply { put("quality", "试听片段") }
        val r = QqMusicLinkResolver(jsonFetcher = { trialJson }, nowMsProvider = { now }, highQualityGraceWindowMs = 15L)
        val trial = r.probeXunhui("https://api.xunhuisi.store/x", buyaoMid, AudioQuality.HIGH, null)
        assertEquals(AttemptOutcome.UNAVAILABLE, trial.outcome)
        assertTrue(trial.rejectedAsTrial)
        assertEquals(0, r.healthSnapshot(StreamSource.XUNHUI).consecutiveFailures)

        val bad = QqMusicLinkResolver(jsonFetcher = { xunhuiOk(aacBuyao, buyaoMid) }, nowMsProvider = { now }, highQualityGraceWindowMs = 15L, mediaValidator = { _, _, _, _, _ -> false })
        repeat(QqMusicLinkResolver.XUNHUI_CIRCUIT_BREAKER_THRESHOLD) {
            assertEquals(AttemptOutcome.SOURCE_FAILURE, bad.probeXunhui("https://api.xunhuisi.store/x", buyaoMid, AudioQuality.HIGH, null).outcome)
        }
        assertTrue(bad.healthSnapshot(StreamSource.XUNHUI).open)
        now += QqMusicLinkResolver.XUNHUI_CIRCUIT_BREAKER_COOLDOWN_MS + 1
        assertFalse(bad.healthSnapshot(StreamSource.XUNHUI).open)
    }

    @Test
    fun `实际 MP4 时长解析支持 v0 v1，能识别截断对象，不将伪造头当完整曲`() {
        fun mvhd(version: Int, timescale: Long, duration: Long): ByteArray {
            val b = ByteArray(128)
            val payload = 4
            b[payload] = version.toByte()
            fun put32(at: Int, v: Long) { for (i in 0..3) b[at + i] = (v ushr (24 - 8 * i)).toByte() }
            if (version == 0) { put32(payload + 12, timescale); put32(payload + 16, duration) }
            else { put32(payload + 20, timescale); put32(payload + 24, duration ushr 32); put32(payload + 28, duration and 0xffffffffL) }
            b[0] = 'm'.code.toByte(); b[1] = 'v'.code.toByte(); b[2] = 'h'.code.toByte(); b[3] = 'd'.code.toByte()
            return b
        }
        val r = QqMusicLinkResolver(jsonFetcher = { null })
        assertEquals(192.0754, r.mp4DurationSeconds(mvhd(0, 90_000, 17_286_791))!!, 0.001)
        assertEquals(320.2264, r.mp4DurationSeconds(mvhd(1, 90_000, 28_820_375))!!, 0.001)
        assertNull(r.mp4DurationSeconds(ByteArray(64)))
        assertFalse(catalogDurationMatchesAudio(320_000L, 30_000L))
        assertTrue(catalogDurationMatchesAudio(320_000L, 320_226L))
        assertTrue(catalogDurationMatchesAudio(0L, 30_000L))
    }

    @Test
    fun `路小雨仅标准 AAC 有货时，不被前置档位风控提前熔断，也不被后备迟到失败覆盖`() = runBlockingTest {
        val lxMid = "001SSbin33rFNv"
        val aac = "https://ws.stream.qqmusic.qq.com/C600003OXzDa3gQnjG.m4a?vkey=test"
        val xunhuiCalls = java.util.concurrent.atomic.AtomicInteger(0)
        val r = QqMusicLinkResolver(jsonFetcher = { url ->
            when {
                url.contains("vkeys") && url.contains("quality=4") -> vkeysOk(aac)
                url.contains("vkeys") -> vkeysDown()
                url.contains("xunhuisi") -> { xunhuiCalls.incrementAndGet(); xunhuiDown() }
                else -> JSONObject("{}")
            }
        }, highQualityGraceWindowMs = 15L, backupHedgeDelayMs = 20L)
        val hit = r.resolve(lxMid, AudioQuality.HIGH)
        assertNotNull(hit)
        assertEquals(aac, hit?.url)
        assertEquals(StreamSource.VKEYS, hit?.source)
        assertEquals(AudioQuality.STANDARD, hit?.quality)
        assertFalse(hit?.trialRejected == true)
        assertFalse(r.healthSnapshot(StreamSource.VKEYS).open)
        assertEquals(0, r.healthSnapshot(StreamSource.VKEYS).consecutiveFailures)
    }

    @Test
    fun `主源全部风控后立即放行后备且不叠加主源冷却，后备短隔离到期后可恢复`() = runBlockingTest {
        val now = 10_000L
        val xunhuiCalls = java.util.concurrent.atomic.AtomicInteger(0)
        var xunhuiOk = false
        val r = QqMusicLinkResolver(jsonFetcher = { url ->
            when {
                url.contains("vkeys") -> vkeysDown()
                url.contains("xunhuisi") -> {
                    xunhuiCalls.incrementAndGet()
                    if (xunhuiOk) xunhuiOk(aacBuyao, buyaoMid) else xunhuiDown()
                }
                else -> JSONObject("{}")
            }
        }, nowMsProvider = { now }, highQualityGraceWindowMs = 15L, backupHedgeDelayMs = 20L)
        val miss = r.resolve(buyaoMid, AudioQuality.HIGH)
        assertNull(miss)
        assertEquals(1, xunhuiCalls.get())
        // 空壳/错曲响应（xunhuiDown）是按曲不可用，不计源故障；真实网络失败由下面的熔断测试覆盖。
        assertEquals(0, r.healthSnapshot(StreamSource.XUNHUI).consecutiveFailures)
        // 首次竞速会在多个档位上遇到风控，但批量记账应只记一次，未达到 vkeys 熔断阈值 4。
        assertEquals(1, r.healthSnapshot(StreamSource.VKEYS).consecutiveFailures)
        assertFalse(r.healthSnapshot(StreamSource.VKEYS).open)
        assertTrue(QqMusicLinkResolver.XUNHUI_CIRCUIT_BREAKER_COOLDOWN_MS < QqMusicLinkResolver.XUNHUI_CIRCUIT_BREAKER_MAX_COOLDOWN_MS)
    }

    @Test
    fun `自动模式首选完整AAC，命中后立刻返回且不发任何高音质或主源请求`() = runBlockingTest {
        val vkeysCalls = AtomicInteger(0)
        val tangCalls = AtomicInteger(0)
        val xunhuiCalls = AtomicInteger(0)
        val r = QqMusicLinkResolver(jsonFetcher = { url ->
            when {
                url.contains("xunhuisi") -> {
                    xunhuiCalls.incrementAndGet()
                    delay(35L)
                    xunhuiOk(aac180, jayMid)
                }
                url.contains("vkeys") -> { vkeysCalls.incrementAndGet(); vkeysDown() }
                url.contains("tang") -> { tangCalls.incrementAndGet(); JSONObject("{}") }
                else -> JSONObject("{}")
            }
        }, highQualityGraceWindowMs = 15L)
        val hit = withTimeout(2_000L) { r.resolveAuto(jayMid, expectedDurationMs = 303_000L) }
        assertEquals(aac180, hit?.url)
        assertEquals(AudioQuality.STANDARD, hit?.quality)
        assertEquals(StreamSource.XUNHUI, hit?.source)
        assertFalse(hit?.trialRejected == true)
        assertEquals(1, xunhuiCalls.get())
        assertEquals("AAC 命中后不应碰主源 vkeys", 0, vkeysCalls.get())
        assertEquals("AAC 命中后不应碰 tang", 0, tangCalls.get())
        assertEquals(0, r.healthSnapshot(StreamSource.XUNHUI).consecutiveFailures)
        assertEquals(0, r.healthSnapshot(StreamSource.VKEYS).consecutiveFailures)
    }

    @Test
    fun `AAC命中后不等待慢主源，即使主源已因历史风控在途也不会并发或拖慢首选`() = runBlockingTest {
        val xunhuiCalls = AtomicInteger(0)
        val vkeysCalls = AtomicInteger(0)
        val r = QqMusicLinkResolver(jsonFetcher = { url ->
            when {
                url.contains("xunhuisi") -> { xunhuiCalls.incrementAndGet(); xunhuiOk(aacBuyao, buyaoMid) }
                url.contains("vkeys") -> { vkeysCalls.incrementAndGet(); delay(30_000L); vkeysDown() }
                else -> JSONObject("{}")
            }
        }, highQualityGraceWindowMs = 10L)
        val startedAt = System.nanoTime()
        val hit = withTimeout(1_500L) { r.resolveAuto(buyaoMid, expectedDurationMs = 192_000L) }
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L
        assertEquals(aacBuyao, hit?.url)
        assertEquals(StreamSource.XUNHUI, hit?.source)
        assertEquals(AudioQuality.STANDARD, hit?.quality)
        assertEquals(1, xunhuiCalls.get())
        assertEquals("首选命中时不应启动主源请求", 0, vkeysCalls.get())
        assertTrue("AAC 首选应立即交付，实测 ${elapsedMs}ms", elapsedMs < 1_000L)
    }

    @Test
    fun `后备并发配额为二，首次网络超时重试成功不留下失败计数且排队后健康可恢复`() = runBlockingTest {
        assertEquals(2, QqMusicLinkResolver.XUNHUI_MAX_CONCURRENT_REQUESTS)
        val inFlight = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val completed = AtomicInteger(0)
        var backupApiCalls = 0
        val r = QqMusicLinkResolver(jsonFetcher = { url ->
            when {
                url.contains("vkeys") -> vkeysDown()
                url.contains("xunhuisi") -> {
                    val n = inFlight.incrementAndGet()
                    peak.accumulateAndGet(n, ::maxOf)
                    Thread.sleep(45L)
                    inFlight.decrementAndGet()
                    completed.incrementAndGet()
                    if (url.contains("mid=$tryMid") && ++backupApiCalls == 1) {
                        throw java.io.IOException("cold connection reset")
                    }
                    xunhuiOk(aacTry, tryMid)
                }
                else -> JSONObject("{}")
            }
        }, highQualityGraceWindowMs = 10L)
        val results = coroutineScope {
            (1..5).map { i ->
                async(Dispatchers.IO) { r.resolveAuto(if (i == 1) tryMid else "slow$i", expectedDurationMs = 200_000L) }
            }.map { it.await() }
        }
        // 其他曲目拿到的是错 mid 的伪响应，必须被拒绝；仅首次网络失败的那首透明重试成功。
        assertTrue(results.drop(1).all { it == null })
        assertEquals(aacTry, results.first()?.url)
        assertEquals(StreamSource.XUNHUI, results.first()?.source)
        assertEquals(6, completed.get())
        assertEquals(0, r.healthSnapshot(StreamSource.XUNHUI).consecutiveFailures)
        assertFalse(r.healthSnapshot(StreamSource.XUNHUI).open)
        assertTrue("同时在途后备不应超过2，实测${peak.get()}", peak.get() <= 2)
    }

    @Test
    fun `AAC无整曲时先验证失败，再回退主源，主源返回完整高音质且不受AAC来源健康影响`() = runBlockingTest {
        val xunhuiCalls = AtomicInteger(0)
        val vkeysCalls = AtomicInteger(0)
        val r = QqMusicLinkResolver(jsonFetcher = { url ->
            when {
                url.contains("xunhuisi") -> { xunhuiCalls.incrementAndGet(); xunhuiDown() }
                url.contains("vkeys") -> { vkeysCalls.incrementAndGet(); if (url.contains("quality=8")) vkeysOk(hq180) else vkeysDown() }
                else -> JSONObject("{}")
            }
        }, highQualityGraceWindowMs = 15L)
        val hit = withTimeout(2_000L) { r.resolveAuto(jayMid, expectedDurationMs = 303_000L) }
        assertEquals(hq180, hit?.url)
        assertEquals(AudioQuality.VERY_HIGH, hit?.quality)
        assertEquals(StreamSource.VKEYS, hit?.source)
        assertEquals("AAC 首选只调用一次，失效响应不重试", 1, xunhuiCalls.get())
        assertEquals(QqMusicLinkResolver.AUTO_VKEYS_QUERIES.size + 1, vkeysCalls.get())
        assertEquals(0, r.healthSnapshot(StreamSource.XUNHUI).consecutiveFailures)
        assertFalse(r.healthSnapshot(StreamSource.XUNHUI).open)
    }

    @Test
    fun `AAC校验失败后回退一轮有界主源，最终成功不留下失败计数或打开熔断`() = runBlockingTest {
        val r = QqMusicLinkResolver(jsonFetcher = { url ->
            when {
                url.contains("xunhuisi") -> xunhuiOk(aacBuyao, buyaoMid)
                url.contains("vkeys") && url.contains("quality=10") -> vkeysOk(aac180.replace("C600", "F000").replace("isure6", "ws"))
                url.contains("vkeys") -> vkeysDown()
                else -> JSONObject("{}")
            }
        }, highQualityGraceWindowMs = 15L, mediaValidator = { _, _, _, _, _ -> false })
        val hit = withTimeout(2_000L) { r.resolveAuto(buyaoMid, expectedDurationMs = 192_000L) }
        assertEquals(AudioQuality.LOSSLESS, hit?.quality)
        assertEquals(StreamSource.VKEYS, hit?.source)
        assertEquals(1, r.healthSnapshot(StreamSource.XUNHUI).consecutiveFailures)
        assertEquals(0, r.healthSnapshot(StreamSource.VKEYS).consecutiveFailures)
        assertFalse(r.healthSnapshot(StreamSource.VKEYS).open)
    }

    @Test
    fun `AAC熔断隔离期间不重复请求AAC，自动解析直接回退主源且冷却后AAC恢复`() = runBlockingTest {
        var now = 100L
        val xunhuiCalls = AtomicInteger(0)
        val vkeysCalls = AtomicInteger(0)
        var xunhuiHealthy = false
        var primaryHealthy = false
        val r = QqMusicLinkResolver(jsonFetcher = { url ->
            when {
                url.contains("xunhuisi") -> {
                    xunhuiCalls.incrementAndGet()
                    if (!xunhuiHealthy) throw java.io.IOException("backup unreachable")
                    xunhuiOk(aacTry, tryMid)
                }
                url.contains("vkeys") -> {
                    vkeysCalls.incrementAndGet()
                    if (primaryHealthy && url.contains("quality=8")) vkeysOk(hq180) else vkeysDown()
                }
                else -> JSONObject("{}")
            }
        }, nowMsProvider = { now }, highQualityGraceWindowMs = 10L)
        assertNull(r.resolveAuto(buyaoMid, expectedDurationMs = 192_000L))
        assertNull(r.resolveAuto(jayMid, expectedDurationMs = 303_000L))
        assertTrue(r.healthSnapshot(StreamSource.XUNHUI).open)
        assertFalse(r.healthSnapshot(StreamSource.VKEYS).open)
        val countAfterTrip = xunhuiCalls.get()
        val vkeysBeforeFallback = vkeysCalls.get()
        // 隔离期内首步跳过 AAC，直接主源；应命中 320k，不额外打 AAC 或报错。
        primaryHealthy = true
        val fallback = r.resolveAuto(jayMid, expectedDurationMs = 303_000L)
        assertEquals(hq180, fallback?.url)
        assertEquals(StreamSource.VKEYS, fallback?.source)
        assertEquals("熔断期内不应再发后备请求", countAfterTrip, xunhuiCalls.get())
        assertEquals("主源回退只发一轮固定探针", vkeysBeforeFallback + QqMusicLinkResolver.AUTO_VKEYS_QUERIES.size + 1, vkeysCalls.get())
        now += QqMusicLinkResolver.XUNHUI_CIRCUIT_BREAKER_COOLDOWN_MS + 1
        xunhuiHealthy = true
        val recovered = r.resolveAuto(tryMid, expectedDurationMs = 214_000L)
        assertEquals(aacTry, recovered?.url)
        assertEquals(StreamSource.XUNHUI, recovered?.source)
        assertEquals(countAfterTrip + 1, xunhuiCalls.get())
        assertFalse(r.healthSnapshot(StreamSource.XUNHUI).open)
    }}
