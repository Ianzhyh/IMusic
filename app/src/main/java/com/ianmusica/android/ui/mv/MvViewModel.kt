package com.ianmusica.android.ui.mv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ianmusica.android.domain.MvFilter
import com.ianmusica.android.domain.MvPreview
import com.ianmusica.android.domain.MvRepository
import com.ianmusica.android.domain.MvStreamUrls
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** MV 页 UI 状态。 */
sealed interface MvUiState {
    data object Loading : MvUiState

    data class Failed(val message: String) : MvUiState

    data class Success(
        val items: List<MvPreview>,
        val area: Int,
        val version: Int,
        val order: Int,
        val page: Int,
        /** 本页返回满额则可能还有下一页；空页或不足一页即到底。 */
        val hasMore: Boolean,
        val loadingMore: Boolean = false,
    ) : MvUiState
}

/** 正在播放的 MV 弹层状态。 */
data class MvPlayerUiState(
    val mv: MvPreview,
    val loading: Boolean = true,
    val streamUrls: MvStreamUrls? = null,
    val selectedQualityIndex: Int = 0,
    val error: String? = null,
) {
    val activeUrl: String?
        get() = streamUrls?.urls?.getOrNull(selectedQualityIndex)?.takeIf { it.isNotBlank() }
            ?: streamUrls?.primaryUrl

    val activeQualityLabel: String
        get() = streamUrls?.qualities?.getOrNull(selectedQualityIndex).orEmpty()
            .ifBlank { streamUrls?.primaryQuality.orEmpty() }
}

/**
 * MV 列表与播放地址 ViewModel。
 *
 * 分页策略采用「满页即认为还有更多」：上游 `GetAllocMvInfo` 不返回总数，
 * 只能靠「本页条数 == 请求条数」推断；请求空页时停止。
 */
@HiltViewModel
class MvViewModel @Inject constructor(
    private val repository: MvRepository,
) : ViewModel() {

    companion object {
        private const val PAGE_SIZE = 20
    }

    private val _state = MutableStateFlow<MvUiState>(MvUiState.Loading)
    val state: StateFlow<MvUiState> = _state.asStateFlow()

    private val _playerState = MutableStateFlow<MvPlayerUiState?>(null)
    val playerState: StateFlow<MvPlayerUiState?> = _playerState.asStateFlow()

    private var area: Int = MvFilter.AREA_ALL
    private var version: Int = MvFilter.VERSION_ALL
    private var order: Int = MvFilter.ORDER_HOT
    private var loadStreamJob: Job? = null

    init {
        reload(area, version, order)
    }

    /** 切换筛选并重新从第一页拉取。 */
    fun reload(newArea: Int = area, newVersion: Int = version, newOrder: Int = order) {
        area = newArea
        version = newVersion
        order = newOrder
        _state.value = MvUiState.Loading
        viewModelScope.launch {
            val page = runCatching {
                repository.getMvList(area, version, order, page = 1, pageSize = PAGE_SIZE)
            }
            page.onSuccess { list ->
                _state.value = MvUiState.Success(
                    items = list,
                    area = area,
                    version = version,
                    order = order,
                    page = 1,
                    hasMore = list.size >= PAGE_SIZE,
                )
            }.onFailure { error ->
                _state.value = MvUiState.Failed(error.message.orEmpty())
            }
        }
    }

    /** 滚动到底时加载下一页。 */
    fun loadMore() {
        val current = _state.value as? MvUiState.Success ?: return
        if (!current.hasMore || current.loadingMore) return

        _state.value = current.copy(loadingMore = true)
        viewModelScope.launch {
            val nextPage = current.page + 1
            val result = runCatching {
                repository.getMvList(current.area, current.version, current.order, nextPage, PAGE_SIZE)
            }
            val latest = _state.value as? MvUiState.Success ?: return@launch
            result.onSuccess { list ->
                val seen = latest.items.mapTo(HashSet(latest.items.size)) { it.vid }
                val merged = latest.items + list.filter { seen.add(it.vid) }
                _state.value = latest.copy(
                    items = merged,
                    page = nextPage,
                    hasMore = list.size >= PAGE_SIZE,
                    loadingMore = false,
                )
            }.onFailure {
                _state.value = latest.copy(loadingMore = false, hasMore = false)
            }
        }
    }

    /** 打开 MV 播放弹层并拉取多清晰度播放地址。 */
    fun openMv(mv: MvPreview) {
        loadStreamJob?.cancel()
        _playerState.value = MvPlayerUiState(mv = mv, loading = true)
        loadStreamJob = viewModelScope.launch {
            val result = runCatching { repository.getMvStreamUrls(mv.vid) }
            result.onSuccess { streams ->
                if (streams == null || streams.isEmpty) {
                    _playerState.value = MvPlayerUiState(
                        mv = mv,
                        loading = false,
                        error = "empty",
                    )
                } else {
                    _playerState.value = MvPlayerUiState(
                        mv = mv,
                        loading = false,
                        streamUrls = streams,
                        selectedQualityIndex = 0,
                    )
                }
            }.onFailure { err ->
                _playerState.value = MvPlayerUiState(
                    mv = mv,
                    loading = false,
                    error = err.message.orEmpty().ifBlank { "error" },
                )
            }
        }
    }

    /** 切换清晰度（例如 1080P ↔ 720P）。 */
    fun selectQuality(index: Int) {
        val current = _playerState.value ?: return
        val urls = current.streamUrls?.urls ?: return
        if (index !in urls.indices || index == current.selectedQualityIndex) return
        _playerState.value = current.copy(selectedQualityIndex = index)
    }

    /** 关闭 MV 播放弹层。 */
    fun closeMv() {
        loadStreamJob?.cancel()
        _playerState.value = null
    }
}
