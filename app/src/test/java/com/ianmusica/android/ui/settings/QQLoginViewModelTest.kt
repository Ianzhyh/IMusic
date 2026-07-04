@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.ui.settings

import android.graphics.Bitmap
import android.util.Log
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.QqLoginDataSource
import com.ianmusica.android.domain.QrLoginSession
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class QQLoginViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private lateinit var appPreferences: AppPreferences
    private lateinit var dataSource: QqLoginDataSource
    private lateinit var qrCodeImageRenderer: QrCodeImageRenderer
    private lateinit var viewModel: QQLoginViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        // fetchQrCode 的 catch 分支会调用 android.util.Log.e，本地单测 android.jar 默认抛 "not mocked"，故静态 mock Log。
        mockkStatic(Log::class)
        every { Log.e(any(), any()) } returns 0
        every { Log.e(any(), any(), any()) } returns 0

        appPreferences = mockk()
        dataSource = mockk()
        qrCodeImageRenderer = mockk()
        viewModel = QQLoginViewModel(appPreferences, dataSource, qrCodeImageRenderer)
    }

    @After
    fun teardown() {
        unmockkStatic(Log::class)
        Dispatchers.resetMain()
    }

    @Test
    fun `初始状态为 Loading`() {
        // 构造时未发起任何请求，uiState 保持初始值 QQLoginUiState.Loading
        assertTrue(viewModel.uiState.value is QQLoginUiState.Loading)
    }

    @Test
    fun `fetchQrCode 成功后状态由 Loading 转为 LoginReady`() = runTest(testDispatcher) {
        val fakeBitmap = mockk<Bitmap>()
        val session = QrLoginSession(
            bitmap = fakeBitmap,
            ptLoginSig = "sig",
            ptqrtoken = "token",
            cookiesStr = "cookies",
            jsVer = "1"
        )
        coEvery { dataSource.requestQrCode() } returns session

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
}
