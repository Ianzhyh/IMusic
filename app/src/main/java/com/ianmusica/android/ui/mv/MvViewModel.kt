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

/** MV 页 UI 状态（Loading/Failed 携带当前筛选条件，切筛选时不发生控件复位闪烁）。 */
sealed interface MvUiState {
    val area: Int
    val version: Int
    val order: Int

    data class Loading(
        override val area: Int = MvFilter.AREA_ALL,
        override val version: Int = MvFilter.VERSION_ALL,
        override val order: Int = MvFilter.ORDER_HOT,
    ) : MvUiState

    data class Failed(
        val message: String,
        override val area: Int = MvFilter.AREA_ALL,
        override val version: Int = MvFilter.VERSION_ALL,
        override val order: Int = MvFilter.ORDER_HOT,
    ) : MvUiState

    data class Success(
        val items: List<MvPreview>,
        override val area: Int,
        override val version: Int,
        override val order: Int,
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

    private val _state = MutableStateFlow<MvUiState>(MvUiState.Loading())
    val state: StateFlow<MvUiState> = _state.asStateFlow()

    private val _playerState = MutableStateFlow<MvPlayerUiState?>(null)
    val playerState: StateFlow<MvPlayerUiState?> = _playerState.asStateFlow()

    private var area: Int = MvFilter.AREA_ALL
    private var version: Int = MvFilter.VERSION_ALL
    private var order: Int = MvFilter.ORDER_HOT
    private var activeEncryptUin: String = ""
    private var reloadJob: Job? = null
    private var loadMoreJob: Job? = null
    private var loadStreamJob: Job? = null

    init {
        reload(area, version, order)
    }

    /** 切换筛选并重新从第一页拉取（取消旧筛选请求并去重，防止旧数据覆盖及重复 vid 崩溃）。 */
    fun reload(
        newArea: Int = area,
        newVersion: Int = version,
        newOrder: Int = order,
        encryptUin: String = activeEncryptUin,
    ) {
        reloadJob?.cancel()
        loadMoreJob?.cancel()
        area = newArea
        version = newVersion
        order = newOrder
        if (encryptUin.isNotBlank()) activeEncryptUin = encryptUin
        val reqArea = newArea
        val reqVersion = newVersion
        val reqOrder = newOrder
        val reqEuin = activeEncryptUin
        _state.value = MvUiState.Loading(area = reqArea, version = reqVersion, order = reqOrder)
        reloadJob = viewModelScope.launch {
            try {
                val list = if (reqOrder == MvFilter.ORDER_FAVORITES) {
                    repository.getFavoriteMvs(reqEuin, page = 1, pageSize = PAGE_SIZE)
                } else {
                    repository.getMvList(reqArea, reqVersion, reqOrder, page = 1, pageSize = PAGE_SIZE)
                }
                    .filter { it.vid.isNotBlank() }
                    .distinctBy { it.vid }
                if (area != reqArea || version != reqVersion || order != reqOrder) return@launch
                _state.value = MvUiState.Success(
                    items = list,
                    area = reqArea,
                    version = reqVersion,
                    order = reqOrder,
                    page = 1,
                    hasMore = list.size >= PAGE_SIZE,
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (error: Exception) {
                if (area == reqArea && version == reqVersion && order == reqOrder) {
                    _state.value = MvUiState.Failed(
                        message = error.message.orEmpty(),
                        area = reqArea,
                        version = reqVersion,
                        order = reqOrder,
                    )
                }
            }
        }
    }

    /** 滚动到底时加载下一页（核对筛选条件与页码，瞬时失败保留 hasMore 允许重试）。 */
    fun loadMore() {
        val current = _state.value as? MvUiState.Success ?: return
        if (!current.hasMore || current.loadingMore) return

        val reqArea = current.area
        val reqVersion = current.version
        val reqOrder = current.order
        val nextPage = current.page + 1
        _state.value = current.copy(loadingMore = true)
        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            try {
                val list = if (reqOrder == MvFilter.ORDER_FAVORITES) {
                    repository.getFavoriteMvs(activeEncryptUin, page = nextPage, pageSize = PAGE_SIZE)
                } else {
                    repository.getMvList(reqArea, reqVersion, reqOrder, nextPage, PAGE_SIZE)
                }
                    .filter { it.vid.isNotBlank() }
                val latest = _state.value as? MvUiState.Success ?: return@launch
                if (latest.area != reqArea || latest.version != reqVersion ||
                    latest.order != reqOrder || latest.page != current.page
                ) return@launch
                val seen = latest.items.mapTo(HashSet(latest.items.size)) { it.vid }
                val merged = latest.items + list.filter { seen.add(it.vid) }
                _state.value = latest.copy(
                    items = merged,
                    page = nextPage,
                    hasMore = list.size >= PAGE_SIZE,
                    loadingMore = false,
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                val latest = _state.value as? MvUiState.Success ?: return@launch
                if (latest.area == reqArea && latest.version == reqVersion &&
                    latest.order == reqOrder && latest.page == current.page
                ) {
                    _state.value = latest.copy(loadingMore = false)
                }
            }
        }
    }

    /** 打开 MV 播放弹层并拉取多清晰度播放地址（显式重抛取消异常，防止关闭弹层后死灰复燃）。 */
    fun openMv(mv: MvPreview) {
        loadStreamJob?.cancel()
        _playerState.value = MvPlayerUiState(mv = mv, loading = true)
        loadStreamJob = viewModelScope.launch {
            try {
                val streams = repository.getMvStreamUrls(mv.vid)
                if (_playerState.value?.mv?.vid != mv.vid) return@launch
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
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (err: Exception) {
                if (_playerState.value?.mv?.vid == mv.vid) {
                    _playerState.value = MvPlayerUiState(
                        mv = mv,
                        loading = false,
                        error = err.message.orEmpty().ifBlank { "error" },
                    )
                }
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
