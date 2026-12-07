package com.ianmusica.android.ui.settings

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.PhoneAuthCodeStatus
import com.ianmusica.android.domain.QQLoginPollState
import com.ianmusica.android.domain.QQMusicAppAuthOutcome
import com.ianmusica.android.domain.QQMusicAppQrSession
import com.ianmusica.android.domain.QqLoginDataSource
import com.ianmusica.android.domain.QrLoginSession
import org.json.JSONObject
import java.net.URLEncoder
import com.ianmusica.android.network.QqLoginDataSourceImpl
import com.ianmusica.android.ui.components.AppToastManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

// --- UiState ---

sealed interface QQLoginUiState {
    object Loading : QQLoginUiState
    data class LoginReady(val bitmap: Bitmap) : QQLoginUiState
    data class Error(val message: String) : QQLoginUiState
}

/** 手机验证码登录 & QQ 快捷跳转授权状态。 */
data class PhoneLoginUiState(
    val phone: String = "",
    val countryCode: Int = 86,
    val code: String = "",
    val isSendingCode: Boolean = false,
    val isLoggingIn: Boolean = false,
    val isExchangingOAuth: Boolean = false,
    val countdownSeconds: Int = 0,
    val captchaUrl: String? = null,
    /** 连续自动重发已超过上限：只提示，不再自动重发，避免弹窗无限重开。 */
    val captchaAutoRetrySuppressed: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

// --- ViewModel ---

@HiltViewModel
class QQLoginViewModel @Inject constructor(
    private val appPreferences: AppPreferences,
    private val dataSource: QqLoginDataSource,
    private val qrCodeImageRenderer: QrCodeImageRenderer
) : ViewModel() {

    private val _uiState = MutableStateFlow<QQLoginUiState>(QQLoginUiState.Loading)
    val uiState: StateFlow<QQLoginUiState> = _uiState.asStateFlow()

    private val _pollState = MutableStateFlow<QQLoginPollState>(QQLoginPollState.Waiting)
    val pollState: StateFlow<QQLoginPollState> = _pollState.asStateFlow()

    private val _phoneState = MutableStateFlow(PhoneLoginUiState())
    val phoneState: StateFlow<PhoneLoginUiState> = _phoneState.asStateFlow()

    private val _weChatUiState = MutableStateFlow<QQLoginUiState>(QQLoginUiState.Loading)
    val weChatUiState: StateFlow<QQLoginUiState> = _weChatUiState.asStateFlow()

    private val _weChatPollState = MutableStateFlow<QQLoginPollState>(QQLoginPollState.Waiting)
    val weChatPollState: StateFlow<QQLoginPollState> = _weChatPollState.asStateFlow()

    private val _qqMusicUiState = MutableStateFlow<QQLoginUiState>(QQLoginUiState.Loading)
    val qqMusicUiState: StateFlow<QQLoginUiState> = _qqMusicUiState.asStateFlow()

    private val _qqMusicPollState = MutableStateFlow<QQLoginPollState>(QQLoginPollState.Waiting)
    val qqMusicPollState: StateFlow<QQLoginPollState> = _qqMusicPollState.asStateFlow()

    private var pollJob: Job? = null
    private var weChatPollJob: Job? = null
    private var qqMusicAuthJob: Job? = null
    private var countdownJob: Job? = null
    private var currentSession: QrLoginSession? = null
    private var currentQQMusicSession: QQMusicAppQrSession? = null

    /** 滑块验证后自动重发短信的连续次数，用于打断「验证 → 重发 → 再要求验证」的死循环。 */
    private var captchaAutoRetryCount = 0

    companion object {
        /** 滑块验证后最多自动重发几次短信；超出后交给用户手动触发。 */
        private const val MAX_CAPTCHA_AUTO_RETRY = 1

        /** 等二维码会话就绪的上限，超时直接放弃轮询，避免无意义地空转。 */
        private const val QR_SESSION_WAIT_MS = 15_000L
    }

    // --- 手机验证码登录 ---

    fun onPhoneChanged(value: String) {
        val cleaned = value.filter { it.isDigit() }.take(15)
        _phoneState.update { it.copy(phone = cleaned, errorMessage = null) }
    }

    fun onCodeChanged(value: String) {
        val cleaned = value.filter { it.isDigit() }.take(6)
        _phoneState.update { it.copy(code = cleaned, errorMessage = null) }
    }

    fun sendPhoneCode() {
        val current = _phoneState.value
        if (current.isSendingCode || current.countdownSeconds > 0) return
        if (current.phone.length < 7) {
            _phoneState.update { it.copy(errorMessage = "请输入有效的手机号码") }
            return
        }
        viewModelScope.launch {
            _phoneState.update { it.copy(isSendingCode = true, errorMessage = null, statusMessage = null) }
            when (val status = dataSource.sendPhoneAuthCode(current.phone, current.countryCode)) {
                PhoneAuthCodeStatus.Sent -> {
                    captchaAutoRetryCount = 0
                    _phoneState.update {
                        it.copy(
                            isSendingCode = false,
                            statusMessage = "验证码已发送至 +${current.countryCode} ${current.phone}",
                            errorMessage = null,
                            captchaUrl = null,
                            captchaAutoRetrySuppressed = false,
                        )
                    }
                    startCountdown()
                }
                is PhoneAuthCodeStatus.CaptchaRequired -> {
                    // 腾讯风控要求先过滑块。
                    //
                    // 弹窗本身只负责「显示验证页」，绝不在这里自动重发 —— 自动重发
                    // 由 onCaptchaDismissed(retrySendAfterVerify = true) 触发，并且有次数上限，
                    // 否则会出现「重发 → 又要求验证 → 弹窗重开」的死循环
                    // （用户看到的现象就是弹窗一直在那里跳）。
                    val autoRetryExhausted = captchaAutoRetryCount >= MAX_CAPTCHA_AUTO_RETRY
                    _phoneState.update {
                        it.copy(
                            isSendingCode = false,
                            captchaUrl = if (autoRetryExhausted) null else status.securityUrl,
                            captchaAutoRetrySuppressed = autoRetryExhausted,
                            statusMessage = if (autoRetryExhausted) null else "请先完成安全滑块校验，完成后自动重发验证码",
                            errorMessage = if (autoRetryExhausted) {
                                "安全验证未通过，请稍后手动点击「获取验证码」重试"
                            } else null,
                        )
                    }
                }
                PhoneAuthCodeStatus.FrequencyLimited -> {
                    _phoneState.update {
                        it.copy(
                            isSendingCode = false,
                            errorMessage = "操作过于频繁，请稍后再试",
                        )
                    }
                }
                is PhoneAuthCodeStatus.Failed -> {
                    _phoneState.update {
                        it.copy(
                            isSendingCode = false,
                            errorMessage = status.message,
                        )
                    }
                }
            }
        }
    }

    /**
     * 滑块验证弹窗关闭。
     *
     * @param retrySendAfterVerify 检测到校验通过后自动重发短信验证码。
     *   连续自动重发达到上限后不再自动重发，改为提示用户手动操作，避免弹窗反复弹跳。
     */
    fun onCaptchaDismissed(retrySendAfterVerify: Boolean) {
        _phoneState.update { it.copy(captchaUrl = null) }
        if (!retrySendAfterVerify) return
        // 每次都计数：即使这次重发又被要求验证，下一次也不会再自动弹窗。
        captchaAutoRetryCount++
        if (captchaAutoRetryCount > MAX_CAPTCHA_AUTO_RETRY) {
            _phoneState.update {
                it.copy(
                    captchaAutoRetrySuppressed = true,
                    statusMessage = null,
                    errorMessage = "安全验证未通过，请稍后手动点击「获取验证码」重试",
                )
            }
            return
        }
        viewModelScope.launch {
            // 留出短暂缓冲，确保 QQ 音乐服务端完成安全票据状态落库后再触发重发
            delay(450L)
            sendPhoneCode()
        }
    }

    /** 用户手动点「获取验证码」：重置自动重发计数，允许再次走滑块。 */
    fun onManualSendCodeRequested() {
        if (_phoneState.value.captchaAutoRetrySuppressed) {
            captchaAutoRetryCount = 0
            _phoneState.update { it.copy(captchaAutoRetrySuppressed = false, errorMessage = null) }
        }
        sendPhoneCode()
    }

    fun submitPhoneLogin(onCookieReady: (String) -> Unit) {
        val current = _phoneState.value
        if (current.isLoggingIn) return
        if (current.phone.length < 7) {
            _phoneState.update { it.copy(errorMessage = "请输入有效的手机号码") }
            return
        }
        if (current.code.length < 4) {
            _phoneState.update { it.copy(errorMessage = "请输入完整的短信验证码") }
            return
        }
        viewModelScope.launch {
            _phoneState.update { it.copy(isLoggingIn = true, errorMessage = null, statusMessage = "正在登录 QQ 音乐…") }
            val result = dataSource.loginWithPhoneCode(current.phone, current.code)
            result.onSuccess { cookie ->
                _phoneState.update { it.copy(isLoggingIn = false, statusMessage = "登录成功") }
                onCookieReady(cookie)
            }.onFailure { err ->
                _phoneState.update {
                    it.copy(
                        isLoggingIn = false,
                        statusMessage = null,
                        errorMessage = err.message ?: "验证码错误或已过期",
                    )
                }
            }
        }
    }

    // --- QQ 一键快捷跳转授权 ---

    fun buildMobileQqOAuthUrl(): String = QqLoginDataSourceImpl.buildMobileQqOAuthUrl()

    fun handleWebAuthResult(
        authCode: String?,
        webCookies: Map<String, String>,
        onCookieReady: (String) -> Unit,
    ) {
        if (_phoneState.value.isExchangingOAuth) return
        viewModelScope.launch {
            _phoneState.update { it.copy(isExchangingOAuth = true, errorMessage = null, statusMessage = "正在换取 QQ 音乐登录凭证…") }
            try {
                val cookie = dataSource.exchangeWebAuthForCookie(authCode, webCookies)
                if (cookie.isNotEmpty()) {
                    _phoneState.update { it.copy(isExchangingOAuth = false, statusMessage = "QQ 授权登录成功") }
                    onCookieReady(cookie)
                } else {
                    _phoneState.update {
                        it.copy(
                            isExchangingOAuth = false,
                            statusMessage = null,
                            errorMessage = "未获取到有效登录凭证，请重试授权",
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e("QQLogin", "handleWebAuthResult failed", e)
                _phoneState.update {
                    it.copy(
                        isExchangingOAuth = false,
                        statusMessage = null,
                        errorMessage = e.message ?: "QQ 授权换取凭证失败",
                    )
                }
            }
        }
    }

    private fun startCountdown() {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (sec in 60 downTo 1) {
                _phoneState.update { it.copy(countdownSeconds = sec) }
                delay(1000)
            }
            _phoneState.update { it.copy(countdownSeconds = 0) }
        }
    }

    // --- 兼容原有扫码接口 ---

    // --- 经典 QQ 二维码扫码登录（主通道） ---

    /**
     * 拉取手机 QQ 二维码并立刻开始轮询。
     *
     * 这是最稳的一条链路：`xlogin` 取 pt_login_sig → `ptqrshow` 取二维码图 + qrsig
     * → `ptqrlogin` 长轮询。全程纯 HTTP 轮询，不依赖 MQTT 推送，
     * App 切到后台再回来也能继续（轮询在 viewModelScope 里跑）。
     */
    fun fetchQrCode() {
        pollJob?.cancel()
        viewModelScope.launch {
            _uiState.value = QQLoginUiState.Loading
            _pollState.value = QQLoginPollState.Waiting
            currentSession = null
            try {
                val session = dataSource.requestQrCode()
                currentSession = session
                _uiState.value = QQLoginUiState.LoginReady(session.bitmap)
            } catch (e: Exception) {
                Log.e("QQLogin", "requestQrCode failed", e)
                _uiState.value = QQLoginUiState.Error(e.message ?: "获取二维码失败")
            }
        }
    }

    /**
     * 刷新二维码并自动开始轮询（UI 的「刷新二维码」按钮走这里）。
     */
    fun refreshQrAndPoll(onCookieReady: (String) -> Unit) {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            _uiState.value = QQLoginUiState.Loading
            _pollState.value = QQLoginPollState.Waiting
            currentSession = null
            val session = try {
                dataSource.requestQrCode()
            } catch (e: Exception) {
                Log.e("QQLogin", "requestQrCode failed", e)
                _uiState.value = QQLoginUiState.Error(e.message ?: "获取二维码失败")
                return@launch
            }
            currentSession = session
            _uiState.value = QQLoginUiState.LoginReady(session.bitmap)
            pollLoop(session, onCookieReady)
        }
    }

    fun startPolling(onCookieReady: (String) -> Unit) {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            var session = currentSession
            var waited = 0L
            while (session == null && isActive && waited < QR_SESSION_WAIT_MS) {
                delay(200)
                waited += 200
                session = currentSession
            }
            if (session == null) return@launch
            pollLoop(session, onCookieReady)
        }
    }

    /**
     * 扫码轮询主循环。
     *
     * 关键点：检测到 [QQLoginPollState.Confirming] 后立刻换 cookie；
     * 拿到非空 cookie 就把状态推到 [QQLoginPollState.Done] 并回调
     * —— UI 侧 `onCookieReady` 里会保存 Cookie 并自动关闭登录页，
     * 实现「扫码 → 自动保存 → 自动跳转」。
     */
    private suspend fun pollLoop(session: QrLoginSession, onCookieReady: (String) -> Unit) {
        while (currentCoroutineContext().isActive) {
            delay(QqLoginDataSource.QR_POLL_INTERVAL_MS)
            try {
                val result = dataSource.pollLoginStatus(session)
                _pollState.value = result.state
                when (result.state) {
                    is QQLoginPollState.Confirming -> {
                        val cookie = dataSource.exchangeForCookie(result)
                        if (cookie.isNotEmpty()) {
                            _pollState.value = QQLoginPollState.Done(cookie)
                            onCookieReady(cookie)
                        } else {
                            _pollState.value = QQLoginPollState.LoginFailed
                        }
                        return
                    }
                    is QQLoginPollState.Expired -> return
                    else -> Unit
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("QQLogin", "poll failed", e)
            }
        }
    }

    /** 一键保存二维码到相册（方便用另一台设备的 QQ 扫一扫选相册）。 */
    fun saveQrToGallery() {
        val bitmap = (uiState.value as? QQLoginUiState.LoginReady)?.bitmap ?: return
        viewModelScope.launch {
            val ok = qrCodeImageRenderer.saveToGallery(bitmap)
            AppToastManager.show(if (ok) "二维码已保存到相册" else "保存失败")
        }
    }

    /**
     * 保存二维码并直接唤起手机 QQ 扫一扫。
     * 先存相册，再拉起 QQ —— 用户在 QQ 里可以从相册选图完成扫码。
     */
    fun saveQrAndOpenQQScan(context: Context) {
        val bitmap = (uiState.value as? QQLoginUiState.LoginReady)?.bitmap
        viewModelScope.launch {
            if (bitmap != null) {
                val saved = qrCodeImageRenderer.saveToGallery(bitmap)
                if (saved) AppToastManager.show("二维码已存相册，可在 QQ 扫一扫中选相册图片")
            }
            openQQScan(context)
        }
    }

    fun openQQScan(context: Context) {
        val pm = context.packageManager
        val qqInstalled = try {
            pm.getApplicationInfo("com.tencent.mobileqq", 0)
            true
        } catch (e: Exception) {
            Log.w("QQLoginViewModel", "QQ安装检查失败", e)
            false
        }
        if (!qqInstalled) {
            AppToastManager.show("未检测到 QQ，请先安装")
            return
        }
        val launchIntent = pm.getLaunchIntentForPackage("com.tencent.mobileqq")
        if (launchIntent != null) {
            try {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                AppToastManager.show("请在 QQ 中打开扫一扫")
            } catch (e: Exception) {
                AppToastManager.show("无法打开 QQ")
            }
        } else {
            AppToastManager.show("无法打开 QQ")
        }
    }

    // --- QQ 音乐官方客户端直接跳转 + MQTT 实时授权 ---

    fun startQQMusicAppAuth(onCookieReady: (String) -> Unit) {
        qqMusicAuthJob?.cancel()
        qqMusicAuthJob = viewModelScope.launch {
            _qqMusicUiState.value = QQLoginUiState.Loading
            _qqMusicPollState.value = QQLoginPollState.Waiting
            currentQQMusicSession = null
            val session = try {
                dataSource.requestQQMusicAppQr()
            } catch (e: Exception) {
                Log.e("QQLogin", "requestQQMusicAppQr failed", e)
                _qqMusicUiState.value = QQLoginUiState.Error(e.message ?: "获取 QQ 音乐授权二维码失败")
                return@launch
            }
            currentQQMusicSession = session
            _qqMusicUiState.value = QQLoginUiState.LoginReady(session.bitmap)

            when (
                val outcome = dataSource.awaitQQMusicAppAuthorization(
                    qrcodeId = session.qrcodeId,
                    onReady = { _qqMusicPollState.value = QQLoginPollState.Waiting },
                    onScanned = { _qqMusicPollState.value = QQLoginPollState.Scanned },
                )
            ) {
                is QQMusicAppAuthOutcome.Success -> {
                    _qqMusicPollState.value = QQLoginPollState.Done(outcome.cookie)
                    onCookieReady(outcome.cookie)
                }
                QQMusicAppAuthOutcome.Canceled -> {
                    _qqMusicPollState.value = QQLoginPollState.Expired
                    AppToastManager.show("已取消 QQ 音乐授权，可刷新重试")
                }
                QQMusicAppAuthOutcome.Expired -> {
                    _qqMusicPollState.value = QQLoginPollState.Expired
                }
                is QQMusicAppAuthOutcome.Failed -> {
                    _qqMusicPollState.value = QQLoginPollState.LoginFailed
                }
            }
        }
    }

    fun stopQQMusicAppAuth() {
        qqMusicAuthJob?.cancel()
        qqMusicAuthJob = null
    }

    /** 从外部 QQ 音乐 App 切回时，若后台监听因系统冻结中断，用同一 qrcodeId 重新订阅拉取 retained cookies。 */
    fun resumeQQMusicAppAuthIfNeeded(onCookieReady: (String) -> Unit) {
        val session = currentQQMusicSession ?: return
        val state = _qqMusicPollState.value
        if (state is QQLoginPollState.Done || state is QQLoginPollState.Expired) return
        if (qqMusicAuthJob?.isActive == true) return
        qqMusicAuthJob = viewModelScope.launch {
            when (
                val outcome = dataSource.awaitQQMusicAppAuthorization(
                    qrcodeId = session.qrcodeId,
                    onReady = {
                        if (_qqMusicPollState.value !is QQLoginPollState.Scanned) {
                            _qqMusicPollState.value = QQLoginPollState.Waiting
                        }
                    },
                    onScanned = { _qqMusicPollState.value = QQLoginPollState.Scanned },
                )
            ) {
                is QQMusicAppAuthOutcome.Success -> {
                    _qqMusicPollState.value = QQLoginPollState.Done(outcome.cookie)
                    onCookieReady(outcome.cookie)
                }
                QQMusicAppAuthOutcome.Canceled -> {
                    _qqMusicPollState.value = QQLoginPollState.Expired
                    AppToastManager.show("已取消 QQ 音乐授权，可刷新重试")
                }
                QQMusicAppAuthOutcome.Expired -> {
                    _qqMusicPollState.value = QQLoginPollState.Expired
                }
                is QQMusicAppAuthOutcome.Failed -> {
                    _qqMusicPollState.value = QQLoginPollState.LoginFailed
                }
            }
        }
    }

    /** 保存 QQ 音乐授权二维码到相册。 */
    fun saveQQMusicQrToGallery() {
        val bitmap = (_qqMusicUiState.value as? QQLoginUiState.LoginReady)?.bitmap ?: return
        viewModelScope.launch {
            val ok = qrCodeImageRenderer.saveToGallery(bitmap)
            AppToastManager.show(if (ok) "二维码已保存到相册" else "保存失败")
        }
    }

    /**
     * 直接拉起本机已安装的 QQ 音乐 App 打开原生「确认登录」授权页（无需内嵌网页）。
     * 若未安装 QQ 音乐客户端，自动保存二维码至相册并提示。
     */
    fun launchQQMusicDirectAuth(context: Context) {
        val session = currentQQMusicSession
        if (session == null) {
            AppToastManager.show("正在准备授权通道，请稍候…")
            return
        }
        val payloadJson = JSONObject().put("url", session.authorizeUrl).toString()
        val encoded = URLEncoder.encode(payloadJson, "UTF-8")
        val deepLink = Uri.parse("qqmusic://qq.com/ui/openUrl?p=$encoded")

        val directIntent = Intent(Intent.ACTION_VIEW, deepLink).apply {
            setPackage("com.tencent.qqmusic")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchedDirect = runCatching {
            context.startActivity(directIntent)
            true
        }.getOrDefault(false)
        if (launchedDirect) {
            AppToastManager.show("请在 QQ 音乐中点击「确认登录」")
            return
        }

        val fallbackIntent = Intent(Intent.ACTION_VIEW, deepLink).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchedFallback = runCatching {
            context.startActivity(fallbackIntent)
            true
        }.getOrDefault(false)
        if (launchedFallback) {
            AppToastManager.show("请在 QQ 音乐中点击「确认登录」")
            return
        }

        // 未安装 QQ 音乐时自动保存二维码至相册方便其他设备扫码
        viewModelScope.launch {
            val saved = qrCodeImageRenderer.saveToGallery(session.bitmap)
            AppToastManager.show(
                if (saved) "未检测到 QQ 音乐客户端，二维码已存相册供扫码登录"
                else "未检测到 QQ 音乐客户端，请使用另一台设备扫码或改用 QQ 网页授权",
            )
        }
    }

    // --- 微信二维码 + 一键跳转微信扫一扫 ---

    fun fetchWeChatQrCode(onCookieReady: (String) -> Unit) {
        weChatPollJob?.cancel()
        weChatPollJob = viewModelScope.launch {
            _weChatUiState.value = QQLoginUiState.Loading
            _weChatPollState.value = QQLoginPollState.Waiting
            val session = try {
                dataSource.requestWeChatQrCode()
            } catch (e: Exception) {
                Log.e("QQLogin", "requestWeChatQrCode failed", e)
                _weChatUiState.value = QQLoginUiState.Error(e.message ?: "获取微信登录二维码失败")
                return@launch
            }
            _weChatUiState.value = QQLoginUiState.LoginReady(session.bitmap)

            while (isActive) {
                val res = dataSource.pollWeChatLoginStatus(session.uuid)
                _weChatPollState.value = res.state
                if (res.state is QQLoginPollState.Confirming) {
                    val cookie = dataSource.exchangeWeChatCodeForCookie(res.wxCode)
                    if (cookie.isNotEmpty()) {
                        _weChatPollState.value = QQLoginPollState.Done(cookie)
                        onCookieReady(cookie)
                    } else {
                        _weChatPollState.value = QQLoginPollState.LoginFailed
                    }
                    break
                }
                if (res.state is QQLoginPollState.Expired) break
                delay(600)
            }
        }
    }

    fun stopWeChatPolling() {
        weChatPollJob?.cancel()
        weChatPollJob = null
    }

    /** 停止 QQ 扫码轮询（离开扫码 Tab 或页面销毁时调用）。 */
    fun stopScanPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    fun saveAndOpenWeChatScan(context: Context) {
        val bitmap = (_weChatUiState.value as? QQLoginUiState.LoginReady)?.bitmap
        viewModelScope.launch {
            if (bitmap != null) {
                val saved = qrCodeImageRenderer.saveToGallery(bitmap)
                if (saved) {
                    AppToastManager.show("二维码已存相册，请在微信扫一扫中选择相册图片")
                }
            }
            openWeChatScan(context)
        }
    }

    private fun openWeChatScan(context: Context) {
        val scanIntent = Intent(Intent.ACTION_VIEW, Uri.parse("weixin://scanqrcode")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchedScheme = runCatching {
            context.startActivity(scanIntent)
            true
        }.getOrDefault(false)
        if (launchedScheme) return

        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage("com.tencent.mm")
        if (launchIntent != null) {
            runCatching {
                launchIntent.putExtra("LauncherUI.From.Scaner.Shortcut", true)
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                context.startActivity(launchIntent)
            }.onFailure {
                AppToastManager.show("无法打开微信，请手动打开微信扫一扫")
            }
        } else {
            AppToastManager.show("未检测到微信，可用另一台设备微信扫描二维码")
        }
    }

    override fun onCleared() {
        pollJob?.cancel()
        weChatPollJob?.cancel()
        qqMusicAuthJob?.cancel()
        countdownJob?.cancel()
    }
}
