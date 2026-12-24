package com.ianmusica.android.playback

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.ui.components.ColoredLiquidContactMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 睡眠定时器。作为单例，定时任务可跨 ViewModel 重建存活，
 * 通过 [restore] 在新 ViewModel 中刷新回调以持有最新的 MediaController。
 *
 * 直接持有 DataStore，避免在 AppPreferences 中堆积播放域专用的 key。
 */
@Singleton
class SleepTimerManager @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @ApplicationScope scope: CoroutineScope
) {
    companion object {
        private val SLEEP_TIMER_END_MS = longPreferencesKey("sleep_timer_end_ms")
        private val SLEEP_TIMER_FADE_OUT = booleanPreferencesKey("sleep_timer_fade_out")
        /** 睡眠定时结束前余弦淡出窗口（毫秒）。 */
        const val FADE_OUT_DURATION_MS = 15_000L
        /** 淡出采样间隔（毫秒），平滑无爆音且几乎零主线程开销。 */
        private const val FADE_TICK_MS = 150L
        /** 触发暂停后等待最后一块缓冲静音落地的短延时再恢复音量系数。 */
        private const val POST_PAUSE_RESTORE_DELAY_MS = 220L
    }

    // 复用 ApplicationScope 的 SupervisorJob，定时器需在 Main 调度器触发 onPause
    private val scope = CoroutineScope(scope.coroutineContext + Dispatchers.Main)

    private val _activeFlow = MutableStateFlow(0L)
    val activeFlow: StateFlow<Long> = _activeFlow.asStateFlow()

    /**
     * 「播完整首歌再停止播放」是否已武装。
     *
     * 对应桌面端睡眠定时的 `songEnd` 模式（`播完当前歌曲`）。
     * 与分钟定时**互斥**：设置任一方都会取消另一方。
     */
    private val _playUntilEndFlow = MutableStateFlow(false)
    val playUntilEndFlow: StateFlow<Boolean> = _playUntilEndFlow.asStateFlow()

    val sleepTimerEndMsFlow = dataStore.data.map { it[SLEEP_TIMER_END_MS] ?: 0L }

    /** 到期前最后 15 秒是否按余弦曲线渐弱音量（默认开启）。 */
    val fadeOutEnabledFlow: Flow<Boolean> = dataStore.data.map { it[SLEEP_TIMER_FADE_OUT] ?: true }

    private var timerJob: Job? = null
    private var activeVolumeScale: ((Float) -> Unit)? = null

    private fun minutesToMs(minutes: Int) = minutes * 60_000L

    private suspend fun saveSleepTimerEndMs(endMs: Long) {
        dataStore.edit { it[SLEEP_TIMER_END_MS] = endMs }
    }

    suspend fun setFadeOutEnabled(enabled: Boolean) {
        dataStore.edit { it[SLEEP_TIMER_FADE_OUT] = enabled }
    }

    private suspend fun runTimerCountdown(
        totalMs: Long,
        onVolumeScale: (Float) -> Unit,
        onPause: () -> Unit,
    ) {
        val fadeWindow = minOf(totalMs, FADE_OUT_DURATION_MS)
        val steadyMs = (totalMs - fadeWindow).coerceAtLeast(0L)
        var completedNormally = false
        try {
            if (steadyMs > 0L) {
                delay(steadyMs)
            }
            val fadeEnabled = fadeOutEnabledFlow.first()
            if (fadeEnabled && fadeWindow > 0L) {
                var elapsed = 0L
                while (elapsed < fadeWindow) {
                    val progress = (elapsed.toFloat() / fadeWindow.toFloat()).coerceIn(0f, 1f)
                    onVolumeScale(ColoredLiquidContactMath.cosineFadeMultiplier(progress))
                    val step = minOf(FADE_TICK_MS, fadeWindow - elapsed)
                    delay(step)
                    elapsed += step
                }
                onVolumeScale(0f)
            } else if (fadeWindow > 0L) {
                delay(fadeWindow)
            }
            _activeFlow.value = 0L
            saveSleepTimerEndMs(0L)
            onPause()
            completedNormally = true
            // 留出 IPC 缓冲落地时间，避免暂停瞬间恢复音量系数造成尾音闪爆
            delay(POST_PAUSE_RESTORE_DELAY_MS)
            onVolumeScale(1f)
        } finally {
            if (!completedNormally) {
                onVolumeScale(1f)
            }
            if (activeVolumeScale === onVolumeScale) {
                activeVolumeScale = null
            }
        }
    }

    fun set(
        minutes: Int,
        onVolumeScale: (Float) -> Unit = {},
        onPause: () -> Unit,
    ) {
        timerJob?.cancel()
        timerJob = null
        activeVolumeScale?.invoke(1f)
        activeVolumeScale = null
        if (minutes <= 0) return
        // 与「播完整首歌」互斥
        _playUntilEndFlow.value = false
        val durationMs = minutesToMs(minutes)
        val endMs = System.currentTimeMillis() + durationMs
        _activeFlow.value = endMs
        activeVolumeScale = onVolumeScale
        scope.launch { saveSleepTimerEndMs(endMs) }
        timerJob = scope.launch {
            runTimerCountdown(durationMs, onVolumeScale, onPause)
        }
    }

    /**
     * 武装「播完整首歌再停止播放」。会取消分钟定时。
     *
     * 不落盘：与桌面端一致（睡眠定时重启后不保留），且「本曲结束」在重启后语义已不成立。
     */
    fun setPlayUntilEnd() {
        cancel()
        _playUntilEndFlow.value = true
    }

    fun cancelPlayUntilEnd() {
        _playUntilEndFlow.value = false
    }

    /** 当前是否已武装「播完本曲后停止」，供自动电台预加载前判断是否应避让。 */
    fun isPlayUntilEndArmed(): Boolean = _playUntilEndFlow.value

    /**
     * 曲目自然播放结束时调用。
     *
     * @return true 表示本次结束已被「播完整首歌」接管（调用方应保持暂停、不要自动续播），
     *         并且该标志已被一次性消费。
     */
    fun consumePlayUntilEnd(): Boolean {
        if (!_playUntilEndFlow.value) return false
        _playUntilEndFlow.value = false
        return true
    }

    fun cancel() {
        timerJob?.cancel()
        timerJob = null
        activeVolumeScale?.invoke(1f)
        activeVolumeScale = null
        if (_activeFlow.value != 0L) {
            _activeFlow.value = 0L
            scope.launch { saveSleepTimerEndMs(0L) }
        }
    }

    fun restore(
        onVolumeScale: (Float) -> Unit = {},
        onPause: () -> Unit,
    ) {
        scope.launch {
            val savedEndMs = sleepTimerEndMsFlow.first()
            if (savedEndMs > 0) {
                val remainingMs = savedEndMs - System.currentTimeMillis()
                if (remainingMs > 0) {
                    timerJob?.cancel()
                    activeVolumeScale?.invoke(1f)
                    activeVolumeScale = onVolumeScale
                    _activeFlow.value = savedEndMs
                    timerJob = scope.launch {
                        runTimerCountdown(remainingMs, onVolumeScale, onPause)
                    }
                } else {
                    saveSleepTimerEndMs(0L)
                }
            }
        }
    }
}
