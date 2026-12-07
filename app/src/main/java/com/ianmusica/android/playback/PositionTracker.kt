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
 * 轮询播放器当前位置并暴露为 StateFlow。
 *
 * 间隔取 **16ms（≈60Hz）**：之前是 8ms（125Hz），超过了任何屏幕的刷新率 ——
 * 多出来的那次更新只会让所有 `collectAsStateWithLifecycle()` 的消费方
 * （播放页 3 处 + 迷你播放器 1 处）多重组一次，纯粹浪费帧预算，
 * 表现就是歌词/进度条「不丝滑」。16ms 与 60Hz 对齐，
 * 120Hz 屏由 UI 层的插值动画补足视觉平滑度。
 */
@Singleton
class PositionTracker @Inject constructor(
    @ApplicationScope scope: CoroutineScope
) {
    companion object {
        private const val POSITION_POLLING_INTERVAL_MS = 16L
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
                val position = player.currentPosition.coerceAtLeast(0)
                // 只在真正变化时写入：暂停/拖动时会连续读到同一个值，
                // StateFlow 虽然会去重，但省掉一次赋值与派发也是有意义的
                if (_positionFlow.value != position) {
                    _positionFlow.value = position
                }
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
