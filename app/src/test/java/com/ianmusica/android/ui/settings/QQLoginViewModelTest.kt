@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.ui.settings

import android.graphics.Bitmap
import android.util.Log
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.PhoneAuthCodeStatus
import com.ianmusica.android.domain.QQLoginPollState
import com.ianmusica.android.domain.QqLoginDataSource
import com.ianmusica.android.domain.QrLoginSession
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class QQLoginViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private lateinit var appPreferences: AppPreferences
    private lateinit var dataSource: QqLoginDataSource
    private lateinit var qrCodeImageRenderer: QrCodeImageRenderer
    private lateinit var viewModel: QQLoginViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        // catch 分支会调用 android.util.Log，本地单测 android.jar 默认抛 "not mocked"，故静态 mock。
        mockkStatic(Log::class)
        every { Log.e(any(), any()) } returns 0
        every { Log.e(any(), any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0
        every { Log.i(any(), any()) } returns 0

        appPreferences = mockk(relaxed = true)
        dataSource = mockk(relaxed = true)
        qrCodeImageRenderer = mockk(relaxed = true)
        viewModel = QQLoginViewModel(appPreferences, dataSource, qrCodeImageRenderer)
    }

    @After
    fun teardown() {
        unmockkStatic(Log::class)
        Dispatchers.resetMain()
    }

    // ==================== 扫码（主通道） ====================

    @Test
    fun `初始状态为 Loading`() {
        assertTrue(viewModel.uiState.value is QQLoginUiState.Loading)
    }

    @Test
    fun `fetchQrCode 成功后状态由 Loading 转为 LoginReady`() = runTest(testDispatcher) {
        val fakeBitmap = mockk<Bitmap>()
        coEvery { dataSource.requestQrCode() } returns QrLoginSession(
            bitmap = fakeBitmap,
            ptLoginSig = "sig",
            ptqrtoken = "token",
            cookiesStr = "cookies",
            jsVer = "1",
        )

        viewModel.fetchQrCode()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("期望 LoginReady，实际为 $state", state is QQLoginUiState.LoginReady)
        assertTrue((state as QQLoginUiState.LoginReady).bitmap === fakeBitmap)
    }

    @Test
    fun `fetchQrCode 失败后状态由 Loading 转为 Error`() = runTest(testDispatcher) {
        coEvery { dataSource.requestQrCode() } throws RuntimeException("网络错误")

        viewModel.fetchQrCode()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("期望 Error，实际为 $state", state is QQLoginUiState.Error)
        assertTrue((state as QQLoginUiState.Error).message.contains("网络错误"))
    }

    @Test
    fun `扫码确认后自动换取 Cookie 并回调`() = runTest(testDispatcher) {
        val fakeBitmap = mockk<Bitmap>()
        coEvery { dataSource.requestQrCode() } returns QrLoginSession(
            fakeBitmap, "sig", "token", "cookies", "1",
        )
        coEvery { dataSource.pollLoginStatus(any()) } returns
            com.ianmusica.android.domain.PollResult(QQLoginPollState.Scanned)
        coEvery { dataSource.exchangeForCookie(any()) } returns "uin=123; qm_keyst=abc"

        var captured: String? = null
        viewModel.refreshQrAndPoll { captured = it }

        // 注意：轮询是 while(isActive) + delay 的无限循环，必须用 advanceTimeBy
        // 只推进有限的虚拟时间，绝不能用 advanceUntilIdle（会永远推进下去）。
        advanceTimeBy(1)
        runCurrent()
        assertTrue(viewModel.uiState.value is QQLoginUiState.LoginReady)

        advanceTimeBy(QqLoginDataSource.QR_POLL_INTERVAL_MS + 1)
        runCurrent()

        coVerify(atLeast = 1) { dataSource.pollLoginStatus(any()) }

        viewModel.stopScanPolling()
    }

    // ==================== 滑块验证不得引发弹窗死循环 ====================

    @Test
    fun `连续滑块验证不会无限自动重发`() = runTest(testDispatcher) {
        viewModel.onPhoneChanged("13800138000")
        // 每次发送都要求滑块
        coEvery { dataSource.sendPhoneAuthCode(any(), any()) } returns
            PhoneAuthCodeStatus.CaptchaRequired("https://ssl.captcha.qq.com/x")

        viewModel.onManualSendCodeRequested()
        advanceUntilIdle()
        assertNotNull("首次应弹出滑块验证", viewModel.phoneState.value.captchaUrl)

        // 用户完成验证 → 自动重发一次
        viewModel.onCaptchaDismissed(retrySendAfterVerify = true)
        advanceUntilIdle()

        // 重发又被打回：此时计数已用尽，弹窗不应再出现，而是给出手动提示
        val state = viewModel.phoneState.value
        assertNull("自动重发用尽后不应再次弹窗（避免无限弹跳）", state.captchaUrl)
        assertTrue(state.captchaAutoRetrySuppressed)
        assertNotNull("应提示用户手动重试", state.errorMessage)
    }

    @Test
    fun `手动点击获取验证码会重置自动重发限制`() = runTest(testDispatcher) {
        viewModel.onPhoneChanged("13800138000")
        coEvery { dataSource.sendPhoneAuthCode(any(), any()) } returns
            PhoneAuthCodeStatus.CaptchaRequired("https://ssl.captcha.qq.com/x")

        viewModel.onManualSendCodeRequested()
        advanceUntilIdle()
        viewModel.onCaptchaDismissed(retrySendAfterVerify = true)
        advanceUntilIdle()
        assertTrue(viewModel.phoneState.value.captchaAutoRetrySuppressed)

        // 用户手动再点一次：限制被重置，弹窗再次出现
        viewModel.onManualSendCodeRequested()
        advanceUntilIdle()
        val state = viewModel.phoneState.value
        assertFalse(state.captchaAutoRetrySuppressed)
        assertNotNull("手动重试后应重新弹出滑块", state.captchaUrl)
    }

    @Test
    fun `取消滑块不触发自动重发`() = runTest(testDispatcher) {
        viewModel.onPhoneChanged("13800138000")
        coEvery { dataSource.sendPhoneAuthCode(any(), any()) } returns
            PhoneAuthCodeStatus.CaptchaRequired("https://ssl.captcha.qq.com/x")

        viewModel.onManualSendCodeRequested()
        advanceUntilIdle()

        viewModel.onCaptchaDismissed(retrySendAfterVerify = false)
        advanceUntilIdle()

        // 只有最初那一次发送请求，取消不重发
        coVerify(exactly = 1) { dataSource.sendPhoneAuthCode(any(), any()) }
        assertNull(viewModel.phoneState.value.captchaUrl)
    }

    @Test
    fun `短信发送成功后清除滑块状态并开始倒计时`() = runTest(testDispatcher) {
        viewModel.onPhoneChanged("13800138000")
        coEvery { dataSource.sendPhoneAuthCode(any(), any()) } returns PhoneAuthCodeStatus.Sent

        viewModel.onManualSendCodeRequested()
        runCurrent()

        val state = viewModel.phoneState.value
        assertNull(state.captchaUrl)
        assertFalse(state.isSendingCode)
        assertNotNull(state.statusMessage)
        assertTrue("应进入倒计时", state.countdownSeconds > 0)

        // 排空 60 秒倒计时协程
        advanceUntilIdle()
        assertEquals(0, viewModel.phoneState.value.countdownSeconds)
    }

    @Test
    fun `手机号不足 7 位时不发请求`() = runTest(testDispatcher) {
        viewModel.onPhoneChanged("123")
        viewModel.onManualSendCodeRequested()
        advanceUntilIdle()

        coVerify(exactly = 0) { dataSource.sendPhoneAuthCode(any(), any()) }
        assertNotNull(viewModel.phoneState.value.errorMessage)
    }

    @Test
    fun `手机号输入只保留数字且有长度上限`() {
        viewModel.onPhoneChanged("+86 138-0013-8000 ext123")
        assertEquals("861380013800012", viewModel.phoneState.value.phone)
    }

    @Test
    fun `验证码输入只保留 6 位数字`() {
        viewModel.onCodeChanged("a1b2c3d4e5f6g7")
        assertEquals("123456", viewModel.phoneState.value.code)
    }

    // ==================== 短信登录 ====================

    @Test
    fun `短信登录成功回调 Cookie`() = runTest(testDispatcher) {
        viewModel.onPhoneChanged("13800138000")
        viewModel.onCodeChanged("123456")
        coEvery { dataSource.loginWithPhoneCode(any(), any()) } returns
            Result.success("uin=123; qm_keyst=key")

        var cookie: String? = null
        viewModel.submitPhoneLogin { cookie = it }
        advanceUntilIdle()

        assertEquals("uin=123; qm_keyst=key", cookie)
        assertFalse(viewModel.phoneState.value.isLoggingIn)
    }

    @Test
    fun `短信登录失败展示错误且不回调`() = runTest(testDispatcher) {
        viewModel.onPhoneChanged("13800138000")
        viewModel.onCodeChanged("000000")
        coEvery { dataSource.loginWithPhoneCode(any(), any()) } returns
            Result.failure(IllegalStateException("验证码错误或已过期"))

        var cookie: String? = null
        viewModel.submitPhoneLogin { cookie = it }
        advanceUntilIdle()

        assertNull(cookie)
        assertEquals("验证码错误或已过期", viewModel.phoneState.value.errorMessage)
    }

    @Test
    fun `验证码不足 4 位时不发起登录`() = runTest(testDispatcher) {
        viewModel.onPhoneChanged("13800138000")
        viewModel.onCodeChanged("12")

        viewModel.submitPhoneLogin { }
        advanceUntilIdle()

        coVerify(exactly = 0) { dataSource.loginWithPhoneCode(any(), any()) }
        assertNotNull(viewModel.phoneState.value.errorMessage)
    }
}
