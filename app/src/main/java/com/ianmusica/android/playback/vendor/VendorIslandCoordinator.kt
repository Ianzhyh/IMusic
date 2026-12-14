package com.ianmusica.android.playback.vendor

import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.repository.LyricsCacheRepository
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.domain.VendorIslandSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 厂商岛的唯一调度者。
 *
 * 它负责三件事：
 * 1. 每秒从播放器采一帧 [VendorIslandSnapshot]（歌词、进度、播放状态）；
 * 2. 按各家的 [VendorIslandAdapter.minIntervalMs] 节流分发；
 * 3. 失败即会话级禁用，且支持 [VendorIslandSettings.dryRun] 影子模式。
 *
 * 媒体通知完全不受影响：所有厂商通知走自己的 id 与渠道。
 */
@Singleton
class VendorIslandCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appPreferences: AppPreferences,
    private val lyricsCacheRepository: LyricsCacheRepository,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var player: Player? = null
    private var session: MediaSession? = null
    private var favoriteProvider: () -> Set<String> = { emptySet() }

    private val adapters = mutableListOf<VendorIslandAdapter>()
    private val lastPublishedAt = mutableMapOf<VendorId, Long>()
    private val disabledForSession = mutableSetOf<VendorId>()

    @Volatile
    private var settings = VendorIslandSettings()

    private var tickJob: Job? = null
    private var lyricsJob: Job? = null
    private var sequence = 0L

    private var lyricsMediaId = ""
    private var lyrics: List<LyricLine> = emptyList()

    init {
        scope.launch {
            appPreferences.vendorIslandSettingsFlow.collect { value ->
                settings = value
                VendorLog.verbose = value.verboseLog
            }
        }
    }

    fun attach(player: Player, session: MediaSession, favoriteProvider: () -> Set<String>) {
        this.player = player
        this.session = session
        this.favoriteProvider = favoriteProvider
        rebuildAdapters()
    }

    fun start() {
        if (tickJob != null) return
        tickJob = scope.launch {
            while (true) {
                try {
                    tick()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    VendorLog.w(VendorId.VIVO_MUSIC_CARD, "tick 失败", e)
                }
                delay(VendorNotificationChannels.TICK_INTERVAL_MS)
            }
        }
    }

    fun stop() {
        tickJob?.cancel()
        tickJob = null
        lyricsJob?.cancel()
        lyricsJob = null
        adapters.forEach { adapter -> runCatching { adapter.clear() } }
        adapters.clear()
        disabledForSession.clear()
        lastPublishedAt.clear()
        player = null
        session = null
        favoriteProvider = { emptySet() }
        lyricsMediaId = ""
        lyrics = emptyList()
        sequence = 0L
    }

    /** 换歌：清空节流并立即推一帧（此时歌词已置空，避免岛显示上一首的歌词）。 */
    fun onTrackChanged() {
        refreshNow()
    }

    fun onPlayStateChanged(isPlaying: Boolean) {
        refreshNow()
    }

    fun onSeeked() {
        refreshNow()
    }

    /** 红心状态变化：只重置节流，下一秒 tick 自然带上新状态。 */
    fun onFavoriteChanged() {
        lastPublishedAt.clear()
    }

    private fun refreshNow() {
        lastPublishedAt.clear()
        scope.launch {
            runCatching { tick() }
        }
    }

    private fun tick() {
        val player = player ?: return
        if (!settings.enabled) return
        val mediaId = player.currentMediaItem?.mediaId.orEmpty()
        if (mediaId.isBlank()) return
        ensureLyrics(mediaId)
        dispatch(buildSnapshot(player, mediaId))
    }

    private fun ensureLyrics(mediaId: String) {
        if (mediaId == lyricsMediaId) return
        lyricsMediaId = mediaId
        lyrics = emptyList()
        lyricsJob?.cancel()
        lyricsJob = scope.launch {
            val loaded = try {
                lyricsCacheRepository.getLyrics(mediaId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                VendorLog.w(VendorId.VIVO_MUSIC_CARD, "歌词加载失败: $mediaId", e)
                emptyList()
            }
            if (mediaId == lyricsMediaId) {
                lyrics = loaded
                VendorLog.d(VendorId.VIVO_MUSIC_CARD, "歌词已载入: $mediaId, ${loaded.size} 行")
            }
        }
    }

    private fun buildSnapshot(player: Player, mediaId: String): VendorIslandSnapshot {
        val metadata = player.currentMediaItem?.mediaMetadata
        val duration = player.duration.takeIf { it > 0 }
            ?: metadata?.durationMs?.takeIf { it > 0 }
            ?: 0L
        val position = player.currentPosition.coerceAtLeast(0L)
        val progress = if (duration > 0) {
            ((position * 100) / duration).toInt().coerceIn(0, 100)
        } else {
            0
        }
        val index = LyricCursor.currentIndex(lyrics, position)
        val next = LyricCursor.nextIndex(lyrics, index)
        return VendorIslandSnapshot(
            mediaId = mediaId,
            title = metadata?.title?.toString().orEmpty(),
            artist = metadata?.artist?.toString().orEmpty(),
            artworkUri = metadata?.artworkUri?.toString(),
            isPlaying = player.isPlaying,
            isFavorite = favoriteProvider().contains(mediaId),
            positionMs = position,
            durationMs = duration,
            progressPercent = progress,
            lyrics = lyrics,
            currentLyric = lyrics.getOrNull(index)?.text.orEmpty(),
            nextLyric = lyrics.getOrNull(next)?.text.orEmpty(),
            lyricIndex = index,
            sequence = ++sequence,
            accentColorHex = DEFAULT_ACCENT,
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
        )
    }

    private fun dispatch(snapshot: VendorIslandSnapshot) {
        val now = SystemClock.elapsedRealtime()
        for (adapter in adapters) {
            if (adapter.id in disabledForSession) continue
            if (!isVendorEnabled(adapter.id)) continue
            val last = lastPublishedAt[adapter.id] ?: Long.MIN_VALUE
            if (now - last < adapter.minIntervalMs) continue
            if (!adapter.isSupported()) {
                disabledForSession += adapter.id
                VendorLog.i(adapter.id, "能力探测未通过，本次会话禁用")
                continue
            }
            lastPublishedAt[adapter.id] = now
            if (settings.dryRun) {
                VendorLog.i(
                    adapter.id,
                    "dry-run mediaId=${snapshot.mediaId} progress=${snapshot.progressPercent} " +
                        "lyric=${snapshot.currentLyric.take(24)}"
                )
                continue
            }
            try {
                adapter.publish(snapshot)
                VendorLog.d(adapter.id, "已发布 seq=${snapshot.sequence} progress=${snapshot.progressPercent}")
            } catch (e: Exception) {
                VendorLog.w(adapter.id, "发布失败，本次会话禁用", e)
                disabledForSession += adapter.id
            }
        }
    }

    private fun isVendorEnabled(id: VendorId): Boolean = when (id) {
        VendorId.XIAOMI -> settings.xiaomi
        VendorId.VIVO_SUPERX -> settings.vivoSuperX
        VendorId.VIVO_MUSIC_CARD -> settings.vivoMusicCard
        VendorId.OPLUS_LOCK_SCREEN_LYRICS -> settings.oplusLyrics
        VendorId.MEIZU -> settings.meizu
        VendorId.AOSP_LIVE_UPDATE -> settings.liveUpdate
    }

    private fun rebuildAdapters() {
        adapters.clear()
        val detected = VendorCapability.detect(Build.MANUFACTURER, Build.BRAND, Build.VERSION.SDK_INT)
        VendorLog.i(VendorId.VIVO_MUSIC_CARD, "设备能力: $detected")
        if (VendorId.VIVO_MUSIC_CARD in detected) {
            val adapter = VivoMusicCardAdapter()
            session?.let(adapter::attach)
            adapters += adapter
        }
        if (VendorId.OPLUS_LOCK_SCREEN_LYRICS in detected) {
            val adapter = ColorOsLockScreenLyricsAdapter(context.packageName)
            session?.let(adapter::attach)
            adapters += adapter
        }
        if (VendorId.VIVO_SUPERX in detected) {
            val manager = context.getSystemService(android.app.NotificationManager::class.java)
            if (manager != null) adapters += VivoSuperXAdapter(context, manager)
        }
        if (VendorId.XIAOMI in detected) {
            val manager = context.getSystemService(android.app.NotificationManager::class.java)
            if (manager != null) adapters += XiaomiFocusAdapter(context, manager)
        }
        if (VendorId.AOSP_LIVE_UPDATE in detected) {
            val manager = context.getSystemService(android.app.NotificationManager::class.java)
            if (manager != null) adapters += LiveUpdateAdapter(context, manager)
        }
        if (VendorId.MEIZU in detected) {
            val manager = context.getSystemService(android.app.NotificationManager::class.java)
            if (manager != null) adapters += MeizuLiveAdapter(context, manager)
        }
    }

    companion object {
        /** 品牌默认色，取不到封面主色时的兜底。 */
        private const val DEFAULT_ACCENT = "#FF757575"
    }
}
