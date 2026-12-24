package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.AudioQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CancellationException as CoroutineCancellation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
import java.util.concurrent.atomic.AtomicBoolean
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
 * - **源级熔断器**：传输 / 协议 / 风控失败才累计；vkeys 4 次后先冷却 15 秒，再次失败指数退避；tang 2 次后冷却 300 秒。
 *   曲目缺档或不存在不算整个源故障，不把试听与不可信主机交给播放器。
 * - **独立后备 `xunhui`**：主源均没出链时只请求它一次（AAC），不抢主源高音质，不拿它延长竞速窗口。
 *   返回必须匹配请求的曲目链接、媒体 ID、目录可用档位和真实 CDN 字节；有独立熔断，不阻塞其他源。
 */
@Singleton
class QqMusicLinkResolver private constructor(
    private val jsonFetcherOverride: (suspend (String) -> JSONObject?)?,
    private val nowMsProvider: () -> Long,
    private val highQualityGraceWindowMs: Long,
    private val mediaValidatorOverride: (suspend (String, String, String?, List<AudioQuality>?, Long) -> Boolean)?,
    private val validateMediaOnNetwork: Boolean,
    private val backupHedgeDelayMs: Long,
    @Suppress("UNUSED_PARAMETER") marker: Unit,
) {
    @Inject
    constructor() : this(
        jsonFetcherOverride = null,
        nowMsProvider = { System.currentTimeMillis() },
        highQualityGraceWindowMs = HIGH_QUALITY_GRACE_WINDOW_MS,
        mediaValidatorOverride = null,
        validateMediaOnNetwork = true,
        backupHedgeDelayMs = BACKUP_HEDGE_DELAY_MS,
        marker = Unit,
    )

    /** 仅供单测注入假网络、虚拟时钟；未注入媒体校验器时后备源按保守的目录媒体匹配运行。 */
    internal constructor(
        jsonFetcher: suspend (String) -> JSONObject?,
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
        highQualityGraceWindowMs: Long = 150L,
        mediaValidator: (suspend (String, String, String?, List<AudioQuality>?, Long) -> Boolean)? = null,
        backupHedgeDelayMs: Long = BACKUP_HEDGE_DELAY_MS,
    ) : this(
        jsonFetcherOverride = jsonFetcher,
        nowMsProvider = nowMsProvider,
        highQualityGraceWindowMs = highQualityGraceWindowMs,
        mediaValidatorOverride = mediaValidator,
        validateMediaOnNetwork = false,
        backupHedgeDelayMs = backupHedgeDelayMs,
        marker = Unit,
    )

    companion object {
        private const val TAG = "QqMusicLinkResolver"
        private const val VKEYS_ENDPOINT = "https://api.vkeys.cn/music/tencent/song/link"
        private const val TANG_ENDPOINT = "https://tang.api.s01s.cn/music_open_api.php"
        private const val XUNHUI_ENDPOINT = "https://api.xunhuisi.store/API/QQMusic/Song.php"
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

        /** 巡 Hui 为独立后备；2 次失败短隔离，指数退避到 5 分钟，避免一次冷启动慢就锁死整段听歌。 */
        internal const val XUNHUI_CIRCUIT_BREAKER_THRESHOLD = 2
        internal const val XUNHUI_CIRCUIT_BREAKER_COOLDOWN_MS = 12_000L
        internal const val XUNHUI_CIRCUIT_BREAKER_MAX_COOLDOWN_MS = 300_000L
        internal const val XUNHUI_MEDIA_VALIDATION_TIMEOUT_MS = 2500L
        /** 后备冷启动对冲：主源出链仍优先；若主源迟迟不返回，不等它超时才发起后备。 */
        internal const val BACKUP_HEDGE_DELAY_MS = 150L
        /** 自动模式单曲只请求四个完整档位，从高到低；不再为每个偏好重复发起整组请求。 */
        internal val AUTO_VKEYS_QUERIES: List<Int> = listOf(10, 8, 6, 4)
        /** 最低档先到时的短宽限；只等已经并发的更高档，不开启新一轮串行请求。 */
        internal const val AUTO_HIGHER_QUALITY_GRACE_MS = 100L
        /** 后备解析（含实际媒体校验）同时最多两路，避免快速切歌/预取把源站或本机连接池打到超时。 */
        internal const val XUNHUI_MAX_CONCURRENT_REQUESTS = 2
        internal const val XUNHUI_RETRY_BACKOFF_MS = 120L

        /** 兼容既有测试引用常量名。 */
        internal const val CIRCUIT_BREAKER_THRESHOLD = VKEYS_CIRCUIT_BREAKER_THRESHOLD
        internal const val CIRCUIT_BREAKER_COOLDOWN_MS = VKEYS_CIRCUIT_BREAKER_COOLDOWN_MS

        /** 区分「确实不可用」与「按曲无源」，用于健康的真实回归测试和诊断。 */
        internal enum class AttemptOutcome { ACCEPTED, UNAVAILABLE, SOURCE_FAILURE }

        internal data class ProbeCandidate(
            val url: String,
            val quality: AudioQuality,
            val source: StreamSource,
            val advertisedKbps: Int = 0,
            val mediaDurationMs: Long = 0L,
        )

        internal data class ProbeResult(
            val outcome: AttemptOutcome,
            val candidate: ProbeCandidate? = null,
            val rejectedAsTrial: Boolean = false,
            val rejectedForHost: Boolean = false,
            val transientNetworkFailure: Boolean = false,
        )

        private const val TRIAL_ONLY_RANK = -1
        private const val EMPTY_RESULT_RANK = -2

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

    private val xunhuiClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(2600, TimeUnit.MILLISECONDS)
            .readTimeout(5500, TimeUnit.MILLISECONDS)
            .callTimeout(6500, TimeUnit.MILLISECONDS)
            .build()
    }

    private val vkeysBreaker = StreamSourceHealth(
        nowMs = nowMsProvider,
        failureThreshold = VKEYS_CIRCUIT_BREAKER_THRESHOLD,
        baseCooldownMs = VKEYS_CIRCUIT_BREAKER_COOLDOWN_MS,
    )
    private val tangBreaker = StreamSourceHealth(
        nowMs = nowMsProvider,
        failureThreshold = TANG_CIRCUIT_BREAKER_THRESHOLD,
        baseCooldownMs = TANG_CIRCUIT_BREAKER_COOLDOWN_MS,
    )
    private val xunhuiBreaker = StreamSourceHealth(
        nowMs = nowMsProvider,
        failureThreshold = XUNHUI_CIRCUIT_BREAKER_THRESHOLD,
        baseCooldownMs = XUNHUI_CIRCUIT_BREAKER_COOLDOWN_MS,
        maxCooldownMs = XUNHUI_CIRCUIT_BREAKER_MAX_COOLDOWN_MS,
    )
    private val xunhuiClientInstance: OkHttpClient by lazy { xunhuiClient }
    private val tangClientInstance: OkHttpClient by lazy { tangClient }
    private val vkeysClientInstance: OkHttpClient by lazy { client }
    private val xunhuiApiGate = Semaphore(XUNHUI_MAX_CONCURRENT_REQUESTS)
    private val trialOnlyResult = StreamResult(
        url = null,
        quality = AudioQuality.STANDARD,
        trialRejected = true,
        source = StreamSource.NONE,
    )

    /** 校验后备实际媒体，不把声称的 320kbps 或非空 URL 当作可播放：请求前 1 KiB、moov 与尾 4 KiB。 */
    internal suspend fun validateBackupMedia(
        link: String,
        songmid: String,
        resolvedMediaMid: String?,
        availableQualities: List<AudioQuality>?,
        expectedDurationMs: Long,
    ): Boolean = validateBackupMediaDuration(link, songmid, resolvedMediaMid, availableQualities, expectedDurationMs) >= 0L

    /** 返回通过完整校验后的媒体时长；负值表示校验失败。AAC 的 mvhd 时长可用于播放器尚未解析出时长时的进度条。 */
    internal suspend fun validateBackupMediaDuration(
        link: String,
        songmid: String,
        resolvedMediaMid: String?,
        availableQualities: List<AudioQuality>?,
        expectedDurationMs: Long,
    ): Long = withTimeoutOrNull(XUNHUI_MEDIA_VALIDATION_TIMEOUT_MS) {
        val uri = runCatching { java.net.URI(link) }.getOrNull() ?: return@withTimeoutOrNull -1L
        if (uri.rawQuery.isNullOrEmpty() || uri.rawPath?.substringAfterLast('/').isNullOrEmpty()) return@withTimeoutOrNull -1L
        // 实测后备 CDN 的 moov 都在文件头（faststart），一次 128 KiB Range 即可同时确认 ftyp、容器时长；
        // 不再先取 1 KiB、再逐层探测 atom、再单独取尾，避免把 4 个串行 RTT 都算进起播等待。
        val prefix = runCatching { rangedBytes(link, "bytes=0-131071") }.getOrNull() ?: return@withTimeoutOrNull -1L
        val totalBytes = if (prefix.status == 206) {
            prefix.contentRangeTotalBytes() ?: return@withTimeoutOrNull -1L
        } else {
            prefix.headers["Content-Length"]?.trim()?.toLongOrNull() ?: return@withTimeoutOrNull -1L
        }
        val bytes = prefix.bytes
        if (prefix.status !in 200..206 || bytes.size < 12 || totalBytes < bytes.size.toLong()) return@withTimeoutOrNull -1L
        if (prefix.status == 200 && totalBytes == bytes.size.toLong() && bytes.size >= 131_072) return@withTimeoutOrNull -1L
        val contentType = prefix.headers["Content-Type"].orEmpty().lowercase()
        if (contentType.startsWith("text/") || contentType.contains("json") || contentType.contains("html")) {
            return@withTimeoutOrNull -1L
        }
        // 正常 206 只取前 128 KiB；忽略 Range 的 200 只接受真正完整、小体积且结构有效的文件，不能盲信错误页。
        if (prefix.status == 206 && bytes.size > 131_072) return@withTimeoutOrNull -1L
        val ext = uri.path.orEmpty().substringAfterLast('.', "").lowercase()
        val hasFtyp = String(bytes, 4, 4, Charsets.ISO_8859_1) == "ftyp"
        val isMp3Header = (bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) ||
            ((bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xE0) == 0xE0)
        val isFlacHeader = String(bytes, 0, 4, Charsets.ISO_8859_1) == "fLaC"
        val isOggHeader = String(bytes, 0, 4, Charsets.ISO_8859_1) == "OggS"
        if (ext == "m4a" || ext == "mp4" || ext == "aac") {
            if (!hasFtyp) return@withTimeoutOrNull -1L
        } else if (ext == "mp3") {
            if (!isMp3Header) return@withTimeoutOrNull -1L
        } else if (ext == "flac") {
            if (!isFlacHeader) return@withTimeoutOrNull -1L
        } else if (ext == "ogg") {
            if (!isOggHeader) return@withTimeoutOrNull -1L
        } else if (!hasFtyp && !isMp3Header && !isFlacHeader && !isOggHeader) {
            return@withTimeoutOrNull -1L
        }
        if (totalBytes <= 12_288L) return@withTimeoutOrNull -1L
        var verifiedDurationMs = 0L
        // MP4 moov 通常在文件头；若在尾部则只取尾窗兜底，绝不整首下载后再放行。
        if (ext == "m4a" || ext == "mp4" || ext == "aac") {
            var seconds = mp4DurationSeconds(bytes)
            if (seconds == null || !hasCompleteMoov(bytes)) {
                val tail = runCatching { rangedBytes(link, "bytes=${(totalBytes - 262_144L).coerceAtLeast(0L)}-${totalBytes - 1L}") }.getOrNull()
                    ?: return@withTimeoutOrNull -1L
                if (tail.status != 206) return@withTimeoutOrNull -1L
                seconds = mp4DurationSeconds(tail.bytes)
            }
            if (seconds == null || seconds <= 0.0 || !seconds.isFinite()) return@withTimeoutOrNull -1L
            // 目录已知时用真实 mvhd 时长比对；30 秒试听或半截对象不能靠营销名“320kbps AAC”混过。
            if (expectedDurationMs >= 60_000L && seconds * 1000L < expectedDurationMs * 0.85) return@withTimeoutOrNull -1L
            verifiedDurationMs = (seconds * 1000.0).toLong().coerceAtLeast(1L)
        }
        verifiedDurationMs
    } ?: -1L

    private data class ByteWindow(val status: Int, val headers: Map<String, String>, val bytes: ByteArray, val contentRangeTotalBytes: () -> Long? = { null })

    private suspend fun rangedBytes(url: String, range: String): ByteWindow = suspendCancellableCoroutine { cont ->
        val request = Request.Builder().url(url).header("Range", range).header("User-Agent", USER_AGENT).get().build()
        val call = xunhuiClientInstance.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->

                    if (resp.code !in 200..206) {
                        if (cont.isActive) cont.resume(ByteWindow(resp.code, emptyMap(), ByteArray(0)))
                        return
                    }
                    val body = resp.body ?: run { if (cont.isActive) cont.resume(ByteWindow(resp.code, emptyMap(), ByteArray(0))); return }
                    val maxRead = when {
                        range.startsWith("bytes=0-131071") -> 131_072
                        else -> 262_144
                    }
                    val source = body.source()
                    val bytes = if (resp.code == 206 || (resp.code == 200 && body.contentLength() in 1..maxRead.toLong())) {
                        val out = okio.Buffer()
                        var left = maxRead.toLong()
                        while (left > 0) {
                            val got = source.read(out, left)
                            if (got <= 0) break
                            left -= got
                        }
                        out.readByteArray()
                    } else ByteArray(0)
                    val headersSnapshot = resp.headers.toMultimap().mapValues { it.value.firstOrNull().orEmpty() }
                    val totalFromRange = resp.header("Content-Range")?.substringAfterLast('/')?.trim()?.toLongOrNull()
                    if (cont.isActive) cont.resume(ByteWindow(resp.code, headersSnapshot, bytes, { totalFromRange }))
                }
            }
        })
    }

    /** 确认缓冲区内包含一个完整的顶层 moov，使用 Long 偏移防 32 位大 box 溢出越界。 */
    private fun hasCompleteMoov(bytes: ByteArray): Boolean {
        var offset = 0L
        var hops = 0
        val total = bytes.size.toLong()
        while (offset >= 0L && offset + 8L <= total && hops++ < 16) {
            val idx = offset.toInt()
            val size32 = ((bytes[idx].toLong() and 0xff) shl 24) or
                ((bytes[idx + 1].toLong() and 0xff) shl 16) or
                ((bytes[idx + 2].toLong() and 0xff) shl 8) or
                (bytes[idx + 3].toLong() and 0xff)
            val type = String(bytes, idx + 4, 4, Charsets.ISO_8859_1)
            val boxSize = when (size32) {
                0L -> total - offset
                1L -> {
                    if (offset + 16L > total) return false
                    var s = 0L
                    for (k in 0 until 8) s = (s shl 8) or (bytes[idx + 8 + k].toLong() and 0xff)
                    s
                }
                else -> size32
            }
            if (boxSize < 8L) return false
            if (type == "moov") return boxSize >= 108L && offset + boxSize <= total
            if (boxSize > total - offset) return false
            offset += boxSize
        }
        return false
    }

    /** 只解析 MP4 moov/mvhd 时间标尺与时长，不依赖 Android 框架；无效/版本不认识返回 null。 */
    internal fun mp4DurationSeconds(moov: ByteArray): Double? {
        val pos = indexOfAscii(moov, "mvhd", 0, moov.size) ?: return null
        val payload = pos + 4
        if (payload + 20 > moov.size) return null
        val version = moov[payload].toInt() and 0xff
        fun u32(index: Int): Long = ((moov[index].toLong() and 0xff) shl 24) or ((moov[index + 1].toLong() and 0xff) shl 16) or ((moov[index + 2].toLong() and 0xff) shl 8) or (moov[index + 3].toLong() and 0xff)
        val timeOffset = if (version == 1) payload + 20 else payload + 12
        if (timeOffset + 8 > moov.size) return null
        val timescale = u32(timeOffset)
        val duration = if (version == 1) {
            if (timeOffset + 12 > moov.size) return null
            ((u32(timeOffset + 4).toDouble()) * 4294967296.0) + u32(timeOffset + 8).toDouble()
        } else u32(timeOffset + 4).toDouble()
        return if (timescale > 0L && duration > 0.0) duration / timescale else null
    }

    private fun indexOfAscii(bytes: ByteArray, ascii: String, from: Int, until: Int): Int? {
        if (ascii.isEmpty()) return from
        val end = (until - ascii.length).coerceAtMost(bytes.size - ascii.length)
        var i = from.coerceAtLeast(0)
        while (i <= end) {
            var j = 0
            while (j < ascii.length && bytes[i + j].toInt().toChar() == ascii[j]) j++
            if (j == ascii.length) return i
            i++
        }
        return null
    }

    internal fun healthSnapshot(source: StreamSource): StreamSourceHealth.HealthSnapshot = when (source) {
        StreamSource.VKEYS -> vkeysBreaker.snapshot()
        StreamSource.TANG -> tangBreaker.snapshot()
        StreamSource.XUNHUI -> xunhuiBreaker.snapshot()
        else -> StreamSourceHealth.HealthSnapshot(false, 0, 0L, 0L, 0L)
    }

    internal fun vkeysPrimaryCandidates(tiers: List<Int>): List<Int> = buildPrimaryVkeysTiers(tiers)

    private data class RankedCandidate(
        val hit: StreamResult?,
        val rank: Int, // 2 = 目标最高档直出，1 = 次优/全档快源，0 = 补底档
    )

    private data class RaceOutcome(
        val candidate: StreamResult? = null,
        val anyTrialRejected: Boolean = false,
        val anyVkeysSourceFailure: Boolean = false,
    )

    private data class AutoRaceOutcome(
        val candidate: StreamResult? = null,
        val anyTrialRejected: Boolean = false,
        val anyVkeysSourceFailure: Boolean = false,
        val anyVkeysAccepted: Boolean = false,
    )

    /** 兼容既有双参签名：解析失败返回 null，由调用方决定继续降级还是报错。 */
    suspend fun resolve(songmid: String, targetQuality: AudioQuality): StreamResult? =
        resolveWithHints(songmid, targetQuality, availableQualities = null)

    /** 带本曲已知可用档位提示的并发竞速解析（跳过注定不存在的高阶档位）。 */
    suspend fun resolveWithHints(
        songmid: String,
        targetQuality: AudioQuality,
        availableQualities: List<AudioQuality>?,
        resolvedMediaMid: String? = null,
        expectedDurationMs: Long = 0L,
        skipBackup: Boolean = false,
        strictTarget: Boolean = false,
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
        val backupAllowed = !skipBackup && !xunhuiBreaker.isOpen()

        val hedgeAfterMs = backupHedgeDelayMs
        var rejectedAsTrial = false
        val backupGate = CompletableDeferred<Unit>()
        // 每次解析只有一个共享的 CompletableDeferred 作为成功槽位：谁先拿到完整流谁 complete；
        // 另一方失败只结束自身，绝不会向这个槽位写 null。最后 await 一次，既不会死锁也不会丢成功结果。
        val result = CompletableDeferred<StreamResult>()
        val backupJob = if (backupAllowed) {
            launch {
                withTimeoutOrNull(hedgeAfterMs.coerceAtLeast(0L)) { backupGate.await() }
                if (result.isCompleted) return@launch
                val hit = resolveWithXunhui(
                    songmid, clampedTarget, availableQualities, resolvedMediaMid, expectedDurationMs,
                    retryNetworkOnce = true,
                )
                if (hit?.url != null && !result.isCompleted &&
                    (!strictTarget || (hit.quality == clampedTarget && AudioQuality.fromStreamUrl(hit.url) == clampedTarget))
                ) {
                    result.complete(hit.copy(trialRejected = false))
                }
            }
        } else null

        val primaryJob = launch {
            var fallback: StreamResult? = null
            val first = try {
                if (!canUseVkeys && !canUseTang) {
                    RaceOutcome()
                } else racePrimaryProviders(songmid, clampedTarget, tiers, canUseVkeys, canUseTang, recordHealth = false)
            } catch (e: CoroutineCancellation) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "主源竞速异常: ${e.javaClass.simpleName}", e)
                RaceOutcome()
            }
            val firstCandidate = first.candidate
            rejectedAsTrial = rejectedAsTrial || first.anyTrialRejected
            if (firstCandidate?.url != null && (!strictTarget || (firstCandidate.quality == clampedTarget &&
                    AudioQuality.fromStreamUrl(firstCandidate.url) == clampedTarget))) {
                backupGate.complete(Unit)
                if (first.anyVkeysSourceFailure && firstCandidate.source != StreamSource.VKEYS) vkeysBreaker.recordFailure()
                result.complete(firstCandidate.copy(trialRejected = false))
                return@launch
            }
            // 首轮主源按曲无档时把剩余档位试完；只有整首都没出链才记一次源故障，
            // 避免先到的风控把同一首仍能出链的 320k / 标准 AAC 提前熔断。
            var primaryFailed = first.anyVkeysSourceFailure == true
            var primaryAccepted = false
            if (canUseVkeys) {
                val auto = fetchVkeysAutoProbe(songmid, clampedTarget)
                if (auto.outcome == AttemptOutcome.SOURCE_FAILURE) primaryFailed = true
                rejectedAsTrial = rejectedAsTrial || auto.rejectedAsTrial
                auto.candidate?.let { probed ->
                    val q = AudioQuality.fromStreamUrl(probed.url) ?: clampedTarget
                    if (q.playable && !q.encrypted && q != AudioQuality.ATMOS_71) {
                        fallback = StreamResult(probed.url, q, source = StreamSource.VKEYS)
                        primaryAccepted = true
                    }
                }
                if (fallback == null && !strictTarget) {
                    val tried = if (clampedTarget.level >= AudioQuality.LOSSLESS.level && tiers.isNotEmpty()) {
                        setOf(tiers.first())
                    } else {
                        buildPrimaryVkeysTiers(tiers).toSet()
                    }
                    for (tier in tiers.filterNot { it in tried }) {
                        val candidate = fetchVkeysTier(songmid, tier, clampedTarget, recordHealth = false)
                        rejectedAsTrial = rejectedAsTrial || candidate?.trialRejected == true
                        if (candidate?.url != null) {
                            fallback = candidate
                            primaryAccepted = true
                            break
                        }
                    }
                }
            }
            backupGate.complete(Unit)
            if (fallback?.url != null && (!strictTarget || (fallback.quality == clampedTarget &&
                    AudioQuality.fromStreamUrl(fallback.url) == clampedTarget))) {
                if (primaryAccepted) vkeysBreaker.recordSuccess()
                result.complete(fallback.copy(trialRejected = false))
                return@launch
            }
            if (canUseVkeys && primaryFailed) vkeysBreaker.recordFailure()
            if (!skipBackup && backupJob == null && !xunhuiBreaker.isOpen() && !result.isCompleted) {
                val lateHit = resolveWithXunhui(
                    songmid, clampedTarget, availableQualities, resolvedMediaMid, expectedDurationMs,
                    retryNetworkOnce = true,
                )
                if (lateHit?.url != null && (!strictTarget || (lateHit.quality == clampedTarget &&
                        AudioQuality.fromStreamUrl(lateHit.url) == clampedTarget))) {
                    result.complete(lateHit.copy(trialRejected = false))
                }
            }
        }

        // 只要任一线路成功 complete，立即拿到结果并取消另一条；两条都失败后 join 正常结束，返回 null。
        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
        val winner: StreamResult? = if (backupJob != null) {
            kotlinx.coroutines.selects.select<StreamResult?> {
                result.onAwait { it }
                primaryJob.onJoin { if (result.isCompleted) result.getCompleted() else null }
                backupJob.onJoin { if (result.isCompleted) result.getCompleted() else null }
            } ?: run {
                // 一个任务结束时另一个可能还活着（例如主源已失败、后备仍在途）。
                // 等剩余任务或成功结果先到，绝不在第一条 Job 结束时提前返回无源。
                val remaining = if (primaryJob.isCompleted) backupJob else primaryJob
                kotlinx.coroutines.selects.select<StreamResult?> {
                    result.onAwait { it }
                    remaining.onJoin { if (result.isCompleted) result.getCompleted() else null }
                }
            }
        } else {
            kotlinx.coroutines.selects.select<StreamResult?> {
                result.onAwait { it }
                primaryJob.onJoin { if (result.isCompleted) result.getCompleted() else null }
            }
        }
        backupGate.complete(Unit)
        primaryJob.cancel()
        backupJob?.cancel()
        return@withContext winner?.copy(trialRejected = false)
    }

    /**
     * 自动模式（AAC 首选）：先只请求一个完整 AAC 候选；验证通过立即返回，不等待其他音源、不探测高音质档。
     * 仅当 AAC 失败（熔断/无可用/校验失败）时，再走现有主源有界竞速；手动音质仍走原流程，不受此策略影响。
     * skipBackup=true 用于只允许主源的调用（如官方本地链流程）；默认 false 才是用户自动模式的 AAC 首选。
     */
    suspend fun resolveAuto(
        songmid: String,
        availableQualities: List<AudioQuality>? = null,
        resolvedMediaMid: String? = null,
        expectedDurationMs: Long = 0L,
        skipBackup: Boolean = false,
    ): StreamResult? = withContext(Dispatchers.IO) {
        if (songmid.isBlank()) return@withContext null
        val startedMs = nowMsProvider()
        fun elapsedMs(): Long = (nowMsProvider() - startedMs).coerceAtLeast(0L)

        // 第一步只打一个 AAC 入口：巡 Hui 完整 AAC。有效命中立刻返回，不碰主源也不并发试其他档。
        if (!skipBackup) {
            var aac: StreamResult? = null
            if (!xunhuiBreaker.isOpen()) {
                aac = resolveWithXunhui(
                    songmid, AudioQuality.STANDARD, availableQualities, resolvedMediaMid, expectedDurationMs,
                    retryNetworkOnce = true,
                )
            }
            if (aac?.url != null && aac.quality == AudioQuality.STANDARD && !aac.trialRejected) {
                Log.i(TAG, "自动解析完成 source=${aac.source} quality=${aac.quality} elapsedMs=${elapsedMs()}")
                return@withContext aac.copy(trialRejected = false)
            }
        }

        // 第二步仅作 AAC 不可用时的回退：主源只做一轮有界并发，保留其完整高音质能力，不再叠加后备对冲。
        val primary = resolveAutoPrimary(songmid, canUseTang = !skipBackup)
        Log.i(TAG, "自动解析完成 source=${primary?.source ?: StreamSource.NONE} quality=${primary?.quality ?: AudioQuality.STANDARD} elapsedMs=${elapsedMs()}")
        primary?.takeIf { it.url != null }?.copy(trialRejected = false)
    }

    /**
     * AAC 不可用时的主源回退：每首只发一轮有界并发探针（四个完整档 + auto，外加 tang），
     * 不按每个偏好重复发起整组请求；已并发的更高档先到可短等择优，不另起新请求。
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private suspend fun raceAutoProviders(
        songmid: String,
        canUseVkeys: Boolean,
        canUseTang: Boolean,
    ): AutoRaceOutcome = coroutineScope {
        val channel = Channel<RankedCandidate>(Channel.UNLIMITED)
        val jobs = ArrayList<kotlinx.coroutines.Job>(AUTO_VKEYS_QUERIES.size + 2)
        val anyTrialRejected = AtomicBoolean(false)
        val anyVkeysSourceFailure = AtomicBoolean(false)
        val anyVkeysAccepted = AtomicBoolean(false)
        fun reportEmpty(trial: Boolean) {
            if (trial) anyTrialRejected.set(true)
            channel.trySend(RankedCandidate(null, if (trial) TRIAL_ONLY_RANK else EMPTY_RESULT_RANK))
        }
        if (canUseVkeys) {
            val queries: List<Int?> = AUTO_VKEYS_QUERIES.map { it as Int? } + listOf<Int?>(null)
            for (qualityId in queries) {
                jobs += launch {
                    val tag = qualityId?.toString() ?: "auto"
                    val url = if (qualityId == null) "$VKEYS_ENDPOINT?mid=$songmid"
                    else "$VKEYS_ENDPOINT?mid=$songmid&quality=$qualityId"
                    val probe = probeVkeys(url, songmid, tag, AudioQuality.LOSSLESS, recordHealth = false)
                    if (probe.outcome == AttemptOutcome.SOURCE_FAILURE) anyVkeysSourceFailure.set(true)
                    val hit = probe.candidate?.let { candidate ->
                        AudioQuality.fromStreamUrl(candidate.url)
                            ?.takeIf { it.playable && !it.encrypted && it != AudioQuality.ATMOS_71 }
                            ?.let { quality -> StreamResult(candidate.url, quality, source = StreamSource.VKEYS) }
                    }
                    if (hit?.url != null) {
                        anyVkeysAccepted.set(true)
                        channel.trySend(RankedCandidate(hit, hit.quality.level))
                    } else reportEmpty(probe.rejectedAsTrial)
                }
            }
        }
        if (canUseTang) {
            jobs += launch {
                val hit = resolveWithTang(songmid, AudioQuality.LOSSLESS)
                if (hit?.url != null) channel.trySend(RankedCandidate(hit, hit.quality.level))
                else reportEmpty(hit?.trialRejected == true)
            }
        }
        if (jobs.isEmpty()) return@coroutineScope AutoRaceOutcome()
        var remaining = jobs.size
        var best: RankedCandidate? = null
        try {
            while (remaining > 0) {
                val item = if (best != null) {
                    withTimeoutOrNull(AUTO_HIGHER_QUALITY_GRACE_MS) { channel.receive() } ?: break
                } else channel.receive()
                remaining--
                if (item.rank >= 0) {
                    val candidate = item.hit ?: continue
                    val isBetter = best == null || item.rank > best.rank ||
                        (item.rank == best.rank && candidate.quality.level > (best.hit?.quality?.level ?: Int.MIN_VALUE))
                    if (isBetter) best = item
                    if (best.rank >= AudioQuality.LOSSLESS.level) break
                }
            }
            AutoRaceOutcome(
                candidate = best?.hit,
                anyTrialRejected = anyTrialRejected.get(),
                anyVkeysSourceFailure = anyVkeysSourceFailure.get(),
                anyVkeysAccepted = anyVkeysAccepted.get(),
            )
        } finally {
            jobs.forEach { it.cancel() }
            channel.close()
        }
    }

    /** 自动模式的回退链：单轮有界主源竞速，整首都没有完整流才记一次源状态。 */
    private suspend fun resolveAutoPrimary(
        songmid: String,
        canUseTang: Boolean = true,
    ): StreamResult? = coroutineScope {
        val canUseVkeys = !vkeysBreaker.isOpen()
        val canUseTangNow = canUseTang && !tangBreaker.isOpen()
        if (!canUseVkeys && !canUseTangNow) return@coroutineScope null
        val outcome = try {
            raceAutoProviders(songmid, canUseVkeys, canUseTangNow)
        } catch (e: CoroutineCancellation) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "自动解析主源异常: ${e.javaClass.simpleName}", e)
            AutoRaceOutcome()
        }
        // 每首只记一次源状态：同曲其他档位风控不能把仍有整曲命中的源误熔断。
        if (outcome.anyVkeysAccepted) vkeysBreaker.recordSuccess()
        else if (canUseVkeys && outcome.anyVkeysSourceFailure) vkeysBreaker.recordFailure()
        outcome.candidate?.takeIf { it.url != null }?.copy(trialRejected = false)
    }
    private fun buildPrimaryVkeysTiers(tiers: List<Int>): List<Int> {
        if (tiers.isEmpty()) return emptyList()
        val first = tiers.first()
        // 自动/低偏好仍必须带上最高有损档 320k（8），否则部分歌曲只返回 8 而自动、6、4 全被风控。
        // 用户显式选无损/母带时，也在快窗并行探 320k 作兜底。高音质档之间保持原有阶梯。
        val second = when {
            tiers.contains(8) && first != 8 -> 8
            tiers.size > 1 -> tiers[1]
            else -> null
        }
        return if (second != null && second != first) listOf(first, second) else listOf(first)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private suspend fun racePrimaryProviders(
        songmid: String,
        targetQuality: AudioQuality,
        tiers: List<Int>,
        canUseVkeys: Boolean,
        canUseTang: Boolean,
        recordHealth: Boolean = true,
    ): RaceOutcome = coroutineScope {
        // 竞速内只汇报实际拿到的完整候选；不再用可空 Channel 混传 null（null 在 Kotlin 中表示 close）。
        val channel = Channel<RankedCandidate>(Channel.UNLIMITED)
        val jobs = ArrayList<kotlinx.coroutines.Job>(3)
        val anyTrialRejected = AtomicBoolean(false)
        val anyVkeysSourceFailure = AtomicBoolean(false)
        fun reportEmpty(trial: Boolean) {
            if (trial) anyTrialRejected.set(true)
            channel.trySend(RankedCandidate(null, if (trial) TRIAL_ONLY_RANK else EMPTY_RESULT_RANK))
        }

        if (canUseVkeys) {
            if (targetQuality.level >= AudioQuality.LOSSLESS.level && tiers.isNotEmpty()) {
                val exactTier = tiers.first()
                jobs.add(launch {
                    val probe = probeVkeys("$VKEYS_ENDPOINT?mid=$songmid&quality=$exactTier", songmid, exactTier.toString(), targetQuality, recordHealth)
                    if (probe.outcome == AttemptOutcome.SOURCE_FAILURE) anyVkeysSourceFailure.set(true)
                    val hit = probe.candidate?.let { c -> AudioQuality.fromStreamUrl(c.url)?.let { q -> StreamResult(c.url, q, source = StreamSource.VKEYS) } }
                    if (hit?.url != null) channel.trySend(RankedCandidate(hit, 2)) else reportEmpty(probe.rejectedAsTrial)
                })
                jobs.add(launch {
                    val probe = probeVkeys("$VKEYS_ENDPOINT?mid=$songmid", songmid, "auto", targetQuality, recordHealth)
                    if (probe.outcome == AttemptOutcome.SOURCE_FAILURE) anyVkeysSourceFailure.set(true)
                    val hit = probe.candidate?.let { c -> AudioQuality.fromStreamUrl(c.url)?.let { q -> StreamResult(c.url, q, source = StreamSource.VKEYS) } }
                    val rank = if (hit != null && hit.quality.level >= targetQuality.level) 2 else 1
                    if (hit?.url != null) channel.trySend(RankedCandidate(hit, rank)) else reportEmpty(probe.rejectedAsTrial)
                })
            } else {
                buildPrimaryVkeysTiers(tiers).forEachIndexed { idx, qId ->
                    val rank = if (idx == 0) 2 else 1
                    jobs.add(launch {
                        val probe = probeVkeys("$VKEYS_ENDPOINT?mid=$songmid&quality=$qId", songmid, qId.toString(), targetQuality, recordHealth)
                        if (probe.outcome == AttemptOutcome.SOURCE_FAILURE) anyVkeysSourceFailure.set(true)
                        val hit = probe.candidate?.let { c -> AudioQuality.fromStreamUrl(c.url)?.let { q -> StreamResult(c.url, q, source = StreamSource.VKEYS) } }
                        if (hit?.url != null) channel.trySend(RankedCandidate(hit, rank)) else reportEmpty(probe.rejectedAsTrial)
                    })
                }
            }
        }
        if (canUseTang) {
            jobs.add(launch {
                val hit = resolveWithTang(songmid, targetQuality)
                if (hit?.url != null) channel.trySend(RankedCandidate(hit, 1)) else reportEmpty(hit?.trialRejected == true)
            })
        }
        if (jobs.isEmpty()) return@coroutineScope RaceOutcome(anyTrialRejected = anyTrialRejected.get())

        var remaining = jobs.size
        var best: RankedCandidate? = null
        try {
            while (remaining > 0) {
                val item = if (best != null) {
                    withTimeoutOrNull(highQualityGraceWindowMs) { channel.receive() } ?: break
                } else {
                    // 每个子任务无论成功、试听还是空结果都发一个条目；失败/试听用负 rank 且 hit=null。
                    channel.receive()
                }
                remaining--
                if (item.rank >= 0) {
                    val candidateResult = item.hit ?: continue
                    val isBetter = best == null || item.rank > best.rank ||
                        (item.rank == best.rank && candidateResult.quality.level > (best.hit?.quality?.level ?: Int.MIN_VALUE))
                    if (isBetter) best = item
                    if (best.rank >= 2) break
                }
            }
            RaceOutcome(candidate = best?.hit, anyTrialRejected = anyTrialRejected.get(), anyVkeysSourceFailure = anyVkeysSourceFailure.get())
        } finally {
            jobs.forEach { it.cancel() }
            channel.close()
        }
    }
    private suspend fun fetchVkeysTier(
        songmid: String,
        qualityId: Int,
        targetQuality: AudioQuality,
        recordHealth: Boolean = true,
    ): StreamResult? {
        val url = "$VKEYS_ENDPOINT?mid=$songmid&quality=$qualityId"
        val probe = probeVkeys(url, songmid, qualityId.toString(), targetQuality, recordHealth)
        return probe.candidate?.let { hit ->
            val resolvedQuality = AudioQuality.fromStreamUrl(hit.url) ?: targetQuality
            if (!resolvedQuality.playable || resolvedQuality.encrypted || resolvedQuality == AudioQuality.ATMOS_71) return null
            StreamResult(hit.url, resolvedQuality, source = StreamSource.VKEYS)
        }
    }

    /** 不传 quality 参数，由 vkeys 服务端直接返回本曲最高有效可播档位（实测单次 ~450ms 且自动跳过 0kbps 空档）。 */
    private suspend fun fetchVkeysAutoBest(
        songmid: String,
        targetQuality: AudioQuality,
        recordHealth: Boolean = true,
    ): StreamResult? {
        val url = "$VKEYS_ENDPOINT?mid=$songmid"
        return fetchVkeysUrl(url = url, songmid = songmid, tagQuality = "auto", targetQuality = targetQuality, recordHealth = recordHealth)
    }

    private suspend fun fetchVkeysAutoProbe(songmid: String, targetQuality: AudioQuality): ProbeResult =
        probeVkeys("$VKEYS_ENDPOINT?mid=$songmid", songmid, "auto", targetQuality, recordHealth = false)

    private suspend fun fetchVkeysUrl(
        url: String,
        songmid: String,
        tagQuality: String,
        targetQuality: AudioQuality,
        recordHealth: Boolean = true,
    ): StreamResult? {
        return probeVkeys(url, songmid, tagQuality, targetQuality, recordHealth).candidate?.let { hit ->
            val resolvedQuality = AudioQuality.fromStreamUrl(hit.url) ?: targetQuality
            if (!resolvedQuality.playable || resolvedQuality.encrypted || resolvedQuality == AudioQuality.ATMOS_71) return null
            StreamResult(hit.url, resolvedQuality, source = StreamSource.VKEYS)
        }
    }

    /**
     * 完整校验 vkeys 的响应：没有拿到非空 URL 不能记为健康；上游错误与按曲缺档分开处理；
     * 试听 / 主机不匹配不计为源故障，但作为明确的无整曲结果返回，防止外层误报普通网络错误。
     */
    internal suspend fun probeVkeys(
        url: String,
        songmid: String,
        tagQuality: String,
        targetQuality: AudioQuality,
        recordHealth: Boolean = true,
    ): ProbeResult {
        val json = try {
            fetchJson(url, httpClient = client)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "vkeys 请求失败 quality=$tagQuality: ${e.message}")
            if (recordHealth) vkeysBreaker.recordFailure()
            return ProbeResult(AttemptOutcome.SOURCE_FAILURE)
        }
        if (json == null) {
            if (recordHealth) vkeysBreaker.recordFailure()
            return ProbeResult(AttemptOutcome.SOURCE_FAILURE)
        }
        val payloadTrial = AudioStreamCandidate.isTruthyFlag(json.opt("is_trial")) ||
            AudioStreamCandidate.isTruthyFlag(json.opt("isTry")) ||
            AudioStreamCandidate.isTruthyFlag(json.opt("data")?.let { (it as? JSONObject)?.opt("is_trial") })
        val code = json.optInt("code", -1)
        val rawData = json.optJSONObject("data")
        val link = rawData?.optString("url").orEmpty()
        val trialFlag = AudioStreamCandidate.isTruthyFlag(rawData?.opt("is_trial")) ||
            AudioStreamCandidate.isTruthyFlag(rawData?.opt("isTry")) || payloadTrial
        if (code != 0) {
            // 该服务连风控、限流、上游错误也用 HTTP 200 包裹。只有明确的「按曲查无结果」不熔断；
            // 不能把 110001 等 data:null 一律当按曲缺档，否则持续风控会重发每一档并拖慢后备。
            if (AudioStreamCandidate.isVkeysAuthOrRiskFailure(code, json.optString("message"))) {
                Log.w(TAG, "vkeys 风控/上游异常 quality=$tagQuality code=$code")
                if (recordHealth) vkeysBreaker.recordFailure()
                return ProbeResult(AttemptOutcome.SOURCE_FAILURE)
            }
            if (rawData == null) {
                Log.i(TAG, "vkeys 无可用结果 quality=$tagQuality code=$code")
                return ProbeResult(AttemptOutcome.UNAVAILABLE)
            }
            Log.w(TAG, "vkeys 业务失败 quality=$tagQuality code=$code")
            if (recordHealth) vkeysBreaker.recordFailure()
            return ProbeResult(AttemptOutcome.SOURCE_FAILURE)
        }
        if (rawData == null) {
            // code=0 但没有 data：可能是按曲缺档，不是健康出链，也不直接把整源熔断。
            return ProbeResult(AttemptOutcome.UNAVAILABLE)
        }
        if (isZeroQualityPayload(rawData)) {
            Log.d(TAG, "vkeys 过滤 0kbps 假直链 songmid=$songmid quality=$tagQuality")
            return ProbeResult(AttemptOutcome.UNAVAILABLE)
        }
        val verified = AudioStreamCandidate.acceptsCandidate(link, requireOfficialHost = true, trialFlag = trialFlag)
        if (!verified.accepted) {
            if (verified.rejectedAsTrial) Log.i(TAG, "vkeys 拒绝试听对象 quality=$tagQuality")
            else Log.w(TAG, "vkeys 拒绝非白名单主机 quality=$tagQuality")
            return ProbeResult(AttemptOutcome.UNAVAILABLE, rejectedAsTrial = verified.rejectedAsTrial, rejectedForHost = verified.rejectedForHost)
        }
        val resolvedQuality = AudioQuality.fromStreamUrl(link) ?: targetQuality
        if (!resolvedQuality.playable || resolvedQuality.encrypted || resolvedQuality == AudioQuality.ATMOS_71) {
            Log.d(TAG, "vkeys 跳过不可直解/多声道档位 songmid=$songmid quality=$tagQuality resolved=$resolvedQuality")
            return ProbeResult(AttemptOutcome.UNAVAILABLE)
        }
        if (recordHealth) vkeysBreaker.recordSuccess()
        Log.i(TAG, "vkeys 解析成功 songmid=$songmid quality=$tagQuality")
        return ProbeResult(
            AttemptOutcome.ACCEPTED,
            ProbeCandidate(link, resolvedQuality, StreamSource.VKEYS),
        )
    }

    private suspend fun resolveWithTang(songmid: String, targetQuality: AudioQuality): StreamResult? {
        val result = probeTang("$TANG_ENDPOINT?mid=$songmid", songmid, targetQuality)
        return result.candidate?.let { StreamResult(it.url, it.quality, source = StreamSource.TANG) }
            ?: if (result.rejectedAsTrial) trialOnlyResult.copy(quality = targetQuality) else null
    }

    internal suspend fun probeTang(
        url: String,
        songmid: String,
        targetQuality: AudioQuality,
    ): ProbeResult {
        val json = try {
            fetchJson(url, httpClient = tangClientInstance)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "tang 请求失败: ${e.message}")
            tangBreaker.recordFailure()
            return ProbeResult(AttemptOutcome.SOURCE_FAILURE)
        }
        if (json == null) {
            tangBreaker.recordFailure()
            return ProbeResult(AttemptOutcome.SOURCE_FAILURE)
        }
        val shapeError = json.optInt("code", 0) != 0 && json.optString("song_play_url_sq").isBlank() &&
            json.optString("song_play_url_hq").isBlank() && json.optString("song_play_url_standard").isBlank() &&
            json.optString("song_play_url_pq").isBlank() && json.optString("song_play_url_fq").isBlank() &&
            json.optString("song_play_url").isBlank()
        if (shapeError) {
            tangBreaker.recordFailure()
            return ProbeResult(AttemptOutcome.SOURCE_FAILURE)
        }
        var sawTrial = false
        val trialFlag = listOf("is_trial", "isTry", "is_try").any { AudioStreamCandidate.isTruthyFlag(json.opt(it)) }
        for (field in tangFieldWaterfall(targetQuality)) {
            val link = json.optString(field).orEmpty()
            val verified = AudioStreamCandidate.acceptsCandidate(link, requireOfficialHost = true, trialFlag = trialFlag)
            if (!verified.accepted) {
                if (verified.rejectedAsTrial) sawTrial = true
                continue
            }
            val resolvedQuality = AudioQuality.fromStreamUrl(link) ?: targetQuality
            if (!resolvedQuality.playable || resolvedQuality.encrypted || resolvedQuality == AudioQuality.ATMOS_71) continue
            tangBreaker.recordSuccess()
            Log.i(TAG, "tang 解析成功 songmid=$songmid field=$field skippedTrial=$sawTrial")
            return ProbeResult(
                AttemptOutcome.ACCEPTED,
                ProbeCandidate(link, resolvedQuality, StreamSource.TANG),
            )
        }
        // 正常成功壳子却没有可用整曲只是按曲缺档：不擅自累计源失败，也不把这次记成健康出链。
        return ProbeResult(AttemptOutcome.UNAVAILABLE, rejectedAsTrial = sawTrial, rejectedForHost = json.length() == 0)
    }


    private suspend fun resolveWithXunhui(
        songmid: String,
        targetQuality: AudioQuality,
        availableQualities: List<AudioQuality>?,
        resolvedMediaMid: String?,
        expectedDurationMs: Long,
        retryNetworkOnce: Boolean = false,
    ): StreamResult? {
        val query = try {
            java.net.URLEncoder.encode(songmid, "UTF-8")
        } catch (e: java.io.UnsupportedEncodingException) {
            return null
        }
        val url = "$XUNHUI_ENDPOINT?mid=$query&type=json"
        // 透明重试时首次暂不记账；若重试成功不留下失败计数或已打开的熔断，只按最终结果记一次。
        var result = xunhuiApiGate.withPermit {
            probeXunhui(
                url, songmid, targetQuality, availableQualities, resolvedMediaMid, expectedDurationMs,
                recordHealth = !retryNetworkOnce,
            )
        }
        if (retryNetworkOnce && result.outcome == AttemptOutcome.SOURCE_FAILURE && result.transientNetworkFailure) {
            // 只对偶发超时/断流透明重试一次，退避后重新排队；不重试无效字节/假直链。
            delay(XUNHUI_RETRY_BACKOFF_MS)
            result = xunhuiApiGate.withPermit {
                probeXunhui(
                    url, songmid, targetQuality, availableQualities, resolvedMediaMid, expectedDurationMs,
                    recordHealth = true,
                )
            }
        } else if (retryNetworkOnce) {
            if (result.outcome == AttemptOutcome.SOURCE_FAILURE) xunhuiBreaker.recordFailure()
            else if (result.outcome == AttemptOutcome.ACCEPTED) xunhuiBreaker.recordSuccess()
        }
        return result.candidate?.let {
            StreamResult(it.url, it.quality, source = StreamSource.XUNHUI, durationMs = it.mediaDurationMs)
        }
            ?: if (result.rejectedAsTrial) trialOnlyResult.copy(quality = targetQuality) else null
    }
    /**
     * 独立后备的纯 JSON 解析（不做 I/O）：仅接受带原曲 mid 的官方详情链接与 QQ 官方音频域。
     * 后端声称的 320 kbps AAC 不等于真实码率：标签仅记录，最终档位由已验证的 CDN 字节决定。
     * 错误码需区分缺歌/风控与传输故障；拒绝标记过的试听或不可播放档位，不让其污染健康状态。
     */
    internal suspend fun probeXunhui(
        url: String,
        songmid: String,
        targetQuality: AudioQuality,
        availableQualities: List<AudioQuality>?,
        resolvedMediaMid: String? = null,
        expectedDurationMs: Long = 0L,
        recordHealth: Boolean = true,
    ): ProbeResult {
        val json = try {
            fetchJson(url, httpClient = xunhuiClientInstance)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "xunhui 请求失败: ${e.javaClass.simpleName} mid=$songmid")
            if (recordHealth) xunhuiBreaker.recordFailure()
            return ProbeResult(AttemptOutcome.SOURCE_FAILURE, transientNetworkFailure = true)
        }
        if (json == null) {
            if (recordHealth) xunhuiBreaker.recordFailure()
            return ProbeResult(AttemptOutcome.SOURCE_FAILURE, transientNetworkFailure = true)
        }
        val code = json.optInt("code", -1)
        if (code != 200) {
            Log.w(TAG, "xunhui 无可用结果 code=$code")
            // 鉴权、限流、临时服务端故障不能把整个源判成坏源；曲目缺失/参数错也不熔断。
            val retryable = code == 429 || code >= 500
            if (retryable && recordHealth) xunhuiBreaker.recordFailure()
            return ProbeResult(
                if (retryable) AttemptOutcome.SOURCE_FAILURE else AttemptOutcome.UNAVAILABLE,
                transientNetworkFailure = retryable,
            )
        }
        val link = json.optString("music_url").trim()
        val providerLink = json.optString("link").trim()
        val trialFlag = listOf("is_trial", "isTry", "is_try").any { AudioStreamCandidate.isTruthyFlag(json.opt(it)) } ||
            json.optString("quality").contains("试听")
        val verified = AudioStreamCandidate.acceptsCandidate(link, requireOfficialHost = true, trialFlag = trialFlag)
        if (!verified.accepted) {
            if (verified.rejectedAsTrial) {
                Log.i(TAG, "xunhui 拒绝试听对象")
                return ProbeResult(AttemptOutcome.UNAVAILABLE, rejectedAsTrial = true)
            }
            // 服务返回成功壳却没有可用的官方 CDN 地址，可能是上游风控/协议变动；不能记健康。
            if (recordHealth) xunhuiBreaker.recordFailure()
            return ProbeResult(AttemptOutcome.SOURCE_FAILURE, rejectedForHost = true)
        }
        if (!AudioStreamCandidate.matchesCatalogMedia(link, songmid, resolvedMediaMid, availableQualities, providerLink)) {
            Log.w(TAG, "xunhui 拒绝错配或目录无此档的媒体")
            // 正常无此曲会返回空链接或不同 mid；单独一次错配不判整源故障，不让它出链。
            return ProbeResult(AttemptOutcome.UNAVAILABLE)
        }
        val resolvedQuality = AudioQuality.fromStreamUrl(link) ?: targetQuality
        if (!resolvedQuality.playable || resolvedQuality.encrypted || resolvedQuality == AudioQuality.ATMOS_71) {
            return ProbeResult(AttemptOutcome.UNAVAILABLE)
        }
        val verifiedDurationMs: Long = try {
            when {
            mediaValidatorOverride != null ->
                if (mediaValidatorOverride.invoke(link, songmid, resolvedMediaMid, availableQualities, expectedDurationMs)) 0L else -1L
            validateMediaOnNetwork -> validateBackupMediaDuration(link, songmid, resolvedMediaMid, availableQualities, expectedDurationMs)
            // 离线单测默认校验协议、主机、mid 与媒体名；生产实例始终注入真实 CDN 字节校验器。
            else -> 0L
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "xunhui 媒体校验异常: ${e.javaClass.simpleName} mid=$songmid")
            -1L
        }
        if (verifiedDurationMs < 0L) {
            Log.w(TAG, "xunhui 媒体字节校验失败（CDN 状态/类型/时长/试听）")
            if (recordHealth) xunhuiBreaker.recordFailure()
            return ProbeResult(AttemptOutcome.SOURCE_FAILURE)
        }
        if (recordHealth) xunhuiBreaker.recordSuccess()
        val advertisedKbps = Regex("(\\d{2,4})\\s*kbps", RegexOption.IGNORE_CASE)
            .find(json.optString("quality"))?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        Log.i(TAG, "xunhui 解析成功 songmid=$songmid quality=$resolvedQuality")
        return ProbeResult(
            AttemptOutcome.ACCEPTED,
            ProbeCandidate(link, resolvedQuality, StreamSource.XUNHUI, advertisedKbps, verifiedDurationMs),
        )
    }

    private suspend fun fetchJson(
        url: String,
        httpClient: OkHttpClient = client,
    ): JSONObject? {
        jsonFetcherOverride?.let { return it(url) }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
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
                        val rawBody = resp.body ?: run {
                            if (cont.isActive) cont.resumeWithException(IOException("Empty response"))
                            return
                        }
                        val source = rawBody.source()
                        val maxJsonBytes = 2L * 1024L * 1024L
                        source.request(maxJsonBytes + 1L)
                        if (source.buffer.size > maxJsonBytes) {
                            if (cont.isActive) cont.resumeWithException(IOException("JSON response too large"))
                            return
                        }
                        val body = source.readUtf8()
                        if (body.trimStart().startsWith("<")) {
                            if (cont.isActive) cont.resumeWithException(IOException("Unexpected HTML response"))
                            return
                        }
                        if (body.isBlank()) {
                            if (cont.isActive) cont.resumeWithException(IOException("Empty response"))
                            return
                        }
                        val parsed = runCatching { JSONObject(body) }.getOrElse { error ->
                            if (cont.isActive) cont.resumeWithException(IOException("Invalid JSON response", error))
                            return
                        }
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
        // 默认 high 是「最高优先」而不是只准 128k；vkeys 上游不会自动降级，必须自行包含 HQ。
        AudioQuality.HIGH -> listOf(6, 8, 4)
        AudioQuality.STANDARD -> listOf(4, 6, 8)
        AudioQuality.LOW -> listOf(4, 8)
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
