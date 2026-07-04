package com.ianmusica.android.network

import android.graphics.BitmapFactory
import android.util.Log
import com.ianmusica.android.domain.PollResult
import com.ianmusica.android.domain.QQLoginPollState
import com.ianmusica.android.domain.QqLoginDataSource
import com.ianmusica.android.domain.QrLoginSession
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
        private const val S_URL = "https://graph.qq.com/oauth2.0/login_jump"
        private val XLOGIN_URL = "https://xui.ptlogin2.qq.com/cgi-bin/xlogin?appid=716027609&daid=383&style=33&login_text=%E7%99%BB%E5%BD%95&hide_title_bar=1&hide_border=1&target=self&s_url=${java.net.URLEncoder.encode(S_URL)}&pt_3rd_aid=100497308&pt_feedback_link=${java.net.URLEncoder.encode("https://support.qq.com/products/77942?customInfo=.appid100497308")}&theme=2&verify_theme="
    }

    private val httpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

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
        Log.d("QQLogin", "xlogin: ptLoginSig=${ptLoginSig.take(20)}... jsVer=$jsVer cookies=${xloginCookies.size}")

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
        Log.d("QQLogin", "ptqrshow: qrsig=${qrsig.take(20)}... ptqrtoken=$ptqrtoken")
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
                Log.i("QQLogin", "poll code=${resp.code} body=${text.take(200)}")
                if (text.length < 10) return@use PollResult(QQLoginPollState.Waiting)

                val codeMatch = Regex("ptuiCB\\('(\\d+)'").find(text)
                val code = codeMatch?.groupValues?.get(1)
                Log.i("QQLogin", "regex codeMatch=${codeMatch != null} code=$code textLen=${text.length}")
                if (code == null) {
                    Log.w("QQLogin", "ptuiCB not matched! text head: ${text.take(500)}")
                    return@use PollResult(QQLoginPollState.Waiting)
                }
                val checkSigMatch = Regex("ptuiCB\\('[^']*','[^']*','([^']+)'").find(text)
                val checkSigUrl = checkSigMatch?.groupValues?.get(1) ?: ""
                Log.i("QQLogin", "checkSigUrl len=${checkSigUrl.length}")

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
                        Log.i("QQLogin", "code=0 cookie keys: ${mergedCookieMap.keys.joinToString()}")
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
                    Log.i("QQLogin", "after checkSig cookie keys: ${mergedCookieMap.keys.joinToString()}")
                } catch (e: Exception) {
                    Log.w("QQLogin", "follow checkSig failed: ${e.message}")
                }
            }
            val pSkey = mergedCookieMap["p_skey"] ?: ""
            var musickey = ""
            var musicid = ""
            try {
                val authCode = exchangeAuthCode(mergedCookieMap, pSkey)
                Log.i("QQLogin", "authCode length: ${authCode.length}")
                if (authCode.isNotEmpty()) {
                    val (mid, mkey) = exchangeMusicKey(authCode)
                    musicid = mid
                    musickey = mkey
                    Log.i("QQLogin", "musicid=$musicid musickey len=${musickey.length}")
                }
            } catch (e: Exception) {
                Log.w("QQLogin", "OAuth exchange failed: ${e.message}")
            }
            if (musickey.isNotEmpty() && musicid.isNotEmpty()) {
                "uin=$musicid; qm_keyst=$musickey; qqmusic_key=$musickey"
            } else {
                Log.w("QQLogin", "OAuth failed, fallback to extractQQCookies. keys: ${mergedCookieMap.keys.joinToString()}")
                QqLoginCrypto.extractQQCookies(mergedCookieMap)
            }
        } catch (e: Exception) {
            Log.e("QQLogin", "cookie extraction failed", e)
            ""
        }
    }

    // Manually follow redirects, accumulating Set-Cookie into cookieMap (httpClient has followRedirects=false)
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
                Log.d("QQLogin", "redirect[$i] url=${currentUrl.take(80)} code=${resp.code} setCookies=${resp.headers("Set-Cookie").size} cookies=${resp.headers("Set-Cookie").map { it.take(40) }}")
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

    // GET oauth2.0/show sets graph cookie -> POST oauth2.0/authorize gets authCode from Location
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
        Log.d("QQLogin", "exchangeAuthCode: cookieMap keys=${cookieMap.keys.joinToString()} pSkey=${cookieMap["p_skey"]?.take(10)}")
        val showReq = Request.Builder().url(showFullUrl)
            .headers(buildQqHeaders(referer = "https://graph.qq.com/", cookie = cookieStr).build())
            .build()
        httpClient.newCall(showReq).execute().use { showResp ->
            Log.i("QQLogin", "oauth show code=${showResp.code} setCookies=${showResp.headers("Set-Cookie").size}")
            Log.i("QQLogin", "oauth show resp headers: ${showResp.headers}")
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
            val oauthBodyText = oauthResp.body?.string() ?: ""
            Log.i("QQLogin", "oauth authorize code=${oauthResp.code} location=${location.take(200)} body=${oauthBodyText.take(500)}")
            Log.i("QQLogin", "oauth authorize resp headers: ${oauthResp.headers}")
            val m = Regex("code=([^&]+)").find(location)
            return m?.groupValues?.get(1) ?: ""
        }
    }

    // POST musicu.fcg calls QQConnectLogin.LoginServer.QQLogin to get musickey + musicid
    private fun exchangeMusicKey(authCode: String): Pair<String, String> {
        val payload = """{"comm":{"g_tk":5381,"platform":"yqq","ct":24,"cv":0},"req":{"module":"QQConnectLogin.LoginServer","method":"QQLogin","param":{"code":"$authCode"}}}"""
        val contentType = "application/x-www-form-urlencoded".toMediaType()
        val req = Request.Builder().url("https://u.y.qq.com/cgi-bin/musicu.fcg")
            .headers(buildQqHeaders(referer = "https://y.qq.com/", cookie = null).build())
            .header("Origin", "https://y.qq.com")
            .post(payload.toRequestBody(contentType))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: return Pair("", "")
            val json = JSONObject(body)
            if (json.optInt("code") == 0) {
                val reqObj = json.optJSONObject("req") ?: return Pair("", "")
                if (reqObj.optInt("code") == 0) {
                    val data = reqObj.optJSONObject("data") ?: return Pair("", "")
                    val musickey = data.optString("musickey")
                    val musicid = data.optString("musicid")
                    if (musickey.isNotEmpty() && musicid.isNotEmpty()) {
                        return Pair(musicid, musickey)
                    }
                }
            }
            return Pair("", "")
        }
    }

    private fun buildQqHeaders(referer: String, cookie: String? = null): Headers.Builder =
        Headers.Builder()
            .set("User-Agent", UA)
            .set("Accept", "*/*")
            .set("Accept-Language", "zh-CN,zh;q=0.9")
            .set("Referer", referer)
            .apply { if (!cookie.isNullOrEmpty()) set("Cookie", cookie) }
}
