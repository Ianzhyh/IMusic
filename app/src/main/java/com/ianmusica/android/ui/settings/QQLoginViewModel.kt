package com.ianmusica.android.ui.settings

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.QQLoginPollState
import com.ianmusica.android.domain.QqLoginDataSource
import com.ianmusica.android.domain.QrLoginSession
import com.ianmusica.android.ui.components.AppToastManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

// --- UiState ---

sealed interface QQLoginUiState {
    object Loading : QQLoginUiState
    data class LoginReady(val bitmap: Bitmap) : QQLoginUiState
    data class Error(val message: String) : QQLoginUiState
}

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

    private var pollJob: Job? = null
    private var currentSession: QrLoginSession? = null

    // --- Public API ---

    fun fetchQrCode() {
        viewModelScope.launch {
            _uiState.value = QQLoginUiState.Loading
            _pollState.value = QQLoginPollState.Waiting
            pollJob?.cancel()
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

    fun startPolling(onCookieReady: (String) -> Unit) {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            // Wait until we have a session
            var session = currentSession
            while (session == null && isActive) {
                delay(200)
                session = currentSession
            }
            if (session == null) return@launch

            while (isActive) {
                delay(QqLoginDataSource.QR_POLL_INTERVAL_MS)
                try {
                    val result = dataSource.pollLoginStatus(session)
                    _pollState.value = result.state
                    if (result.state is QQLoginPollState.Confirming) {
                        val cookie = dataSource.exchangeForCookie(result)
                        if (cookie.isNotEmpty()) {
                            _pollState.value = QQLoginPollState.Done(cookie)
                            onCookieReady(cookie)
                        } else {
                            _pollState.value = QQLoginPollState.LoginFailed
                        }
                        break
                    }
                    if (result.state is QQLoginPollState.Expired) break
                } catch (e: Exception) {
                    Log.e("QQLogin", "poll failed", e)
                }
            }
        }
    }

    fun saveQrToGallery(context: Context) {
        val bitmap = (uiState.value as? QQLoginUiState.LoginReady)?.bitmap ?: return
        viewModelScope.launch {
            val ok = qrCodeImageRenderer.saveToGallery(bitmap)
            AppToastManager.show(if (ok) "已保存到相册" else "保存失败")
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

    override fun onCleared() {
        pollJob?.cancel()
    }
}
