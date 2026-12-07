package com.ianmusica.android.playback

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.ianmusica.android.di.ApplicationScope
import com.ianmusica.android.domain.PlaylistItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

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
    }

    private var mediaController: MediaController? = null
    private var saveJob: Job? = null

    /**
     * 连接到 MediaSession。若已连接则直接返回。
     *
     * @param onConnected controller 就绪时回调（调用方应在此注册 listener、启动 positionTracker）
     * @param onPlaylistRestored 恢复播放列表时回调（调用方应更新内部 _playlist）
     * @param onPositionRestored 恢复播放进度时回调（调用方应更新 positionTracker）
     * @param onStateChanged 恢复成功后回调（调用方应同步 UI 状态）
     * @param stateProvider 定时保存时调用，返回当前需要持久化的状态；返回 null 表示本次跳过
     */
    fun connect(
        onConnected: (MediaController) -> Unit,
        onPlaylistRestored: (List<PlaylistItem>) -> Unit,
        onPositionRestored: (Long) -> Unit,
        onStateChanged: () -> Unit,
        stateProvider: () -> PlaybackStateData?
    ) {
        if (mediaController != null) return
        val sessionToken = SessionToken(context, ComponentName(context, IanMusicService::class.java))
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        future.addListener({
            // future.get() 在 MediaController 绑定失败时会抛 ExecutionException，
            // 用 try-catch 保护避免应用崩溃，mediaController 保持 null。
            val controller = try {
                future.get()
            } catch (e: Exception) {
                Log.e(TAG, "MediaController buildAsync failed", e)
                return@addListener
            }
            mediaController = controller
            onConnected(controller)
            onStateChanged()
            scope.launch {
                val state = stateRestorer.restore() ?: return@launch
                val player = mediaController ?: return@launch
                withContext(Dispatchers.Main) {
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
        }, MoreExecutors.directExecutor())
    }

    private fun startSaveTimer(stateProvider: () -> PlaybackStateData?) {
        saveJob?.cancel()
        saveJob = scope.launch {
            var lastSaved: PlaybackStateData? = null
            while (isActive) {
                delay(PLAYBACK_STATE_SAVE_INTERVAL_MS)
                val state = stateProvider() ?: continue
                if (state != lastSaved && state.playlist.isNotEmpty()) {
                    playbackStateStore.save(state.playlist, state.currentIndex, state.positionMs)
                    lastSaved = state
                }
            }
        }
    }

    /**
     * 立即保存一次状态（非定时）。
     */
    fun saveState(playlist: List<PlaylistItem>, currentIndex: Int, positionMs: Long) {
        scope.launch {
            playbackStateStore.save(playlist, currentIndex, positionMs)
        }
    }

    /**
     * 释放 MediaController 和定时器。调用方应在 onCleared 中调用。
     */
    fun release(listener: Player.Listener) {
        saveJob?.cancel()
        saveJob = null
        mediaController?.removeListener(listener)
        mediaController?.release()
        mediaController = null
    }
}
