package com.ianmusica.android.playback

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.PlaylistItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * 统一管理 MediaController 会话生命周期：
 * - 连接到 [IanMusicService] 的 MediaSession
 * - 恢复上次播放状态（播放列表 + 进度）
 * - 定时持久化当前播放状态
 * - 释放资源
 *
 * 调用方（ViewModel）通过 [connect] 注册回调，在 [release] 时清理。
 */
@UnstableApi
@Singleton
class PlaybackSessionConnector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playbackStateStore: PlaybackStateStore,
    private val stateRestorer: PlaybackStateRestorer,
    @ApplicationScope private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "PlaybackSessionConnector"
        private const val PLAYBACK_STATE_SAVE_INTERVAL_MS = 5000L
        /** 同一曲目进度变化小于 10 秒时不触发定时落盘（暂停/切歌/退出时由显式 saveState 立即保存）。 */
        private const val MIN_POSITION_DELTA_FOR_PERIODIC_SAVE_MS = 10_000L
    }

    private var mediaController: MediaController? = null
    private var saveJob: Job? = null
    @Volatile
    private var isConnecting: Boolean = false

    @Volatile
    private var released = false

    fun connect(
        onConnected: (MediaController) -> Unit,
        onPlaylistRestored: (List<PlaylistItem>) -> Unit,
        onPositionRestored: (Long) -> Unit,
        onStateChanged: () -> Unit,
        stateProvider: () -> PlaybackStateData?,
        shouldRestore: () -> Boolean = { true },
        onConnectFailed: () -> Unit = {},
    ) {
        if (mediaController != null || isConnecting) return
        released = false
        isConnecting = true
        val sessionToken = SessionToken(context, ComponentName(context, IanMusicService::class.java))
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        future.addListener({
            isConnecting = false
            val controller = try {
                future.get()
            } catch (e: Exception) {
                Log.e(TAG, "MediaController buildAsync failed", e)
                onConnectFailed()
                return@addListener
            }
            if (released) {
                runCatching { controller.release() }
                return@addListener
            }
            mediaController = controller
            onConnected(controller)
            onStateChanged()
            scope.launch {
                val state = runCatching { stateRestorer.restore() }.getOrNull() ?: return@launch
                val player = mediaController ?: return@launch
                withContext(Dispatchers.Main) {
                    // 若后台 Service 已在播放，或用户冷启动刚点歌，绝不用历史快照覆盖正在播放的内容！
                    if (player.mediaItemCount > 0 || player.isPlaying || !shouldRestore()) {
                        return@withContext
                    }
                    val applied = stateRestorer.applyTo(
                        player = player,
                        state = state,
                        onPlaylistRestored = onPlaylistRestored,
                        onPositionRestored = onPositionRestored
                    )
                    if (applied) {
                        onStateChanged()
                    }
                }
            }
            startSaveTimer(stateProvider)
        }, ContextCompat.getMainExecutor(context))
    }

    private fun startSaveTimer(stateProvider: () -> PlaybackStateData?) {
        saveJob?.cancel()
        saveJob = scope.launch {
            var lastSaved: PlaybackStateData? = null
            while (isActive) {
                delay(PLAYBACK_STATE_SAVE_INTERVAL_MS)
                val state = stateProvider() ?: continue
                if (state.playlist.isEmpty()) continue
                val prev = lastSaved
                val changedSignificantly = prev == null ||
                    prev.currentIndex != state.currentIndex ||
                    prev.playlist != state.playlist ||
                    abs(state.positionMs - prev.positionMs) >= MIN_POSITION_DELTA_FOR_PERIODIC_SAVE_MS
                if (changedSignificantly) {
                    try {
                        playbackStateStore.save(state.playlist, state.currentIndex, state.positionMs)
                        lastSaved = state
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "定时持久化播放状态失败", e)
                    }
                }
            }
        }
    }

    /**
     * 立即保存一次状态（非定时）。
     */
    fun saveState(playlist: List<PlaylistItem>, currentIndex: Int, positionMs: Long) {
        scope.launch {
            runCatching { playbackStateStore.save(playlist, currentIndex, positionMs) }
                .onFailure { Log.w(TAG, "保存播放状态失败", it) }
        }
    }

    /**
     * 释放 MediaController 和定时器。调用方应在 onCleared 中调用。
     */
    fun release(listener: Player.Listener) {
        isConnecting = false
        saveJob?.cancel()
        saveJob = null
        mediaController?.removeListener(listener)
        mediaController?.release()
        mediaController = null
    }
}
