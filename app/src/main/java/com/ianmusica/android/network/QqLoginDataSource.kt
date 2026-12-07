package com.ianmusica.android.network

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.ianmusica.android.domain.PhoneAuthCodeStatus
import com.ianmusica.android.domain.PollResult
import com.ianmusica.android.domain.QQLoginPollState
import com.ianmusica.android.domain.QQMusicAppAuthOutcome
import com.ianmusica.android.domain.QQMusicAppQrSession
import com.ianmusica.android.domain.QqLoginDataSource
import com.ianmusica.android.domain.QrLoginSession
import com.ianmusica.android.domain.WeChatPollResult
import com.ianmusica.android.domain.WeChatQrSession
import java.net.SocketTimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class QqLoginDataSourceImpl @Inject constructor() : QqLoginDataSource {

    companion object {
        private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        private const val ANDROID_UA = "QQMusic 13020508(android 14)"
        private const val S_URL = "https://graph.qq.com/oauth2.0/login_jump"
        private const val MUSICU_URL = "https://u.y.qq.com/cgi-bin/musicu.fcg"
        private val XLOGIN_URL = "https://xui.ptlogin2.qq.com/cgi-bin/xlogin?appid=716027609&daid=383&style=33&login_text=%E7%99%BB%E5%BD%95&hide_title_bar=1&hide_border=1&target=self&s_url=${java.net.URLEncoder.encode(S_URL)}&pt_3rd_aid=100497308&pt_feedback_link=${java.net.URLEncoder.encode("https://support.qq.com/products/77942?customInfo=.appid100497308")}&theme=2&verify_theme="

        private const val WX_APPID = "wx48db31d50e334801"
        private const val WX_REDIRECT_URI = "https://y.qq.com/portal/wx_redirect.html?login_type=2&surl=https://y.qq.com/"
        private val WX_UUID_REGEX = Regex("""uuid=([^"&'\s]+)""")
        private val WX_STATUS_REGEX = Regex("""window\.wx_errcode=(\d+);window\.wx_code='([^']*)'""")

        /**
         * 现代移动版 QQ 快捷登录页（`ui.ptlogin2.qq.com?style=9`）：
         * 替代已陈旧的 2014 年表单页，内置现代手 Q `qlogin` / `wtloginmqq://` 一键拉起本机手机 QQ 授权。
         */
        fun buildMobileQqOAuthUrl(): String {
            val sUrlEnc = java.net.URLEncoder.encode(S_URL, "UTF-8")
            return "https://ui.ptlogin2.qq.com/cgi-bin/login" +
                "?style=9&appid=716027609&daid=383&pt_3rd_aid=100497308" +
                "&s_url=$sUrlEnc&pt_no_auth=1&hide_close_icon=1"
        }
    }

    private val httpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val wxLongPollClient = OkHttpClient.Builder()
        .followRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    // ========== 1. 手机验证码登录（luren-dc/QQMusicApi Android 通道） ==========

    override suspend fun sendPhoneAuthCode(phone: String, countryCode: Int): PhoneAuthCodeStatus = withContext(Dispatchers.IO) {
        val cleanPhone = phone.filter(Char::isDigit)
        if (cleanPhone.length < 7) {
            return@withContext PhoneAuthCodeStatus.Failed("请输入有效的手机号")
        }
        try {
            val payload = JSONObject().apply {
                put("comm", JSONObject().apply {
                    put("ct", 11)
                    put("cv", 13020508)
                    put("tmeAppID", "qqmusic")
                    put("tmeLoginMethod", 3)
                    put("QIMEI36", "8888888888888888")
                    put("format", "json")
                })
                put("req_0", JSONObject().apply {
                    put("module", "music.login.LoginServer")
                    put("method", "SendPhoneAuthCode")
                    put("param", JSONObject().apply {
                        put("tmeAppid", "qqmusic")
                        put("areaCode", countryCode.toString())
                        put("phoneNo", cleanPhone)
                    })
                })
            }
            val req = Request.Builder()
                .url(MUSICU_URL)
                .header("User-Agent", ANDROID_UA)
                .header("Referer", "https://y.qq.com/")
                .header("Content-Type", "application/json; charset=utf-8")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                Log.i("QQLogin", "SendPhoneAuthCode http=${resp.code} body=${raw.take(300)}")
                if (raw.isBlank()) return@use PhoneAuthCodeStatus.Failed("服务器返回为空")
                val root = JSONObject(raw)
                val req0 = root.optJSONObject("req_0") ?: return@use PhoneAuthCodeStatus.Failed("响应格式异常")
                val code = req0.optInt("code", -1)
                val data = req0.optJSONObject("data")
                when (code) {
                    0 -> PhoneAuthCodeStatus.Sent
                    20276 -> {
                        val url = data?.optString("securityURL", "").orEmpty()
                        if (url.isNotEmpty()) {
                            PhoneAuthCodeStatus.CaptchaRequired(url)
                        } else {
                            PhoneAuthCodeStatus.Failed("需要安全验证，但未返回验证地址", code)
                        }
                    }
                    100001, 104604 -> PhoneAuthCodeStatus.FrequencyLimited
                    else -> {
                        val msg = data?.optString("errMsg", "").orEmpty().ifEmpty { "发送验证码失败 (错误码 $code)" }
                        PhoneAuthCodeStatus.Failed(msg, code)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("QQLogin", "sendPhoneAuthCode failed", e)
            PhoneAuthCodeStatus.Failed(e.message ?: "网络请求失败")
        }
    }

    override suspend fun loginWithPhoneCode(phone: String, authCode: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanPhone = phone.filter(Char::isDigit)
        val cleanCode = authCode.trim()
        if (cleanPhone.length < 7 || cleanCode.length < 4) {
            return@withContext Result.failure(IllegalArgumentException("请输入完整手机号和验证码"))
        }
        try {
            val payload = JSONObject().apply {
                put("comm", JSONObject().apply {
                    put("ct", 11)
                    put("cv", 13020508)
                    put("tmeAppID", "qqmusic")
                    put("tmeLoginMethod", 3)
                    put("tmeLoginType", 0)
                    put("QIMEI36", "8888888888888888")
                    put("format", "json")
                })
                put("req_0", JSONObject().apply {
                    put("module", "music.login.LoginServer")
                    put("method", "Login")
                    put("param", JSONObject().apply {
                        put("phoneNo", cleanPhone)
                        put("code", cleanCode)
                        put("loginMode", 1)
                    })
                })
            }
            val req = Request.Builder()
                .url(MUSICU_URL)
                .header("User-Agent", ANDROID_UA)
                .header("Referer", "https://y.qq.com/")
                .header("Content-Type", "application/json; charset=utf-8")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                Log.i("QQLogin", "PhoneLogin http=${resp.code} body=${raw.take(300)}")
                if (raw.isBlank()) return@use Result.failure(IllegalStateException("服务器返回为空"))
                val root = JSONObject(raw)
                val req0 = root.optJSONObject("req_0")
                    ?: return@use Result.failure(IllegalStateException("响应格式异常"))
                val code = req0.optInt("code", -1)
                val data = req0.optJSONObject("data")
                if (code != 0 || data == null) {
                    val friendly = when (code) {
                        20271 -> "验证码错误或已过期"
                        20272, 20274 -> "该手机号尚未绑定 QQ 音乐账号"
                        20277, 20278, 20450 -> "账号状态受限，请稍后再试"
                        20279 -> "登录设备数量已达上限"
                        104604 -> "操作过于频繁，请稍后再试"
                        else -> data?.optString("errMsg", "").orEmpty().ifEmpty { "登录失败 (错误码 $code)" }
                    }
                    return@use Result.failure(IllegalStateException(friendly))
                }
                val cookie = formatCredentialCookie(data, defaultLoginType = 0)
                if (cookie.isNotEmpty()) {
                    Result.success(cookie)
                } else {
                    Result.failure(IllegalStateException("未能解析到有效的登录凭据"))
                }
            }
        } catch (e: Exception) {
            Log.e("QQLogin", "loginWithPhoneCode failed", e)
            Result.failure(e)
        }
    }

    // ========== 2. 手机 QQ 快捷跳转授权结果换取 Cookie ==========

    override suspend fun exchangeWebAuthForCookie(authCode: String?, webCookies: Map<String, String>): String = withContext(Dispatchers.IO) {
        try {
            if (!authCode.isNullOrBlank()) {
                val cookie = exchangeMusicKeyToCookie(authCode)
                if (cookie.isNotEmpty()) return@withContext cookie
            }
            val pSkey = webCookies["p_skey"].orEmpty()
            if (pSkey.isNotEmpty()) {
                val mutableMap = webCookies.toMutableMap()
                val code = exchangeAuthCode(mutableMap, pSkey)
                if (code.isNotEmpty()) {
                    val cookie = exchangeMusicKeyToCookie(code)
                    if (cookie.isNotEmpty()) return@withContext cookie
                }
            }
            val qmKey = webCookies["qm_keyst"] ?: webCookies["qqmusic_key"] ?: ""
            val uin = webCookies["uin"] ?: webCookies["qqmusic_uin"] ?: ""
            if (qmKey.isNotEmpty() && uin.isNotEmpty()) {
                val cleanUin = uin.filter(Char::isDigit).trimStart('0')
                return@withContext "uin=$cleanUin; qm_keyst=$qmKey; qqmusic_key=$qmKey; tmeLoginType=2"
            }
            ""
        } catch (e: Exception) {
            Log.e("QQLogin", "exchangeWebAuthForCookie failed", e)
            ""
        }
    }

    // ========== 2.2. QQ 音乐官方 App 直接跳转 / MQTT 实时授权登录（对齐 MeiloX 完整三步协议） ==========

    private data class AndroidSession(val uid: String, val sid: String, val fetchedAtMs: Long)

    @Volatile
    private var cachedAndroidSession: AndroidSession? = null

    private fun ensureAndroidSession(): AndroidSession? {
        val existing = cachedAndroidSession
        val now = System.currentTimeMillis()
        if (existing != null && now - existing.fetchedAtMs < 12 * 3600_000L) {
            return existing
        }
        return runCatching {
            val payload = JSONObject().apply {
                put("comm", JSONObject().apply {
                    put("ct", "11")
                    put("cv", "20090008")
                    put("v", "20090008")
                    put("chid", "10003505")
                    put("tmeAppID", "qqmusic")
                })
                put("req_0", JSONObject().apply {
                    put("module", "music.getSession.session")
                    put("method", "GetSession")
                    put("param", JSONObject().apply {
                        put("uid", "")
                        put("vkey", 0)
                        put("caller", 2)
                    })
                })
            }
            val req = Request.Builder()
                .url(MUSICU_URL)
                .header("User-Agent", "QQMusic 20090008(android 14)")
                .header("Referer", "https://y.qq.com/")
                .header("Content-Type", "application/json; charset=utf-8")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val session = JSONObject(raw)
                    .optJSONObject("req_0")
                    ?.optJSONObject("data")
                    ?.optJSONObject("session")
                    ?: return@use null
                val uid = session.optString("uid", "").takeIf { it.isNotBlank() && it != "0" }
                    ?: return@use null
                val sid = session.optString("sid", "").takeIf { it.isNotBlank() }
                    ?: return@use null
                AndroidSession(uid, sid, now).also { cachedAndroidSession = it }
            }
        }.onFailure {
            Log.w("QQLogin", "GetSession failed", it)
        }.getOrNull()
    }

    override suspend fun requestQQMusicAppQr(): QQMusicAppQrSession = withContext(Dispatchers.IO) {
        val session = ensureAndroidSession()
        val payload = JSONObject().apply {
            put("comm", JSONObject().apply {
                put("ct", "23")
                put("cv", "0")
                put("v", "20090008")
                put("chid", "10003505")
                put("tmeAppID", "qqmusic")
                if (session != null) {
                    put("uid", session.uid)
                    put("sid", session.sid)
                }
            })
            put("req_0", JSONObject().apply {
                put("module", "music.login.LoginServer")
                put("method", "CreateQRCode")
                put("param", JSONObject().apply {
                    put("tmeAppID", "qqmusic")
                    put("ct", 11)
                    put("cv", 20090008)
                })
            })
        }
        val req = Request.Builder()
            .url(MUSICU_URL)
            .header("User-Agent", "QQMusic 20090008(android 14)")
            .header("Referer", "https://y.qq.com/")
            .header("Content-Type", "application/json; charset=utf-8")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val req0 = JSONObject(raw).optJSONObject("req_0")
                ?: throw IllegalStateException("QQ 音乐授权响应异常")
            val code = req0.optInt("code", -1)
            val data = req0.optJSONObject("data")
            if (code != 0 || data == null) {
                throw IllegalStateException("获取 QQ 音乐登录二维码失败 ($code)")
            }
            val qrcodeId = data.optString("qrcodeID", "")
            val qrcodeDataUri = data.optString("qrcode", "")
            if (qrcodeId.isBlank() || qrcodeDataUri.isBlank()) {
                throw IllegalStateException("未返回有效的 QQ 音乐二维码标识")
            }
            val base64Part = qrcodeDataUri.substringAfter("base64,", qrcodeDataUri).trim()
            val bytes = Base64.decode(base64Part, Base64.DEFAULT)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IllegalStateException("QQ 音乐二维码图片解析失败")
            val authorizeUrl = "https://y.qq.com/m/client/qr_code_login/authorize.html?qrcode_id=$qrcodeId"
            QQMusicAppQrSession(
                bitmap = bitmap,
                qrcodeId = qrcodeId,
                authorizeUrl = authorizeUrl,
            )
        }
    }

    /**
     * 第三步：使用 MQTT 推送回来的临时 `(musicId, token)` 调 `music.login.LoginServer.Login`
     * 换取正式长期可用的 `musickey` / `encryptUin` / `refresh_token` / `loginType`。
     */
    private fun exchangeQQMusicQrLogin(musicId: String, qrcodeId: String, token: String): String {
        val cleanId = musicId.filter(Char::isDigit).trimStart('0')
        if (cleanId.isEmpty()) return ""
        val session = ensureAndroidSession()
        return runCatching {
            val payload = JSONObject().apply {
                put("comm", JSONObject().apply {
                    put("ct", "11")
                    put("cv", "20090008")
                    put("v", "20090008")
                    put("chid", "10003505")
                    put("tmeAppID", "qqmusic")
                    put("tmeLoginType", "6")
                    if (session != null) {
                        put("uid", session.uid)
                        put("sid", session.sid)
                    }
                })
                put("req_0", JSONObject().apply {
                    put("module", "music.login.LoginServer")
                    put("method", "Login")
                    put("param", JSONObject().apply {
                        val numericId = cleanId.toLongOrNull()
                        if (numericId != null) put("musicid", numericId) else put("musicid", cleanId)
                        put("qrCodeID", qrcodeId)
                        put("token", token)
                    })
                })
            }
            val req = Request.Builder()
                .url(MUSICU_URL)
                .header("User-Agent", "QQMusic 20090008(android 14)")
                .header("Referer", "https://y.qq.com/")
                .header("Content-Type", "application/json; charset=utf-8")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                Log.i("QQLogin", "QQMusicQrLogin exchange http=${resp.code} body=${raw.take(300)}")
                if (raw.isBlank()) return@use ""
                val req0 = JSONObject(raw).optJSONObject("req_0") ?: return@use ""
                if (req0.optInt("code", -1) != 0) return@use ""
                val data = req0.optJSONObject("data") ?: return@use ""
                formatCredentialCookie(data, defaultLoginType = if (token.startsWith("W_X")) 1 else 2)
            }
        }.onFailure {
            Log.e("QQLogin", "exchangeQQMusicQrLogin failed", it)
        }.getOrDefault("")
    }

    override suspend fun awaitQQMusicAppAuthorization(
        qrcodeId: String,
        onReady: () -> Unit,
        onScanned: () -> Unit,
    ): QQMusicAppAuthOutcome = withContext(Dispatchers.IO) {
        when (val res = QQMusicQrAuthorization.authorize(qrcodeId, onReady, onScanned)) {
            is QQMusicQrAuthorization.AuthResult.Success -> {
                val exchanged = exchangeQQMusicQrLogin(res.musicId, qrcodeId, res.musicKey)
                if (exchanged.isNotEmpty()) {
                    QQMusicAppAuthOutcome.Success(exchanged)
                } else {
                    val cleanUin = res.musicId.filter(Char::isDigit).trimStart('0')
                    val loginType = if (res.musicKey.startsWith("W_X")) 1 else 2
                    val fallbackCookie = "uin=$cleanUin; qqmusic_uin=$cleanUin; qm_keyst=${res.musicKey}; qqmusic_key=${res.musicKey}; tmeLoginType=$loginType"
                    QQMusicAppAuthOutcome.Success(fallbackCookie)
                }
            }
            QQMusicQrAuthorization.AuthResult.Canceled -> QQMusicAppAuthOutcome.Canceled
            QQMusicQrAuthorization.AuthResult.Timeout -> QQMusicAppAuthOutcome.Expired
            is QQMusicQrAuthorization.AuthResult.Failed -> QQMusicAppAuthOutcome.Failed(res.reason)
        }
    }

    // ========== 2.5. 微信授权登录（open.weixin.qq.com + music.login.LoginServer.Login） ==========

    override suspend fun requestWeChatQrCode(): WeChatQrSession = withContext(Dispatchers.IO) {
        val redirectEnc = java.net.URLEncoder.encode(WX_REDIRECT_URI, "UTF-8")
        val hrefEnc = java.net.URLEncoder.encode(
            "https://y.qq.com/mediastyle/music_v17/src/css/popup_wechat.css#wechat_redirect",
            "UTF-8",
        )
        val connectUrl = "https://open.weixin.qq.com/connect/qrconnect" +
            "?appid=$WX_APPID&redirect_uri=$redirectEnc&response_type=code" +
            "&scope=snsapi_login&state=STATE&href=$hrefEnc"
        val pageReq = Request.Builder()
            .url(connectUrl)
            .header("User-Agent", UA)
            .header("Referer", "https://y.qq.com/")
            .build()
        val uuid = httpClient.newCall(pageReq).execute().use { resp ->
            val html = resp.body?.string().orEmpty()
            WX_UUID_REGEX.find(html)?.groupValues?.get(1).orEmpty()
        }
        if (uuid.isEmpty()) {
            throw IllegalStateException("获取微信登录二维码标识失败")
        }

        val qrUrl = "https://open.weixin.qq.com/connect/qrcode/$uuid"
        val qrReq = Request.Builder()
            .url(qrUrl)
            .header("User-Agent", UA)
            .header("Referer", "https://open.weixin.qq.com/connect/qrconnect")
            .build()
        val qrBytes = httpClient.newCall(qrReq).execute().use { resp ->
            resp.body?.bytes()
        } ?: throw IllegalStateException("微信二维码图片下载为空")
        val bitmap = BitmapFactory.decodeByteArray(qrBytes, 0, qrBytes.size)
            ?: throw IllegalStateException("微信二维码图片解析失败")
        WeChatQrSession(bitmap = bitmap, uuid = uuid)
    }

    override suspend fun pollWeChatLoginStatus(uuid: String): WeChatPollResult = withContext(Dispatchers.IO) {
        val url = "https://lp.open.weixin.qq.com/connect/l/qrconnect?uuid=$uuid&_=${System.currentTimeMillis()}"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Referer", "https://open.weixin.qq.com/")
            .build()
        try {
            wxLongPollClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val m = WX_STATUS_REGEX.find(text) ?: return@use WeChatPollResult(QQLoginPollState.Waiting)
                val errCode = m.groupValues[1]
                val wxCode = m.groupValues[2]
                when (errCode) {
                    "408" -> WeChatPollResult(QQLoginPollState.Waiting)
                    "404" -> WeChatPollResult(QQLoginPollState.Scanned)
                    "405" -> WeChatPollResult(QQLoginPollState.Confirming, wxCode = wxCode)
                    "402", "403" -> WeChatPollResult(QQLoginPollState.Expired)
                    else -> WeChatPollResult(QQLoginPollState.Waiting)
                }
            }
        } catch (_: SocketTimeoutException) {
            WeChatPollResult(QQLoginPollState.Waiting)
        } catch (e: Exception) {
            Log.w("QQLogin", "pollWeChatLoginStatus failed", e)
            WeChatPollResult(QQLoginPollState.Waiting)
        }
    }

    override suspend fun exchangeWeChatCodeForCookie(wxCode: String): String = withContext(Dispatchers.IO) {
        if (wxCode.isBlank()) return@withContext ""
        try {
            val payload = JSONObject().apply {
                put("comm", JSONObject().apply {
                    put("ct", 11)
                    put("cv", 13020508)
                    put("tmeAppID", "qqmusic")
                    put("tmeLoginType", 1)
                    put("format", "json")
                })
                put("req_0", JSONObject().apply {
                    put("module", "music.login.LoginServer")
                    put("method", "Login")
                    put("param", JSONObject().apply {
                        put("code", wxCode)
                        put("strAppid", WX_APPID)
                    })
                })
            }
            val req = Request.Builder()
                .url(MUSICU_URL)
                .header("User-Agent", ANDROID_UA)
                .header("Referer", "https://y.qq.com/")
                .header("Content-Type", "application/json; charset=utf-8")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                Log.i("QQLogin", "WeChatLogin http=${resp.code} body=${raw.take(300)}")
                if (raw.isBlank()) return@use ""
                val root = JSONObject(raw)
                val req0 = root.optJSONObject("req_0") ?: return@use ""
                if (req0.optInt("code", -1) != 0) return@use ""
                val data = req0.optJSONObject("data") ?: return@use ""
                formatCredentialCookie(data, defaultLoginType = 1)
            }
        } catch (e: Exception) {
            Log.e("QQLogin", "exchangeWeChatCodeForCookie failed", e)
            ""
        }
    }

    // ========== 3. 原有 QQ 扫码接口（完整保留以保证向后兼容） ==========

    override suspend fun requestQrCode(): QrLoginSession = withContext(Dispatchers.IO) {
        val xloginReq = Request.Builder().url(XLOGIN_URL)
            .headers(buildQqHeaders(referer = "https://xui.ptlogin2.qq.com/").build())
            .build()
        val xloginResp = httpClient.newCall(xloginReq).execute()
        val xloginBody = xloginResp.body?.string() ?: ""
        val xloginCookies = mutableListOf<String>()
        var ptLoginSig = ""
        xloginResp.headers("Set-Cookie").forEach { c ->
            val (key, value) = QqLoginCrypto.parseSetCookieKeyValue(c) ?: return@forEach
            xloginCookies.add("$key=$value")
            Regex("pt_login_sig=([^;]+)").find(c)?.let { ptLoginSig = it.groupValues[1] }
        }
        val jsVer = QqLoginCrypto.extractJsVer(xloginBody) ?: "26050114"
        val xloginCookiesStr = xloginCookies.joinToString("; ")

        val ptqrshowUrl = "https://ssl.ptlogin2.qq.com/ptqrshow?appid=716027609&e=2&l=M&s=3&d=72&v=4&t=${Math.random()}&daid=383&pt_3rd_aid=100497308&u1=${java.net.URLEncoder.encode(S_URL, "UTF-8")}"
        val ptqrshowReq = Request.Builder().url(ptqrshowUrl)
            .headers(buildQqHeaders(referer = "https://xui.ptlogin2.qq.com/", cookie = xloginCookiesStr).build())
            .build()
        val ptqrshowResp = httpClient.newCall(ptqrshowReq).execute()
        val qrBytes = ptqrshowResp.body?.bytes() ?: throw Exception("ptqrshow 返回空")
        val bitmap = BitmapFactory.decodeByteArray(qrBytes, 0, qrBytes.size) ?: throw Exception("二维码图片解析失败")
        var qrsig = ""
        val allCookies = xloginCookies.toMutableList()
        ptqrshowResp.headers("Set-Cookie").forEach { c ->
            val (key, value) = QqLoginCrypto.parseSetCookieKeyValue(c) ?: return@forEach
            allCookies.add("$key=$value")
            Regex("qrsig=([^;]+)").find(c)?.let { qrsig = it.groupValues[1] }
        }
        if (qrsig.isEmpty()) throw Exception("未获取到 qrsig")
        val ptqrtoken = QqLoginCrypto.calcPtqrtoken(qrsig)
        val cookiesStr = allCookies.joinToString("; ")
        QrLoginSession(bitmap, ptLoginSig, ptqrtoken, cookiesStr, jsVer)
    }

    override suspend fun pollLoginStatus(session: QrLoginSession): PollResult = withContext(Dispatchers.IO) {
        val ts = System.currentTimeMillis() / 1000
        val loginSigEnc = java.net.URLEncoder.encode(session.ptLoginSig, "UTF-8")
        val u1Enc = java.net.URLEncoder.encode(S_URL, "UTF-8")
        val checkUrl = "https://ssl.ptlogin2.qq.com/ptqrlogin?u1=$u1Enc&ptqrtoken=${session.ptqrtoken}&ptredirect=0&h=1&t=1&g=1&from_ui=1&ptlang=2052&action=0-0-$ts&js_ver=${session.jsVer}&js_type=1&login_sig=$loginSigEnc&pt_uistyle=40&aid=716027609&daid=383&pt_3rd_aid=100497308&has_resolve=1"

        try {
            val req = Request.Builder().url(checkUrl)
                .headers(buildQqHeaders(referer = "https://xui.ptlogin2.qq.com/", cookie = session.cookiesStr).build())
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string() ?: ""
                if (text.length < 10) return@use PollResult(QQLoginPollState.Waiting)
                val code = Regex("ptuiCB\\('(\\d+)'").find(text)?.groupValues?.get(1)
                    ?: return@use PollResult(QQLoginPollState.Waiting)
                val checkSigUrl = Regex("ptuiCB\\('[^']*','[^']*','([^']+)'").find(text)?.groupValues?.get(1) ?: ""

                when (code) {
                    "66" -> PollResult(QQLoginPollState.Waiting)
                    "67" -> PollResult(QQLoginPollState.Scanned)
                    "65" -> PollResult(QQLoginPollState.Expired)
                    "0" -> {
                        val mergedCookieMap = mutableMapOf<String, String>()
                        session.cookiesStr.split("; ").forEach { kv ->
                            val eq = kv.indexOf("=")
                            if (eq > 0) mergedCookieMap[kv.substring(0, eq).trim()] = kv.substring(eq + 1).trim()
                        }
                        resp.headers("Set-Cookie").forEach { c ->
                            val (key, value) = QqLoginCrypto.parseSetCookieKeyValue(c) ?: return@forEach
                            mergedCookieMap[key] = value
                        }
                        PollResult(QQLoginPollState.Confirming, mergedCookieMap, checkSigUrl)
                    }
                    else -> PollResult(QQLoginPollState.Waiting)
                }
            }
        } catch (e: Exception) {
            Log.e("QQLogin", "poll failed", e)
            PollResult(QQLoginPollState.Waiting)
        }
    }

    override suspend fun exchangeForCookie(pollResult: PollResult): String = withContext(Dispatchers.IO) {
        try {
            val mergedCookieMap = pollResult.mergedCookies.toMutableMap()
            if (pollResult.checkSigUrl.isNotEmpty()) {
                try {
                    val baseHeaders = buildQqHeaders(referer = "https://xui.ptlogin2.qq.com/", cookie = null).build()
                    followRedirectsWithCookies(pollResult.checkSigUrl, mergedCookieMap, baseHeaders)
                } catch (e: Exception) {
                    Log.w("QQLogin", "follow checkSig failed: ${e.message}")
                }
            }
            val pSkey = mergedCookieMap["p_skey"] ?: ""
            try {
                val authCode = exchangeAuthCode(mergedCookieMap, pSkey)
                if (authCode.isNotEmpty()) {
                    val fullCookie = exchangeMusicKeyToCookie(authCode)
                    if (fullCookie.isNotEmpty()) return@withContext fullCookie
                }
            } catch (e: Exception) {
                Log.w("QQLogin", "OAuth exchange failed: ${e.message}")
            }
            QqLoginCrypto.extractQQCookies(mergedCookieMap)
        } catch (e: Exception) {
            Log.e("QQLogin", "cookie extraction failed", e)
            ""
        }
    }

    private fun followRedirectsWithCookies(
        initialUrl: String,
        cookieMap: MutableMap<String, String>,
        baseHeaders: Headers
    ): Pair<Int, String> {
        var currentUrl = initialUrl
        val currentCookieMap = HashMap(cookieMap)
        for (i in 0..10) {
            val cookieStr = currentCookieMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
            val req = Request.Builder()
                .url(currentUrl)
                .headers(baseHeaders)
                .header("Cookie", cookieStr)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                resp.headers("Set-Cookie").forEach { c ->
                    val (key, value) = QqLoginCrypto.parseSetCookieKeyValue(c) ?: return@forEach
                    currentCookieMap[key] = value
                }
                if (resp.code in 301..399) {
                    val loc = resp.header("Location") ?: return Pair(resp.code, "")
                    currentUrl = if (loc.startsWith("http")) loc else {
                        val base = java.net.URI(currentUrl)
                        if (loc.startsWith("//")) "${base.scheme}:$loc"
                        else "${base.scheme}://${base.host}$loc"
                    }
                } else {
                    cookieMap.putAll(currentCookieMap)
                    return Pair(resp.code, resp.body?.string() ?: "")
                }
            }
        }
        cookieMap.putAll(currentCookieMap)
        return Pair(-1, "Too many redirects")
    }

    private fun exchangeAuthCode(cookieMap: MutableMap<String, String>, pSkey: String): String {
        val gtk = if (pSkey.isNotEmpty()) QqLoginCrypto.calcGtk(pSkey) else 5381
        val redirectUri = "https://y.qq.com/portal/wx_redirect.html?login_type=1&surl=" +
            java.net.URLEncoder.encode("https://y.qq.com/?ADTAG=myqq#type=index", "UTF-8")
        val state = (0 until 16).map { ('a'..'z').random() }.joinToString("")
        val showParams = mapOf(
            "which" to "Login",
            "display" to "pc",
            "response_type" to "code",
            "client_id" to "100497308",
            "redirect_uri" to redirectUri,
            "state" to state,
            "scope" to "get_user_info,get_app_friends"
        )
        val showQuery = showParams.entries.joinToString("&") {
            "${it.key}=${java.net.URLEncoder.encode(it.value, "UTF-8")}"
        }
        val showFullUrl = "https://graph.qq.com/oauth2.0/show?$showQuery"
        val cookieStr = cookieMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
        val showReq = Request.Builder().url(showFullUrl)
            .headers(buildQqHeaders(referer = "https://graph.qq.com/", cookie = cookieStr).build())
            .build()
        httpClient.newCall(showReq).execute().use { showResp ->
            showResp.headers("Set-Cookie").forEach { c ->
                val (key, value) = QqLoginCrypto.parseSetCookieKeyValue(c) ?: return@forEach
                cookieMap[key] = value
            }
        }

        val updatedCookieStr = cookieMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
        val oauthBody = FormBody.Builder().apply {
            add("response_type", "code")
            add("client_id", "100497308")
            add("redirect_uri", redirectUri)
            add("scope", "get_user_info,get_app_friends")
            add("state", state)
            add("switch", "")
            add("from_ptlogin", "1")
            add("src", "1")
            add("update_auth", "1")
            add("openapi", "1010_1030")
            add("g_tk", gtk.toString())
            add("auth_time", System.currentTimeMillis().toString())
            add("ui", UUID.randomUUID().toString())
        }.build()
        val oauthReq = Request.Builder().url("https://graph.qq.com/oauth2.0/authorize")
            .headers(buildQqHeaders(referer = showFullUrl, cookie = updatedCookieStr).build())
            .header("Origin", "https://graph.qq.com")
            .post(oauthBody)
            .build()
        httpClient.newCall(oauthReq).execute().use { oauthResp ->
            val location = oauthResp.header("Location") ?: ""
            val m = Regex("code=([^&]+)").find(location)
            return m?.groupValues?.get(1) ?: ""
        }
    }

    private fun exchangeMusicKeyToCookie(authCode: String): String {
        val payload = """{"comm":{"g_tk":5381,"platform":"yqq","ct":24,"cv":0},"req":{"module":"QQConnectLogin.LoginServer","method":"QQLogin","param":{"code":"$authCode"}}}"""
        val contentType = "application/x-www-form-urlencoded".toMediaType()
        val req = Request.Builder().url(MUSICU_URL)
            .headers(buildQqHeaders(referer = "https://y.qq.com/", cookie = null).build())
            .header("Origin", "https://y.qq.com")
            .post(payload.toRequestBody(contentType))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: return ""
            val json = JSONObject(body)
            if (json.optInt("code") == 0) {
                val reqObj = json.optJSONObject("req") ?: return ""
                if (reqObj.optInt("code") == 0) {
                    val data = reqObj.optJSONObject("data") ?: return ""
                    return formatCredentialCookie(data, defaultLoginType = 2)
                }
            }
            return ""
        }
    }

    private fun formatCredentialCookie(data: JSONObject, defaultLoginType: Int): String {
        val musickey = data.optString("musickey", "")
        val musicid = data.optString("str_musicid", "").ifEmpty { data.optString("musicid", "") }
        if (musickey.isEmpty() || musicid.isEmpty()) return ""
        val euin = data.optString("encryptUin", "")
        val refreshToken = data.optString("refresh_token", "")
        val refreshKey = data.optString("refresh_key", "")
        val openid = data.optString("openid", "")
        val loginType = data.optInt("loginType", defaultLoginType)

        return buildList {
            add("uin=$musicid")
            add("qm_keyst=$musickey")
            add("qqmusic_key=$musickey")
            add("tmeLoginType=$loginType")
            if (euin.isNotEmpty()) add("euin=$euin")
            if (refreshToken.isNotEmpty()) add("refresh_token=$refreshToken")
            if (refreshKey.isNotEmpty()) add("refresh_key=$refreshKey")
            if (openid.isNotEmpty()) add("openid=$openid")
        }.joinToString("; ")
    }

    private fun buildQqHeaders(referer: String, cookie: String? = null): Headers.Builder =
        Headers.Builder()
            .set("User-Agent", UA)
            .set("Accept", "*/*")
            .set("Accept-Language", "zh-CN,zh;q=0.9")
            .set("Referer", referer)
            .apply { if (!cookie.isNullOrEmpty()) set("Cookie", cookie) }
}
