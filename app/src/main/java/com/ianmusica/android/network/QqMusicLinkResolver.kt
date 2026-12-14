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

        /** 单源连续网络失败达到阈值后进入熔断冷却。 */
        internal const val CIRCUIT_BREAKER_THRESHOLD = 3
        internal const val CIRCUIT_BREAKER_COOLDOWN_MS = 60_000L
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(3500, TimeUnit.MILLISECONDS)
            .readTimeout(4500, TimeUnit.MILLISECONDS)
            .callTimeout(5500, TimeUnit.MILLISECONDS)
            .build()
    }

    private class CircuitBreaker(private val nowMs: () -> Long) {
        private val consecutiveFailures = AtomicInteger(0)
        private val openUntilMs = AtomicLong(0L)

        fun isOpen(): Boolean = nowMs() < openUntilMs.get()

        fun recordSuccess() {
            consecutiveFailures.set(0)
            openUntilMs.set(0L)
        }

        fun recordFailure() {
            val count = consecutiveFailures.incrementAndGet()
            if (count >= CIRCUIT_BREAKER_THRESHOLD) {
                openUntilMs.set(nowMs() + CIRCUIT_BREAKER_COOLDOWN_MS)
                consecutiveFailures.set(0)
            }
        }
    }

    private val vkeysBreaker = CircuitBreaker(nowMsProvider)
    private val tangBreaker = CircuitBreaker(nowMsProvider)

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
            // 双源全熔断时允许放行一次探测避免永久僵死
            return@withContext resolveWithTang(songmid, clampedTarget)
                ?: tiers.firstOrNull()?.let { fetchVkeysTier(songmid, it, clampedTarget) }
        }

        // 第一轮：高并发竞速（vkeys 首档 + vkeys 安全快档 + tang 单请求全档）
        val parallelHit = racePrimaryProviders(songmid, clampedTarget, tiers, canUseVkeys, canUseTang)
        if (parallelHit != null) return@withContext parallelHit

        // 第二轮：若首轮均无可用链接且 vkeys 未熔断，最多补探剩余档位中前 2 档（避免长串行拖慢）
        if (!vkeysBreaker.isOpen() && tiers.size > 2) {
            val tried = buildPrimaryVkeysTiers(tiers).toSet()
            val remaining = tiers.filterNot { it in tried }.take(2)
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
        if (canUseTang) {
            jobs.add(
                launch {
                    val hit = resolveWithTang(songmid, targetQuality)
                    val rank = if (hit != null && hit.quality.level >= targetQuality.level) 2 else 1
                    channel.trySend(hit?.let { RankedCandidate(it, rank) })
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
        val json = try {
            fetchJson(url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "vkeys 请求失败 quality=$qualityId: ${e.message}")
            vkeysBreaker.recordFailure()
            return null
        }
        if (json == null) {
            vkeysBreaker.recordFailure()
            return null
        }
        vkeysBreaker.recordSuccess()
        if (json.optInt("code", -1) != 0) return null
        val link = json.optJSONObject("data")?.optString("url").orEmpty()
        if (link.startsWith("http")) {
            Log.i(TAG, "vkeys 解析成功 songmid=$songmid quality=$qualityId")
            return StreamResult(link, AudioQuality.fromStreamUrl(link) ?: targetQuality)
        }
        return null
    }

    private suspend fun resolveWithTang(songmid: String, targetQuality: AudioQuality): StreamResult? {
        val json = try {
            fetchJson("$TANG_ENDPOINT?mid=$songmid")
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
                Log.i(TAG, "tang 解析成功 songmid=$songmid field=$field")
                return StreamResult(link, AudioQuality.fromStreamUrl(link) ?: targetQuality)
            }
        }
        return null
    }

    private suspend fun fetchJson(url: String): JSONObject? {
        jsonFetcherOverride?.let { return it(url) }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        val call = client.newCall(request)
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
