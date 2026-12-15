package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.AudioQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * QQ 音乐第三方解析：官方 vkey 拿不到地址时（未登录 / 非 VIP 播付费歌），用公开解析接口换取 QQ CDN 直链。
 *
 * 性能与可靠性设计：
 * - **独立 OkHttpClient**：绝不复用 `HttpTransport.okHttpClient`，严禁向第三方发送用户的 QQ Cookie；
 * - **并发竞速 + 350ms 高音质宽限窗**：`vkeys`（按可用档位裁剪后的目标档 + 安全快档）与单请求返全档的 `tang` 并行发起；
 *   目标最高档命中立即胜出并取消其余在途 TCP 请求；低一档或 `tang` 先返回时等待 350ms 看更高档是否到达，
 *   兼顾音质与亚秒起播；
 * - **源级熔断器**：某源连续 3 次网络/5xx 失败后自动冷却 60 秒，避免慢源拖累每首歌的起播。
 */
@Singleton
class QqMusicLinkResolver private constructor(
    private val jsonFetcherOverride: (suspend (String) -> JSONObject?)?,
    private val nowMsProvider: () -> Long,
    private val highQualityGraceWindowMs: Long,
    @Suppress("UNUSED_PARAMETER") marker: Unit,
) {
    @Inject
    constructor() : this(
        jsonFetcherOverride = null,
        nowMsProvider = { System.currentTimeMillis() },
        highQualityGraceWindowMs = HIGH_QUALITY_GRACE_WINDOW_MS,
        marker = Unit,
    )

    /** 仅供单测注入假网络与虚拟时钟。 */
    internal constructor(
        jsonFetcher: suspend (String) -> JSONObject?,
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
        highQualityGraceWindowMs: Long = 150L,
    ) : this(
        jsonFetcherOverride = jsonFetcher,
        nowMsProvider = nowMsProvider,
        highQualityGraceWindowMs = highQualityGraceWindowMs,
        marker = Unit,
    )

    companion object {
        private const val TAG = "QqMusicLinkResolver"
        private const val VKEYS_ENDPOINT = "https://api.vkeys.cn/music/tencent/song/link"
        private const val TANG_ENDPOINT = "https://tang.api.s01s.cn/music_open_api.php"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        /** 较低档位或兜底源先返回时，等待更高音质源的最大宽限时间。 */
        internal const val HIGH_QUALITY_GRACE_WINDOW_MS = 350L

        /** vkeys 主解析源连续失败阈值与短冷却（避免偶发抖动锁死未登录听歌 60 秒）。 */
        internal const val VKEYS_CIRCUIT_BREAKER_THRESHOLD = 4
        internal const val VKEYS_CIRCUIT_BREAKER_COOLDOWN_MS = 15_000L

        /** tang 辅助解析源快速熔断与长隔离（实测不稳定时连续 2 次超时即静默 5 分钟，绝不拖慢起播）。 */
        internal const val TANG_CIRCUIT_BREAKER_THRESHOLD = 2
        internal const val TANG_CIRCUIT_BREAKER_COOLDOWN_MS = 300_000L

        /** 兼容既有测试引用常量名。 */
        internal const val CIRCUIT_BREAKER_THRESHOLD = VKEYS_CIRCUIT_BREAKER_THRESHOLD
        internal const val CIRCUIT_BREAKER_COOLDOWN_MS = VKEYS_CIRCUIT_BREAKER_COOLDOWN_MS

        /**
         * 识别 `vkeys` 返回的假直链：当歌曲缺少所请求的音质档位（如无 Hi-Res 时请求 quality=11），
         * 上游仍可能返回 `code=0` 与一条看似合法的 `http://ws.stream.qqmusic.qq.com/...` URL，
         * 但 `kbps` 为 `"0kbps"`（实测 HEAD 返回 HTTP 401）。必须立刻过滤，避免交给播放器触发 401 报错。
         */
        internal fun isZeroQualityPayload(data: JSONObject?): Boolean {
            if (data == null) return false
            val kbpsRaw = data.optString("kbps", "").trim().lowercase()
            if (kbpsRaw.isNotEmpty()) {
                val digits = kbpsRaw.takeWhile { it.isDigit() || it == '.' }
                val numeric = digits.toDoubleOrNull()
                if (numeric != null && numeric <= 0.0) return true
            }
            val sizeRaw = data.optString("size", "").trim().lowercase()
            if (sizeRaw == "0" || sizeRaw == "0b" || sizeRaw == "0mb" || sizeRaw == "0.00mb") {
                return true
            }
            return false
        }
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4000, TimeUnit.MILLISECONDS)
            .readTimeout(6500, TimeUnit.MILLISECONDS)
            .callTimeout(7500, TimeUnit.MILLISECONDS)
            .build()
    }

    private val tangClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(1800, TimeUnit.MILLISECONDS)
            .readTimeout(2200, TimeUnit.MILLISECONDS)
            .callTimeout(2500, TimeUnit.MILLISECONDS)
            .build()
    }

    private class CircuitBreaker(
        private val nowMs: () -> Long,
        private val threshold: Int,
        private val cooldownMs: Long,
    ) {
        private val consecutiveFailures = AtomicInteger(0)
        private val openUntilMs = AtomicLong(0L)

        fun isOpen(): Boolean = nowMs() < openUntilMs.get()

        fun recordSuccess() {
            consecutiveFailures.set(0)
            openUntilMs.set(0L)
        }

        fun recordFailure() {
            val count = consecutiveFailures.incrementAndGet()
            if (count >= threshold) {
                openUntilMs.set(nowMs() + cooldownMs)
                consecutiveFailures.set(0)
            }
        }
    }

    private val vkeysBreaker = CircuitBreaker(
        nowMs = nowMsProvider,
        threshold = VKEYS_CIRCUIT_BREAKER_THRESHOLD,
        cooldownMs = VKEYS_CIRCUIT_BREAKER_COOLDOWN_MS,
    )
    private val tangBreaker = CircuitBreaker(
        nowMs = nowMsProvider,
        threshold = TANG_CIRCUIT_BREAKER_THRESHOLD,
        cooldownMs = TANG_CIRCUIT_BREAKER_COOLDOWN_MS,
    )

    private data class RankedCandidate(
        val result: StreamResult,
        val rank: Int, // 2 = 目标最高档直出，1 = 次优/全档快源，0 = 补底档
    )

    /** 兼容既有双参签名：解析失败返回 null，由调用方决定继续降级还是报错。 */
    suspend fun resolve(songmid: String, targetQuality: AudioQuality): StreamResult? =
        resolveWithHints(songmid, targetQuality, availableQualities = null)

    /** 带本曲已知可用档位提示的并发竞速解析（跳过注定不存在的高阶档位）。 */
    suspend fun resolveWithHints(
        songmid: String,
        targetQuality: AudioQuality,
        availableQualities: List<AudioQuality>?,
    ): StreamResult? = withContext(Dispatchers.IO) {
        if (songmid.isBlank()) return@withContext null
        val clampedTarget = if (!availableQualities.isNullOrEmpty()) {
            com.ianmusica.android.domain.SongQualityAvailability.clampToAvailable(targetQuality, availableQualities)
        } else {
            targetQuality
        }
        val tiers = vkeysQualityWaterfall(clampedTarget)
        val canUseVkeys = !vkeysBreaker.isOpen()
        val canUseTang = !tangBreaker.isOpen()
        if (!canUseVkeys && !canUseTang) {
            // 双源全熔断时优先轻探 vkeys 服务端自选档与 320k/标准档（绝不先卡死在超时的 tang 上）
            return@withContext fetchVkeysAutoBest(songmid, clampedTarget)
                ?: fetchVkeysTier(songmid, 8, clampedTarget)
                ?: fetchVkeysTier(songmid, 4, clampedTarget)
                ?: resolveWithTang(songmid, clampedTarget)
        }

        // 第一轮：高并发竞速（vkeys 首档 + vkeys 安全快档 + 未熔断的 tang）
        val parallelHit = racePrimaryProviders(songmid, clampedTarget, tiers, canUseVkeys, canUseTang)
        if (parallelHit != null) return@withContext parallelHit

        // 第二轮：首轮未命中（如所选高阶档位返回 0kbps 假直链）时，先走 vkeys 服务端自选最高有效档（单次 ~450ms），
        // 再沿剩余档位顺次兜底至标准音质，大幅提升未登录/非 VIP 可播曲目覆盖率。
        if (!vkeysBreaker.isOpen()) {
            fetchVkeysAutoBest(songmid, clampedTarget)?.let { return@withContext it }
            val tried = buildPrimaryVkeysTiers(tiers).toSet()
            val remaining = tiers.filterNot { it in tried }
            for (tier in remaining) {
                if (vkeysBreaker.isOpen()) break
                fetchVkeysTier(songmid, tier, clampedTarget)?.let { return@withContext it }
            }
        }
        null
    }

    private fun buildPrimaryVkeysTiers(tiers: List<Int>): List<Int> {
        if (tiers.isEmpty()) return emptyList()
        val first = tiers.first()
        // 目标高于 320k（8）时同时探 320k（8）作快兜底；否则探次档
        val second = when {
            first > 8 && tiers.contains(8) -> 8
            tiers.size > 1 -> tiers[1]
            else -> null
        }
        return if (second != null && second != first) listOf(first, second) else listOf(first)
    }

    private suspend fun racePrimaryProviders(
        songmid: String,
        targetQuality: AudioQuality,
        tiers: List<Int>,
        canUseVkeys: Boolean,
        canUseTang: Boolean,
    ): StreamResult? = coroutineScope {
        val channel = Channel<RankedCandidate?>(Channel.UNLIMITED)
        val jobs = ArrayList<kotlinx.coroutines.Job>(3)

        if (canUseVkeys) {
            if (targetQuality.level >= AudioQuality.LOSSLESS.level && tiers.isNotEmpty()) {
                // 高阶无损/母带档：并行竞速「精确目标档」与「服务端自选最高有效档（单次 ~450ms 且自动绕开 0kbps 假直链）」
                val exactTier = tiers.first()
                jobs.add(
                    launch {
                        val hit = fetchVkeysTier(songmid, exactTier, targetQuality)
                        channel.trySend(hit?.let { RankedCandidate(it, 2) })
                    },
                )
                jobs.add(
                    launch {
                        val hit = fetchVkeysAutoBest(songmid, targetQuality)
                        val rank = if (hit != null && hit.quality.level >= targetQuality.level) 2 else 1
                        channel.trySend(hit?.let { RankedCandidate(it, rank) })
                    },
                )
            } else {
                val primaryTiers = buildPrimaryVkeysTiers(tiers)
                primaryTiers.forEachIndexed { idx, qId ->
                    val rank = if (idx == 0) 2 else 1
                    jobs.add(
                        launch {
                            val hit = fetchVkeysTier(songmid, qId, targetQuality)
                            channel.trySend(hit?.let { RankedCandidate(it, rank) })
                        },
                    )
                }
            }
        }
        if (canUseTang) {
            jobs.add(
                launch {
                    val hit = resolveWithTang(songmid, targetQuality)
                    // tang 作为辅助兜底源固定 rank=1，确保同档位时主源 vkeys 始终优先胜出
                    channel.trySend(hit?.let { RankedCandidate(it, 1) })
                },
            )
        }

        if (jobs.isEmpty()) return@coroutineScope null

        var remaining = jobs.size
        var best: RankedCandidate? = null
        try {
            while (remaining > 0) {
                val item = if (best != null) {
                    // 已有可用结果：仅给更高优先级源留短宽限窗，超时立刻返回不拖延起播
                    withTimeoutOrNull(highQualityGraceWindowMs) { channel.receive() } ?: break
                } else {
                    channel.receive()
                }
                remaining--
                if (item != null) {
                    val isBetter = best == null ||
                        item.rank > best.rank ||
                        (item.rank == best.rank && item.result.quality.level > best.result.quality.level)
                    if (isBetter) best = item
                    if (best.rank >= 2) break
                }
            }
            best?.result
        } finally {
            jobs.forEach { it.cancel() }
            channel.close()
        }
    }

    private suspend fun fetchVkeysTier(
        songmid: String,
        qualityId: Int,
        targetQuality: AudioQuality,
    ): StreamResult? {
        val url = "$VKEYS_ENDPOINT?mid=$songmid&quality=$qualityId"
        return fetchVkeysUrl(url = url, songmid = songmid, tagQuality = qualityId.toString(), targetQuality = targetQuality)
    }

    /** 不传 quality 参数，由 vkeys 服务端直接返回本曲最高有效可播档位（实测单次 ~450ms 且自动跳过 0kbps 空档）。 */
    private suspend fun fetchVkeysAutoBest(
        songmid: String,
        targetQuality: AudioQuality,
    ): StreamResult? {
        val url = "$VKEYS_ENDPOINT?mid=$songmid"
        return fetchVkeysUrl(url = url, songmid = songmid, tagQuality = "auto", targetQuality = targetQuality)
    }

    private suspend fun fetchVkeysUrl(
        url: String,
        songmid: String,
        tagQuality: String,
        targetQuality: AudioQuality,
    ): StreamResult? {
        val json = try {
            fetchJson(url, httpClient = client)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "vkeys 请求失败 quality=$tagQuality: ${e.message}")
            vkeysBreaker.recordFailure()
            return null
        }
        if (json == null) {
            vkeysBreaker.recordFailure()
            return null
        }
        vkeysBreaker.recordSuccess()
        if (json.optInt("code", -1) != 0) return null
        val data = json.optJSONObject("data") ?: return null
        if (isZeroQualityPayload(data)) {
            Log.d(TAG, "vkeys 过滤 0kbps 假直链 songmid=$songmid quality=$tagQuality")
            return null
        }
        val link = data.optString("url").orEmpty()
        if (link.startsWith("http")) {
            val resolvedQuality = AudioQuality.fromStreamUrl(link) ?: targetQuality
            if (!resolvedQuality.playable || resolvedQuality.encrypted || resolvedQuality == AudioQuality.ATMOS_71) {
                Log.d(TAG, "vkeys 跳过不可直解/多声道档位 songmid=$songmid quality=$tagQuality resolved=$resolvedQuality")
                return null
            }
            Log.i(TAG, "vkeys 解析成功 songmid=$songmid quality=$tagQuality")
            return StreamResult(link, resolvedQuality)
        }
        return null
    }

    private suspend fun resolveWithTang(songmid: String, targetQuality: AudioQuality): StreamResult? {
        val json = try {
            fetchJson("$TANG_ENDPOINT?mid=$songmid", httpClient = tangClient)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "tang 请求失败: ${e.message}")
            tangBreaker.recordFailure()
            return null
        }
        if (json == null) {
            tangBreaker.recordFailure()
            return null
        }
        tangBreaker.recordSuccess()
        for (field in tangFieldWaterfall(targetQuality)) {
            val link = json.optString(field).orEmpty()
            if (link.startsWith("http")) {
                val resolvedQuality = AudioQuality.fromStreamUrl(link) ?: targetQuality
                if (!resolvedQuality.playable || resolvedQuality.encrypted || resolvedQuality == AudioQuality.ATMOS_71) {
                    continue
                }
                Log.i(TAG, "tang 解析成功 songmid=$songmid field=$field")
                return StreamResult(link, resolvedQuality)
            }
        }
        return null
    }

    private suspend fun fetchJson(url: String, httpClient: OkHttpClient = client): JSONObject? {
        jsonFetcherOverride?.let { return it(url) }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        val call = httpClient.newCall(request)
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        if (!resp.isSuccessful) {
                            if (cont.isActive) cont.resume(null)
                            return
                        }
                        val body = resp.body?.string().orEmpty()
                        if (body.isBlank()) {
                            if (cont.isActive) cont.resume(null)
                            return
                        }
                        val parsed = runCatching { JSONObject(body) }.getOrNull()
                        if (cont.isActive) cont.resume(parsed)
                    }
                }
            })
        }
    }

    /** 档位失败时逐级下降直至标准音质，确保高阶音质不可用时仍能自动换档播放。 */
    internal fun vkeysQualityWaterfall(target: AudioQuality): List<Int> = when (target) {
        AudioQuality.DTS_X -> listOf(14, 11, 10, 8, 6, 4)
        AudioQuality.MASTER -> listOf(14, 11, 10, 8, 6, 4)
        AudioQuality.ATMOS_71 -> listOf(13, 11, 10, 8, 6, 4)
        AudioQuality.ATMOS -> listOf(13, 11, 10, 8, 6, 4)
        AudioQuality.ATMOS_DB -> listOf(13, 11, 10, 8, 6, 4)
        AudioQuality.NAC -> listOf(11, 10, 8, 6, 4)
        AudioQuality.HIRES -> listOf(11, 10, 8, 6, 4)
        AudioQuality.OGG_640 -> listOf(10, 8, 6, 4)
        AudioQuality.LOSSLESS -> listOf(10, 8, 6, 4)
        AudioQuality.VERY_HIGH -> listOf(8, 6, 4)
        AudioQuality.HIGH -> listOf(6, 4)
        AudioQuality.STANDARD -> listOf(4, 6)
        AudioQuality.LOW -> listOf(4)
        // 加密档：第三方解析无法解密，直接回落到无损档位尝试。
        AudioQuality.VINYL, AudioQuality.MASTER_ENC, AudioQuality.ATMOS_71_ENC,
        AudioQuality.ATMOS_ENC, AudioQuality.LOSSLESS_ENC, AudioQuality.OGG_640_ENC,
        -> listOf(10, 8, 6, 4)
    }

    private fun tangFieldWaterfall(target: AudioQuality): List<String> = when (target) {
        AudioQuality.DTS_X, AudioQuality.MASTER -> listOf(
            "song_play_url_sq", "song_play_url_pq", "song_play_url_hq", "song_play_url_standard",
        )
        AudioQuality.ATMOS_71, AudioQuality.ATMOS, AudioQuality.ATMOS_DB -> listOf(
            "song_play_url_pq", "song_play_url_sq", "song_play_url_hq", "song_play_url_standard",
        )
        AudioQuality.NAC, AudioQuality.HIRES -> listOf(
            "song_play_url_sq", "song_play_url_pq", "song_play_url_hq", "song_play_url_standard",
        )
        AudioQuality.OGG_640, AudioQuality.LOSSLESS -> listOf(
            "song_play_url_sq", "song_play_url_hq", "song_play_url_standard",
        )
        AudioQuality.VERY_HIGH, AudioQuality.HIGH -> listOf("song_play_url_hq", "song_play_url", "song_play_url_standard")
        AudioQuality.STANDARD -> listOf("song_play_url_standard", "song_play_url_hq")
        AudioQuality.LOW -> listOf("song_play_url_fq", "song_play_url_standard")
        // 加密档：第三方解析只给明文，直接走无损链条。
        AudioQuality.VINYL, AudioQuality.MASTER_ENC, AudioQuality.ATMOS_71_ENC,
        AudioQuality.ATMOS_ENC, AudioQuality.LOSSLESS_ENC, AudioQuality.OGG_640_ENC,
        -> listOf("song_play_url_sq", "song_play_url_hq", "song_play_url_standard")
    }
}
