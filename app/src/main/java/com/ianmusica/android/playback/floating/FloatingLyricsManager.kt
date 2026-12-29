package com.ianmusica.android.playback.floating

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.media3.common.Player
import com.ianmusica.android.R
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.repository.LyricsCacheRepository
import com.ianmusica.android.domain.FloatingLyricsSettings
import com.ianmusica.android.domain.FloatingLyricsStyle
import com.ianmusica.android.domain.LyricFontPreset
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.playback.IanMusicService
import com.ianmusica.android.theme.ThemeColorController
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 独立悬浮窗桌面歌词全局调度器：
 * - 挂载于 [IanMusicService]，共享真实播放器、歌词缓存仓库与实时封面主题色 [ThemeColorController]；
 * - 仅发布播放锚点 `(anchorPositionMs, anchorElapsedRealtimeMs, playbackSpeed)` 与 500ms 轻校准，
 *   由悬浮窗内部 `withFrameMillis` 按屏幕原生 60/90/120Hz 刷新率零重组外推，彻底消除读词卡顿；
 * - 锁定防误触态发布低打扰解锁通知（独立 ID `4105`，与 Media3 媒体通知完全解耦）。
 */
@Singleton
class FloatingLyricsManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appPreferences: AppPreferences,
    private val lyricsCacheRepository: LyricsCacheRepository,
    private val themeColorController: ThemeColorController,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val stateFlow = MutableStateFlow(FloatingLyricsUiState())

    private var player: Player? = null
    private var overlay: FloatingLyricsOverlay? = null
    private var resyncJob: Job? = null
    private var lyricsJob: Job? = null
    private var lyricsMediaId: String = ""
    private var lyrics: List<LyricLine> = emptyList()

    @Volatile
    private var latestSettings = FloatingLyricsSettings()

    @Volatile
    private var latestThemeColorArgb: Int = themeColorController.themeColorFlow.value.toArgb()

    @Volatile
    private var latestLyricFontPreset: LyricFontPreset = LyricFontPreset.APPLE

    @Volatile
    private var latestCustomFontPath: String = ""

    private val callbacks = object : FloatingLyricsCallbacks {
        override fun onPrevious() {
            val p = player
            if (p != null) p.seekToPrevious() else sendServiceAction(IanMusicService.ACTION_PREV)
        }

        override fun onTogglePlayPause() {
            val p = player
            if (p != null) {
                if (p.isPlaying) p.pause() else p.play()
            } else {
                sendServiceAction(IanMusicService.ACTION_TOGGLE_PLAY)
            }
        }

        override fun onNext() {
            val p = player
            if (p != null) p.seekToNext() else sendServiceAction(IanMusicService.ACTION_NEXT)
        }

        override fun onToggleStyle() {
            val cur = latestSettings
            val nextStyle = if (cur.style == FloatingLyricsStyle.FROSTED_CAPSULE) {
                FloatingLyricsStyle.BORDERLESS_GLOW
            } else {
                FloatingLyricsStyle.FROSTED_CAPSULE
            }
            scope.launch { appPreferences.saveFloatingLyricsSettings(cur.copy(style = nextStyle)) }
        }

        override fun onSelectColor(followTheme: Boolean, customColorArgb: Long) {
            val cur = latestSettings
            scope.launch {
                appPreferences.saveFloatingLyricsSettings(
                    cur.copy(
                        followThemeColor = followTheme,
                        customColorArgb = customColorArgb,
                    ).sanitized(),
                )
            }
        }

        override fun onCycleFontSize() {
            val cur = latestSettings
            val nextSp = when {
                cur.fontSizeSp < 17.5f -> 19f
                cur.fontSizeSp < 21.5f -> 22.5f
                else -> 16f
            }
            scope.launch {
                appPreferences.saveFloatingLyricsSettings(cur.copy(fontSizeSp = nextSp).sanitized())
            }
        }

        override fun onLock() {
            val cur = latestSettings
            scope.launch { appPreferences.saveFloatingLyricsSettings(cur.copy(locked = true)) }
            runCatching {
                android.widget.Toast.makeText(
                    context,
                    context.getString(R.string.floating_lyrics_locked_toast),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }

        override fun onClose() {
            val cur = latestSettings
            scope.launch {
                appPreferences.saveFloatingLyricsSettings(cur.copy(enabled = false, locked = false))
            }
        }

        override fun onPositionChanged(yFraction: Float) {
            val cur = latestSettings
            scope.launch {
                appPreferences.saveFloatingLyricsSettings(cur.copy(yFraction = yFraction).sanitized())
            }
        }
    }

    init {
        scope.launch {
            appPreferences.floatingLyricsSettingsFlow.collect { settings ->
                latestSettings = settings
                syncOverlayState()
            }
        }
        scope.launch {
            themeColorController.themeColorFlow.collect { color ->
                latestThemeColorArgb = color.toArgb()
                if (overlay?.isAttached == true) {
                    refreshAnchorSnapshot()
                }
            }
        }
        scope.launch {
            appPreferences.lyricSettingsStateFlow.collect { lyricCfg ->
                latestLyricFontPreset = lyricCfg.fontPreset
                latestCustomFontPath = lyricCfg.customFontPath
                if (overlay?.isAttached == true) {
                    refreshAnchorSnapshot()
                }
            }
        }
    }

    fun attach(player: Player) {
        this.player = player
        syncOverlayState()
    }

    fun detach() {
        this.player = null
        stopResyncLoop()
        dismissOverlay()
        cancelLockedNotification()
    }

    fun onTrackChanged() {
        refreshAnchorSnapshot()
    }

    fun onPlayStateChanged(isPlaying: Boolean) {
        refreshAnchorSnapshot()
        if (isPlaying && latestSettings.enabled && overlay?.isAttached == true) {
            startResyncLoop()
        } else if (!isPlaying) {
            stopResyncLoop()
        }
    }

    fun onSeeked() {
        refreshAnchorSnapshot()
    }

    /** 用户在系统设置授完权限返回 App 时立即同步一次状态。 */
    fun recheckPermissionAndSync() {
        syncOverlayState()
    }

    fun unlockFromNotification() {
        val cur = latestSettings
        if (cur.locked) {
            scope.launch { appPreferences.saveFloatingLyricsSettings(cur.copy(locked = false)) }
        }
    }

    fun closeFromNotification() {
        val cur = latestSettings
        scope.launch {
            appPreferences.saveFloatingLyricsSettings(cur.copy(enabled = false, locked = false))
        }
    }

    private fun syncOverlayState() {
        val settings = latestSettings
        val canShow = settings.enabled && FloatingLyricsPermission.hasOverlayPermission(context)
        if (!canShow) {
            stopResyncLoop()
            dismissOverlay()
            cancelLockedNotification()
            return
        }

        val currentOverlay = overlay ?: FloatingLyricsOverlay(context, stateFlow, callbacks).also {
            overlay = it
        }
        if (!currentOverlay.isAttached) {
            currentOverlay.show(settings)
        } else {
            currentOverlay.updateWindowFlags(settings)
        }

        if (settings.locked) {
            postLockedNotification()
        } else {
            cancelLockedNotification()
        }

        refreshAnchorSnapshot()
        if (player?.isPlaying == true) {
            startResyncLoop()
        } else {
            stopResyncLoop()
        }
    }

    /** 仅每 500ms 轻校准播放锚点（防止音频缓冲区漂移），绝不在 30fps 上强制重组。 */
    private fun startResyncLoop() {
        if (resyncJob != null) return
        resyncJob = scope.launch {
            while (true) {
                delay(ANCHOR_RESYNC_INTERVAL_MS)
                try {
                    refreshAnchorSnapshot()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun stopResyncLoop() {
        resyncJob?.cancel()
        resyncJob = null
    }

    private fun dismissOverlay() {
        overlay?.dismiss()
        overlay = null
    }

    private fun refreshAnchorSnapshot() {
        val p = player
        val item = p?.currentMediaItem
        val mediaId = item?.mediaId.orEmpty()
        if (mediaId.isNotBlank()) {
            ensureLyricsLoaded(mediaId)
        } else {
            lyricsMediaId = ""
            lyrics = emptyList()
        }
        val meta = item?.mediaMetadata
        val speed = p?.playbackParameters?.speed?.takeIf { it > 0.1f } ?: 1f
        stateFlow.value = FloatingLyricsUiState(
            settings = latestSettings,
            title = meta?.title?.toString().orEmpty(),
            artist = meta?.artist?.toString().orEmpty(),
            isPlaying = p?.isPlaying == true,
            anchorPositionMs = p?.currentPosition?.coerceAtLeast(0L) ?: 0L,
            anchorElapsedRealtimeMs = SystemClock.elapsedRealtime(),
            playbackSpeed = speed,
            themeColor = Color(latestThemeColorArgb),
            lyrics = lyrics,
            lyricFontPreset = latestLyricFontPreset,
            customFontPath = latestCustomFontPath,
        )
    }

    private fun ensureLyricsLoaded(mediaId: String) {
        if (mediaId == lyricsMediaId) return
        lyricsMediaId = mediaId
        lyrics = emptyList()
        lyricsJob?.cancel()
        lyricsJob = scope.launch {
            val loaded = try {
                lyricsCacheRepository.getLyrics(mediaId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (mediaId == lyricsMediaId) {
                lyrics = loaded
                refreshAnchorSnapshot()
            }
        }
    }

    private fun sendServiceAction(action: String) {
        runCatching {
            val intent = Intent(context, IanMusicService::class.java).apply { this.action = action }
            context.startService(intent)
        }
    }

    private fun postLockedNotification() {
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            ensureNotificationChannel(manager)
            val unlockPending = PendingIntent.getBroadcast(
                context,
                REQ_UNLOCK,
                Intent(context, FloatingLyricsActionReceiver::class.java).apply {
                    action = ACTION_UNLOCK
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val closePending = PendingIntent.getBroadcast(
                context,
                REQ_CLOSE,
                Intent(context, FloatingLyricsActionReceiver::class.java).apply {
                    action = ACTION_CLOSE
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.floating_lyrics_locked_notif_title))
                .setContentText(context.getString(R.string.floating_lyrics_locked_notif_desc))
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(unlockPending)
                .addAction(0, context.getString(R.string.floating_lyrics_unlock), unlockPending)
                .addAction(0, context.getString(R.string.action_close), closePending)
                .build()
            manager.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun cancelLockedNotification() {
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.cancel(NOTIFICATION_ID)
        }
    }

    private fun ensureNotificationChannel(manager: NotificationManager) {
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.floating_lyrics_notif_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val ANCHOR_RESYNC_INTERVAL_MS = 500L
        const val CHANNEL_ID = "com.ianmusica.android.floating_lyrics.v1"
        const val NOTIFICATION_ID = 4105
        const val ACTION_UNLOCK = "com.ianmusica.android.floating_lyrics.ACTION_UNLOCK"
        const val ACTION_CLOSE = "com.ianmusica.android.floating_lyrics.ACTION_CLOSE"
        private const val REQ_UNLOCK = 41051
        private const val REQ_CLOSE = 41052
    }
}

/** 接收锁定通知栏里的「一键解锁 / 关闭桌面歌词」快捷动作。 */
@AndroidEntryPoint
class FloatingLyricsActionReceiver : BroadcastReceiver() {
    @Inject lateinit var floatingLyricsManager: FloatingLyricsManager

    override fun onReceive(context: Context?, intent: Intent?) {
        when (intent?.action) {
            FloatingLyricsManager.ACTION_UNLOCK -> floatingLyricsManager.unlockFromNotification()
            FloatingLyricsManager.ACTION_CLOSE -> floatingLyricsManager.closeFromNotification()
        }
    }
}
