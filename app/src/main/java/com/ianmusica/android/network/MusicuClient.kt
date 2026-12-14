package com.ianmusica.android.network

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * QQ 音乐 CGI 通道的统一传输层。
 *
 * 改造前「发 `musicu.fcg` / `musics.fcg` 请求」的样板在 4 个协议类里各写了一遍
 * （`PlaylistProtocol` / `QQUserCloudProtocol` / `AlbumArtistProtocol` / `SearchProtocol`），
 * 且彼此的重试、超时、错误处理策略都不一致。这里收敛成唯一入口：
 *
 * - **通道选择**：[Channel.SIGNED]（`musics.fcg` ag-1 加密 + zzc 签名，写接口必需）
 *   与 [Channel.PLAIN]（`musicu.fcg` 明文，读接口与 Android 通道）。
 * - **超时分级**：[TimeoutTier] 区分普通读、聚合读、写操作三档。
 * - **重试**：只对网络类失败重试（指数退避 + 抖动）。HTTP 4xx 与业务语义错误不重试。
 * - **并发闸门**：全局 [Semaphore]，防止首页 11 路并发把上游打成风控。
 * - **错误语义**：[MusicuException] 携带 `channel` / `statusCode` / `cause`，
 *   调用方能区分「网络问题」与「服务端拒绝」，不再被 `catch → emptyList()` 一律吞掉。
 */
