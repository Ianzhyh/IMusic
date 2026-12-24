package com.ianmusica.android.network

import org.json.JSONObject
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.network.QqMusicLinkResolver.Companion.AttemptOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamCandidateAndHealthTest {
    private val full = "http://ws.stream.qqmusic.qq.com/F000003Qui1q2u1Zho.flac?vkey=test"

    @Test
    fun `只接受 QQ 官方音频主机，不接受仿冒域、端口与用户信息`() {
        val good = listOf(
            full,
            full.replace("ws.stream.qqmusic.qq.com", "isure.stream.qqmusic.qq.com"),
            full.replace("ws.stream.qqmusic.qq.com", "dl.stream.qqmusic.qq.com"),
            "https://aqqmusic.tc.qq.com/F000song.flac",
            "http://" + "stream.qqmusic.qq.com/F000song.flac",
            "https://v19.stream.tencentmusic.com/path/F000.ogg",
        )
        good.forEach { assertTrue(it, AudioStreamCandidate.acceptsCandidate(it, requireOfficialHost = true).accepted) }
        val bad = listOf(
            "https://evil.example/F000.mp3",
            "https://ws.stream.qqmusic.qq.com.evil.example/F000.mp3",
            "https://ws.stream.qqmusic.com/F000.mp3",
            "https://user@ws.stream.qqmusic.qq.com/F000.mp3",
            "https://ws.stream.qqmusic.qq.com:8443/F000.mp3",
            "http://1.2.3.4/F000.mp3",
            "ftp://ws.stream.qqmusic.qq.com/F000.mp3",
            "https://ws.stream.qqmusic.qq.com./F000.mp3",
            "",
        )
        bad.forEach { url ->
            assertFalse(url, AudioStreamCandidate.acceptsCandidate(url, requireOfficialHost = true).accepted)
        }
    }

    @Test
    fun `拒绝试听文件和明确的试听标记`() {
        assertTrue(AudioStreamCandidate.isTrialFile("O802ABCDEF.ogg"))
        assertTrue(AudioStreamCandidate.isTrialFile("HTTP://x/a/RS020039.flac?token=1"))
        assertTrue(AudioStreamCandidate.isTrialFile("TS020039.mp3"))
        assertFalse(AudioStreamCandidate.isTrialFile("Rapture.mp3"))
        assertFalse(AudioStreamCandidate.isTrialFile("RS012sAaa.flac"))
        assertFalse(AudioStreamCandidate.isTrialFile("O801whole.ogg"))
        assertFalse(AudioStreamCandidate.isTrialFile("O8M1whole.ogg"))
        assertFalse(AudioStreamCandidate.isTrialFile("F000full.flac"))
        assertTrue(AudioStreamCandidate.acceptsCandidate("https://ws.stream.qqmusic.qq.com/O802truncated.ogg", true).rejectedAsTrial)
        assertTrue(AudioStreamCandidate.acceptsCandidate(full, true, trialFlag = true).rejectedAsTrial)
        assertTrue(AudioStreamCandidate.isTruthyFlag(true))
        assertTrue(AudioStreamCandidate.isTruthyFlag(1))
        assertTrue(AudioStreamCandidate.isTruthyFlag("1"))
        assertFalse(AudioStreamCandidate.isTruthyFlag(0))
        assertFalse(AudioStreamCandidate.isTruthyFlag("0"))
    }

    @Test
    fun `连续协议失败才熔断，按曲缺档不累加，冷却及迟到的成功不越权`() {
        var clock = 0L
        val h = StreamSourceHealth(nowMs = { clock }, failureThreshold = 4, baseCooldownMs = 15_000L)
        h.recordFailure()
        h.recordFailure()
        h.recordFailure()
        assertFalse(h.isOpen())
        h.recordFailure()
        assertTrue(h.isOpen())
        assertEquals(15_000L, h.cooldownRemainingMs())
        h.recordSuccess() // in-flight success from old period
        assertTrue(h.isOpen())
        clock = 15_001L
        assertFalse(h.isOpen())
        h.recordFailure()
        h.recordFailure()
        h.recordFailure()
        h.recordFailure()
        assertEquals(30_000L, h.cooldownRemainingMs())
        repeat(30) { clock += 30_000L; repeat(4) { h.recordFailure() } }
        assertTrue(h.cooldownRemainingMs() <= 300_000L)
        assertTrue(h.isOpen())
        clock += 300_001L
        h.recordSuccess()
        assertFalse(h.isOpen())
        assertEquals(0, h.snapshot().consecutiveFailures)
    }
}

class QqMusicLinkResolverParsingTest {
    private val good = "https://ws.stream.qqmusic.qq.com/F000003Qui1q2u1Zho.flac?vkey=test"

    private fun response(url: String, tv: Boolean = false, extra: JSONObject.() -> Unit = {}): JSONObject =
        JSONObject().apply {
            put("code", 0)
            put("data", JSONObject().apply {
                put("url", url)
                put("kbps", "1644kbps")
                if (tv) put("is_trial", 1)
                extra()
            })
        }

