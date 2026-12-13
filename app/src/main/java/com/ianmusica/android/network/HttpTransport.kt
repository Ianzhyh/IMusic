package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.BuildConfig
import com.ianmusica.android.data.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 传输层：负责 OkHttpClient / Retrofit / apiService 的构建、Cookie 规范化补全，
 * 以及 `musics.fcg`（`ag-1` AES-GCM + `zzc` 签名）安全通道调用。
 */
@Singleton
class HttpTransport @Inject constructor(
    private val appPreferences: AppPreferences
) {
    companion object {
        private const val TAG = "HttpTransport"
        private const val QQ_BASE_URL = "https://c.y.qq.com/"
        private const val MUSICU_URL = "https://u.y.qq.com/cgi-bin/musicu.fcg"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        /**
         * 仅允许向 QQ 音乐官方域注入用户 Cookie 与 Referer，严禁在第三方回退源（如 vkeys / tang）泄露登录凭据。
         */
        internal fun isQqCredentialHost(host: String): Boolean {
            val normalized = host.trim().lowercase()
            return normalized == "qq.com" ||
                normalized.endsWith(".qq.com") ||
                normalized == "tencentmusic.com" ||
                normalized.endsWith(".tencentmusic.com")
        }

        /**
         * 规范化 QQ 音乐 Cookie：确保同时携带 `uin`/`qqmusic_uin` 与 `qm_keyst`/`qqmusic_key`，
         * 避免扫码/手机/微信登录某单一键名缺失导致 `musics.fcg` 写接口静默拒签。
         */
        internal fun normalizeQqCookie(rawCookie: String): String {
            val cleaned = rawCookie.replace("\n", "").replace("\r", "").trim()
            if (cleaned.isEmpty()) return ""
            val map = LinkedHashMap<String, String>()
            for (part in cleaned.split(';')) {
                val idx = part.indexOf('=')
                if (idx <= 0) continue
                val key = part.substring(0, idx).trim()
                val value = part.substring(idx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    map[key] = value
                }
            }
            val uinDigits = (map["uin"] ?: map["qqmusic_uin"] ?: map["musicid"] ?: map["p_uin"] ?: map["wxuin"])
                ?.removePrefix("o")
                ?.trimStart('0')
                ?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
            val authKey = map["qqmusic_key"] ?: map["qm_keyst"] ?: map["musickey"]
            if (uinDigits != null) {
                map.putIfAbsent("uin", uinDigits)
                map.putIfAbsent("qqmusic_uin", uinDigits)
            }
            if (!authKey.isNullOrBlank()) {
                map.putIfAbsent("qm_keyst", authKey)
                map.putIfAbsent("qqmusic_key", authKey)
            }
            return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
        }
    }

    private val textPlainMediaType = "text/plain; charset=utf-8".toMediaType()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC
        else HttpLoggingInterceptor.Level.NONE
    }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(loggingInterceptor)
            .addInterceptor { chain ->
                val orig = chain.request()
                val requestBuilder = orig.newBuilder()
                val allowQqCredentials = isQqCredentialHost(orig.url.host)
                if (orig.header("Referer") == null && allowQqCredentials) {
                    requestBuilder.addHeader("Referer", "https://y.qq.com/")
                }
                if (orig.header("User-Agent") == null) {
                    requestBuilder.addHeader("User-Agent", USER_AGENT)
                }
                if (orig.header("Cookie") == null && allowQqCredentials) {
                    val normalizedCookie = normalizeQqCookie(appPreferences.cookieStateFlow.value)
                    if (normalizedCookie.isNotEmpty()) {
                        requestBuilder.addHeader("Cookie", normalizedCookie)
                    }
                }
                chain.proceed(requestBuilder.build())
            }
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val retrofit: Retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(QQ_BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    val apiService: QQMusicApiService by lazy {
        retrofit.create(QQMusicApiService::class.java)
    }

    /**
     * 通过 QQ 音乐官方 `musics.fcg`（`encoding=ag-1` AES-GCM 加密 + `zzc` 签名 + `Origin: https://y.qq.com`）
     * 发送请求并解掩码返回 JSON；若 `ag-1` 通道异常则自动降级到普通 `musicu.fcg`。
     */
    suspend fun postSignedMusicu(payload: JSONObject): JSONObject =
        postSignedMusicu(payload, okHttpClient, emptyMap())

    suspend fun postSignedMusicu(
        payload: JSONObject,
        client: OkHttpClient,
        extraHeaders: Map<String, String> = emptyMap(),
    ): JSONObject = withContext(Dispatchers.IO) {
        val bodyStr = payload.toString()
        runCatching {
            val signedUrl = QQMusicAg1Crypto.buildSignedUrl(bodyStr)
            val encryptedBody = QQMusicAg1Crypto.encryptAg1Body(bodyStr)
            val req = Request.Builder()
                .url(signedUrl)
                .post(encryptedBody.toRequestBody(textPlainMediaType))
                .header("Content-Type", "text/plain")
                .header("Accept", "application/octet-stream")
                .header("Origin", "https://y.qq.com")
                .header("Referer", "https://y.qq.com/")
                .apply { extraHeaders.forEach { (k, v) -> header(k, v) } }
                .build()
            client.newCall(req).execute().use { resp ->
                val rawBytes = resp.body?.bytes() ?: ByteArray(0)
                if (resp.isSuccessful && rawBytes.isNotEmpty()) {
                    val decoded = QQMusicAg1Crypto.decodeAg1Response(rawBytes)
                    if (decoded != null) {
                        return@withContext JSONObject(decoded)
                    }
                }
                Log.w(TAG, "postSignedMusicu ag-1 decode failed: http=${resp.code}, bytes=${rawBytes.size}")
            }
        }.onFailure { err ->
            if (err is kotlinx.coroutines.CancellationException) throw err
            Log.w(TAG, "postSignedMusicu ag-1 error, falling back to musicu.fcg", err)
        }

        // 兜底降级：明文 musicu.fcg（附带 Origin 头）
        val fallbackReq = Request.Builder()
            .url(MUSICU_URL)
            .post(bodyStr.toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json; charset=utf-8")
            .header("Accept", "application/json")
            .header("Origin", "https://y.qq.com")
            .header("Referer", "https://y.qq.com/")
            .apply { extraHeaders.forEach { (k, v) -> header(k, v) } }
            .build()
        client.newCall(fallbackReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (raw.isBlank()) JSONObject() else JSONObject(raw)
        }
    }
}
