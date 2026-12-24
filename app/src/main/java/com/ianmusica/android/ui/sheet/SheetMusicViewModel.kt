package com.ianmusica.android.ui.sheet

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ianmusica.android.domain.SheetMusic
import com.ianmusica.android.domain.SheetMusicRepository
import com.ianmusica.android.domain.SheetSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 曲谱页 UI 状态。 */
sealed interface SheetMusicUiState {
    /** 正在探测 / 拉取。 */
    data object Loading : SheetMusicUiState

    /** 没有可用曲谱（三个来源都空）。 */
    data object Empty : SheetMusicUiState

    /** 拉取失败（网络 / 上游异常），与 [Empty] 区分以给出「重试」而不是「没有」。 */
    data class Failed(val message: String) : SheetMusicUiState

    /** 有曲谱。 */
    data class Success(val sheets: List<SheetMusic>) : SheetMusicUiState
}

/**
 * 曲谱页 ViewModel。
 *
 * 流程：先 `checkAvailability` 做一次轻量探测（避免对没有曲谱的歌拉三个来源），
 * 有谱再按「用户上传 → AI 引擎 → 虫虫钢琴」顺序拉取并去重。
 *
 * 探测本身失败（网络问题）时直接进入 [SheetMusicUiState.Failed]，
 * 不把「探测失败」误报成「没有曲谱」——这两者对用户的意义完全不同。
 */
@HiltViewModel
class SheetMusicViewModel @Inject constructor(
    private val repository: SheetMusicRepository,
) : ViewModel() {

    private val _state = MutableStateFlow<SheetMusicUiState>(SheetMusicUiState.Loading)
    val state: StateFlow<SheetMusicUiState> = _state.asStateFlow()

    /** 当前歌曲 MID 与拉取任务，确保切换歌曲时取消旧请求并防旧结果覆盖。 */
    private var currentSongMid: String = ""
    private var fetchJob: kotlinx.coroutines.Job? = null

    /** 首次进入或切换歌曲时调用。 */
    fun load(songMid: String) {
        if (songMid.isBlank()) {
            fetchJob?.cancel()
            currentSongMid = ""
            _state.value = SheetMusicUiState.Empty
            return
        }
        if (songMid == currentSongMid && _state.value is SheetMusicUiState.Success) {
            // 同一首歌且已有数据：不重复请求（页面返回再进入时省一次网络往返）。
            return
        }
        fetchJob?.cancel()
        currentSongMid = songMid
        _state.value = SheetMusicUiState.Loading
        fetchJob = viewModelScope.launch { fetch(songMid) }
    }

    /** 用户点「重试」。 */
    fun retry() {
        val mid = currentSongMid
        if (mid.isBlank()) return
        fetchJob?.cancel()
        _state.value = SheetMusicUiState.Loading
        fetchJob = viewModelScope.launch { fetch(mid) }
    }

    private suspend fun fetch(songMid: String) {
        val availability = try {
            repository.checkAvailability(songMid)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (songMid == currentSongMid) {
                _state.value = SheetMusicUiState.Failed(e.message.orEmpty())
            }
            return
        }
        if (songMid != currentSongMid) return
        if (!availability.hasAny) {
            _state.value = SheetMusicUiState.Empty
            return
        }
        try {
            val list = repository.getSheets(
                songMid = songMid,
                sources = setOf(SheetSource.USER_UPLOAD, SheetSource.ENGINE, SheetSource.CHONG_CHONG),
            )
            if (songMid == currentSongMid) {
                _state.value = if (list.isEmpty()) SheetMusicUiState.Empty else SheetMusicUiState.Success(list)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (error: Exception) {
            if (songMid == currentSongMid) {
                _state.value = SheetMusicUiState.Failed(error.message.orEmpty())
            }
        }
    }
}