    @Test
    fun `vkeys 网络成功但业务失败不计为健康，纯按曲缺失也不熔断`() = runBlockingTest {
        var clock = 0L
        var payload = JSONObject()
        val r = QqMusicLinkResolver(jsonFetcher = { payload }, nowMsProvider = { clock }, highQualityGraceWindowMs = 20L)
        payload = JSONObject("""{"code":0,"data":{"kbps":"0kbps","size":"0B","url":"$good"}}""")
        assertEquals(AttemptOutcome.UNAVAILABLE, r.probeVkeys("https://api.vkeys.cn/x", "s", "10", AudioQuality.LOSSLESS).outcome)
        assertEquals(0, r.healthSnapshot(StreamSource.VKEYS).consecutiveFailures)
        payload = JSONObject("""{"code":110000,"data":null}""")
        repeat(8) { assertEquals(AttemptOutcome.UNAVAILABLE, r.probeVkeys("https://api.vkeys.cn/x", "s", "10", AudioQuality.LOSSLESS).outcome) }
        assertFalse(r.healthSnapshot(StreamSource.VKEYS).open)
        payload = response(good, tv = true)
        assertTrue(r.probeVkeys("https://api.vkeys.cn/x", "s", "10", AudioQuality.LOSSLESS).rejectedAsTrial)
        payload = response(good)
        assertEquals(AttemptOutcome.ACCEPTED, r.probeVkeys("https://api.vkeys.cn/x", "s", "10", AudioQuality.LOSSLESS).outcome)
        var now = 0L
        val strict = QqMusicLinkResolver(jsonFetcher = { JSONObject("""{"code":500001,"data":{"url":"$good"}}""") }, nowMsProvider = { now }, highQualityGraceWindowMs = 20L)
        repeat(4) {
            assertTrue(strict.probeVkeys("https://api.vkeys.cn/x", "s", "10", AudioQuality.LOSSLESS).outcome == AttemptOutcome.SOURCE_FAILURE)
        }
        assertTrue(strict.healthSnapshot(StreamSource.VKEYS).open)
    }

    @Test
    fun `vkeys 只返回可信整曲且保留最大档位的真实类型`() = runBlockingTest {
        val r = QqMusicLinkResolver(jsonFetcher = { response(good) }, highQualityGraceWindowMs = 20L)
        val hit = r.probeVkeys("https://api.vkeys.cn/x", "s", "10", com.ianmusica.android.domain.AudioQuality.MASTER)
        assertEquals(AttemptOutcome.ACCEPTED, hit.outcome)
        assertEquals(good, hit.candidate?.url)
        assertEquals(StreamSource.VKEYS, hit.candidate?.source)
        val master = response(good.replace("F000003Qui1q2u1Zho.flac", "AI00001diEF43yBtZk.flac"))
        val masterHit = QqMusicLinkResolver(jsonFetcher = { master }, highQualityGraceWindowMs = 20L)
            .probeVkeys("https://api.vkeys.cn/x", "s", "14", AudioQuality.MASTER)
        assertEquals(AudioQuality.MASTER, masterHit.candidate?.quality)
        val wrongHost = QqMusicLinkResolver(jsonFetcher = { response(good.replace("ws.stream.qqmusic.qq.com", "evil.example")) }, highQualityGraceWindowMs = 20L)
        val rejected = wrongHost.probeVkeys("https://api.vkeys.cn/x", "s", "10", com.ianmusica.android.domain.AudioQuality.LOSSLESS)
        assertEquals(AttemptOutcome.UNAVAILABLE, rejected.outcome)
        assertTrue(rejected.rejectedForHost)
    }

    @Test
    fun `tang 普通查询成功但仅给试听时不算完整播放，候选字段可切换正确档位`() = runBlockingTest {
        val r = QqMusicLinkResolver(jsonFetcher = {
            JSONObject().apply {
                put("song_play_url_sq", good.replace("F000003Qui1q2u1Zho.flac", "O802preview.ogg"))
                put("is_try", 0)
            }
        }, highQualityGraceWindowMs = 20L)
        val trial = r.probeTang("https://tang.api.s01s.cn/x", "s", com.ianmusica.android.domain.AudioQuality.LOSSLESS)
        assertEquals(AttemptOutcome.UNAVAILABLE, trial.outcome)
        assertTrue(trial.rejectedAsTrial)
        val whole = QqMusicLinkResolver(jsonFetcher = { JSONObject("""{"song_play_url_hq":"$good"}""") }, highQualityGraceWindowMs = 20L)
        val fullResult = whole.probeTang("https://tang.api.s01s.cn/x", "s", com.ianmusica.android.domain.AudioQuality.LOSSLESS)
        assertEquals(AttemptOutcome.ACCEPTED, fullResult.outcome)
        assertEquals(AudioQuality.LOSSLESS, fullResult.candidate?.quality)
    }

    private fun runBlockingTest(block: suspend () -> Unit) = kotlinx.coroutines.runBlocking { block() }
}
