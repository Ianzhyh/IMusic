package com.ianmusica.android.playback

import androidx.media3.common.Player
import com.ianmusica.android.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 以 8ms 间隔轮询播放器当前位置并暴露为 StateFlow。
 */
@Singleton
class PositionTracker @Inject constructor(
    @ApplicationScope scope: CoroutineScope
) {
    companion object {
        private const val POSITION_POLLING_INTERVAL_MS = 8L
    }

    // 复用 ApplicationScope 的 SupervisorJob，仅覆盖 Dispatcher 为 Main（轮询需在主线程读 player.currentPosition）
    private val scope = CoroutineScope(scope.coroutineContext + Dispatchers.Main)

    private val _positionFlow = MutableStateFlow(0L)
    val positionFlow: StateFlow<Long> = _positionFlow.asStateFlow()

    private var pollingJob: Job? = null

    fun start(player: Player): StateFlow<Long> {
        if (pollingJob?.isActive == true) return _positionFlow
        pollingJob = scope.launch {
            while (isActive) {
                delay(POSITION_POLLING_INTERVAL_MS)
                _positionFlow.value = player.currentPosition.coerceAtLeast(0)
            }
        }
        return _positionFlow
    }

    fun stop() {
        pollingJob?.cancel()
        pollingJob = null
    }

    fun setPosition(positionMs: Long) {
        _positionFlow.value = positionMs
    }
}
