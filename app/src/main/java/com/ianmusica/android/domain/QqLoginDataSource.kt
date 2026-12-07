package com.ianmusica.android.domain

import android.graphics.Bitmap

data class WeChatQrSession(
    val bitmap: Bitmap,
    val uuid: String,
)

data class WeChatPollResult(
    val state: QQLoginPollState,
    val wxCode: String = "",
)

data class QQMusicAppQrSession(
    val bitmap: Bitmap,
    val qrcodeId: String,
    val authorizeUrl: String,
)

sealed interface QQMusicAppAuthOutcome {
    data class Success(val cookie: String) : QQMusicAppAuthOutcome
    data object Canceled : QQMusicAppAuthOutcome
    data object Expired : QQMusicAppAuthOutcome
    data class Failed(val reason: String) : QQMusicAppAuthOutcome
}

interface QqLoginDataSource {
    suspend fun requestQrCode(): QrLoginSession
    suspend fun pollLoginStatus(session: QrLoginSession): PollResult
    suspend fun exchangeForCookie(pollResult: PollResult): String

    /** 创建 QQ 音乐官方客户端扫码/跳转授权会话（`music.login.LoginServer.CreateQRCode`）。 */
    suspend fun requestQQMusicAppQr(): QQMusicAppQrSession =
        throw UnsupportedOperationException("当前版本不支持 QQ 音乐客户端授权登录")

    /** 监听 `mu.y.qq.com` MQTT 通道等待手机 QQ 音乐确认登录，确认后立即返回完整 Cookie。 */
    suspend fun awaitQQMusicAppAuthorization(
        qrcodeId: String,
        onReady: () -> Unit = {},
        onScanned: () -> Unit = {},
    ): QQMusicAppAuthOutcome = QQMusicAppAuthOutcome.Failed("当前版本不支持 QQ 音乐客户端授权登录")

    /** 发送手机短信验证码（`music.login.LoginServer.SendPhoneAuthCode`）。 */
    suspend fun sendPhoneAuthCode(phone: String, countryCode: Int = 86): PhoneAuthCodeStatus =
        PhoneAuthCodeStatus.Failed("当前版本不支持手机验证码登录")

    /** 手机短信验证码登录（`music.login.LoginServer.Login`, `loginMode=1`）。 */
    suspend fun loginWithPhoneCode(phone: String, authCode: String): Result<String> =
        Result.failure(UnsupportedOperationException("当前版本不支持手机验证码登录"))

    /** 将手机 QQ 快捷跳转授权 WebView 截获的 `code` 或 `p_skey` Cookie 换取完整 QQ 音乐登录凭证。 */
    suspend fun exchangeWebAuthForCookie(authCode: String?, webCookies: Map<String, String>): String = ""

    /** 请求微信开放平台 QQ 音乐授权二维码（`wx48db31d50e334801`）。 */
    suspend fun requestWeChatQrCode(): WeChatQrSession =
        throw UnsupportedOperationException("当前版本不支持微信登录")

    /** 长轮询微信二维码扫码/确认状态（`lp.open.weixin.qq.com/connect/l/qrconnect`）。 */
    suspend fun pollWeChatLoginStatus(uuid: String): WeChatPollResult =
        WeChatPollResult(QQLoginPollState.Waiting)

    /** 用微信扫码确认返回的 `wx_code` 换取完整 QQ 音乐登录 Cookie（`tmeLoginType = 1`）。 */
    suspend fun exchangeWeChatCodeForCookie(wxCode: String): String = ""

    companion object {
        const val QR_POLL_INTERVAL_MS = 2000L
    }
}
