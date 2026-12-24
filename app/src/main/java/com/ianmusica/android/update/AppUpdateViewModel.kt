package com.ianmusica.android.update

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** 更新流程状态。 */
sealed interface UpdateUiState {
    /** 空闲（未检查 / 已关闭弹窗）。 */
    data object Idle : UpdateUiState

    /** 正在检查。 */
    data object Checking : UpdateUiState

    /** 已是最新。 */
    data object UpToDate : UpdateUiState

    /** 检查失败。 */
    data class Error(val message: String) : UpdateUiState

    /** 有新版本，等待用户确认。 */
    data class Available(val manifest: UpdateManifest) : UpdateUiState

    /** 下载中。 */
    data class Downloading(
        val manifest: UpdateManifest,
        val downloaded: Long,
        val total: Long,
    ) : UpdateUiState {
        /** 0f..1f；总字节未知时返回 null（UI 走不确定进度）。 */
        val fraction: Float? get() = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else null
    }

    /** 下载完成，等待安装（可能缺「安装未知应用」权限）。 */
    data class ReadyToInstall(val manifest: UpdateManifest, val apk: File) : UpdateUiState
}

@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: AppUpdateRepository,
) : ViewModel() {

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private var downloadJob: Job? = null

    val currentVersionName: String get() = repository.currentVersionName

    /**
     * 检查更新。
     *
     * @param silent 启动时的静默检查：没有新版本 / 失败都不改状态，只有发现新版才弹窗。
     */
    private var checkJob: Job? = null

    fun check(silent: Boolean = false) {
        if (_state.value is UpdateUiState.Downloading || _state.value is UpdateUiState.ReadyToInstall) return
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            if (!silent) _state.value = UpdateUiState.Checking
            when (val result = repository.checkForUpdate()) {
                is UpdateCheckResult.Available -> {
                    if (_state.value !is UpdateUiState.Downloading && _state.value !is UpdateUiState.ReadyToInstall) {
                        _state.value = UpdateUiState.Available(result.manifest)
                    }
                }
                is UpdateCheckResult.UpToDate -> if (!silent) _state.value = UpdateUiState.UpToDate
                is UpdateCheckResult.Failed -> if (!silent) _state.value = UpdateUiState.Error(result.message)
            }
        }
    }

    /** 开始下载。 */
    fun download(manifest: UpdateManifest) {
        downloadJob?.cancel()
        var currentJob: Job? = null
        currentJob = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            _state.value = UpdateUiState.Downloading(manifest, 0L, manifest.size)
            try {
                val apk = repository.downloadApk(manifest) { downloaded, total ->
                    if (downloadJob === currentJob) {
                        _state.update { current ->
                            if (current is UpdateUiState.Downloading) {
                                current.copy(downloaded = downloaded, total = total)
                            } else {
                                current
                            }
                        }
                    }
                }
                if (downloadJob === currentJob) {
                    _state.value = UpdateUiState.ReadyToInstall(manifest, apk)
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                if (downloadJob === currentJob) {
                    _state.value = UpdateUiState.Error(error.message ?: "下载失败")
                }
            }
        }
        downloadJob = currentJob
        currentJob.start()
    }

    /** 取消下载。 */
    fun cancelDownload(manifest: UpdateManifest) {
        downloadJob?.cancel()
        downloadJob = null
        _state.value = UpdateUiState.Available(manifest)
    }

    /**
     * 调系统安装器。
     *
     * @return true 已成功拉起安装器；false 表示缺「安装未知应用」权限（已引导去设置页）。
     */
    fun install(manifest: UpdateManifest, apk: File): Boolean {
        val started = repository.install(context, apk)
        if (!started) {
            repository.openInstallPermissionSettings(context)
        }
        return started
    }

    /** 关闭弹窗（强制更新时由 UI 决定是否允许）。 */
    fun dismiss() {
        downloadJob?.cancel()
        downloadJob = null
        _state.value = UpdateUiState.Idle
    }
}
