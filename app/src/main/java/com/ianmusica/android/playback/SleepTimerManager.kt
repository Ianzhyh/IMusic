package com.ianmusica.android.playback

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.ianmusica.android.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

    private var timerJob: Job? = null

    private fun minutesToMs(minutes: Int) = minutes * 60_000L

    private suspend fun saveSleepTimerEndMs(endMs: Long) {
        dataStore.edit { it[SLEEP_TIMER_END_MS] = endMs }
    }

    fun set(minutes: Int, onPause: () -> Unit) {
        timerJob?.cancel()
        timerJob = null
        if (minutes <= 0) return
        // 与「播完整首歌」互斥
        _playUntilEndFlow.value = false
        val endMs = System.currentTimeMillis() + minutesToMs(minutes)
        _activeFlow.value = endMs
        scope.launch { saveSleepTimerEndMs(endMs) }
        timerJob = scope.launch {
            delay(minutesToMs(minutes))
            _activeFlow.value = 0L
            saveSleepTimerEndMs(0L)
            onPause()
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
        if (_activeFlow.value != 0L) {
            _activeFlow.value = 0L
            scope.launch { saveSleepTimerEndMs(0L) }
        }
    }

    fun restore(onPause: () -> Unit) {
        scope.launch {
            val savedEndMs = sleepTimerEndMsFlow.first()
            if (savedEndMs > 0) {
                val remainingMs = savedEndMs - System.currentTimeMillis()
                if (remainingMs > 0) {
                    timerJob?.cancel()
                    _activeFlow.value = savedEndMs
                    timerJob = scope.launch {
                        delay(remainingMs)
                        _activeFlow.value = 0L
                        saveSleepTimerEndMs(0L)
                        onPause()
                    }
                } else {
                    saveSleepTimerEndMs(0L)
                }
            }
        }
    }
}
