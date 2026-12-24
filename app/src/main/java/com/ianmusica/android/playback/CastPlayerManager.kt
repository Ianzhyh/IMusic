package com.ianmusica.android.playback

import android.content.Context
import android.util.Log
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.ianmusica.android.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * CastPlayer 双后端切换协调器。
 *
 * 职责：
 * - 检测 GMS 可用性，创建并持有 CastPlayer
 * - 注册 SessionAvailabilityListener，在 Cast 会话可用/不可用时切换 MediaSession 的 currentPlayer
 * - onCastSessionAvailable: 保存当前位置 → streamResolver 解析 placeholder URI → setMediaItem → 切到 castPlayer
 * - onCastSessionUnavailable: 保存 castPlayer 位置 → 切回 forwardingPlayer
 *
 * 由 IanMusicService 在 onCreate 中调用 [initialize]，在 onDestroy 中调用 [release]。
 */
@UnstableApi
@Singleton
class CastPlayerManager @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val streamResolver: StreamResolver,
    @ApplicationScope private val scope: CoroutineScope
) {
    private var castPlayer: CastPlayer? = null
    private var mediaSession: MediaSession? = null
    private var forwardingPlayer: ForwardingPlayer? = null
    private var castJob: Job? = null

    /**
     * 在 GMS 可用前提下创建 CastPlayer 并注册会话监听。
     * 不可用时静默跳过（Service 仍能用 ExoPlayer 正常播放）。
     */
    fun initialize(
        serviceContext: Context,
        session: MediaSession,
        forwarding: ForwardingPlayer
    ) {
        mediaSession = session
        forwardingPlayer = forwarding

        val isGmsAvailable = try {
            GoogleApiAvailability.getInstance()
                .isGooglePlayServicesAvailable(serviceContext) == ConnectionResult.SUCCESS
        } catch (e: Exception) {
            Log.w(TAG, "GMS 可用性检查失败", e)
            false
        }

        if (!isGmsAvailable) return

        try {
            val castContext = CastContext.getSharedInstance(serviceContext)
            castPlayer = CastPlayer(castContext)
            castPlayer?.setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() {
                    handleCastSessionAvailable()
                }

                override fun onCastSessionUnavailable() {
                    handleCastSessionUnavailable()
                }
            })
        } catch (e: Exception) {
            Log.w(TAG, "Cast init failed (no GMS?)", e)
        }
    }

    private fun handleCastSessionAvailable() {
        val session = mediaSession ?: return
        val cast = castPlayer ?: return
        val currentPlayer = session.player
        if (currentPlayer == cast) return

        val item = currentPlayer.currentMediaItem
        val pos = currentPlayer.currentPosition
        val playWhenReady = currentPlayer.playWhenReady

        if (item != null) {
            castJob?.cancel()
            castJob = scope.launch {
                val uriStr = item.localConfiguration?.uri?.toString() ?: ""
                val finalItem = if (streamResolver.isPlaceholderUri(uriStr)) {
                    val songmid = streamResolver.extractSongmid(uriStr)
                    val mediaMid = streamResolver.extractMediaMid(uriStr)
                    val maxQuality = streamResolver.extractMaxQualityOverride(uriStr)
                    val streamUrl = try {
                        streamResolver.resolve(songmid, mediaMid, maxQualityOverride = maxQuality)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Cast 解析流地址失败: $songmid", e)
                        null
                    }
                    if (streamUrl != null) {
                        item.buildUpon().setUri(streamUrl).build()
                    } else item
                } else item

                // Media3 CastPlayer / ExoPlayer / MediaSession 必须在主线程操作，否则触发 verifyApplicationThread 闪退
                withContext(Dispatchers.Main.immediate) {
                    val activeSession = mediaSession ?: return@withContext
                    val activeCast = castPlayer ?: return@withContext
                    activeCast.setMediaItem(finalItem)
                    activeCast.seekTo(pos)
                    activeCast.playWhenReady = playWhenReady
                    activeCast.prepare()

                    currentPlayer.pause()
                    activeSession.player = activeCast
                }
            }
        } else {
            currentPlayer.pause()
            session.player = cast
        }
    }

    private fun handleCastSessionUnavailable() {
        castJob?.cancel()
        castJob = null
        val session = mediaSession ?: return
        val cast = castPlayer ?: return
        val forwarding = forwardingPlayer ?: return
        if (session.player != cast) return

        val pos = cast.currentPosition
        val playWhenReady = cast.playWhenReady
        session.player = forwarding
        forwarding.seekTo(pos)
        forwarding.playWhenReady = playWhenReady
        cast.stop()
    }

    fun release() {
        // 取消正在进行的 Cast 会话切换协程，防止 use-after-release
        castJob?.cancel()
        castJob = null
        // 若 Cast 会话活跃，将 session.player 切回 forwardingPlayer，避免指向已释放的 CastPlayer
        val session = mediaSession
        val cast = castPlayer
        val forwarding = forwardingPlayer
        if (session != null && cast != null && forwarding != null && session.player == cast) {
            session.player = forwarding
        }
        castPlayer?.release()
        castPlayer = null
        mediaSession = null
        forwardingPlayer = null
    }

    companion object {
        private const val TAG = "CastPlayerManager"
    }
}
