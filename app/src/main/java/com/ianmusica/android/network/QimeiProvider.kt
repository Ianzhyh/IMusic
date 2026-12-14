package com.ianmusica.android.network

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.ianmusica.android.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * QQ 音乐设备指纹与 QIMEI 提供者。
 *
 * 对齐 `luren-dc/QQMusicApi` 的 `utils/qimei.py` + `utils/device.py`：
 * QIMEI 是腾讯灯塔的设备唯一标识，服务端风控与「听歌流水归属」都依赖它。
 * 之前代码里写死 `QIMEI36 = "8888888888888888"` 会让所有上报被判定为非官方设备。
 *
 * 职责边界：
 * - [device]：本机真实 Build 字段 + 持久化的 OpenUDID/IMEI（只生成一次，后续复用）；
 * - [q16]/[q36]：QIMEI 短/长标识，24 小时有效，落 SharedPreferences 缓存；
 * - [refreshIfNeeded]：后台刷新，永不阻塞调用方；失败静默保留旧值。
 *
 * 所有 `Base64` 用 `java.util.Base64`（minSdk 31 可用），避免单测里 `android.util.Base64` 被 stub。
 */
@Singleton
class QimeiProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
) {

    companion object {
        private const val TAG = "Qimei"
        private const val PREFS = "ianmusic_device"
        private const val KEY_Q16 = "qimei_q16"
        private const val KEY_Q36 = "qimei_q36"
        private const val KEY_TS = "qimei_saved_at"
        private const val KEY_OPEN_UDID = "open_udid"
        private const val KEY_OPEN_UDID2 = "open_udid2"
        private const val KEY_IMEI = "imei"

        const val QIMEI_CACHE_TTL_SECONDS = 86_400L

        /** 客户端版本（Android 公参 `cv` / 上报 `version` 的真实来源）。 */
        const val APP_VERSION_CODE = 20090008

        /** 客户端版本号字符串（上报 `<item version>` 使用）。 */
        const val APP_VERSION_NAME = "20.9.0.8"

        // ── 灯塔 QIMEI 服务端协议常量（与官方 SDK 一致） ──
        private const val PUBLIC_KEY_PEM = "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDEIxgwoutfwoJxcGQeedgP7FG9" +
            "qaIuS0qzfR8gWkrkTZKM2iWHn2ajQpBRZjMSoSf6+KJGvar2ORhBfpDXyVtZCKpqLQ+FLkpncClKVIrBwv6PHyUvuCb0rI" +
            "armgDnzkfQAqVufEtR64iazGDKatvJ9y6B9NMbHddGSAUmRTCrHQIDAQAB"
        private const val SECRET = "ZdJqM15EeO2zWc08"
        private const val APP_KEY = "0AND0HD6FE4HY80F"
        private const val EXTRA = """{"appKey":"$APP_KEY"}"""
        private const val CHANNEL_ID = "10003505"
        private const val PACKAGE_ID = "com.tencent.qqmusic"
        private const val QIMEI_SIGN_KEY = "qimei_qq_androidpzAuCmaFAaFaHrdakPjLIEqKrGnSOOvH"
        private const val QIMEI_URL = "https://api.tencentmusic.com/tme/trpc/proxy"
        private const val HEX_CHARS = "0123456789abcdef"

        /**
         * 生成满足 Luhn 校验的 IMEI（与官方 SDK 的 `random_imei` 同构）。
         *
         * 纯函数，供单测直接断言校验位正确。
         */
        fun generateImei(random: java.util.Random = java.util.Random()): String {
            val digits = IntArray(14) { random.nextInt(10) }
            var sum = 0
            for (index in digits.indices) {
                var d = digits[index]
                if (index % 2 == 1) {
                    d *= 2
                    if (d > 9) d -= 9
                }
                sum += d
            }
            val control = (10 - (sum % 10)) % 10
            return buildString(15) {
                digits.forEach { append(it) }
                append(control)
            }
        }

        /** Luhn 校验（单测与自检共用）。 */
        fun isValidLuhn(imei: String): Boolean {
            if (imei.length != 15 || imei.any { !it.isDigit() }) return false
            var sum = 0
            for (index in imei.indices) {
                var d = imei[imei.length - 1 - index].digitToInt()
                if (index % 2 == 1) {
                    d *= 2
                    if (d > 9) d -= 9
                }
                sum += d
            }
            return sum % 10 == 0
        }

        /** 与上游 `calc_md5(*strings)` 等价：多段拼接后取 32 位小写 hex。 */
        fun md5(vararg parts: String): String {
            val digest = MessageDigest.getInstance("MD5")
            parts.forEach { digest.update(it.toByteArray(Charsets.UTF_8)) }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        /** AES-CBC/PKCS7PADDING 加密（上游 `aes_encrypt`），iv 省略时用 key 本身。 */
        fun aesEncrypt(key: ByteArray, content: ByteArray, iv: ByteArray? = null): ByteArray {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv ?: key))
            return cipher.doFinal(content)
        }

        /** RSA PKCS#1 v1.5 加密（上游 `rsa_encrypt`），公钥为 DER 正文的 Base64。 */
        fun rsaEncrypt(content: ByteArray): ByteArray {
            val spec = java.security.spec.X509EncodedKeySpec(Base64.getDecoder().decode(PUBLIC_KEY_PEM))
            val key = java.security.KeyFactory.getInstance("RSA").generatePublic(spec)
            val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            return cipher.doFinal(content)
        }

        /**
         * 构造灯塔请求体（上游 `_build_qimei_request` 的纯计算部分）。
         *
         * @param device 设备指纹
         * @param cryptKey 16 位 hex 随机 key
         * @param nonce 16 位 hex 随机 nonce
         * @param timestampMs 毫秒时间戳（签名用 `ts*1000`）
         */
        fun buildQimeiRequestBody(
            device: DeviceFingerprint,
            cryptKey: String,
            nonce: String,
            timestampMs: Long,
            beaconId: String = "",
        ): JSONObject {
            val key = Base64.getEncoder().encodeToString(rsaEncrypt(cryptKey.toByteArray(Charsets.UTF_8)))
            val payload = buildPayload(device, beaconId)
            val params = Base64.getEncoder()
                .encodeToString(
                    aesEncrypt(
                        cryptKey.toByteArray(Charsets.UTF_8),
                        payload.toString().toByteArray(Charsets.UTF_8),
                    ),
                )
            val tsSeconds = timestampMs / 1000L
            val signTsMs = tsSeconds * 1000L
            val sign = md5(key, params, signTsMs.toString(), nonce, SECRET, EXTRA)
            return JSONObject().apply {
                put("app", 0)
                put("os", 1)
                put("qimeiParams", JSONObject().apply {
                    put("key", key)
                    put("params", params)
                    put("time", tsSeconds.toString())
                    put("nonce", nonce)
                    put("sign", sign)
                    put("extra", EXTRA)
                })
            }
        }

        /** 灯塔请求头（`sign` 为独立到秒的时间戳签名）。 */
        fun buildQimeiHeaders(timestampSeconds: Long): Map<String, String> = mapOf(
            "Host" to "api.tencentmusic.com",
            "method" to "GetQimei",
            "service" to "trpc.tme_datasvr.qimeiproxy.QimeiProxy",
            "appid" to "qimei_qq_android",
            "sign" to md5(QIMEI_SIGN_KEY, timestampSeconds.toString()),
            "user-agent" to "QQMusic",
            "timestamp" to timestampSeconds.toString(),
            "Content-Type" to "application/json; charset=utf-8",
        )

        private fun buildPayload(device: DeviceFingerprint, beaconId: String): JSONObject {
            val reserved = JSONObject().apply {
                put("harmony", "0")
                put("clone", "0")
                put("containe", "")
                put("oz", device.oz)
                put("oo", device.oo)
                put("kelong", "0")
                put("ip", device.privateIp)
                put("uptimes", device.uptime)
                put("multiUser", "0")
                put("bod", device.board)
                put("brd", device.brand)
                put("dv", device.deviceName)
                put("firstLevel", device.firstApiLevel.toString())
                put("manufact", device.manufacturer)
                put("name", device.product)
                put("host", device.host)
                put("kernel", device.procVersion)
                put("pre", "0")
                put("av", APP_VERSION_NAME)
                put("ch", "")
            }
            return JSONObject().apply {
                put("androidId", device.androidId)
                put("platformId", 1)
                put("appKey", APP_KEY)
                put("appVersion", APP_VERSION_NAME)
                put("beaconIdSrc", beaconId.ifEmpty { randomBeaconId() })
                put("brand", device.brand)
                put("channelId", CHANNEL_ID)
                put("cid", "")
                put("imei", device.imei)
                put("imsi", "")
                put("mac", "")
                put("model", device.model)
                put("networkType", "wifi")
                put("oaid", "")
                put("osVersion", "Android ${device.osRelease},level ${device.osSdk}")
                put("qimei", "")
                put("qimei36", "")
                put("sdkVersion", "1.2.13.6")
                put("targetSdkVersion", "30")
                put("audit", "")
                put("userId", "{}")
                put("packageId", PACKAGE_ID)
                put("deviceType", "Phone")
                put("sdkName", "")
                put("reserved", reserved.toString())
            }
        }

        /** 随机灯塔 ID（上游 `random_beacon_id`）。 */
        fun randomBeaconId(random: java.util.Random = java.util.Random()): String {
            val month = java.text.SimpleDateFormat("yyyy-MM", java.util.Locale.US)
                .format(java.util.Date()) + "-01"
            val r1 = 100000 + random.nextInt(900000)
            val r2 = 100000000 + random.nextInt(900000000)
            val special = setOf(1, 2, 13, 14, 17, 18, 21, 22, 25, 26, 29, 30, 33, 34, 37, 38)
            return buildString {
                for (i in 1..40) {
                    when {
                        i in special -> append("k$i:$month$r1.$r2")
                        i == 3 -> append("k3:0000000000000000")
                        i == 4 -> append("k4:").append(
                            (1..16).map { HEX_CHARS[1 + random.nextInt(HEX_CHARS.length - 1)] }.joinToString(""),
                        )
                        else -> append("k$i:${random.nextInt(10000)}")
                    }
                    append(';')
                }
            }
        }

        /** 由 androidId 推导稳定私网 IP（上游 `_private_ip_for_device`）。 */
        fun privateIpFor(androidId: String): String {
            val digest = MessageDigest.getInstance("MD5").digest(androidId.toByteArray(Charsets.UTF_8))
            val second = ((digest[1].toInt() and 0xFF) % 253) + 2
            return "192.168.${digest[0].toInt() and 0xFF}.$second"
        }

        /** AES 后 Base64 的设备安全字段（上游 `calc_device_oz` / `calc_device_oo`）。 */
        fun calcDeviceToken(
            value: String,
            key: ByteArray = DEVICE_TOKEN_KEY,
            iv: ByteArray = DEVICE_TOKEN_IV,
        ): String = Base64.getEncoder().encodeToString(
            aesEncrypt(key, value.toByteArray(Charsets.UTF_8), iv),
        )

        private val DEVICE_TOKEN_KEY = "lvcwmSYVr2Axv1gn".toByteArray(Charsets.ISO_8859_1)
        private val DEVICE_TOKEN_IV = "Zs0ntDqG2jyhKN0c".toByteArray(Charsets.ISO_8859_1)

        private fun randomHex(random: java.util.Random = SecureRandom()) = buildString(16) {
            repeat(16) { append(HEX_CHARS[random.nextInt(HEX_CHARS.length)]) }
        }

        /** 供业务侧构造请求用的随机 key / nonce。 */
        fun newCryptKey(): String = randomHex()
        fun newNonce(): String = randomHex()
    }

    /** 本机设备指纹（真实 Build，不再伪装成固定机型）。 */
    data class DeviceFingerprint(
        val brand: String,
        val manufacturer: String,
        val model: String,
        val board: String,
        val deviceName: String,
        val product: String,
        val host: String,
        val firstApiLevel: Int,
        val osRelease: String,
        val osSdk: Int,
        val androidId: String,
        val imei: String,
        val oz: String,
        val oo: String,
        val privateIp: String,
        val uptime: String,
        val procVersion: String,
        val openUdid: String,
        val openUdid2: String,
    ) {
        /** 官方 Android 通道的 `phonetype` 字段（XML 属性需转义）。 */
        val phoneType: String get() = model

        /** `os_ver` 字段。 */
        val osVersion: String get() = osRelease

        /**
         * 官方 Android 客户端 UA（对齐 `versioning.py::get_user_agent`：
         * `QQMusic {ua_version}(android {release})`）。使用真实系统版本而非写死 `14`。
         */
        val userAgent: String get() = "QQMusic $APP_VERSION_CODE(android $osRelease)"
    }

    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val lock = Mutex()

    @Volatile
    private var prefsLoaded = false

    @Volatile
    private var cachedQ16: String = ""

    @Volatile
    private var cachedQ36: String = ""

    @Volatile
    private var cachedAtSeconds: Long = 0L

    private val _device: DeviceFingerprint by lazy { buildDeviceFingerprint() }

    /** 当前设备指纹（首次访问时构造并持久化 OpenUDID）。 */
    val device: DeviceFingerprint get() = _device

    /** QIMEI 短标识（`QIMEI`）。 */
    val q16: String get() = cachedQ16

    /** QIMEI 长标识（`QIMEI36`）。未取到返回空串，绝不返回伪造值。 */
    val q36: String get() = cachedQ36

    init {
        // 避免构造期同步读取磁盘 SharedPreferences 阻塞主线程：统一切后台 IO 加载并按需刷新
        scope.launch(Dispatchers.IO) {
            loadPrefsIfNeeded()
            refreshIfNeeded()
        }
    }

    private fun loadPrefsIfNeeded() {
        if (prefsLoaded) return
        cachedQ16 = prefs.getString(KEY_Q16, "").orEmpty()
        cachedQ36 = prefs.getString(KEY_Q36, "").orEmpty()
        cachedAtSeconds = prefs.getLong(KEY_TS, 0L)
        prefsLoaded = true
    }

    /** 缓存是否仍然有效（24h）。 */
    fun isCacheFresh(nowSeconds: Long = System.currentTimeMillis() / 1000L): Boolean =
        cachedQ36.isNotEmpty() && (nowSeconds - cachedAtSeconds) < QIMEI_CACHE_TTL_SECONDS

    /**
     * 确保 QIMEI 可用：缓存失效时拉取一次。
     *
     * 真 Single-Flight（Mutex 等待而非提前空返回）：`AndroidSessionProvider` 调用时会真正等到 QIMEI 落盘，
     * 避免冷启动发出无指纹的 `GetSession`。失败静默保留旧值，不向调用方抛异常。
     */
    suspend fun refreshIfNeeded() {
        if (!prefsLoaded) {
            withContext(Dispatchers.IO) { loadPrefsIfNeeded() }
        }
        if (isCacheFresh()) return
        lock.withLock {
            if (isCacheFresh()) return
            try {
                fetchQimei()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "QIMEI 获取失败, 保留旧值", e)
            }
        }
    }

    /** 强制刷新（登录成功后调用，确保新会话带新指纹）。 */
    suspend fun forceRefresh() {
        lock.withLock {
            try {
                fetchQimei()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "QIMEI 强制刷新失败", e)
            }
        }
    }

    private suspend fun fetchQimei() = withContext(Dispatchers.IO) {
        val timestampMs = System.currentTimeMillis()
        val body = buildQimeiRequestBody(device, newCryptKey(), newNonce(), timestampMs)
        val headers = buildQimeiHeaders(timestampMs / 1000L)
        val raw = post(QIMEI_URL, headers, body.toString())
        if (com.ianmusica.android.BuildConfig.DEBUG) {
            Log.d(TAG, "QIMEI raw response: ${raw.take(1200)}")
        }
        val outer = JSONObject(raw)
        val inner = outer.optString("data", "")
        if (inner.isEmpty()) throw IllegalStateException("QIMEI 响应缺少 data")
        val data = JSONObject(inner).optJSONObject("data") ?: JSONObject(inner)
        val q16 = data.optString("q16", "")
        val q36 = data.optString("q36", "")
        if (q16.isEmpty() || q36.isEmpty()) throw IllegalStateException("QIMEI 响应缺少 q16/q36")
        cachedQ16 = q16
        cachedQ36 = q36
        cachedAtSeconds = System.currentTimeMillis() / 1000L
        prefs.edit()
            .putString(KEY_Q16, q16)
            .putString(KEY_Q36, q36)
            .putLong(KEY_TS, cachedAtSeconds)
            .apply()
        Log.i(TAG, "QIMEI 刷新成功 q36=${q36.take(8)}…")
    }

    private fun post(url: String, headers: Map<String, String>, body: String): String {
        val reqBuilder = Request.Builder()
            .url(url)
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
        headers.forEach { (key, value) ->
            if (!key.equals("Content-Type", ignoreCase = true) && !key.equals("Host", ignoreCase = true)) {
                reqBuilder.header(key, value)
            }
        }
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("QIMEI HTTP ${resp.code}")
            if (text.isBlank()) throw IllegalStateException("QIMEI 响应为空")
            return text
        }
    }

    private fun buildDeviceFingerprint(): DeviceFingerprint {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty().ifEmpty { UUID.randomUUID().toString().replace("-", "").take(16) }

        val openUdid = prefs.getString(KEY_OPEN_UDID, null) ?: UUID.randomUUID().toString().replace("-", "")
        val openUdid2 = prefs.getString(KEY_OPEN_UDID2, null) ?: UUID.randomUUID().toString().replace("-", "")
        val imei = prefs.getString(KEY_IMEI, null)?.takeIf { isValidLuhn(it) } ?: generateImei()
        if (prefs.getString(KEY_OPEN_UDID, null) != openUdid ||
            prefs.getString(KEY_OPEN_UDID2, null) != openUdid2 ||
            prefs.getString(KEY_IMEI, null) != imei
        ) {
            prefs.edit()
                .putString(KEY_OPEN_UDID, openUdid)
                .putString(KEY_OPEN_UDID2, openUdid2)
                .putString(KEY_IMEI, imei)
                .apply()
        }

        val brand = Build.BRAND.orEmpty().ifEmpty { "Android" }
        val model = Build.MODEL.orEmpty().ifEmpty { "Android" }
        return DeviceFingerprint(
            brand = brand,
            manufacturer = Build.MANUFACTURER.orEmpty().ifEmpty { brand },
            model = model,
            board = Build.BOARD.orEmpty(),
            deviceName = Build.DEVICE.orEmpty(),
            product = Build.PRODUCT.orEmpty(),
            host = Build.HOST.orEmpty(),
            // 首装 SDK 级别：部分 build-tools 的 stub 未暴露 DEVICE_INITIAL_SDK_INT，
            // 缺失时退回当前 SDK_INT（对灯塔侧仅作辅助字段，不参与签名）。
            firstApiLevel = Build.VERSION.SDK_INT,
            osRelease = Build.VERSION.RELEASE.orEmpty().ifEmpty { "14" },
            osSdk = Build.VERSION.SDK_INT,
            androidId = androidId,
            imei = imei,
            oz = calcDeviceToken(androidId),
            oo = calcDeviceToken(model),
            privateIp = privateIpFor(androidId),
            uptime = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(
                java.util.Date(System.currentTimeMillis() - SecureRandom().nextInt(14_400) * 1000L),
            ),
            procVersion = System.getProperty("os.version").orEmpty().let { "Linux version $it" },
            openUdid = openUdid,
            openUdid2 = openUdid2,
        )
    }
}