@Singleton
class MusicuClient @Inject constructor(
    private val transport: HttpTransport,
    private val qimeiProvider: QimeiProvider?,
) {
    /**
     * 无设备指纹的构造重载，仅供纯 JVM 单测使用（生产路径始终由 Hilt 注入 [QimeiProvider]）。
     *
     * 缺指纹时明文通道会退回一个稳定的默认 UA，签名通道不受影响。
     */
    internal constructor(transport: HttpTransport) : this(transport, null)

    /** 明文通道使用的 UA：有真实指纹时用真实系统版本，否则退回默认值。 */
    val plainUserAgent: String
        get() = qimeiProvider?.device?.userAgent ?: DEFAULT_USER_AGENT

    companion object {
        private const val TAG = "MusicuClient"

        const val MUSICU_URL = "https://u.y.qq.com/cgi-bin/musicu.fcg"

        /** 全站 CGI 并发上限：首页一次并发 11 路读请求，留出余量仍可控。 */
        const val DEFAULT_MAX_CONCURRENCY = 6

        /** 重试次数（不含首次）。 */
        const val DEFAULT_MAX_RETRIES = 2

        private const val BACKOFF_BASE_MS = 350L
        private const val BACKOFF_MAX_MS = 2_500L

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /** 缺设备指纹时的兜底 UA（仅单测与极少数异常路径可见）。 */
        const val DEFAULT_USER_AGENT = "QQMusic 20090008(android 14)"
    }

    /** 请求通道。 */
    enum class Channel {
        /** `musics.fcg`：ag-1 AES-GCM + zzc 签名。写接口、风控敏感读接口必须走这里。 */
        SIGNED,

        /** `musicu.fcg`：明文 JSON。读接口、Android 通道接口。 */
        PLAIN,
    }

    /**
     * 超时档位。
     *
     * 依据：普通读 12s 够用；聚合型读（多页合并 / 多月榜）容易顶到 20s；
     * 写操作不能因读取超时被误判成失败（之后又重试造成重复写）。
     */
    enum class TimeoutTier(val connectSeconds: Int, val readSeconds: Int) {
        READ(10, 12),
        READ_HEAVY(10, 20),
        WRITE(12, 22),
    }

    /** CGI 调用失败。 */
    class MusicuException(
        message: String,
        val channel: Channel,
        val attempts: Int,
        val statusCode: Int = 0,
        cause: Throwable? = null,
    ) : Exception(message, cause) {
        /** 是否属于「重试也没用」的业务失败（HTTP 4xx 语义）。 */
        val isClientError: Boolean get() = statusCode in 400..499

        /** 是否属于上游不可用（可用于写负缓存 / 降级提示）。 */
        val isUpstreamFailure: Boolean get() = statusCode == 0 || statusCode >= 500
    }

    private val semaphore = Semaphore(DEFAULT_MAX_CONCURRENCY)

    /** 按三档超时懒缓存派生 OkHttpClient（共享底层连接池，避免每次请求 newBuilder().build()）。 */
    private val clientsByTier: Map<TimeoutTier, OkHttpClient> by lazy {
        TimeoutTier.entries.associateWith { tier ->
            transport.okHttpClient.newBuilder()
                .connectTimeout(tier.connectSeconds.toLong(), java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(tier.readSeconds.toLong(), java.util.concurrent.TimeUnit.SECONDS)
                .build()
        }
    }

    /** 播放取流专用快速通道（5s 连接 / 6s 读取），共享底层连接池且绕过首页 6 槽信号量防排队。 */
    private val priorityPlainClient: OkHttpClient by lazy {
        transport.okHttpClient.newBuilder()
            .connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    private fun clientFor(tier: TimeoutTier): OkHttpClient = clientsByTier[tier] ?: transport.okHttpClient

    /**
     * 播放高优先级明文请求：绕过全局首页/发现并发闸门，避免冷启动或切歌时被 11 路首页聚合阻塞。
     */
    suspend fun postPriority(
        payload: JSONObject,
        extraHeaders: Map<String, String> = emptyMap(),
    ): JSONObject = withContext(Dispatchers.IO) {
        executePlainOnce(payload, Channel.PLAIN, priorityPlainClient, extraHeaders)
    }

    /**
     * 发送一次 CGI 请求并返回解析后的 JSON。
     *
     * @param payload 完整请求体（含 `comm` 与 `req_*`）
     * @param channel 通道，默认走签名通道
     * @param tier 超时档位
     * @param maxRetries 重试次数；`TimeoutTier.WRITE` 默认为 0 避免非幂等写操作重复提交
     * @param extraHeaders 额外请求头（极少使用）
     *
     * @throws MusicuException 传输失败、HTTP 非 2xx、响应非 JSON
     */
    suspend fun post(
        payload: JSONObject,
        channel: Channel = Channel.SIGNED,
        tier: TimeoutTier = TimeoutTier.READ,
        maxRetries: Int = if (tier == TimeoutTier.WRITE) 0 else DEFAULT_MAX_RETRIES,
        extraHeaders: Map<String, String> = emptyMap(),
    ): JSONObject = semaphore.withPermit {
        withContext(Dispatchers.IO) {
            var attempt = 0
            var lastError: MusicuException? = null
            while (attempt <= maxRetries) {
                try {
                    return@withContext executeOnce(payload, channel, tier, extraHeaders)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: MusicuException) {
                    lastError = e
                    if (e.isClientError || attempt == maxRetries) break
                } catch (e: Exception) {
                    lastError = MusicuException(
                        message = e.message ?: "CGI 请求失败",
                        channel = channel,
                        attempts = attempt + 1,
                        cause = e,
                    )
                    if (attempt == maxRetries) break
                }
                attempt++
                val backoff = backoffMillis(attempt)
                Log.w(TAG, "CGI 重试 #$attempt/$maxRetries channel=$channel delay=${backoff}ms", lastError)
                delay(backoff)
            }
            throw lastError ?: MusicuException("CGI 请求失败", channel, attempt + 1)
        }
    }

    /**
     * 发送并取指定子响应（`req_<key>`）的 `data` 字段。
     *
     * @param key 子请求名，默认 `"req_0"`
     * @return 子响应 `data` 对象；缺失时返回空 [JSONObject]
     *
     * @throws MusicuException 传输失败
     */
    suspend fun postForData(
        payload: JSONObject,
        key: String = "req_0",
        channel: Channel = Channel.SIGNED,
        tier: TimeoutTier = TimeoutTier.READ,
        maxRetries: Int = DEFAULT_MAX_RETRIES,
    ): JSONObject = post(payload, channel, tier, maxRetries)
        .optJSONObject(key)
        ?.optJSONObject("data")
        ?: JSONObject()

    /**
     * 组装一个 CGI 子请求块。
     *
     * ```kotlin
     * client.module("music.login.LoginServer", "Login") { put("code", code) }
     * ```
     */
    fun module(
        module: String,
        method: String,
        param: JSONObject.() -> Unit = {},
    ): JSONObject = JSONObject().apply {
        put("module", module)
        put("method", method)
        put("param", JSONObject().apply(param))
    }

    /** 组装完整请求体：`comm` + 若干子请求（key 为 `req_0`/`req_1`…）。 */
    fun payload(comm: JSONObject, vararg modules: Pair<String, JSONObject>): JSONObject = JSONObject().apply {
        put("comm", comm)
        modules.forEach { (key, value) -> put(key, value) }
    }

    private suspend fun executeOnce(
        payload: JSONObject,
        channel: Channel,
        tier: TimeoutTier,
        extraHeaders: Map<String, String>,
    ): JSONObject {
        // 签名通道直接复用 HttpTransport 已有的 ag-1 加密 + 明文兜底实现：
        // 那条路径经过线上验证（含 encoding=ag-1 响应解掩码与失败降级），
        // 这里只在它外面加重试、并发闸门与错误分级，不重复实现协议。
        if (channel == Channel.SIGNED) {
            return try {
                val allowPlainFallback = tier != TimeoutTier.WRITE
                val signedResult = if (tier == TimeoutTier.READ && extraHeaders.isEmpty()) {
                    transport.postSignedMusicu(payload)
                } else {
                    transport.postSignedMusicu(
                        payload = payload,
                        client = clientFor(tier),
                        extraHeaders = extraHeaders,
                        allowPlainFallback = allowPlainFallback,
                    )
                }
                signedResult.also {
                    if (it.length() == 0) throw MusicuException("签名通道返回空对象", channel, 1)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: MusicuException) {
                throw e
            } catch (e: HttpTransport.HttpStatusException) {
                throw MusicuException(e.message ?: "HTTP ${e.statusCode}", channel, 1, statusCode = e.statusCode, cause = e)
            } catch (e: IOException) {
                throw MusicuException("网络异常: ${e.message}", channel, 1, cause = e)
            } catch (e: Exception) {
                throw MusicuException("签名通道失败: ${e.message}", channel, 1, cause = e)
            }
        }
        return executePlainOnce(payload, channel, clientFor(tier), extraHeaders)
    }

    private fun executePlainOnce(
        payload: JSONObject,
        channel: Channel,
        client: OkHttpClient,
        extraHeaders: Map<String, String>,
    ): JSONObject {
        val bodyStr = payload.toString()
        val request = Request.Builder()
            .url(MUSICU_URL)
            .post(bodyStr.toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json; charset=utf-8")
            .header("Accept", "application/json")
            .header("User-Agent", plainUserAgent)
            .header("Referer", "https://y.qq.com/")
            .build()

        val finalRequest = if (extraHeaders.isEmpty()) {
            request
        } else {
            request.newBuilder().apply { extraHeaders.forEach { (k, v) -> header(k, v) } }.build()
        }

        val response = try {
            client.newCall(finalRequest).execute()
        } catch (e: SocketTimeoutException) {
            throw MusicuException("请求超时", channel, 1, cause = e)
        } catch (e: UnknownHostException) {
            throw MusicuException("无法解析主机", channel, 1, cause = e)
        } catch (e: IOException) {
            throw MusicuException("网络异常: ${e.message}", channel, 1, cause = e)
        }

        response.use { resp ->
            val rawBytes = resp.body?.bytes() ?: ByteArray(0)
            if (resp.code !in 200..299) {
                throw MusicuException("HTTP ${resp.code}", channel, 1, statusCode = resp.code)
            }
            if (rawBytes.isEmpty()) throw MusicuException("响应为空", channel, 1, statusCode = resp.code)
            val text = String(rawBytes, Charsets.UTF_8)
            if (text.isBlank()) throw MusicuException("响应为空文本", channel, 1, statusCode = resp.code)
            return try {
                JSONObject(text)
            } catch (e: Exception) {
                throw MusicuException("响应非 JSON", channel, 1, statusCode = resp.code, cause = e)
            }
        }
    }

    /** 指数退避 + 抖动，避免多路并发同时重试形成尖峰。 */
    private fun backoffMillis(attempt: Int): Long {
        val base = BACKOFF_BASE_MS shl (attempt - 1)
        val capped = base.coerceAtMost(BACKOFF_MAX_MS)
        val jitterRange = (capped * 0.25).toLong()
        val jitter = if (jitterRange <= 0) 0L else (Math.random() * jitterRange).toLong()
        return capped + jitter
    }
}
