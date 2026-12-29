package com.ianmusica.android.playback

import android.util.Log

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.repository.LocalTrackEnrichment
import com.ianmusica.android.data.repository.LocalTrackEnrichmentRepository
import com.ianmusica.android.data.repository.LyricsCacheRepository
import com.ianmusica.android.data.repository.MusicRepository
import com.ianmusica.android.data.repository.QQAccountRepository
import com.ianmusica.android.data.repository.StreamUrlCacheRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.asStateFlow
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.domain.LocalTrackIds
import com.ianmusica.android.domain.SongQualityAvailability
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.withLocalFileIfDownloaded
import com.ianmusica.android.domain.LyricEnhanceRepository
import com.ianmusica.android.domain.toPlaylistItem
import com.ianmusica.android.network.DynamicCoverProtocol
import com.ianmusica.android.network.LyricParser
import com.ianmusica.android.network.QQMusicJsonParser
import com.ianmusica.android.network.ResolvedDynamicCover
import com.ianmusica.android.playback.PlaybackConstants
import com.ianmusica.android.theme.ThemeColorController
import com.ianmusica.android.ui.components.AppToastManager
import kotlinx.coroutines.CancellationException

import kotlinx.coroutines.ExperimentalCoroutinesApi

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class MusicPlayerViewModel internal constructor(
    private val musicRepository: MusicRepository,
    internal val appPreferences: com.ianmusica.android.data.AppPreferences,
    private val coverPrefetcher: CoverPrefetcher,
    private val sleepTimerManager: SleepTimerManager,
    private val positionTracker: PositionTracker,
    private val visualizerProcessor: VisualizerProcessor,
    private val sessionConnector: PlaybackSessionConnector,
    private val queueManager: PlaylistQueueManager,
    private val errorHandler: PlaybackErrorHandler,
    private val lyricsLoader: LyricsLoader,
    private val lyricsCacheRepository: LyricsCacheRepository,
    private val streamUrlCacheRepository: StreamUrlCacheRepository,
    private val albumPaletteExtractor: AlbumPaletteExtractor,
    private val themeColorController: ThemeColorController,
    private val albumArtistRepository: com.ianmusica.android.domain.AlbumArtistRepository,
    private val searchRepository: com.ianmusica.android.domain.SearchRepository,
    private val songDownloadManager: SongDownloadManager,
    private val qqAccountRepository: QQAccountRepository,
    private val playlistRepository: com.ianmusica.android.domain.PlaylistRepository,
    private val songInsightRepository: com.ianmusica.android.domain.SongInsightRepository,
    private val playDurationTracker: PlayDurationTracker,
    private val failureTracker: PlaybackFailureTracker,
    private val dynamicCoverProtocol: DynamicCoverProtocol,
    private val lyricEnhanceRepository: LyricEnhanceRepository,
    private val lyricParser: LyricParser,
    private val qqMusicJsonParser: QQMusicJsonParser,
    private val nextTrackPreloader: NextTrackPreloader,
    private val mediaDownloadCache: MediaDownloadCache,
) : ViewModel() {

    private var localTrackEnrichmentRepository: LocalTrackEnrichmentRepository? = null
    private var commentRepository: com.ianmusica.android.domain.CommentRepository? = null

    @Inject
    constructor(
        musicRepository: MusicRepository,
        appPreferences: com.ianmusica.android.data.AppPreferences,
        coverPrefetcher: CoverPrefetcher,
        sleepTimerManager: SleepTimerManager,
        positionTracker: PositionTracker,
        visualizerProcessor: VisualizerProcessor,
        sessionConnector: PlaybackSessionConnector,
        queueManager: PlaylistQueueManager,
        errorHandler: PlaybackErrorHandler,
        lyricsLoader: LyricsLoader,
        lyricsCacheRepository: LyricsCacheRepository,
        streamUrlCacheRepository: StreamUrlCacheRepository,
        albumPaletteExtractor: AlbumPaletteExtractor,
        themeColorController: ThemeColorController,
        albumArtistRepository: com.ianmusica.android.domain.AlbumArtistRepository,
        searchRepository: com.ianmusica.android.domain.SearchRepository,
        songDownloadManager: SongDownloadManager,
        qqAccountRepository: QQAccountRepository,
        playlistRepository: com.ianmusica.android.domain.PlaylistRepository,
        songInsightRepository: com.ianmusica.android.domain.SongInsightRepository,
        playDurationTracker: PlayDurationTracker,
        failureTracker: PlaybackFailureTracker,
        dynamicCoverProtocol: DynamicCoverProtocol,
        lyricEnhanceRepository: LyricEnhanceRepository,
        lyricParser: LyricParser,
        qqMusicJsonParser: QQMusicJsonParser,
        nextTrackPreloader: NextTrackPreloader,
        mediaDownloadCache: MediaDownloadCache,
        localTrackEnrichmentRepository: LocalTrackEnrichmentRepository,
        commentRepository: com.ianmusica.android.domain.CommentRepository,
    ) : this(
        musicRepository,
        appPreferences,
        coverPrefetcher,
        sleepTimerManager,
        positionTracker,
        visualizerProcessor,
        sessionConnector,
        queueManager,
        errorHandler,
        lyricsLoader,
        lyricsCacheRepository,
        streamUrlCacheRepository,
        albumPaletteExtractor,
        themeColorController,
        albumArtistRepository,
        searchRepository,
        songDownloadManager,
        qqAccountRepository,
        playlistRepository,
        songInsightRepository,
        playDurationTracker,
        failureTracker,
        dynamicCoverProtocol,
        lyricEnhanceRepository,
        lyricParser,
        qqMusicJsonParser,
        nextTrackPreloader,
        mediaDownloadCache,
    ) {
        this.localTrackEnrichmentRepository = localTrackEnrichmentRepository
        this.commentRepository = commentRepository
    }

    private val _uiState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    val currentPositionMs: StateFlow<Long> = positionTracker.positionFlow

    private val _favoriteSongmidSet = MutableStateFlow<Set<String>>(emptySet())
    val favoriteSongmidSet: StateFlow<Set<String>> = _favoriteSongmidSet.asStateFlow()

    // Expose AppPreferences flows for UI consumption
    val showTranslationFlow = appPreferences.showTranslationFlow
    val showPhoneticFlow = appPreferences.showPhoneticFlow
    val phoneticPositionFlow = appPreferences.phoneticPositionFlow
    val audioQualityFlow = appPreferences.audioQualityFlow
    val downloadQualityFlow = appPreferences.downloadQualityFlow

    fun saveDownloadQuality(qualityKey: String) {
        viewModelScope.launch {
            appPreferences.saveDownloadQuality(qualityKey)
        }
    }

    /**
     * 当前歌曲实际支持的音质档位。
     *
     * 上游对不同歌曲开放的音质逐曲不同（老歌常常只有 128k，数字专辑才有臻品母带）。
     * 未取过流时返回 null 表示「信息未知」，UI 应显示全部可选档位而不是空列表。
     */
    fun availableQualitiesFor(songmid: String): List<com.ianmusica.android.domain.AudioQuality>? =
        streamUrlCacheRepository.getAvailableQualities(songmid)

    /** 当前音频输出设备支持的声道数，用于音质菜单隐藏设备不支持的 7.1 空间音频档位。 */
    fun currentOutputChannels(): Int =
        streamUrlCacheRepository.currentOutputChannels().takeIf { it > 0 }
            ?: com.ianmusica.android.audio.OutputChannelProbe.DEFAULT_CHANNELS

    /** 可用音质更新的实时流，供音质菜单就地刷新。 */
    val availableQualityUpdates = streamUrlCacheRepository.availableQualityUpdates

    /** 睡眠定时「播完整首歌再停止播放」的武装状态，供 UI 回显。 */
    val playUntilEndFlow: StateFlow<Boolean> = sleepTimerManager.playUntilEndFlow

    /** 睡眠定时结束前 15 秒余弦音量渐弱开关（默认开启，持久化）。 */
    val sleepTimerFadeOutFlow = sleepTimerManager.fadeOutEnabledFlow

    /**
     * 分钟定时是否生效，供 UI 回显。
     *
     * `activeFlow` 存的是「到期时间戳」，`> now` 才算生效 —— 直接把原始时间戳传给 UI
     * 会让弹窗每次打开都显示成未开启（这是旧实现的缺陷）。
     */
    val sleepTimerActiveFlow: StateFlow<Boolean> = sleepTimerManager.activeFlow
        .map { endMs -> endMs > System.currentTimeMillis() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    /**
     * 分钟定时剩余毫秒数（0 = 未设置或已到期），供弹窗显示倒计时。
     *
     * `activeFlow` 只在设置 / 取消 / 到期时变化，不会自己跳秒，所以这里在生效期间
     * 每秒采样一次当前时间；未生效时直接返回 0，不启动 ticker。
     */
    val sleepTimerRemainingMsFlow: StateFlow<Long> = sleepTimerManager.activeFlow
        .flatMapLatest { endMs ->
            if (endMs <= 0L) {
                flowOf(0L)
            } else {
                flow {
                    while (true) {
                        val remaining = endMs - System.currentTimeMillis()
                        if (remaining <= 0L) {
                            emit(0L)
                            break
                        }
                        emit(remaining)
                        // 对齐到整秒边界，避免显示跳秒不均匀
                        delay((remaining % 1000L).coerceAtLeast(50L))
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    // ---- 单曲扩展资料（收藏数 / 制作人 / 标签 / 相似歌曲 / 其他版本 / 相关歌单）----

    private val _songInsight = MutableStateFlow<com.ianmusica.android.domain.SongInsight?>(null)
    val songInsight: StateFlow<com.ianmusica.android.domain.SongInsight?> = _songInsight.asStateFlow()

    private var insightSongmid: String = ""
    private var insightJob: Job? = null

    /** 每首曲目在播放报错后已降级到的最高尝试音质，防止同一坏档位死循环；换歌或手动切换音质时清空。 */
    private val qualityFallbackFloorBySongmid = mutableMapOf<String, AudioQuality>()
    private var qualityFallbackJob: Job? = null
    private var reloadJob: Job? = null
    private var retryDelayJob: Job? = null
    private var playSongJob: Job? = null
    private var skipAdvanceJob: Job? = null
    private var lyricsLoadJob: Job? = null
    private var activeLyricsSongmid: String = ""
    /** 未登录 / 非 VIP 的取流不足整曲时静默自动跳下一首；单独于其它错误类型的有界 tracker。 */
    private val unavailableSkipBudget = UnavailableSkipBudget()
    private var pendingUnavailableSkipSongmid: String? = null
    private var unavailableSkipJob: Job? = null
    /** 播放器媒体源身份：每次重载/降档都递增，避免相同占位 URI 被 Media3 判定为只改元数据而不重新打开流。 */
    private var mediaStreamRevision: Long = 0L
    /** 当前手动音质目标；仅本次播放会话有效，换歌/恢复时清空，不污染历史队列。 */
    private var activeQualityOverride: AudioQuality? = null
    private var previousSongmid: String = ""
    private var lastProgressDurationMs: Long = 0L
    /** 首次收到 READY 时播放器可能还只给出未知时长；独立短重试而非仅依赖回调更新。 */
    private var durationRecoveryJob: Job? = null
    private var lastObservedPlaybackState: Int = Player.STATE_IDLE
    /** 最近一次已展示/提交的实际音质；重载失败或取消时用它恢复，不把目标档冒充成已播放档。 */
    private var lastConfirmedQualityLabel: String = ""
    private var recoveryGeneration: Long = 0L
    private var lastErrorActionAtMs: Long = 0L
    /** 每次成功切档/自动恢复递增；仅用于日志和避免旧切档完成覆盖新目标。 */
    private var qualityReloadSerial: Long = 0L

    private fun playbackAccess(): PlaybackAccess = UnavailableTrackPolicy.access(
        loggedIn = runCatching { qqMusicJsonParser.isLoggedIn() }.getOrDefault(false),
        isVip = runCatching { qqAccountRepository.profile.value?.isVip }.getOrNull(),
    )

    /** 用户主动发起播放 / 切歌时解除上一次跳过过渡，不把内部自动跳曲当主动操作。 */
    private fun cancelUnavailableSkipForUser() {
        skipAdvanceJob?.cancel()
        skipAdvanceJob = null
        pendingUnavailableSkipSongmid = null
        unavailableSkipJob?.cancel()
        unavailableSkipJob = null
        recoveryGeneration++
        retryDelayJob?.cancel()
        retryDelayJob = null
        qualityFallbackJob?.cancel()
        qualityFallbackJob = null
        internalErrorRecoveryInFlight = false
        unavailableSkipBudget.reset()
        _uiState.update { it.copy(skippableNotice = "") }
    }

    private fun nextStreamRevision(): Long = ++mediaStreamRevision

    private fun isRecoverableOnlineTrack(songmid: String, playlistItem: PlaylistItem?): Boolean {
        if (songmid.isBlank() || LocalTrackIds.isLocalTrackId(songmid)) return false
        if (MediaUriResolver.isLocalUri(playlistItem?.streamUrl.orEmpty())) return false
        return runCatching { songDownloadManager.downloadedPaths.value[songmid] }.getOrNull().isNullOrBlank()
    }

    /** 只有实际 URL 文件与目标档一致才更新铭牌；否则保持旧铭牌，绝不先显示新档位再继续播旧音频。 */
    private fun actualQualityLabelFor(songmid: String): String? {
        val actual = streamUrlCacheRepository.getActualQuality(songmid) ?: return null
        val url = streamUrlCacheRepository.getActualStreamUrl(songmid)
        return if (url.isNullOrBlank()) actual.label else com.ianmusica.android.network.audioQualityLabel(actual, url)
    }

    /** 当前流的真实时长；AAC 校验的 mvhd 时长作为播放器尚未解析出时长时的进度条兜底。 */
    private fun resolvedDurationMs(player: Player?): Long {
        val real = runCatching { player?.duration }.getOrNull()?.takeIf { it > 0L } ?: 0L
        if (real > 0L) {
            lastProgressDurationMs = real
            return real
        }
        val state = _uiState.value
        val songmid = runCatching { player?.currentMediaItem?.mediaId }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: state.currentSongmid
        val fromResult = runCatching { streamUrlCacheRepository.lastResultFor(songmid)?.durationMs }
            .getOrNull()?.takeIf { it > 0L }
        val fromCatalog = state.expectedDurationMs.takeIf { it > 0L }
            ?: runCatching { qqMusicJsonParser.expectedDurationMsFor(songmid) }.getOrDefault(0L).takeIf { it > 0L }
        val fallback = fromResult ?: fromCatalog ?: lastProgressDurationMs.takeIf { state.durationMs > 0L }
        return fallback ?: 0L
    }

    private fun syncDurationAndProgress(player: Player? = mediaController) {
        if (player == null) return
        val durationMs = resolvedDurationMs(player)
        val positionMs = runCatching { player.currentPosition }.getOrDefault(0L).coerceAtLeast(0L)
        val playing = runCatching { player.isPlaying }.getOrDefault(false)
        _uiState.update { state ->
            if (state.durationMs != durationMs || state.isPlaying != playing) {
                state.copy(durationMs = durationMs, isPlaying = playing)
            } else state
        }
        if (positionMs > 0L && positionMs != currentPositionMs.value) {
            positionTracker.setPosition(positionMs)
        }
        // Media3 在刚 READY 时可能还没算出时长，时间线稍后才有 mvhd；有界重试到拿到真实值即停，不猜测。
        val realDuration = runCatching { player.duration }.getOrDefault(0L)
        val itemCount = runCatching { player.mediaItemCount }.getOrDefault(0)
        if (realDuration <= 0L && itemCount > 0 && lastObservedPlaybackState == Player.STATE_READY) {
            if (durationRecoveryJob?.isActive == true) return
            durationRecoveryJob = viewModelScope.launch {
                repeat(12) {
                    delay(250L)
                    val active = mediaController ?: return@launch
                    val real = runCatching { active.duration }.getOrDefault(0L)
                    if (real > 0L) {
                        syncDurationAndProgress(active)
                        return@launch
                    }
                    if (runCatching { active.currentPosition }.getOrDefault(0L) > 0L) positionTracker.sync(active)
                }
            }
        } else {
            durationRecoveryJob?.cancel()
            durationRecoveryJob = null
        }
    }
    /**
     * 标记当前由错误恢复（重试 / 自动跳过 / 音质降级）发起的内部切歌或替换，
     * 避免 ExoPlayer 回调 `REASON_SEEK` / `REASON_PLAYLIST_CHANGED` 误清零 [failureTracker] 导致无限重试循环。
     */
    private var internalErrorRecoveryInFlight: Boolean = false
    /** 记录切歌前的队列索引，用于随机播放/列表循环下「播完本曲停止」准确定位刚结束的曲目。 */
    private var previousMediaItemIndex: Int = -1
    /** 防止 playSong/playPlaylist 与紧随其后的 onMediaItemTransition 对同一曲目重复记账（播放次数翻倍）。 */
    private var lastCountedSongmid: String = ""
    private var lastCountedAtMs: Long = 0L

    /**
     * 按需加载当前歌曲的扩展资料（打开「歌曲信息 / 关联」抽屉时调用）。
     * 同一首歌只请求一次；换歌后旧结果立即清空，避免串歌。
     */
    fun loadSongInsight(songmid: String = uiState.value.currentSongmid) {
        val effectiveMid = resolveEffectiveOnlineSongmid(songmid)
        if (effectiveMid.isBlank()) return
        if (effectiveMid == insightSongmid && _songInsight.value != null) return
        insightSongmid = effectiveMid
        insightJob?.cancel()
        insightJob = viewModelScope.launch {
            _songInsight.value = null
            val insight = try {
                songInsightRepository.getInsight(effectiveMid)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MusicPlayerViewModel", "loadSongInsight 失败: $effectiveMid", e)
                null
            }
            if (insightSongmid == effectiveMid) _songInsight.value = insight
        }
    }

    /** 在线曲目返回自身 songmid；本地曲目若已匹配在线 QQ 曲目则返回其真实 songmid，否则返回空串。 */
    fun resolveEffectiveOnlineSongmid(songmid: String = _uiState.value.currentSongmid): String {
        if (songmid.isBlank()) return ""
        if (!LocalTrackIds.isLocalTrackId(songmid)) return songmid
        return localTrackEnrichmentRepository?.getMatchedOnlineSongmid(songmid).orEmpty()
    }

    // ---- 自动电台 / 相似歌曲无限续播 ----

    /** 自动电台开关（默认开启，持久化）。 */
    val radioModeFlow: StateFlow<Boolean> = appPreferences.radioModeStateFlow

    /** 电台最近选过的歌，避免连续重复（窗口扩大至 50 首）。 */
    private val recentRadioPicks = ArrayDeque<String>()
    @Volatile
    private var radioContinueInFlight = false
    /** true 表示在途任务只是后台预取（只追加不切歌）；false 表示正在请求立即续播。 */
    private var radioInFlightIsPrefetch = false
    /** 播完/出错/手动下一首发生在后台预取尚未返回时，记住要在预取成功后立即切入第一首。 */
    private var pendingRadioContinuation = false
    /** 用户刚切换自动电台开关时，优先用同步意图，不等 DataStore 异步回显。 */
    @Volatile
    private var radioModeIntent: Boolean? = null
    private var radioContinueJob: Job? = null
    private var lastRadioFailureKey: String? = null
    private var lastRadioFailureAtMs: Long = 0L

    private fun isRadioEnabled(): Boolean = radioModeIntent ?: radioModeFlow.value

    private fun rememberRadioPick(songmid: String) {
        if (songmid.isBlank()) return
        recentRadioPicks.remove(songmid)
        recentRadioPicks.addLast(songmid)
        while (recentRadioPicks.size > RADIO_RECENT_MAX) {
            recentRadioPicks.removeFirst()
        }
    }

    /** 应用内独立播放音量（0f..1f 滑块位置，持久化，不修改系统媒体音量）。 */
    private val _appVolume = MutableStateFlow(
        runCatching { appPreferences.playerVolumeStateFlow.value }
            .getOrDefault(AppPreferences.DEFAULT_PLAYER_VOLUME)
            .coerceIn(0f, 1f),
    )
    val appVolumeFlow: StateFlow<Float> = _appVolume.asStateFlow()

    @Volatile
    private var isAdjustingAppVolume = false

    /** 睡眠定时余弦淡出独立衰减系数（0f..1f），绝不落盘覆盖用户设定的应用内音量。 */
    @Volatile
    private var sleepFadeMultiplier = 1f

    /** 切歌平滑淡入淡出独立包络系数（0f..1f）。 */
    @Volatile
    private var trackFadeMultiplier = 1f

    /** 当前倍速（0.5× ~ 2.0×，音高不变）。 */
    @Volatile
    private var activePlaybackSpeed = 1.0f

    private fun applyEffectiveVolume() {
        mediaController?.volume = (
            AppPreferences.appVolumeToGain(_appVolume.value) *
                sleepFadeMultiplier *
                trackFadeMultiplier
            ).coerceIn(0f, 1f)
    }

    /** 设置播放倍速（0.5× ~ 2.0×，音高保持原调）。 */
    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        activePlaybackSpeed = clamped
        runCatching { mediaController?.setPlaybackSpeed(clamped) }
        _uiState.update { it.copy(playbackSpeed = clamped) }
    }

    /** 步进式操作 A-B 区间复读：未设 → 设 A 点 → 设 B 点开启复读 → 清除。 */
    fun stepAbLoop() {
        val state = _uiState.value
        val pos = currentPositionMs.value.coerceAtLeast(0L)
        when {
            state.abLoopStartMs == null -> {
                _uiState.update { it.copy(abLoopStartMs = pos, abLoopEndMs = null) }
                AppToastManager.show("已设定复读起点 A")
            }
            state.abLoopEndMs == null -> {
                val start = state.abLoopStartMs
                if (pos <= start + 800L) {
                    AppToastManager.show("终点 B 需晚于起点 A")
                    return
                }
                _uiState.update { it.copy(abLoopEndMs = pos) }
                AppToastManager.show("已开启 A-B 区间复读")
            }
            else -> {
                clearAbLoop()
                AppToastManager.show("已取消 A-B 区间复读")
            }
        }
    }

    fun clearAbLoop() {
        val state = _uiState.value
        if (state.abLoopStartMs != null || state.abLoopEndMs != null) {
            _uiState.update { it.copy(abLoopStartMs = null, abLoopEndMs = null) }
        }
    }

    /** 调节应用内独立音量：拖动过程零落盘直推 ExoPlayer 增益，松手或点击时持久化。 */
    fun setAppVolume(fraction: Float, persist: Boolean = true) {
        val clamped = fraction.coerceIn(0f, 1f)
        isAdjustingAppVolume = !persist
        sleepFadeMultiplier = 1f
        _appVolume.value = clamped
        applyEffectiveVolume()
        if (persist) {
            viewModelScope.launch {
                runCatching { appPreferences.savePlayerVolume(clamped) }
            }
        }
    }

    // Expose visualizer spectrum for audio-reactive background
    val audioSpectrumFlow = visualizerProcessor.audioSpectrum
    val rhythmEnergyFlow = visualizerProcessor.rhythmEnergy

    // 播放器背景参数
    val bgDriftSpeedFlow = appPreferences.bgDriftSpeedFlow
    val bgColorIntensityFlow = appPreferences.bgColorIntensityFlow

    // 封面调色板：用于播放器背景渐变（Apple Music 风格）
    private val _albumPalette = MutableStateFlow<AlbumPalette?>(null)
    val albumPaletteFlow: StateFlow<AlbumPalette?> = _albumPalette.asStateFlow()

    /** 歌词外观（渲染参数 + 样式选择），设置页会实时写回。 */
    val lyricSettingsFlow = appPreferences.lyricSettingsFlow

    /** 独立悬浮窗桌面歌词配置。 */
    val floatingLyricsSettingsFlow = appPreferences.floatingLyricsSettingsFlow

    /** 播放器背景样式（经典封面渐变 / 网格漂移 / 动态封面）。 */
    val playerBackgroundStyleFlow = appPreferences.playerBackgroundStyleFlow
    val dynamicCoverEnabledFlow = appPreferences.dynamicCoverEnabledFlow
    val fullBleedStaticCoverFlow = appPreferences.playerFullBleedStaticCoverFlow

    private val _dynamicCoverDiagnostic = MutableStateFlow("")
    /** 当前歌曲的动态封面来源与解析/解码诊断状态（展示在「歌曲信息」抽屉，点击可复制）。 */
    val dynamicCoverDiagnosticFlow: StateFlow<String> = _dynamicCoverDiagnostic.asStateFlow()

    /** 记录动态封面播放器解码失败原因，便于真机排查编解码或网络问题。 */
    fun reportDynamicCoverPlaybackError(provider: String, reason: String) {
        val providerLabel = when (provider) {
            "apple_cn" -> "Apple Music (CN)"
            "apple_intl", "apple" -> "Apple Music (HK/US)"
            else -> "曲库兜底"
        }
        val cleanReason = reason.trim().ifEmpty { "UNKNOWN" }
        _dynamicCoverDiagnostic.value = "$providerLabel 解码失败（$cleanReason）"
    }

    /** 解析当前歌曲的动态歌曲封面（Apple Music 国区优先，无匹配时自动降级国际区与官方 MP4 兜底）。 */
    suspend fun resolveDynamicCover(
        songMid: String,
        albumMid: String,
        coverUrl: String,
        title: String = "",
        albumName: String = "",
        artist: String = "",
        preferSquare: Boolean = false,
    ): ResolvedDynamicCover? {
        if (!appPreferences.dynamicCoverEnabledStateFlow.value) {
            _dynamicCoverDiagnostic.value = "未开启（可在设置 → 外观开启）"
            return null
        }
        _dynamicCoverDiagnostic.value = "正在匹配 Apple Music (CN)…"
        val effectiveSongMid = resolveEffectiveOnlineSongmid(songMid).ifBlank { songMid }
        val result = dynamicCoverProtocol.resolveCoverWithDiagnostic(
            songMid = effectiveSongMid,
            albumMid = albumMid,
            coverUrl = coverUrl,
            title = title,
            albumName = albumName,
            artist = artist,
            wifiOnly = appPreferences.dynamicCoverWifiOnlyStateFlow.value,
            preferSquare = preferSquare,
        )
        if (songMid.isBlank() || songMid == _uiState.value.currentSongmid) {
            _dynamicCoverDiagnostic.value = result.status
        }
        return result.cover
    }

    /** 兼容旧调用签名。 */
    suspend fun resolveDynamicCoverUri(
        songMid: String,
        albumMid: String,
        coverUrl: String,
    ): String? = resolveDynamicCover(songMid, albumMid, coverUrl)?.uri

    private fun loadMultiStyleTranslationsFor(activeTrackKey: String, onlineSongmid: String = activeTrackKey) {
        multiStyleJob?.cancel()
        if (onlineSongmid.isBlank() || LocalTrackIds.isLocalTrackId(onlineSongmid)) return
        multiStyleJob = viewModelScope.launch {
            var songId = qqMusicJsonParser.getCachedSongId(onlineSongmid)
            if (songId == null || songId <= 0) {
                delay(600L)
                songId = qqMusicJsonParser.getCachedSongId(onlineSongmid)
            }
            if (songId == null || songId <= 0) return@launch
            val styles = try {
                lyricEnhanceRepository.getMultiStyleTranslations(songId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }.filter { it.lyricText.isNotBlank() }
            if (styles.isNotEmpty() && _uiState.value.currentSongmid == activeTrackKey) {
                _uiState.update { it.copy(availableTranslationStyles = styles) }
            }
        }
    }

    private fun loadAiDictFor(activeTrackKey: String, onlineSongmid: String = activeTrackKey) {
        aiDictJob?.cancel()
        if (onlineSongmid.isBlank() || LocalTrackIds.isLocalTrackId(onlineSongmid)) return
        aiDictJob = viewModelScope.launch {
            var songId = qqMusicJsonParser.getCachedSongId(onlineSongmid)
            if (songId == null || songId <= 0) {
                delay(700L)
                songId = qqMusicJsonParser.getCachedSongId(onlineSongmid)
            }
            if (songId == null || songId <= 0) return@launch
            val exists = try {
                lyricEnhanceRepository.hasAiDict(songId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (!exists || _uiState.value.currentSongmid != activeTrackKey) return@launch
            val entries = try {
                lyricEnhanceRepository.getAiDict(songId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (entries.isNotEmpty() && _uiState.value.currentSongmid == activeTrackKey) {
                _uiState.update { it.copy(aiDictEntries = entries) }
            }
        }
    }

    private fun loadCommentCountFor(activeTrackKey: String, onlineSongmid: String = activeTrackKey) {
        commentCountJob?.cancel()
        if (onlineSongmid.isBlank() || LocalTrackIds.isLocalTrackId(onlineSongmid)) {
            if (_uiState.value.currentSongmid == activeTrackKey && _uiState.value.commentCountText.isNotEmpty()) {
                _uiState.update { it.copy(commentCountText = "") }
            }
            return
        }
        val repo = commentRepository ?: return
        commentCountJob = viewModelScope.launch {
            val countText = try {
                repo.getCommentCount(onlineSongmid)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ""
            }
            if (_uiState.value.currentSongmid == activeTrackKey) {
                _uiState.update { it.copy(commentCountText = countText) }
            }
        }
    }

    private fun enrichActiveLocalTrackIfNeeded(item: PlaylistItem?) {
        localEnrichJob?.cancel()
        if (item == null || !LocalTrackIds.isLocalTrackId(item.songmid)) return
        val repo = localTrackEnrichmentRepository ?: return
        val localId = item.songmid
        // 先注册基础元数据，确保即使用户从最近播放/冷启动恢复直接播放本地歌也能立即自动匹配
        val baseSong = Song(
            id = localId,
            title = item.title,
            artist = item.artist,
            albumUrl = item.albumUrl,
            albumName = item.albumName,
            artistId = item.artistId,
            albumId = item.albumId,
            interval = item.durationSec,
            localUri = item.streamUrl,
        )
        repo.registerLocalTrack(baseSong)
        repo.getCached(localId)?.takeIf { it.hasMatch }?.let { cached ->
            applyLocalEnrichmentToCurrentTrack(localId, cached)
            return
        }
        localEnrichJob = viewModelScope.launch {
            val matched = try {
                repo.enrichTrack(song = baseSong, localId = localId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } ?: return@launch
            if (_uiState.value.currentSongmid == localId) {
                applyLocalEnrichmentToCurrentTrack(localId, matched)
            }
        }
    }

    private fun applyLocalEnrichmentToCurrentTrack(localId: String, enrichment: LocalTrackEnrichment) {
        if (!enrichment.hasMatch) return
        val bestCover = enrichment.coverUrlLarge.ifBlank { enrichment.coverUrl }
        val repo = localTrackEnrichmentRepository
        _uiState.update { state ->
            if (state.currentSongmid != localId) return@update state
            val needsCover = bestCover.isNotBlank() && (
                state.currentAlbumUrl.isBlank() ||
                    state.currentAlbumUrl.startsWith("content://media/")
                )
            val needsTitle = state.currentTitle.isBlank() ||
                com.ianmusica.android.data.repository.LocalTrackMetadataParser.isCrypticServerFileName(state.currentTitle)
            val needsArtist = state.currentArtist.isBlank() || state.currentArtist == "未知歌手"
            state.copy(
                currentTitle = if (needsTitle && enrichment.title.isNotBlank()) enrichment.title else state.currentTitle,
                currentArtist = if (needsArtist && enrichment.artist.isNotBlank()) enrichment.artist else state.currentArtist,
                currentAlbumUrl = if (needsCover) bestCover else state.currentAlbumUrl,
                currentAlbumName = state.currentAlbumName.ifBlank { enrichment.albumName },
                currentArtistId = state.currentArtistId.ifBlank { enrichment.artistId },
                currentAlbumId = state.currentAlbumId.ifBlank { enrichment.albumId },
                effectiveOnlineSongmid = enrichment.matchedSongmid,
            )
        }
        // 同步更新队列里的本地项封面，让待播清单与迷你播放器立即可见高清封面
        val currentList = queueManager.playlist.value
        val idx = currentList.indexOfFirst { it.songmid == localId }
        if (idx >= 0) {
            val old = currentList[idx]
            val useCover = bestCover.isNotBlank() && (old.albumUrl.isBlank() || old.albumUrl.startsWith("content://media/"))
            val updatedItem = old.copy(
                albumUrl = if (useCover) bestCover else old.albumUrl,
                albumName = old.albumName.ifBlank { enrichment.albumName },
                artistId = old.artistId.ifBlank { enrichment.artistId },
                albumId = old.albumId.ifBlank { enrichment.albumId },
                artist = if (old.artist.isBlank() || old.artist == "未知歌手") enrichment.artist.ifBlank { old.artist } else old.artist,
            )
            if (updatedItem != old) {
                val mutable = currentList.toMutableList()
                mutable[idx] = updatedItem
                queueManager.setPlaylist(mutable)
                _uiState.update { it.copy(playlist = mutable) }
            }
        }
        if (repo != null) {
            loadMultiStyleTranslationsFor(localId, enrichment.matchedSongmid)
            loadAiDictFor(localId, enrichment.matchedSongmid)
        }
    }

    /** 切换当前歌曲的多风格翻译（`styleId == null` 恢复官方默认翻译，不重新拉取整首歌词）。 */
    fun selectTranslationStyle(styleId: String?) {
        val currentBase = baseLyrics.ifEmpty { _uiState.value.lyrics }
        if (styleId == null) {
            _uiState.update {
                it.copy(
                    lyrics = currentBase,
                    selectedTranslationStyleId = null,
                )
            }
            return
        }
        val picked = _uiState.value.availableTranslationStyles.firstOrNull { it.styleId == styleId } ?: return
        val merged = lyricParser.applyTranslationOverlay(currentBase, picked.lyricText)
        _uiState.update {
            it.copy(
                lyrics = merged,
                selectedTranslationStyleId = styleId,
            )
        }
        viewModelScope.launch { appPreferences.saveShowTranslation(true) }
    }

    private var paletteJob: Job? = null
    private var multiStyleJob: Job? = null
    private var aiDictJob: Job? = null
    private var commentCountJob: Job? = null
    private var localEnrichJob: Job? = null
    /** 当前曲目原始解析出的歌词基准（含官方默认翻译），切换回默认翻译时零网络瞬间恢复。 */
    private var baseLyrics: List<com.ianmusica.android.domain.LyricLine> = emptyList()

    private var mediaController: MediaController? = null

    init {
        // 健康判定 + A-B 区间复读 + 切歌平滑淡入淡出包络（共用一条 positionFlow 零多余协程）。
        viewModelScope.launch {
            var lastCheckedAtMs = 0L
            currentPositionMs.collect { position ->
                val state = _uiState.value
                // 1. A-B 区间复读回跳
                val abStart = state.abLoopStartMs
                val abEnd = state.abLoopEndMs
                if (state.isPlaying && abStart != null && abEnd != null && abEnd > abStart && position >= abEnd) {
                    seekTo(abStart)
                    return@collect
                }
                // 2. 切歌平滑淡入淡出包络（直接与真实 trackFadeMultiplier 比对，杜绝与 onMediaItemTransition 脱节导致整首卡在 -22dB）
                val fadeSec = appPreferences.crossfadeSecondsStateFlow.value
                val nextFade = if (fadeSec > 0 && state.isPlaying && state.durationMs > 0L) {
                    computeCrossfadeGain(position, state.durationMs, fadeSec)
                } else {
                    1f
                }
                val currentApplied = trackFadeMultiplier
                if (kotlin.math.abs(nextFade - currentApplied) > 0.015f || (nextFade == 1f && currentApplied != 1f)) {
                    trackFadeMultiplier = nextFade
                    applyEffectiveVolume()
                }
                if (failureTracker.consecutiveFailures == 0 && !unavailableSkipBudget.hasActiveStreak) return@collect
                val nowMs = android.os.SystemClock.elapsedRealtime()
                if (nowMs - lastCheckedAtMs < 250L) return@collect
                lastCheckedAtMs = nowMs
                if (unavailableSkipBudget.hasActiveStreak &&
                    unavailableSkipBudget.recordHealthyProgress(
                        songmid = state.currentSongmid,
                        positionMs = position,
                        realtimeMs = nowMs,
                        isPlaying = state.isPlaying,
                    )
                ) {
                    _uiState.update { it.copy(skippableNotice = "") }
                }
                if (
                    failureTracker.consecutiveFailures > 0 &&
                    failureTracker.recordProgress(
                        entryId = state.currentSongmid,
                        positionMs = position,
                        realtimeMs = nowMs,
                        isPlaying = state.isPlaying,
                    )
                ) {
                    // 同一首歌连续稳定推进满 2 秒后同步清零 errorHandler 的跳过计数，避免历史误差永久累积
                    errorHandler.resetSkipCounter()
                }
            }
        }

        viewModelScope.launch {
            appPreferences.playerVolumeFlow.collect { persisted ->
                if (!isAdjustingAppVolume) {
                    val clamped = persisted.coerceIn(0f, 1f)
                    _appVolume.value = clamped
                    applyEffectiveVolume()
                }
            }
        }

        viewModelScope.launch {
            musicRepository.favoriteSongsFlow.collect { favorites ->
                _favoriteSongmidSet.value = favorites.map { it.songmid }.toSet()
                val currentSongmid = _uiState.value.currentSongmid
                _uiState.update { it.copy(isFavorite = _favoriteSongmidSet.value.contains(currentSongmid)) }
            }
        }

        // Restore sleep timer from preferences
        sleepTimerManager.restore(
            onVolumeScale = { scale ->
                sleepFadeMultiplier = scale.coerceIn(0f, 1f)
                applyEffectiveVolume()
            },
        ) {
            recoveryGeneration++
            retryDelayJob?.cancel()
            mediaController?.pause()
            AppToastManager.show("睡眠定时结束，已暂停播放")
        }

        // StateFlow 保存最近一次真实命中，避免 SharedFlow 早到/重订阅丢更新；只接受当前曲目，
        // 并用实际 URL 区分 AAC 高品质与普通 AAC，不能把预取下一首的档位写到当前铭牌。
        viewModelScope.launch {
            streamUrlCacheRepository.qualityUpdates.collect { (songmid, quality) ->
                if (songmid.isNotEmpty() && songmid == _uiState.value.currentSongmid) {
                    val url = runCatching { streamUrlCacheRepository.getActualStreamUrl(songmid) }.getOrNull()
                    val label = com.ianmusica.android.network.audioQualityLabel(quality, url)
                    lastConfirmedQualityLabel = label
                    _uiState.update {
                        it.copy(audioQualityLabel = label)
                    }
                }
            }
        }

        // 切歌后先把铭牌清空，让 qualityUpdates 的真实命中结果拥有最高优先级；
        // 短暂延迟后若仍未拿到真实值，才用实时偏好档位兜底（collectLatest 避免快速切歌阻塞）。
        viewModelScope.launch {
            var lastSongmid: String? = null
            _uiState.map { state: com.ianmusica.android.playback.PlaybackUiState -> state.currentSongmid as String }
                .distinctUntilChanged()
                .collectLatest { songmid: String ->
                    val switched = lastSongmid != null && songmid != lastSongmid
                    lastSongmid = songmid
                    // 首次收集（lastSongmid == null）只是初始化，不算切歌：
                    // 调用方可能已经设好了铭牌（例如恢复播放状态），不能清掉。
                    if (songmid.isEmpty() || !switched) return@collectLatest

                    // 切歌瞬间先清空，宁可短暂空白也不要显示上一首的档位。
                    _uiState.update { it.copy(audioQualityLabel = "") }

                    // 给取流留出时间；若期间 qualityUpdates 已写入真实值则不再覆盖。
                    kotlinx.coroutines.delay(1_200)
                    if (_uiState.value.currentSongmid != songmid) return@collectLatest
                    if (_uiState.value.audioQualityLabel.isNotEmpty()) return@collectLatest

                    val livePrefKey = (runCatching { appPreferences.activeAudioQualityFlow.value }.getOrNull()
                        ?: runCatching { appPreferences.audioQualityStateFlow.value }.getOrNull()).orEmpty()
                        .ifBlank { runCatching { audioQualityFlow.first() }.getOrDefault("high") }
                    if (AudioQuality.isAutoPreference(livePrefKey)) {
                        // 自动模式不猜固定档位；只展示已经实际命中的档位，尚未命中则保持空白。
                        val actual = runCatching { actualQualityLabelFor(songmid) }.getOrNull().orEmpty()
                        _uiState.update { it.copy(audioQualityLabel = actual) }
                        return@collectLatest
                    }
                    val preferred = AudioQuality.fromPrefKey(livePrefKey)
                    val supported = runCatching {
                        streamUrlCacheRepository.getAvailableQualities(songmid)
                    }.getOrNull()
                    // 不再按偏好猜铭牌：只有实际取到的目标档位才能显示。
                    val label = runCatching { actualQualityLabelFor(songmid) }.getOrNull()
                    if (label != null) {
                        lastConfirmedQualityLabel = label
                        _uiState.update { it.copy(audioQualityLabel = label) }
                    }
                }
        }

        // 设置页切换音质时，当前曲也立即重载（播放器菜单本身会直接触发 reloadCurrentTrack）。
        viewModelScope.launch {
            var lastPref: String? = null
            appPreferences.audioQualityFlow.collect { pref ->
                val changed = lastPref != null && pref != lastPref
                lastPref = pref
                if (!changed) return@collect
                val player = mediaController ?: return@collect
                val item = player.currentMediaItem ?: return@collect
                val current = queueManager.playlist.value.getOrNull(player.currentMediaItemIndex)
                if (!isRecoverableOnlineTrack(item.mediaId, current)) return@collect
                val target = if (AudioQuality.isAutoPreference(pref)) null else AudioQuality.fromPrefKey(pref)
                if (activeQualityOverride == target) return@collect
                reloadCurrentTrack(maxQualityOverride = target, bypassCache = true)
            }
        }

        // 监听封面 URL 变化时提取调色板（distinctUntilChanged 避免重复提取）
        viewModelScope.launch {
            _uiState.map { it.currentAlbumUrl }
                .distinctUntilChanged()
                .filter { it.isNotEmpty() }
                .collect { url ->
                    updatePalette(url)
                }
        }

        // 兜底监听 currentSongmid 变化：无论由 onMediaItemTransition / playSong / 冷启动恢复触发，
        // 只要当前曲目尚未触发歌词加载就立即补拉（命中与桌面歌词共享的 L1 缓存时 0ms 出词，绝不卡死在加载态）。
        viewModelScope.launch {
            _uiState.map { it.currentSongmid }
                .distinctUntilChanged()
                .collect { songmid ->
                    if (songmid.isBlank()) {
                        if (_uiState.value.lyricsLoading) {
                            _uiState.update { it.copy(lyricsLoading = false) }
                        }
                    } else if (activeLyricsSongmid != songmid) {
                        loadLyricsFor(songmid, forceReload = false)
                    }
                }
        }

        // 连接 MediaSession 会触发 IanMusicService.onCreate → ExoPlayer.Builder().build()
        // （audio sink / renderer / audio session 全建一遍），历史实现是在 init 里同步发起，
        // 于是这一坨工作全压在首帧前的主线程上，直接表现为「冷启动卡一下」。
        //
        // 现在改成两段：
        //   a) 首帧渲染完 → 500ms 后自动连（用户什么都没点也能恢复上次播放）；
        //   b) 用户在这之前就点了播放 → `pendingConnectAction` 先排队，连上后立刻执行。
        // 这样既不占首帧预算，也不会出现「点了播放没反应」。
        // 不用 Choreographer：它在纯 JVM 单测里 getInstance() 返回 null，
        // 而且这里要的只是「别在构造期同步建播放器」，延迟本身就够了。
        viewModelScope.launch {
            delay(CONNECT_DELAY_AFTER_FIRST_FRAME_MS)
            ensureConnected()
        }
    }

    private var connectRequested = false
    private var pendingConnectAction: (() -> Unit)? = null

    /**
     * 幂等连接。首次调用才真正建 MediaController；后续调用只在已连上时直接执行 [pendingConnectAction]。
     */
    private fun ensureConnected() {
        if (mediaController != null) {
            pendingConnectAction?.invoke()
            pendingConnectAction = null
            return
        }
        if (connectRequested) return
        connectRequested = true

        sessionConnector.connect(
            onConnected = { controller ->
                mediaController = controller
                applyEffectiveVolume()
                if (kotlin.math.abs(activePlaybackSpeed - 1.0f) > 0.01f) {
                    runCatching { controller.setPlaybackSpeed(activePlaybackSpeed) }
                }
                controller.addListener(playerListener)
                positionTracker.attach(controller)
                if (controller.isPlaying) {
                    positionTracker.start(controller)
                }
                // 排队中的播放请求在连上之后立刻执行
                pendingConnectAction?.invoke()
                pendingConnectAction = null
            },
            onPlaylistRestored = { queueManager.setPlaylist(it) },
            onPositionRestored = { positionTracker.setPosition(it); positionTracker.refresh() },
            onStateChanged = { updateState() },
            stateProvider = { currentStateData() },
            shouldRestore = { pendingConnectAction == null && queueManager.playlist.value.isEmpty() },
            onConnectFailed = { connectRequested = false },
        )
    }

    private fun currentStateData(): PlaybackStateData? {
        val state = _uiState.value
        return if (state.playlist.isNotEmpty()) {
            PlaybackStateData(
                playlist = state.playlist,
                currentIndex = state.currentIndex,
                positionMs = currentPositionMs.value,
            )
        } else null
    }

    private fun savePlaybackStateNow() {
        val data = currentStateData() ?: return
        sessionConnector.saveState(data.playlist, data.currentIndex, data.positionMs)
    }

    private fun recordTrackPlayOnce(item: PlaylistItem) {
        val nowMs = System.nanoTime() / 1_000_000L
        if (item.songmid.isBlank()) return
        if (item.songmid == lastCountedSongmid && nowMs - lastCountedAtMs < 2_000L) return
        lastCountedSongmid = item.songmid
        lastCountedAtMs = nowMs
        viewModelScope.launch {
            musicRepository.addRecentSong(item)
            musicRepository.incrementPlayCount(item.songmid)
            qqAccountRepository.reportRecentPlay(item.songmid)
        }
    }

    private fun scheduleNextTrackPreload() {
        val player = mediaController ?: return
        if (hasEncryptedLocalQueue(player)) { nextTrackPreloader.scheduleNext(null); return }
        val nextIndex = player.nextMediaItemIndex
        val playlist = queueManager.playlist.value
        val nextItem = if (nextIndex in playlist.indices) playlist[nextIndex] else null
        nextTrackPreloader.scheduleNext(nextItem)
    }

    /**
     * 需要控制器但还没连上时调用：先排队，再触发连接。
     * 返回 false 表示「这次请求不会立刻执行」，调用方不必再处理。
     */
    private fun withController(action: (MediaController) -> Unit): Boolean {
        val controller = mediaController
        if (controller != null) {
            action(controller)
            return true
        }
        pendingConnectAction = { mediaController?.let(action) }
        ensureConnected()
        return false
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
            mediaController?.let { positionTracker.sync(it) }
            if (isPlaying) {
                mediaController?.let { positionTracker.start(it) }
                // 听歌流水上报：恢复播放时重新起段（暂停时长不计入）
                playDurationTracker.resume()
            } else {
                positionTracker.stop()
                // 暂停时结算当前段，停止计时，并立即刷盘保存断点
                playDurationTracker.pause()
                savePlaybackStateNow()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            mediaController?.let { positionTracker.sync(it) }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            // 缓冲结束、Seek、自然结束、时间线更新都以同一个事件出口补齐 UI 时长和当前位置；
            // 旧实现只监听 READY 与 transition，切歌/预取同时发生时会漏掉 duration>0。
            positionTracker.sync(player)
            syncDurationAndProgress(player)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            mediaController?.let { positionTracker.sync(it) }
            syncDurationAndProgress(mediaController)
        }

        override fun onPlayerErrorChanged(error: PlaybackException?) {
            mediaController?.let { positionTracker.sync(it) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // 切歌：先上报上一首的收听时长，再为新曲目起段
            playDurationTracker.finish()
            durationRecoveryJob?.cancel()
            durationRecoveryJob = null
            lastProgressDurationMs = 0L
            recoveryGeneration++
            retryDelayJob?.cancel()
            retryDelayJob = null
            val wasInternalRecovery = internalErrorRecoveryInFlight
            internalErrorRecoveryInFlight = false
            // 健康判定记账：只有用户主动切歌（非内部错误恢复且为 SEEK / PLAYLIST_CHANGED）才清零失败计数；
            // 自动跳过（AUTO / REPEAT）或内部错误恢复重试属于失败链的延续，绝不能清零。
            val userInitiated = !wasInternalRecovery &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
            failureTracker.onMediaItemTransition(
                entryId = mediaItem?.mediaId,
                isAutomaticSkip = !userInitiated,
            )
            if (mediaItem != null && pendingUnavailableSkipSongmid != null && mediaItem.mediaId != pendingUnavailableSkipSongmid) {
                pendingUnavailableSkipSongmid = null
            }
            // 主动切歌在请求入口已经清零；异步回调的 SEEK / PLAYLIST_CHANGED 可能来自内部跳过，
            // 不再以回调理由猜测用户意图，防止失败链在换曲后意外被清空。
            val currentIndex = mediaController?.currentMediaItemIndex ?: 0
            val currentItem = queueManager.playlist.value.getOrNull(currentIndex)
            if (currentItem != null) {
                val realDuration = mediaController?.duration?.takeIf { it > 0L } ?: 0L
                playDurationTracker.start(
                    songmid = currentItem.songmid,
                    audioTimeMs = realDuration,
                    singerId = currentItem.artistId.toLongOrNull() ?: 0L,
                    coSinger = "",
                    isPlaying = mediaController?.isPlaying == true,
                )
            }
            // 「播完整首歌再停止播放」：曲目自然结束（AUTO / 单曲循环 REPEAT）时接管，
            // 暂停并回到刚播完的那首歌结尾（支持随机播放与列表循环回绕）。
            val autoAdvanced = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            if (autoAdvanced && sleepTimerManager.consumePlayUntilEnd()) {
                val controller = mediaController
                if (controller != null) {
                    val endedIndex =
                        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) currentIndex
                        else previousMediaItemIndex.takeIf { it in queueManager.playlist.value.indices }
                            ?: (currentIndex - 1)
                    val endedDuration = _uiState.value.durationMs
                    controller.pause()
                    if (endedIndex >= 0) {
                        controller.seekTo(endedIndex, endedDuration.coerceAtLeast(0L))
                    }
                    previousMediaItemIndex = endedIndex
                    _uiState.update { it.copy(lyrics = emptyList(), lyricsLoading = false) }
                    updateState()
                    AppToastManager.show("本曲已播完，睡眠定时结束")
                    return
                }
            }
            previousMediaItemIndex = currentIndex

            // 若不是同曲目内部重试/降级替换，取消上一曲的在途恢复；歌词仅在曲目真正变化时取消，
            // 避免首曲连续触发 onTimelineChanged / onMediaItemTransition / 卡片元数据刷新时自杀丢词
            val targetSongmid = currentItem?.songmid?.takeIf { it.isNotBlank() }
                ?: mediaItem?.mediaId.orEmpty()
            if (!wasInternalRecovery || _uiState.value.currentSongmid != targetSongmid) {
                retryDelayJob?.cancel()
                reloadJob?.cancel()
                qualityFallbackJob?.cancel()
                if (targetSongmid != activeLyricsSongmid) {
                    lyricsLoadJob?.cancel()
                }
            }

            positionTracker.setPosition(0L)
            mediaController?.let { positionTracker.sync(it) }
            // 新曲先同步真实时长/状态，尤其是缓存直出时不会再次 READY，不能等到下一首才刷新进度条。
            syncDurationAndProgress(mediaController)
            // 必须先同步刷新 UI 的 currentSongmid / 标题，再启动歌词加载，
            // 防止命中桌面歌词预热的 L1 缓存时因 currentSongmid 仍是上一首而把歌词丢弃并卡死在 lyricsLoading=true。
            updateState()
            if (currentItem != null) {
                qualityFallbackFloorBySongmid.keys.retainAll(setOf(currentItem.songmid))
                recordTrackPlayOnce(currentItem)
            }
            // 切歌必须回到该曲自己的默认档位，不能沿用上一首手动指定的 FLAC/320k 目标；同时清空 A-B 复读并保持倍速。
            // 仅在真正从上一曲连续切入新曲且进度位于曲首淡入窗内时才启用 0.08f 淡入，
            // 冷启动/恢复播放首曲绝不压低音量（根治首曲卡死 -22 dB）。
            if (targetSongmid != previousSongmid) {
                activeQualityOverride = null
                clearAbLoop()
                val fadeSec = appPreferences.crossfadeSecondsStateFlow.value
                val curPosMs = mediaController?.currentPosition?.coerceAtLeast(0L) ?: 0L
                val isPlayingNow = mediaController?.isPlaying == true || mediaController?.playWhenReady == true
                trackFadeMultiplier = if (
                    isPlayingNow && shouldApplyInitialCrossfadeDuck(previousSongmid, targetSongmid, fadeSec, curPosMs)
                ) {
                    0.08f
                } else {
                    1f
                }
                applyEffectiveVolume()
                if (kotlin.math.abs(activePlaybackSpeed - 1.0f) > 0.01f) {
                    runCatching { mediaController?.setPlaybackSpeed(activePlaybackSpeed) }
                }
            }
            previousSongmid = targetSongmid
            lastConfirmedQualityLabel = actualQualityLabelFor(targetSongmid).orEmpty()
            loadLyricsFor(targetSongmid, forceReload = false)
            // Prefetch next song's lyrics into Room cache & preload next stream/head bytes
            prefetchNextLyrics()
            scheduleNextTrackPreload()
            // 接近队列末尾时后台静默预加载下一批相似歌曲，实现 0ms 无缝电台续播
            // 不再在 transition 里抢跑电台预取：自然播完时 ENDED 会统一续播，避免预取占住 inFlight 令 ENDED 无法续播。
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            lastObservedPlaybackState = playbackState
            mediaController?.let { positionTracker.sync(it) }
            syncDurationAndProgress(mediaController)
            _uiState.update { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING) }
            if (playbackState == Player.STATE_BUFFERING) {
                // 起播/切档缓冲时停止 Wi-Fi 预读下一首，把带宽与连接让给当前曲目。
                nextTrackPreloader.yieldForForegroundPlayback()
            }
            if (playbackState == Player.STATE_READY) {
                // 当前曲目可播后恢复下一首预热；前台网络取流仍有短暂让路窗，不会在刚切歌时抢配额。
                scheduleNextTrackPreload()
                val duration = resolvedDurationMs(mediaController)
                if (duration > 0L) {
                    playDurationTracker.updateAudioTime(duration)
                }
                val currentSongmid = mediaController?.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
                    ?: _uiState.value.currentSongmid
                syncDurationAndProgress(mediaController)
                val catalogDuration = _uiState.value.expectedDurationMs.takeIf { it > 0L }
                    ?: qqMusicJsonParser.expectedDurationMsFor(currentSongmid)
                if (duration > 0L && UnavailableTrackPolicy.isTruncatedPreview(
                        access = playbackAccess(),
                        actualDurationMs = duration,
                        expectedDurationMs = catalogDuration,
                    )) {
                    // 标记说整曲、实际只解出 30-90 秒：不等 30 秒试听先播给用户，直接换下一首。
                    skipUnavailableCurrentTrack(currentSongmid)
                    return
                }
                // 注意：这里**不再**直接 resetSkipCounter()。
                // 恢复健康交由 failureTracker 判定：同一首歌真的连续播够时长才算。
                updateState()
                // 进入 READY 后保留同步更新；若播放器稍后才回报时长，由有界重试补齐。
                syncDurationAndProgress(mediaController)
            }
            if (playbackState == Player.STATE_ENDED) {
                // 队列自然播完：上报最后一首的收听时长（onMediaItemTransition 不会触发）
                playDurationTracker.finish()
                // 队列自然播完。优先处理睡眠定时的「播完整首歌」——
                // 当停的是最后一首时 onMediaItemTransition 不会触发，只能在这里兜住。
                if (sleepTimerManager.consumePlayUntilEnd()) {
                    mediaController?.pause()
                    AppToastManager.show("本曲已播完，睡眠定时结束")
                    return
                }
                if (!maybeRadioContinue(silent = true)) {
                    _uiState.update {
                        it.copy(isBuffering = false, isPlaying = false, playbackError = "播放列表已播完，可手动重试或切换循环模式")
                    }
                }
            }
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            updateState()
        }

        override fun onPlayerError(error: PlaybackException) {
            android.util.Log.e("MusicPlayerVM", "Player error: ${error.errorCodeName} - ${error.message}", error)
            val player = mediaController
            val hasMore = player?.hasNextMediaItem() == true
            val currentIndex = player?.currentMediaItemIndex ?: -1
            val currentPlaylistItem = queueManager.playlist.value.getOrNull(currentIndex)
            val currentMediaItem = player?.currentMediaItem
            val songmid = currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
                ?: currentPlaylistItem?.songmid.orEmpty()
            val isLocalTrack = MediaUriResolver.isLocalUri(currentPlaylistItem?.streamUrl.orEmpty()) ||
                LocalTrackIds.isLocalTrackId(songmid)

            val access = playbackAccess()
            val resolutionMiss = generateSequence<Throwable>(error) { it.cause }
                .any { it is StreamResolutionUnavailableException }
            if (!isLocalTrack && songmid.isNotBlank() && UnavailableTrackPolicy.shouldSkipUnavailable(access) &&
                (resolutionMiss || UnavailableTrackPolicy.shouldSkipPlaybackError(access, error.errorCode))
            ) {
                skipUnavailableCurrentTrack(songmid)
                return
            }

            // 在线曲目遇到音质/解码/HTTP 不可用错误时，若上游尚未穷尽全部降级档位，再最多补尝 2 档更低音质
            if (!isLocalTrack &&
                songmid.isNotBlank() &&
                !streamUrlCacheRepository.wasFallbackExhausted(songmid) &&
                errorHandler.shouldAttemptQualityFallback(error.errorCode)
            ) {
                val failedQuality = qualityFallbackFloorBySongmid[songmid]
                    ?: streamUrlCacheRepository.getActualQuality(songmid)
                    ?: AudioQuality.fromPrefKey(appPreferences.audioQualityStateFlow.value)
                val nextQuality = AudioQuality.nextLowerQuality(failedQuality)
                if (nextQuality != null) {
                    val resumePos = player?.currentPosition?.coerceAtLeast(0L) ?: 0L
                    attemptQualityFallbackAndReload(
                        songmid = songmid,
                        mediaMid = currentPlaylistItem?.mediaMid,
                        startQuality = nextQuality,
                        resumePositionMs = resumePos,
                        originalError = error,
                        hasMore = hasMore,
                    )
                    return
                }
            }

            dispatchPlaybackErrorAction(error, hasMore)
        }
    }

    private fun dispatchPlaybackErrorAction(error: PlaybackException, hasMore: Boolean) {
        val player = mediaController ?: return
        // 恢复有界且不会“停住不换曲”：瞬时错误有限重试，仍失败就换下一曲；
        // 到队尾时若自动电台开着由电台续播，否则保留在最后一项并给出明确可重试提示。
        val currentIndex = player.currentMediaItemIndex
        val currentTrack = queueManager.playlist.value.getOrNull(currentIndex)
        val isOfflineFile = currentTrack != null &&
            (MediaUriResolver.isLocalUri(currentTrack.streamUrl) || LocalTrackIds.isLocalTrackId(currentTrack.songmid))
        if (isOfflineFile) {
            // 本地文件的解码失败属于文件/设备问题，不走在线源降档/自动跳歌，留给用户手动重试或切歌。
            val cryptoError = generateSequence<Throwable>(error) { it.cause }.filterIsInstance<EncryptedPlaybackException>().firstOrNull()
            val message = if (cryptoError != null) cryptoError.message else if (error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
            ) "本地歌曲解码失败，可重试或切换下一首" else "本地歌曲暂时无法播放，可重试或切换下一首"
            _uiState.update { it.copy(isBuffering = false, playbackError = message) }
            return
        }
        val nowMs = System.nanoTime() / 1_000_000L
        if (nowMs - lastErrorActionAtMs < 120L) return
        lastErrorActionAtMs = nowMs
        val transient = error.errorCode in setOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            PlaybackException.ERROR_CODE_TIMEOUT,
        )
        val access = playbackAccess()
        val resolutionMiss = generateSequence<Throwable>(error) { it.cause }
            .any { it is StreamResolutionUnavailableException }
        val onlineUnavailable = !isOfflineFile &&
            UnavailableTrackPolicy.shouldSkipUnavailable(access) &&
            (resolutionMiss || UnavailableTrackPolicy.shouldSkipPlaybackError(access, error.errorCode))
        val consecutive = failureTracker.recordFailureCount()
        // 已购/VIP 或普通会话的网络抖动最多允许一次轻量重连；严禁被 onlineUnavailable 绕过重试上限。
        if (transient && consecutive <= 1) {
            _uiState.update { it.copy(playbackError = "网络波动，正在重新连接…") }
            val recoveryId = ++recoveryGeneration
            retryDelayJob?.cancel()
            retryDelayJob = viewModelScope.launch {
                delay(if (consecutive == 1) 800L else 1_500L)
                if (recoveryId != recoveryGeneration) return@launch
                val current = mediaController ?: return@launch
                if (current.mediaItemCount <= 0) return@launch
                val index = current.currentMediaItemIndex
                if (index !in 0 until current.mediaItemCount) return@launch
                val item = current.currentMediaItem ?: return@launch
                val playlistItem = queueManager.playlist.value.getOrNull(index)
                if (!isRecoverableOnlineTrack(item.mediaId, playlistItem)) {
                    current.prepare()
                    current.playWhenReady = true
                    return@launch
                }
                mediaDownloadCache.evictBySongmid(item.mediaId)
                streamUrlCacheRepository.invalidateCache(item.mediaId)
                val revision = nextStreamRevision()
                val newItem = item.buildUpon()
                    .setUri(android.net.Uri.parse(PlaybackConstants.buildPlaceholderUri(
                        item.mediaId, playlistItem?.mediaMid, revision, activeQualityOverride,
                    )))
                    .build()
                internalErrorRecoveryInFlight = true
                current.replaceMediaItem(index, newItem)
                current.prepare()
                current.playWhenReady = true
                updateState()
            }
            return
        }
        if (isOfflineFile || !onlineUnavailable) {
            // VIP / 权益未确认 / 本地文件保留错误提示，不自动越过用户队列；用户点重试或下一首继续。
            _uiState.update { it.copy(playbackError = "当前歌曲暂时无法播放，可重试或手动切到下一首") }
            return
        }
        // 先取消任何正在等待的瞬时重试，防止旧 retry 在本轮刚切到下一首后重新加载上一首。
        recoveryGeneration++
        retryDelayJob?.cancel()
        retryDelayJob = null
        _uiState.update { it.copy(playbackError = "播放出错，正在切到下一首…") }
        errorHandler.resetSkipCounter()
        failureTracker.reset()
        val recoveryId = ++recoveryGeneration
        retryDelayJob = viewModelScope.launch {
            delay(180L)
            if (recoveryId != recoveryGeneration) return@launch
            // 给当前错误处理一个主线程周期；确保 seekToNext 执行时队列不是旧快照。
            val current = mediaController ?: return@launch
            val index = current.currentMediaItemIndex
            val count = current.mediaItemCount
            val nextIndex = (index + 1).coerceAtLeast(0)
            val nextItem = queueManager.playlist.value.getOrNull(nextIndex)
            if (index >= 0 && nextIndex < count && (nextItem == null || !MediaUriResolver.isLocalUri(nextItem.streamUrl))) {
                internalErrorRecoveryInFlight = true
                current.seekTo(nextIndex, 0L)
                current.prepare()
                current.playWhenReady = true
                updateState()
            } else {
                // 队尾：恢复自动电台（若用户启用），否则停在最后一项等待用户重试/选歌。
                _uiState.update { it.copy(isBuffering = false) }
                if (!maybeRadioContinue(silent = true)) {
                    _uiState.update { it.copy(playbackError = "当前歌曲无法播放，可重试或切换下一首") }
                }
            }
        }
    }

    /**
     * 匿名 / 确认非 VIP 的曲目拿不到完整流：无声切下一首，给出可读的跳过计数；
     * 仅本地 / 已下载直接本地解码，不经此入口。用户重新选歌、重试、清空队列都取消在途切换。
     */
    private fun skipUnavailableCurrentTrack(songmid: String) {
        if (songmid.isBlank()) return
        if (!UnavailableTrackPolicy.shouldSkipUnavailable(playbackAccess())) return
        val player = mediaController ?: return
        if (pendingUnavailableSkipSongmid == songmid) return

        // 同步置标记：模拟的 / 真实 onMediaItemTransition 若在 seekToNext 时立即回调，仍能识别为内部跳过。
        internalErrorRecoveryInFlight = true
        val activeItem = player.currentMediaItem
        val activePlaylistItem = queueManager.playlist.value.getOrNull(player.currentMediaItemIndex)
        val local = activePlaylistItem?.let {
            MediaUriResolver.isLocalUri(it.streamUrl) || songDownloadManager.downloadedPaths.value[it.songmid].isNullOrBlank().not()
        } ?: false
        if (LocalTrackIds.isLocalTrackId(songmid) || local) {
            internalErrorRecoveryInFlight = false
            return
        }
        val shouldAdvance = unavailableSkipBudget.registerSkip(songmid)
        if (!shouldAdvance) {
            internalErrorRecoveryInFlight = false
            val message = "已连续跳过 ${unavailableSkipBudget.consecutiveSkips} 首无法完整播放的歌曲，已暂停"
            _uiState.update { it.copy(skippableNotice = message) }
            // 超过连续自动跳过预算：停止本轮后台自动换源，避免整份歌单/数据无限消耗；用户主动选歌后预算恢复。
            player.pause()
            return
        }
        pendingUnavailableSkipSongmid = songmid
        val notice = "已跳过无法完整播放的歌曲 · 本次第 ${unavailableSkipBudget.consecutiveSkips} 首"
        _uiState.update { it.copy(playbackError = null, skippableNotice = notice) }
        AppToastManager.show(notice)
        retryDelayJob?.cancel()
        reloadJob?.cancel()
        qualityFallbackJob?.cancel()
        skipAdvanceJob?.cancel()
        val currentIdx = player.currentMediaItemIndex
        val nextIndex = player.nextMediaItemIndex
            .takeIf { player.shuffleModeEnabled && it in 0 until player.mediaItemCount && it != currentIdx }
            ?: (currentIdx + 1).coerceAtLeast(0)
        val itemCount = player.mediaItemCount
        if (nextIndex >= itemCount) {
            internalErrorRecoveryInFlight = false
            skipUnavailableAtQueueEnd()
        } else {
            skipAdvanceJob = viewModelScope.launch {
                val current = mediaController ?: run {
                    internalErrorRecoveryInFlight = false
                    return@launch
                }
                internalErrorRecoveryInFlight = true
                current.seekTo(nextIndex, 0L)
                current.prepare()
                current.playWhenReady = true
            }
        }
    }

    /** 队尾没有下一曲：匿名自动电台开着才续播；否则暂停并保留明确的已跳过提示，不忙轮询。 */
    private fun skipUnavailableAtQueueEnd() {
        val player = mediaController ?: return
        pendingUnavailableSkipSongmid = null
        internalErrorRecoveryInFlight = false
        if (isRadioEnabled()) {
            // 用默认准备的新电台项接管队尾；只有队列真正增加之后才 prepare/播放，避免空队列报错。
            val before = queueManager.playlist.value.size
            val started = maybeRadioContinue(silent = true)
            val radioJob = if (started) radioContinueJob else null
            skipAdvanceJob = viewModelScope.launch {
                radioJob?.join()
                val active = mediaController ?: return@launch
                if (queueManager.playlist.value.size > before) {
                    active.prepare()
                    active.playWhenReady = true
                } else if (active.currentMediaItem != null) {
                    _uiState.update { it.copy(isBuffering = false, playbackError = "暂时无法获取下一首，请重试") }
                }
            }
        } else {
            // 尊重列表循环但不回到失败首曲：停在最后一个失败条目，用户可手动重试/选歌。
            player.pause()
            _uiState.update { it.copy(isBuffering = false) }
        }
    }

    private fun attemptQualityFallbackAndReload(
        songmid: String,
        mediaMid: String?,
        startQuality: AudioQuality,
        resumePositionMs: Long,
        originalError: PlaybackException,
        hasMore: Boolean,
    ) {
        qualityFallbackJob?.cancel()
        qualityFallbackJob = viewModelScope.launch {
            mediaDownloadCache.evictBySongmid(songmid)
            streamUrlCacheRepository.invalidateCache(songmid)
            var candidate: AudioQuality? = startQuality
            var resolvedUrl: String? = null
            var resolvedQuality: AudioQuality = startQuality
            var attempts = 0

            while (candidate != null && attempts < MAX_QUALITY_FALLBACK_ATTEMPTS) {
                attempts++
                qualityFallbackFloorBySongmid[songmid] = candidate
                val url = streamUrlCacheRepository.getStreamUrl(
                    songmid = songmid,
                    mediaMid = mediaMid,
                    maxQualityOverride = candidate,
                    bypassCache = true,
                    cacheUnderPreferredKey = true,
                )
                if (!url.isNullOrBlank()) {
                    resolvedUrl = url
                    resolvedQuality = streamUrlCacheRepository.getActualQuality(songmid) ?: candidate
                    // 记录实际落盘音质，确保若该档位仍播放失败，下次会严格低于它继续降级
                    qualityFallbackFloorBySongmid[songmid] = resolvedQuality
                    break
                }
                if (streamUrlCacheRepository.wasFallbackExhausted(songmid)) {
                    break
                }
                candidate = AudioQuality.nextLowerQuality(candidate)
            }

            val player = mediaController
            val currentItem = player?.currentMediaItem
            val currentPlaylistItem = player?.let { queueManager.playlist.value.getOrNull(it.currentMediaItemIndex) }
            if (resolvedUrl != null && player != null && currentItem != null && currentItem.mediaId == songmid) {
                // 保持占位 URI（不把易过期的 ?vkey= 直链写死在队列条目里），ResolvingDataSource 直接命中 L1 缓存
                val revision = nextStreamRevision()
                val placeholderUri = currentPlaylistItem?.let {
                    MediaUriResolver.playbackUriFor(it, streamRevision = revision, maxQuality = resolvedQuality)
                } ?: PlaybackConstants.buildPlaceholderUri(songmid, mediaMid, revision, resolvedQuality)
                val newItem = currentItem.buildUpon()
                    .setUri(android.net.Uri.parse(placeholderUri))
                    .build()
                internalErrorRecoveryInFlight = true
                player.replaceMediaItem(player.currentMediaItemIndex, newItem)
                player.prepare()
                if (resumePositionMs > 0L) player.seekTo(resumePositionMs)
                player.playWhenReady = true
                positionTracker.sync(player)
                _uiState.update {
                    it.copy(
                        playbackError = null,
                        audioQualityLabel = com.ianmusica.android.network.audioQualityLabel(resolvedQuality, resolvedUrl),
                    )
                }
                AppToastManager.show("当前音质不可用，已自动切换为 ${com.ianmusica.android.network.audioQualityLabel(resolvedQuality, resolvedUrl)}")
            } else {
                // 所有可降级音质均无可用流地址时，回退常规错误恢复（重试 / 跳下一首 / 停止）
                dispatchPlaybackErrorAction(originalError, hasMore)
            }
        }
    }

    private fun updateState() {
        val player = mediaController ?: return
        positionTracker.sync(player)
        val index = player.currentMediaItemIndex
        val currentPlaylist = queueManager.playlist.value
        val currentItem = currentPlaylist.getOrNull(index)
        val songmid = currentItem?.songmid ?: ""
        val title = currentItem?.title ?: ""
        val artist = currentItem?.artist ?: ""
        val artistId = currentItem?.artistId ?: ""
        val albumId = currentItem?.albumId ?: ""
        val albumName = currentItem?.albumName ?: ""
        val albumUrl = currentItem?.albumUrl ?: ""
        val resolvedQualityLabel = when {
            songmid.isEmpty() -> ""
            MediaUriResolver.isLocalUri(currentItem?.streamUrl.orEmpty()) ->
                AudioQuality.fromStreamUrl(currentItem?.streamUrl)?.label
                    ?: actualQualityLabelFor(songmid)
                    ?: "本地"
            else -> actualQualityLabelFor(songmid)
        }
        val durationMs = resolvedDurationMs(player)
        _uiState.update { state ->
            val nextQualityLabel = resolvedQualityLabel ?: if (songmid == state.currentSongmid) {
                state.audioQualityLabel
            } else {
                ""
            }
            val resolvedEffectiveMid = resolveEffectiveOnlineSongmid(songmid)
            state.copy(
                isPlaying = player.isPlaying,
                durationMs = durationMs,
                currentTitle = title,
                currentArtist = artist,
                currentArtistId = artistId,
                currentAlbumId = albumId,
                currentAlbumName = albumName,
                currentAlbumUrl = albumUrl,
                currentSongmid = songmid,
                effectiveOnlineSongmid = resolvedEffectiveMid,
                commentCountText = if (songmid == state.currentSongmid) state.commentCountText else "",
                aiDictEntries = if (songmid == state.currentSongmid) state.aiDictEntries else emptyList(),
                currentIndex = index,
                playlist = currentPlaylist,
                repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                    else -> RepeatMode.OFF
                },
                shuffleMode = player.shuffleModeEnabled,
                playbackError = null,
                audioQualityLabel = nextQualityLabel,
            )
        }
        val nextIdx = player.nextMediaItemIndex
        val nextItem = currentPlaylist.getOrNull(nextIdx)
        if (nextItem != null) {
            coverPrefetcher.prefetchItem(nextItem)
        } else {
            coverPrefetcher.prefetch(_uiState.value.playlist, _uiState.value.currentIndex)
        }
    }

    /**
     * 提取封面调色板。新请求会取消旧请求，避免快速切歌时旧提取覆盖新结果。
     *
     * 同时把封面主色推给 [ThemeColorController]，驱动全应用的动态主色
     * （对齐桌面端 `applyThemeColor()` 覆盖 `--color-primary` 的行为）。
     */
    private fun updatePalette(url: String) {
        paletteJob?.cancel()
        paletteJob = viewModelScope.launch {
            val palette = albumPaletteExtractor.extract(url) ?: return@launch
            _albumPalette.value = palette
            themeColorController.set(palette.themeColor)
        }
    }

    /**
     * Prefetch next song's lyrics into Room cache so they load instantly on transition.
     */
    private fun prefetchNextLyrics() {
        val player = mediaController ?: return
        val nextIndex = player.nextMediaItemIndex
        val playlist = queueManager.playlist.value
        val maxSize = maxOf(player.mediaItemCount, playlist.size)
        if (nextIndex < 0 || nextIndex >= maxSize) return

        val nextSongmid = (if (nextIndex < player.mediaItemCount) {
            runCatching { player.getMediaItemAt(nextIndex)?.mediaId }.getOrNull()
        } else null)?.takeIf { it.isNotBlank() }
            ?: playlist.getOrNull(nextIndex)?.songmid.orEmpty()
        if (nextSongmid.isEmpty() || LocalTrackIds.isLocalTrackId(nextSongmid)) return

        viewModelScope.launch {
            try {
                lyricsCacheRepository.getLyrics(nextSongmid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("MusicPlayerViewModel", "预取下一首歌词失败", e)
            }
        }
    }

    fun playOrPause() {
        if (mediaController == null) {
            withController { playOrPause() }
            return
        }
        val player = mediaController ?: return
        if (player.isPlaying) {
            // 用户的暂停是明确意图，不让尚未执行完的错误恢复强行恢复播放。
            recoveryGeneration++
            retryDelayJob?.cancel()
            retryDelayJob = null
            player.pause()
        } else {
            // 用户明确恢复播放，清掉错误态；若在队尾播完则准备重播。
            _uiState.update { it.copy(playbackError = null) }
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
            // 某些错误/结束状态直接 play() 不会重新加载媒体源，此时先恢复当前条目。
            if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                player.prepare()
            }
            player.play()
        }
    }

    fun seekTo(positionMs: Long) {
        if (mediaController == null) {
            withController { seekTo(positionMs) }
            return
        }
        val player = mediaController ?: return
        player.seekTo(positionMs)
        positionTracker.setPosition(positionMs)
    }

    fun reloadCurrentTrack(
        maxQualityOverride: AudioQuality? = null,
        bypassCache: Boolean = true,
        isInternalRecovery: Boolean = false,
    ) {
        val player = mediaController ?: return
        if (!isInternalRecovery) cancelUnavailableSkipForUser()
        // 同一目标可能由播放器菜单与设置监听同时触发，短窗去重；换歌或不同目标不受影响。
        val requestKey = "reload:${player.currentMediaItem?.mediaId}:${maxQualityOverride?.prefKey ?: "auto"}"
        if (!isInternalRecovery) {
            val nowMs = System.nanoTime() / 1_000_000L
            val lastReloadMs = recentPlayRequests[requestKey]
            if (lastReloadMs != null && nowMs - lastReloadMs < PLAY_REQUEST_DEBOUNCE_MS) return
            recentPlayRequests[requestKey] = nowMs
        }
        val pos = player.currentPosition.coerceAtLeast(0L)
        val currentIndex = player.currentMediaItemIndex
        val currentItem = player.currentMediaItem ?: return
        val songmid = currentItem.mediaId
        val playlistItem = queueManager.playlist.value.getOrNull(currentIndex)
        if (songmid.isBlank()) return
        if (!isInternalRecovery) {
            // 切换前先把已确认的实际档位写回；不依赖可能为空白的 UI 瞬时值。
            val confirmed = actualQualityLabelFor(songmid)
            if (!confirmed.isNullOrBlank()) lastConfirmedQualityLabel = confirmed
        }
        if (!isRecoverableOnlineTrack(songmid, playlistItem)) {
            if (maxQualityOverride != null) AppToastManager.show("本地歌曲不参与在线音质切换")
            return
        }
        val mediaMid = playlistItem?.mediaMid
        if (!isInternalRecovery) {
            qualityFallbackFloorBySongmid.remove(songmid)
        }

        reloadJob?.cancel()
        val reloadSerial = ++qualityReloadSerial
        val oldLabel = lastConfirmedQualityLabel.ifBlank { _uiState.value.audioQualityLabel }
        reloadJob = viewModelScope.launch {
            if (!isInternalRecovery) {
                // 切换期间不能拿旧 URL 继续冒充当新档；铭牌先清空，失败后恢复旧真实铭牌。
                _uiState.update { it.copy(audioQualityLabel = "", isBuffering = true, playbackError = null) }
            }
            // 先取消这一曲上旧的续播/错误重试任务，避免重载期间旧错误把刚切换的音频再次停掉。
            recoveryGeneration++
            retryDelayJob?.cancel()
            retryDelayJob = null
            val url = try {
                if (maxQualityOverride != null) {
                    if (bypassCache) {
                        mediaDownloadCache.evictBySongmid(songmid)
                        streamUrlCacheRepository.invalidateCache(songmid)
                    }
                    streamUrlCacheRepository.getExactQualityStreamUrl(songmid, maxQualityOverride, mediaMid)
                } else {
                    if (bypassCache) {
                        mediaDownloadCache.evictBySongmid(songmid)
                        streamUrlCacheRepository.invalidateCache(songmid)
                    }
                    streamUrlCacheRepository.getStreamUrl(
                        songmid = songmid, mediaMid = mediaMid, maxQualityOverride = null,
                        bypassCache = bypassCache, cacheUnderPreferredKey = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("MusicPlayerViewModel", "换档取流失败 songmid=$songmid", e)
                null
            }
            currentCoroutineContext().ensureActive()
            val activePlayer = mediaController ?: return@launch
            val activeItem = activePlayer.currentMediaItem ?: return@launch
            if (activeItem.mediaId != songmid) return@launch
            if (reloadSerial != qualityReloadSerial) return@launch
            if (url.isNullOrBlank()) {
                if (isInternalRecovery) {
                    // 自动恢复取不到新的流时不再空转；把失败交回统一恢复，重试或切到下一曲。
                    dispatchPlaybackErrorAction(
                        PlaybackException("reload failed", null, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS), false,
                    )
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        audioQualityLabel = oldLabel,
                        isBuffering = false,
                        playbackError = "所选音质当前不可用，保持原播放",
                    )
                }
                AppToastManager.show("所选音质当前不可用，保持原播放")
                return@launch
            }
            if (maxQualityOverride != null) {
                val actualUrl = runCatching { streamUrlCacheRepository.getActualStreamUrl(songmid) }.getOrNull()
                val actual = runCatching { streamUrlCacheRepository.getActualQuality(songmid) }.getOrNull()
                if (actual != null && actualUrl != null && AudioQuality.fromStreamUrl(actualUrl) != maxQualityOverride) {
                    _uiState.update {
                        it.copy(
                            audioQualityLabel = oldLabel, isBuffering = false,
                            playbackError = "所选音质当前不可用，保持原播放",
                        )
                    }
                    AppToastManager.show("所选音质当前不可用，保持原播放")
                    return@launch
                }
            }
            // 关键：占位 URI 必须带新的 streamRevision，Media3 才会重建媒体源；仅 replace 同 URI 只改元数据。
            activeQualityOverride = maxQualityOverride
            val revision = nextStreamRevision()
            val placeholderUri = MediaUriResolver.playbackUriFor(
                playlistItem ?: PlaylistItem(songmid, "", "", "", mediaMid = mediaMid),
                streamRevision = revision,
                maxQuality = maxQualityOverride,
            )
            val newItem = activeItem.buildUpon()
                .setUri(android.net.Uri.parse(placeholderUri))
                .build()
            internalErrorRecoveryInFlight = isInternalRecovery
            activePlayer.replaceMediaItem(activePlayer.currentMediaItemIndex, newItem)
            activePlayer.prepare()
            if (pos > 0L) activePlayer.seekTo(pos)
            // 用户主动换音质恢复播放；纯内部恢复保留用户的暂停态。
            activePlayer.playWhenReady = !isInternalRecovery || activePlayer.playWhenReady
            positionTracker.sync(activePlayer)
            if (maxQualityOverride != null) {
                val actualUrl = runCatching { streamUrlCacheRepository.getActualStreamUrl(songmid) }.getOrNull()
                val actual = runCatching { streamUrlCacheRepository.getActualQuality(songmid) }.getOrNull()
                if (actual != null) lastConfirmedQualityLabel = com.ianmusica.android.network.audioQualityLabel(actual, actualUrl)
            }
            updateState()
            syncDurationAndProgress(activePlayer)
            // 兼容测试/Mock 与某些 MediaController 版本不回调 onMediaItemTransition：主动补刷一次实际音质铭牌。
            if (maxQualityOverride != null) {
                val actualUrl = runCatching { streamUrlCacheRepository.getActualStreamUrl(songmid) }.getOrNull()
                val actual = runCatching { streamUrlCacheRepository.getActualQuality(songmid) }.getOrNull()
                if (actual != null && actualUrl != null) {
                    val label = com.ianmusica.android.network.audioQualityLabel(actual, actualUrl)
                    lastConfirmedQualityLabel = label
                    _uiState.update { it.copy(audioQualityLabel = label) }
                }
            } else {
                _uiState.update { it.copy(audioQualityLabel = oldLabel) }
            }
        }
    }

    /**
     * 防连点：同一首歌曲 / 同一份播放列表在 [PLAY_REQUEST_DEBOUNCE_MS] 内重复请求时忽略后一次。
     *
     * 背景：卡片用的是 `combinedClickable` 且没有 `onDoubleClick`，连点两下就是两次 onClick。
     * 旧行为下两次都会完整跑一遍「解析地址 → setMediaItem → prepare → 记最近播放 → 播放次数 +1」，
     * 于是播放量被记两次、地址解析两遍、听感上还会重头播一次。
     *
     * 用「每个请求各自计时」而不是单个 lastRequest 字段：播放已下载的曲目时
     * `playSong` 内部会再调一次 `playPlaylist`，如果共用一个字段，第二次点同一首歌的
     * 判定就会被内部调用覆盖掉。
     */
    private val recentPlayRequests = mutableMapOf<String, Long>()

    private fun isDuplicatePlayRequest(key: String): Boolean {
        val now = System.nanoTime() / 1_000_000
        val last = recentPlayRequests[key]
        recentPlayRequests[key] = now
        // 表很小：清掉过期项，避免长时间使用后无界增长
        if (recentPlayRequests.size > 8) {
            recentPlayRequests.entries.removeAll { now - it.value > PLAY_REQUEST_DEBOUNCE_MS }
        }
        return last != null && now - last < PLAY_REQUEST_DEBOUNCE_MS
    }

    fun playSong(
        title: String,
        artist: String,
        albumUrl: String,
        songmid: String = "",
        mediaMid: String? = null,
        artistId: String = "",
        albumName: String = "",
    ) {
        val player = mediaController
        if (player == null) {
            // 首帧后 500ms 内点播放：先排队等待连接，不要提前触发防连点导致连上后被吞掉
            withController { playSong(title, artist, albumUrl, songmid, mediaMid, artistId, albumName) }
            return
        }
        if (isDuplicatePlayRequest("song:$songmid")) return
        qualityFallbackFloorBySongmid.remove(songmid)
        playSongJob?.cancel()
        reloadJob?.cancel()
        retryDelayJob?.cancel()
        qualityFallbackJob?.cancel()

        // 已下载的曲目直接放本地文件：不必解析在线地址，也不受签名过期影响
        cancelRadioPrefetch()
        val downloadedPath = songDownloadManager.downloadedPaths.value[songmid]
        if (!downloadedPath.isNullOrBlank()) {
            cancelUnavailableSkipForUser()
            val localItem = PlaylistItem(
                songmid = songmid,
                title = title,
                artist = artist,
                albumUrl = albumUrl,
                mediaMid = mediaMid,
                artistId = artistId,
                albumName = albumName,
            ).withLocalFileIfDownloaded(downloadedPath)
            playPlaylist(listOf(localItem), 0)
            return
        }

        playSongJob = viewModelScope.launch {
            cancelUnavailableSkipForUser()
            val url = streamUrlCacheRepository.getStreamUrl(songmid, mediaMid) ?: run {
                val miss = streamUrlCacheRepository.lastResultFor(songmid)
                if (miss != null && miss.trialRejected && !LocalTrackIds.isLocalTrackId(songmid)) {
                    rejectTrialOnlySelection(songmid)
                    return@launch
                } else if (UnavailableTrackPolicy.shouldSkipUnavailable(playbackAccess()) &&
                    !LocalTrackIds.isLocalTrackId(songmid)
                ) {
                    // 单曲直接起播没有 Next 条目：此时跳过等价于不继续抢占原播放，给出可读提示而非报错弹窗。
                    player.pause()
                    _uiState.update {
                        it.copy(
                            isPlaying = false,
                            isBuffering = false,
                            playbackError = null,
                            skippableNotice = "当前歌曲无法完整播放，已跳过",
                        )
                    }
                    AppToastManager.show("当前歌曲无法完整播放，已跳过")
                    return@launch
                }
                playWithError(title, artist, albumUrl, "暂时无法获取播放地址，请稍后重试或登录")
                return@launch
            }
            currentCoroutineContext().ensureActive()
            val playlistItem = PlaylistItem(
                songmid = songmid,
                title = title,
                artist = artist,
                albumUrl = albumUrl,
                streamUrl = url,
                mediaMid = mediaMid,
                artistId = artistId,
                albumName = albumName,
            )
            queueManager.setPlaylist(listOf(playlistItem))
            val metadata = androidx.media3.common.MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setArtworkUri(android.net.Uri.parse(albumUrl))
                // vivo 原子岛：卡片只认声明了能力位的会话，缺这个键会把功能全禁用
                .setExtras(VivoMusicCardProtocol.metadataExtras())
                .build()
            val mediaItem = MediaItem.Builder()
                .setMediaId(songmid)
                // 预取的 url 已写入 TTL 缓存（上面的 getStreamUrl），这里仍用占位 URI，
                // 让 ResolvingDataSource 在读取时命中同一份缓存，保证队列内地址始终新鲜。
                .setUri(MediaUriResolver.playbackUriFor(playlistItem))
                .setMediaMetadata(metadata)
                .build()
            player.setMediaItem(mediaItem)
            player.prepare()
            player.playWhenReady = true

            positionTracker.setPosition(0L)
            updateState()
            loadLyricsFor(songmid, forceReload = false)
            recordTrackPlayOnce(playlistItem)
            scheduleNextTrackPreload()
            maybePrefetchRadioAhead()
        }
    }

    private var lyricsLoadGeneration: Long = 0L

    /**
     * 统一歌词加载入口（单调代号防覆写 + 幂等去重 + `try/finally` 永不卡死 `lyricsLoading = true`）：
     * - 校验单调代号 `gen == lyricsLoadGeneration` 且未取消，杜绝旧协程被取消时在 `finally` 误清空同曲目新任务歌词；
     * - 同曲目已在加载或已有词且非强制刷新时直接复用，避免首曲重复 transition 自杀；
     * - 空 songmid 或本地无歌词曲目立刻落为 `lyricsLoading = false`。
     */
    private fun loadLyricsFor(songmid: String, forceReload: Boolean = false) {
        if (songmid.isBlank()) {
            lyricsLoadGeneration++
            lyricsLoadJob?.cancel()
            activeLyricsSongmid = songmid
            baseLyrics = emptyList()
            _uiState.update {
                it.copy(
                    lyrics = emptyList(),
                    lyricsLoading = false,
                    availableTranslationStyles = emptyList(),
                    selectedTranslationStyleId = null,
                    aiDictEntries = emptyList(),
                    commentCountText = "",
                )
            }
            return
        }
        val currentQueueItem = queueManager.playlist.value.firstOrNull { it.songmid == songmid }
        if (LocalTrackIds.isLocalTrackId(songmid)) {
            enrichActiveLocalTrackIfNeeded(currentQueueItem)
        }
        val state = _uiState.value
        if (!forceReload && activeLyricsSongmid == songmid &&
            (lyricsLoadJob?.isActive == true || (!state.lyricsLoading && state.lyrics.isNotEmpty()))
        ) {
            return
        }
        val gen = ++lyricsLoadGeneration
        lyricsLoadJob?.cancel()
        activeLyricsSongmid = songmid
        _uiState.update {
            if (it.currentSongmid == songmid && it.lyrics.isNotEmpty() && !forceReload) {
                it.copy(lyricsLoading = false)
            } else {
                it.copy(lyrics = emptyList(), lyricsLoading = true)
            }
        }
        lyricsLoadJob = viewModelScope.launch {
            var loaded = emptyList<com.ianmusica.android.domain.LyricLine>()
            var cancelled = false
            try {
                loaded = lyricsLoader.loadFor(songmid)
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MusicPlayerViewModel", "加载歌词异常: $songmid", e)
            } finally {
                if (!cancelled && gen == lyricsLoadGeneration && activeLyricsSongmid == songmid) {
                    baseLyrics = loaded
                    _uiState.update {
                        it.copy(
                            lyrics = loaded,
                            lyricsLoading = false,
                            availableTranslationStyles = emptyList(),
                            selectedTranslationStyleId = null,
                        )
                    }
                }
            }
            if (!cancelled && gen == lyricsLoadGeneration && activeLyricsSongmid == songmid) {
                if (LocalTrackIds.isLocalTrackId(songmid)) {
                    localTrackEnrichmentRepository?.getCached(songmid)?.takeIf { it.hasMatch }?.let { matched ->
                        applyLocalEnrichmentToCurrentTrack(songmid, matched)
                    }
                }
                val onlineMid = resolveEffectiveOnlineSongmid(songmid)
                if (onlineMid.isNotBlank() && loaded.isNotEmpty()) {
                    loadMultiStyleTranslationsFor(songmid, onlineMid)
                    loadAiDictFor(songmid, onlineMid)
                }
            }
        }
    }

    fun playWithError(title: String, artist: String, albumUrl: String, error: String) {
        val player = mediaController ?: return
        lyricsLoadJob?.cancel()
        activeLyricsSongmid = ""
        lyricsLoadGeneration++
        player.stop()
        _uiState.update {
            it.copy(
                currentTitle = title,
                currentArtist = artist,
                currentArtistId = "",
                currentAlbumId = "",
                currentAlbumName = "",
                currentAlbumUrl = albumUrl,
                currentSongmid = "",
                lyrics = emptyList(),
                lyricsLoading = false,
                audioQualityLabel = "",
                playbackError = error,
                isBuffering = false,
            )
        }
    }

    fun playSongs(songs: List<Song>, startIndex: Int = 0) {
        playPlaylist(songs.map { it.toPlaylistItem() }, startIndex)
    }

    private fun rejectTrialOnlySelection(songmid: String) {
        // 单曲直接点播只拒绝试听并留在原首，不自动切到其它歌。
        mediaController?.pause()
        _uiState.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                playbackError = null,
                skippableNotice = "当前歌曲仅能获取试听，已跳过",
            )
        }
        AppToastManager.show("当前歌曲仅能获取试听，已跳过")
    }

    fun playPlaylist(items: List<PlaylistItem>, startIndex: Int = 0) {
        if (items.isEmpty()) return
        val player = mediaController
        if (player == null) {
            withController { playPlaylist(items, startIndex) }
            return
        }
        val safeStartIndex = startIndex.coerceIn(0, items.lastIndex)
        // 防连点：首页横幅 / 「播放全部」连点两下会整份重建队列并重头播放
        val requestKey = "playlist:${items.size}:$safeStartIndex:${items[safeStartIndex].songmid}"
        if (isDuplicatePlayRequest(requestKey)) return
        qualityFallbackFloorBySongmid.clear()
        playSongJob?.cancel()
        reloadJob?.cancel()
        retryDelayJob?.cancel()
        qualityFallbackJob?.cancel()
        cancelUnavailableSkipForUser()
        cancelRadioPrefetch()

        // 已下载的曲目指向本地文件：完全绕开网络与流媒体缓存（未下载的原样不变）
        val downloaded = songDownloadManager.downloadedPaths.value
        val playableItems = if (downloaded.isEmpty()) {
            items
        } else {
            items.map { it.withLocalFileIfDownloaded(downloaded[it.songmid]) }
        }

        queueManager.setPlaylist(playableItems)
        val targetStartSongmid = playableItems[safeStartIndex].songmid
        val sameAsCurrent = targetStartSongmid.isNotBlank() && targetStartSongmid == _uiState.value.currentSongmid
        _uiState.update {
            it.copy(
                isBuffering = true,
                playbackError = null,
                lyrics = if (sameAsCurrent) it.lyrics else emptyList(),
            )
        }
        coverPrefetcher.prefetch(playableItems, safeStartIndex)

        viewModelScope.launch {
            val mediaItems = playableItems.map(::buildMediaItem)

            player.setMediaItems(mediaItems, safeStartIndex, 0L)
            player.prepare()
            player.playWhenReady = true

            updateState()
            loadLyricsFor(targetStartSongmid, forceReload = false)
            recordTrackPlayOnce(playableItems[safeStartIndex])
            scheduleNextTrackPreload()
            maybePrefetchRadioAhead()
        }
    }

    fun toggleFavorite(item: PlaylistItem? = null) {
        viewModelScope.launch {
            val songToToggle = item ?: _uiState.value.let { state ->
                if (state.currentSongmid.isNotBlank()) {
                    PlaylistItem(
                        songmid = state.currentSongmid,
                        title = state.currentTitle,
                        artist = state.currentArtist,
                        albumUrl = state.currentAlbumUrl,
                        streamUrl = ""
                    )
                } else null
            }
            if (songToToggle != null) {
                val nowLiked = musicRepository.toggleFavoriteSong(songToToggle)
                if (!LocalTrackIds.isLocalTrackId(songToToggle.songmid)) {
                    // 无论是否登录都会推：未登录/失败时自动落盘到待同步队列，登录后补推
                    qqAccountRepository.pushLikeChangeToCloud(songToToggle.songmid, nowLiked) { ok ->
                        if (ok) {
                            AppToastManager.show(
                                if (nowLiked) "已同步添加到 QQ 音乐「我喜欢」" else "已从 QQ 音乐「我喜欢」移除",
                            )
                        } else if (qqAccountRepository.isLoggedIn) {
                            AppToastManager.show("已更新本地收藏，云端稍后自动重试同步")
                        } else {
                            AppToastManager.show(
                                if (nowLiked) "已收藏，登录 QQ 音乐后自动同步到云端"
                                else "已取消收藏，登录后自动同步",
                            )
                        }
                    }
                }
            }
        }
    }

    fun skipToNext() {
        val player = mediaController ?: return
        cancelUnavailableSkipForUser()
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            player.play()
        } else if (hasEncryptedLocalQueue(player)) {
            // Explicit offline queue ended; wait for the user rather than continuing to online radio.
            _uiState.update { it.copy(isBuffering = false, playbackError = "本地加密队列已播完，可重新点播") }
        } else if (isRadioEnabled()) {
            maybeRadioContinue(silent = true)
        }
    }

    fun skipToPrevious() {
        val player = mediaController ?: return
        cancelUnavailableSkipForUser()
        if (player.currentPosition > 3000) {
            player.seekTo(0)
            player.play()
        } else if (player.hasPreviousMediaItem()) {
            player.seekToPreviousMediaItem()
            player.play()
        } else {
            player.seekTo(0)
            player.play()
        }
    }

    fun toggleShuffleMode() {
        val newShuffle = !_uiState.value.shuffleMode
        _uiState.update { it.copy(shuffleMode = newShuffle) }
        mediaController?.shuffleModeEnabled = newShuffle
        scheduleNextTrackPreload()
    }

    fun toggleRepeatMode() {
        val current = _uiState.value.repeatMode
        val next = when (current) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        mediaController?.repeatMode = when (next) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
        }
        _uiState.update { it.copy(repeatMode = next) }
        scheduleNextTrackPreload()
        if (next == RepeatMode.OFF) {
            maybePrefetchRadioAhead()
        }
    }

    fun setLyrics(newLyrics: List<com.ianmusica.android.domain.LyricLine>) {
        _uiState.update { it.copy(lyrics = newLyrics) }
    }

    fun clearError() {
        _uiState.update { it.copy(playbackError = null) }
    }

    fun playFromPlaylist(index: Int) {
        val player = mediaController ?: return
        cancelUnavailableSkipForUser()
        queueManager.playFromPlaylist(player, index)
    }

    data class QueueUndoSnapshot(
        val playlist: List<PlaylistItem>,
        val currentIndex: Int,
        val positionMs: Long,
        val wasPlaying: Boolean,
        val capturedAtMs: Long,
    ) {
        fun isValid(nowMs: Long, maxAgeMs: Long = QUEUE_UNDO_WINDOW_MS): Boolean =
            playlist.isNotEmpty() && nowMs - capturedAtMs in 0L..maxAgeMs
    }

    private var pendingQueueUndo: QueueUndoSnapshot? = null

    fun removeFromPlaylist(index: Int) {
        val player = mediaController ?: return
        val oldPlaylist = queueManager.playlist.value
        val removedItem = oldPlaylist.getOrNull(index)
        if (removedItem != null) {
            pendingQueueUndo = QueueUndoSnapshot(
                playlist = oldPlaylist.toList(),
                currentIndex = player.currentMediaItemIndex.coerceIn(0, oldPlaylist.lastIndex),
                positionMs = player.currentPosition.coerceAtLeast(0L),
                wasPlaying = player.isPlaying,
                capturedAtMs = System.currentTimeMillis(),
            )
        }
        queueManager.removeFromPlaylist(player, index)
        updateState()
        scheduleNextTrackPreload()
        if (removedItem != null) {
            AppToastManager.showAction(
                msg = "已移除《${removedItem.title}》",
                actionLabel = "撤销",
            ) {
                restoreLastQueueSnapshot()
            }
        }
    }

    private fun buildMediaItem(item: PlaylistItem): MediaItem {
        val metadata = androidx.media3.common.MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.artist)
            .setArtworkUri(android.net.Uri.parse(item.albumUrl))
            .setExtras(VivoMusicCardProtocol.metadataExtras())
            .build()
        return MediaItem.Builder()
            .setMediaId(item.songmid)
            // 已下载曲目直指本地文件，在线曲目走占位 URI + 15 分钟 TTL 缓存
            .setUri(MediaUriResolver.playbackUriFor(item))
            .setMediaMetadata(metadata)
            .build()
    }

    /** 在撤销窗口内恢复上一次被清空或移除歌曲前的播放队列与进度。 */
    fun restoreLastQueueSnapshot(): Boolean {
        val snapshot = pendingQueueUndo ?: return false
        if (!snapshot.isValid(System.currentTimeMillis())) {
            pendingQueueUndo = null
            return false
        }
        pendingQueueUndo = null
        val player = mediaController ?: return false
        val safeIndex = snapshot.currentIndex.coerceIn(0, snapshot.playlist.lastIndex)
        val downloadedPaths = songDownloadManager.downloadedPaths.value
        val resolvedPlaylist = snapshot.playlist.map { item ->
            item.withLocalFileIfDownloaded(downloadedPaths[item.songmid])
        }
        queueManager.setPlaylist(resolvedPlaylist)
        val mediaItems = resolvedPlaylist.map(::buildMediaItem)
        player.setMediaItems(mediaItems, safeIndex, snapshot.positionMs)
        player.prepare()
        if (snapshot.wasPlaying) player.play() else player.pause()
        positionTracker.setPosition(snapshot.positionMs)
        updateState()
        scheduleNextTrackPreload()
        return true
    }

    fun moveInPlaylist(fromIndex: Int, toIndex: Int) {
        val player = mediaController ?: return
        queueManager.moveInPlaylist(player, fromIndex, toIndex)
        updateState()
        scheduleNextTrackPreload()
    }

    /** 将歌曲插到当前播放曲目之后（下一首播放）。队列为空时直接播放。 */
    fun playNext(item: PlaylistItem) {
        val player = mediaController
        val currentQueue = queueManager.playlist.value
        val resolvedItem = item.withLocalFileIfDownloaded(songDownloadManager.downloadedPaths.value[item.songmid])
        if (player == null || currentQueue.isEmpty()) {
            playPlaylist(listOf(resolvedItem), 0)
            return
        }
        val insertIndex = (player.currentMediaItemIndex + 1).coerceIn(0, currentQueue.size)
        queueManager.addToPlaylist(player, listOf(resolvedItem), insertIndex)
        updateState()
        scheduleNextTrackPreload()
        AppToastManager.show("已添加到下一首播放")
    }

    /** 将歌曲追加到待播队列末尾。队列为空时直接播放。 */
    fun addToQueue(item: PlaylistItem) {
        val player = mediaController
        val currentQueue = queueManager.playlist.value
        val resolvedItem = item.withLocalFileIfDownloaded(songDownloadManager.downloadedPaths.value[item.songmid])
        if (player == null || currentQueue.isEmpty()) {
            playPlaylist(listOf(resolvedItem), 0)
            return
        }
        queueManager.addToPlaylist(player, listOf(resolvedItem), currentQueue.size)
        updateState()
        scheduleNextTrackPreload()
        AppToastManager.show("已添加到播放队列")
    }

    /** 下载指定歌曲到本地离线曲库（支持指定音质 [preferredQuality]）。 */
    fun downloadSong(
        song: com.ianmusica.android.domain.Song,
        preferredQuality: AudioQuality? = null,
    ) {
        if (song.id.isBlank()) return
        if (songDownloadManager.isDownloading(song.id)) {
            AppToastManager.show("该歌曲正在下载中")
            return
        }
        songDownloadManager.download(song, preferredQuality)
    }

    /**
     * 清空播放队列（对齐桌面端 QueuePanel 的「清空」按钮）。
     * 清空后停止播放并复位当前曲目信息。
     */
    fun clearQueue() {
        val player = mediaController ?: return
        val oldPlaylist = queueManager.playlist.value
        val undoSnapshot = if (oldPlaylist.isNotEmpty()) {
            QueueUndoSnapshot(
                playlist = oldPlaylist.toList(),
                currentIndex = player.currentMediaItemIndex.coerceIn(0, oldPlaylist.lastIndex),
                positionMs = player.currentPosition.coerceAtLeast(0L),
                wasPlaying = player.isPlaying,
                capturedAtMs = System.currentTimeMillis(),
            )
        } else {
            null
        }
        pendingQueueUndo = undoSnapshot
        cancelRadioPrefetch()
        cancelUnavailableSkipForUser()
        nextTrackPreloader.cancel()
        playSongJob?.cancel()
        reloadJob?.cancel()
        retryDelayJob?.cancel()
        qualityFallbackJob?.cancel()
        lyricsLoadJob?.cancel()
        aiDictJob?.cancel()
        commentCountJob?.cancel()
        localEnrichJob?.cancel()
        durationRecoveryJob?.cancel()
        durationRecoveryJob = null
        activeLyricsSongmid = ""
        lyricsLoadGeneration++
        activeQualityOverride = null
        previousSongmid = ""
        lastConfirmedQualityLabel = ""
        lastProgressDurationMs = 0L
        baseLyrics = emptyList()
        _songInsight.value = null
        insightSongmid = ""
        _albumPalette.value = null
        player.stop()
        player.clearMediaItems()
        queueManager.setPlaylist(emptyList())
        positionTracker.setPosition(0L)
        _uiState.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                currentTitle = "",
                currentArtist = "",
                currentArtistId = "",
                currentAlbumId = "",
                currentAlbumName = "",
                currentAlbumUrl = "",
                currentSongmid = "",
                durationMs = 0L,
                expectedDurationMs = 0L,
                currentIndex = 0,
                playlist = emptyList(),
                lyrics = emptyList(),
                lyricsLoading = false,
                playbackError = null,
                skippableNotice = "",
                audioQualityLabel = "",
                availableTranslationStyles = emptyList(),
                selectedTranslationStyleId = null,
                aiDictEntries = emptyList(),
                commentCountText = "",
                effectiveOnlineSongmid = "",
            )
        }
        if (undoSnapshot != null) {
            AppToastManager.showAction(
                msg = "已清空播放列表",
                actionLabel = "撤销",
            ) {
                restoreLastQueueSnapshot()
            }
        } else {
            AppToastManager.show("已清空播放列表")
        }
    }

    fun setSleepTimer(minutes: Int) {
        if (minutes <= 0) {
            sleepTimerManager.cancel()
            sleepFadeMultiplier = 1f
            applyEffectiveVolume()
            AppToastManager.show("已取消睡眠定时")
            return
        }
        sleepTimerManager.set(
            minutes = minutes,
            onVolumeScale = { scale ->
                sleepFadeMultiplier = scale.coerceIn(0f, 1f)
                applyEffectiveVolume()
            },
        ) {
            mediaController?.pause()
            AppToastManager.show("睡眠定时结束，已暂停播放")
        }
        AppToastManager.show("将在 ${minutes} 分钟后暂停播放")
    }

    fun setSleepTimerFadeOut(enabled: Boolean) {
        viewModelScope.launch {
            sleepTimerManager.setFadeOutEnabled(enabled)
        }
    }

    /**
     * 睡眠定时：「播完整首歌再停止播放」，对齐桌面端睡眠定时的 `播完当前歌曲`。
     * 与分钟定时互斥。
     */
    fun setPlayUntilEnd(enabled: Boolean) {
        if (enabled) {
            sleepTimerManager.setPlayUntilEnd()
            AppToastManager.show("将在本曲播放结束后停止")
        } else {
            sleepTimerManager.cancelPlayUntilEnd()
            AppToastManager.show("已取消睡眠定时")
        }
    }

    // ---- 自动电台 / 相似歌曲电台 ----

    fun setRadioMode(enabled: Boolean) {
        radioModeIntent = enabled
        if (!enabled) pendingRadioContinuation = false
        viewModelScope.launch {
            appPreferences.saveRadioMode(enabled)
        }
        if (enabled) {
            lastRadioFailureKey = null
            lastRadioFailureAtMs = 0L
            maybePrefetchRadioAhead(forceEnabled = true)
        } else {
            cancelRadioPrefetch()
        }
    }

    /** 解析歌手 ID（优先使用已有 ID，缺失时通过歌手搜索兜底匹配）。 */
    suspend fun resolveArtistForNavigation(artistId: String, artistName: String): Pair<String, String> {
        val primaryName = artistName.substringBefore(" / ").substringBefore("、").trim()
        if (artistId.isNotBlank()) return artistId to primaryName.ifEmpty { artistName }
        if (primaryName.isBlank()) return "" to ""
        val candidates = try {
            searchRepository.searchArtists(primaryName)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        val exact = candidates.firstOrNull { it.name.equals(primaryName, ignoreCase = true) }
            ?: candidates.firstOrNull()
        return (exact?.id.orEmpty()) to (exact?.name?.ifBlank { primaryName } ?: primaryName)
    }

    /**
     * 智能多歌手解析（单歌手返回 1 条直达主页；合作歌曲返回全部歌手列表供选人浮层展示）：
     * 1. 优先复用 [knownArtists] 或 `QQMusicJsonParser` 内存 LRU 缓存（零 RTT）；
     * 2. 若仅剩拼接字符串（如 `"周杰伦 / 费玉清"`），按分隔符拆分后逐位匹配真实 `singermid`。
     */
    suspend fun resolveArtistsForNavigation(
        songmid: String,
        fallbackArtistId: String,
        artistText: String,
        knownArtists: List<com.ianmusica.android.domain.ArtistRef> = emptyList(),
    ): List<com.ianmusica.android.domain.ArtistRef> {
        val cleanedKnown = knownArtists.filter { it.name.isNotBlank() }
        if (cleanedKnown.isNotEmpty() && cleanedKnown.all { it.id.isNotBlank() }) {
            return cleanedKnown
        }
        val cached = qqMusicJsonParser.getCachedSongArtists(songmid)
            .filter { it.name.isNotBlank() && it.id.isNotBlank() }
        if (cached.isNotEmpty()) {
            return cached
        }
        val splitNames = splitArtistNames(artistText)
        if (splitNames.isEmpty()) {
            return if (fallbackArtistId.isNotBlank()) {
                listOf(com.ianmusica.android.domain.ArtistRef(fallbackArtistId, artistText.ifBlank { fallbackArtistId }))
            } else emptyList()
        }
        if (splitNames.size == 1) {
            val (id, name) = resolveArtistForNavigation(fallbackArtistId, splitNames[0])
            return if (id.isNotBlank()) listOf(com.ianmusica.android.domain.ArtistRef(id, name)) else emptyList()
        }
        val resolved = ArrayList<com.ianmusica.android.domain.ArtistRef>(splitNames.size)
        val seenIds = HashSet<String>()
        splitNames.forEachIndexed { idx, rawName ->
            val knownMatch = cleanedKnown.getOrNull(idx)?.takeIf { it.id.isNotBlank() }
            if (knownMatch != null && seenIds.add(knownMatch.id)) {
                resolved += knownMatch
                return@forEachIndexed
            }
            val seedId = if (idx == 0) fallbackArtistId else ""
            val (id, name) = resolveArtistForNavigation(seedId, rawName)
            if (id.isNotBlank() && seenIds.add(id)) {
                resolved += com.ianmusica.android.domain.ArtistRef(id, name)
            }
        }
        if (resolved.isNotEmpty() && songmid.isNotBlank()) {
            qqMusicJsonParser.cacheSongArtists(songmid, resolved)
        }
        return resolved
    }

    /** 解析当前歌曲的所属专辑 `(albumId, albumName)`（优先直接字段 → Parser LRU 缓存 → 搜索兜底）。 */
    suspend fun resolveAlbumForNavigation(
        songmid: String,
        fallbackAlbumId: String,
        fallbackAlbumName: String,
        songTitle: String,
        artistName: String,
    ): Pair<String, String> {
        if (fallbackAlbumId.isNotBlank()) return fallbackAlbumId to fallbackAlbumName
        qqMusicJsonParser.getCachedSongAlbum(songmid)?.let { cached ->
            if (cached.first.isNotBlank()) {
                return cached.first to cached.second.ifBlank { fallbackAlbumName }
            }
        }
        val query = listOf(fallbackAlbumName, songTitle, artistName.substringBefore(" / "))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString(" ")
        if (query.isBlank()) return "" to ""
        val songs = try {
            searchRepository.search(query)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        val exactSong = songs.firstOrNull { it.id == songmid && it.albumId.isNotBlank() }
            ?: songs.firstOrNull { it.title.equals(songTitle, ignoreCase = true) && it.albumId.isNotBlank() }
        if (exactSong != null) {
            qqMusicJsonParser.cacheSongAlbum(songmid, exactSong.albumId, exactSong.albumName)
            return exactSong.albumId to exactSong.albumName.ifBlank { fallbackAlbumName }
        }
        return "" to ""
    }

    fun toggleRadioMode() {
        val next = !isRadioEnabled()
        setRadioMode(next)
        AppToastManager.show(if (next) "已开启自动电台" else "已关闭自动电台")
    }
    // ---- 离线下载 ----

    /** 构造当前正在播放曲目的 [Song] 快照（供下载音质选择弹层复用）。 */
    fun buildCurrentTrackSong(): Song? {
        val current = _uiState.value
        if (current.currentSongmid.isEmpty()) return null
        val activeIndex = mediaController?.currentMediaItemIndex ?: current.currentIndex
        val activeItem = queueManager.playlist.value.getOrNull(activeIndex)
            ?.takeIf { it.songmid == current.currentSongmid }
        return Song(
            id = current.currentSongmid,
            title = current.currentTitle,
            artist = current.currentArtist,
            albumUrl = current.currentAlbumUrl,
            mediaMid = activeItem?.mediaMid.orEmpty(),
            artistId = activeItem?.artistId ?: current.currentArtistId,
            albumId = activeItem?.albumId ?: current.currentAlbumId,
            albumName = activeItem?.albumName ?: current.currentAlbumName,
        )
    }

    /** 下载当前播放曲目（支持指定音质 [preferredQuality]）。 */
    fun downloadCurrentTrack(preferredQuality: AudioQuality? = null) {
        val song = buildCurrentTrackSong() ?: return
        downloadSong(song, preferredQuality)
    }

    /** 当前曲目是否已下载。 */
    fun isCurrentTrackDownloaded(): Boolean =
        songDownloadManager.downloadedPaths.value.containsKey(_uiState.value.currentSongmid)

    /**
     * 以指定歌曲为种子启动「相似歌曲电台」：
     * 优先请求 QQ 音乐 `GetSimilarSongs`，若空则降级至 `MbTrackRadioSvr` 猜你喜欢或同歌手曲库。
     */
    fun playSimilarRadio(seed: Song) {
        if (seed.id.isBlank()) return
        viewModelScope.launch {
            AppToastManager.show("正在生成「${seed.title}」相似电台…")
            val similar = try {
                val direct = playlistRepository.getSimilarSongs(seed.id)
                if (direct.isNotEmpty()) direct
                else {
                    val radio = playlistRepository.getGuessYouLikeSongs()
                    if (radio.isNotEmpty()) radio
                    else radioPoolFor(seed.artistId, seed.artist.substringBefore(" / ").trim())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("MusicPlayerViewModel", "相似歌曲电台获取失败", e)
                radioPoolFor(seed.artistId, seed.artist.substringBefore(" / ").trim())
            }
            val queue = buildList {
                add(seed.toPlaylistItem())
                similar.filter { it.id != seed.id }.distinctBy { it.id }.take(25).forEach {
                    add(it.toPlaylistItem())
                }
            }
            if (queue.size <= 1) {
                AppToastManager.show("暂未找到更多相似歌曲")
                playSongs(listOf(seed), 0)
            } else {
                appPreferences.saveRadioMode(true)
                playPlaylist(queue, 0)
                AppToastManager.show("已开启相似电台（${queue.size} 首）")
            }
        }
    }

    private fun cancelRadioPrefetch() {
        pendingRadioContinuation = false
        radioContinueJob?.cancel()
        radioContinueJob = null
        radioContinueInFlight = false
        radioInFlightIsPrefetch = false
        _uiState.update { if (it.isRadioPrefetching) it.copy(isRadioPrefetching = false) else it }
    }

    /** 后台预取成功后若 ENDED/自动跳过/手动下一首在等待，必须立即切入第一首而不是停在旧曲。 */
    private suspend fun promotePendingRadioContinuation(controller: MediaController, anchorSongmid: String) {
        if (!pendingRadioContinuation) return
        pendingRadioContinuation = false
        val active = queueManager.playlist.value
        // 真实播放器里旧曲可能已到队尾，seekToDefaultPosition 才能选到新追加的尾项；
        // 用当前队列尾作为追加批次的第一首，避免同名/重复曲导致误选旧索引。
        val currentAnchorIndex = controller.currentMediaItemIndex
            .takeIf { it in active.indices && active[it].songmid == anchorSongmid }
            ?: active.indexOfLast { it.songmid == anchorSongmid }
        val nextIndex = if (currentAnchorIndex >= 0) currentAnchorIndex + 1 else active.lastIndex
        if (nextIndex !in active.indices) return
        if (!isRadioEnabled() || controller.repeatMode != Player.REPEAT_MODE_OFF ||
            sleepTimerManager.isPlayUntilEndArmed() || controller.currentMediaItem?.mediaId != anchorSongmid
        ) return
        internalErrorRecoveryInFlight = true
        controller.prepare()
        controller.seekToDefaultPosition(nextIndex)
        controller.playWhenReady = true
        updateState()
        prefetchNextLyrics()
        scheduleNextTrackPreload()
    }

    /**
     * 后台静默预加载自动电台曲目：
     * 当队列剩余 <= [RADIO_PREFETCH_THRESHOLD] 首（倒数第 1–2 首）、且未开启单曲/列表循环与「播完本曲停止」时，
     * 提前在后台按 4 级推荐瀑布流追加 [RADIO_PREFETCH_BATCH_SIZE] 首去重相似歌曲，实现 0ms 无缝续播并让「待播清单」提前可见。
     */
    internal fun maybePrefetchRadioAhead(forceEnabled: Boolean = false) {
        if (hasEncryptedLocalQueue()) return
        if ((!forceEnabled && !isRadioEnabled()) || radioContinueInFlight) return
        val controller = mediaController ?: return
        if (controller.repeatMode != Player.REPEAT_MODE_OFF) return
        if (sleepTimerManager.isPlayUntilEndArmed()) return
        val playlist = queueManager.playlist.value
        if (playlist.isEmpty()) return
        val currentIndex = controller.currentMediaItemIndex
        if (currentIndex !in playlist.indices) return
        val remainingAfterCurrent = playlist.lastIndex - currentIndex
        if (remainingAfterCurrent > RADIO_PREFETCH_THRESHOLD) return

        val current = playlist[currentIndex]
        val nowMs = System.currentTimeMillis()
        if (lastRadioFailureKey == current.songmid &&
            nowMs - lastRadioFailureAtMs < RADIO_FAILURE_COOLDOWN_MS
        ) return

        val seed = RadioPicker.selectSeedTrack(playlist, currentIndex)
        val excludedIds = buildSet {
            addAll(recentRadioPicks)
            playlist.forEach { if (it.songmid.isNotBlank()) add(it.songmid) }
        }
        val excludedTrackKeys = buildSet {
            playlist.forEach {
                val key = RadioPicker.normalizeTrackKey(it.title, it.artist)
                if (key.isNotEmpty()) add(key)
            }
        }
        val anchorSongmid = current.songmid

        radioContinueInFlight = true
        radioInFlightIsPrefetch = true
        pendingRadioContinuation = false
        _uiState.update { it.copy(isRadioPrefetching = true) }
        var launchedJob: Job? = null
        launchedJob = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val picks = fetchRadioRecommendations(
                    seedTrack = seed,
                    fallbackArtistId = current.artistId,
                    fallbackArtistName = current.artist,
                    excludedIds = excludedIds,
                    excludedTrackKeys = excludedTrackKeys,
                    targetCount = RADIO_PREFETCH_BATCH_SIZE,
                    stopOnFirstNonEmptyStage = false,
                )
                if (picks.isEmpty()) {
                    lastRadioFailureKey = anchorSongmid
                    lastRadioFailureAtMs = System.currentTimeMillis()
                    return@launch
                }
                val activePlaylist = queueManager.playlist.value
                val activeIndex = controller.currentMediaItemIndex
                val activeCurrent = activePlaylist.getOrNull(activeIndex)
                if ((!forceEnabled && !isRadioEnabled()) ||
                    controller.repeatMode != Player.REPEAT_MODE_OFF ||
                    sleepTimerManager.isPlayUntilEndArmed() ||
                    activeCurrent?.songmid != anchorSongmid
                ) return@launch
                val latestQueueIds = activePlaylist.mapTo(HashSet()) { it.songmid }
                val latestQueueKeys = activePlaylist.mapNotNullTo(HashSet()) {
                    RadioPicker.normalizeTrackKey(it.title, it.artist).ifEmpty { null }
                }
                val downloaded = songDownloadManager.downloadedPaths.value
                val freshItems = picks.filter { song ->
                    song.id !in latestQueueIds &&
                        RadioPicker.normalizeTrackKey(song.title, song.artist).let { it.isEmpty() || it !in latestQueueKeys }
                }.map { song ->
                    rememberRadioPick(song.id)
                    song.toPlaylistItem().withLocalFileIfDownloaded(downloaded[song.id])
                }
                if (freshItems.isEmpty()) return@launch

                val insertAt = activePlaylist.size
                queueManager.addToPlaylist(controller, freshItems, insertAt)
                lastRadioFailureKey = null
                updateState()
                prefetchNextLyrics()
                scheduleNextTrackPreload()
                coverPrefetcher.prefetch(queueManager.playlist.value, activeIndex)
                // ENDED 恰好发生在预取请求返回之前：补做续播，避免停在“已播完”状态。
                promotePendingRadioContinuation(controller, anchorSongmid)
            } finally {
                if (radioContinueJob === launchedJob) {
                    radioContinueInFlight = false
                    radioInFlightIsPrefetch = false
                    _uiState.update { if (it.isRadioPrefetching) it.copy(isRadioPrefetching = false) else it }
                }
            }
        }
        radioContinueJob = launchedJob
        launchedJob.start()
    }

    /**
     * 队列播完兜底或手动切到最后一首的下一首时即时续播：
     * 按 4 级瀑布流（相似歌曲 -> 猜你喜欢 FM -> 同歌手曲库 -> 私人雷达）拉取首批相似歌曲并立即切入第一首，
     * 同时把同批其余曲目追加在后面供后续无缝播放。
     */
    /** Local encrypted queues are explicit offline selections: never append remote recommendations or inject placeholders. */
    private fun hasEncryptedLocalQueue(controller: MediaController? = mediaController): Boolean {
        if (controller == null) {
            val queue = queueManager.playlist.value
            return queue.isNotEmpty() && queue.any { it.streamUrl.startsWith("localcrypto://") || it.songmid.startsWith("localcrypto:") }
        }
        val queue = queueManager.playlist.value
        val current = queue.getOrNull(controller.currentMediaItemIndex)
        if (current?.streamUrl?.startsWith("localcrypto://") == true || current?.songmid?.startsWith("localcrypto:") == true) return true
        return controller.mediaItemCount > 0 && (0 until controller.mediaItemCount).any { controller.getMediaItemAt(it).localConfiguration?.uri?.scheme == "localcrypto" }
    }

    internal fun maybeRadioContinue(silent: Boolean = true): Boolean {
        if (hasEncryptedLocalQueue()) return false
        if (!isRadioEnabled()) return false
        val controller = mediaController ?: return false
        if (controller.repeatMode != Player.REPEAT_MODE_OFF) return false
        if (sleepTimerManager.isPlayUntilEndArmed()) return false
        if (radioContinueInFlight) {
            // 后台预取仍在途：改为立即续播意图，预取完成后追加并切入第一首，不能再被 inFlight 吞掉。
            if (radioInFlightIsPrefetch) pendingRadioContinuation = true
            return radioInFlightIsPrefetch
        }
        val playlist = queueManager.playlist.value
        val currentIndex = controller.currentMediaItemIndex
        val current = playlist.getOrNull(currentIndex) ?: return false
        val anchorSongmid = current.songmid

        val seed = RadioPicker.selectSeedTrack(playlist, currentIndex)
        val excludedIds = buildSet {
            addAll(recentRadioPicks)
            playlist.forEach { if (it.songmid.isNotBlank()) add(it.songmid) }
        }
        val excludedTrackKeys = buildSet {
            playlist.forEach {
                val key = RadioPicker.normalizeTrackKey(it.title, it.artist)
                if (key.isNotEmpty()) add(key)
            }
        }

        lastRadioFailureKey = null
        radioContinueInFlight = true
        radioInFlightIsPrefetch = false
        pendingRadioContinuation = false
        _uiState.update { it.copy(isRadioPrefetching = true) }

        var launchedJob: Job? = null
        launchedJob = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val picks = fetchRadioRecommendations(
                    seedTrack = seed,
                    fallbackArtistId = current.artistId,
                    fallbackArtistName = current.artist,
                    excludedIds = excludedIds,
                    excludedTrackKeys = excludedTrackKeys,
                    targetCount = RADIO_PREFETCH_BATCH_SIZE,
                    stopOnFirstNonEmptyStage = true,
                )
                if (picks.isEmpty()) {
                    lastRadioFailureKey = anchorSongmid
                    lastRadioFailureAtMs = System.currentTimeMillis()
                    if (!silent) AppToastManager.show("没有找到可续播的相似歌曲")
                    return@launch
                }
                val activePlaylist = queueManager.playlist.value
                val activeIndex = controller.currentMediaItemIndex
                val activeCurrent = activePlaylist.getOrNull(activeIndex)
                if (!isRadioEnabled() ||
                    controller.repeatMode != Player.REPEAT_MODE_OFF ||
                    sleepTimerManager.isPlayUntilEndArmed() ||
                    activeCurrent?.songmid != anchorSongmid
                ) return@launch
                val latestQueueIds = activePlaylist.mapTo(HashSet()) { it.songmid }
                val latestQueueKeys = activePlaylist.mapNotNullTo(HashSet()) {
                    RadioPicker.normalizeTrackKey(it.title, it.artist).ifEmpty { null }
                }
                val downloaded = songDownloadManager.downloadedPaths.value
                val items = picks.filter { song ->
                    song.id !in latestQueueIds &&
                        RadioPicker.normalizeTrackKey(song.title, song.artist).let { it.isEmpty() || it !in latestQueueKeys }
                }.map { song ->
                    rememberRadioPick(song.id)
                    song.toPlaylistItem().withLocalFileIfDownloaded(downloaded[song.id])
                }
                if (items.isEmpty()) return@launch
                val insertAt = activePlaylist.size
                queueManager.addToPlaylist(controller, items, insertAt)
                controller.prepare()
                controller.seekToDefaultPosition(insertAt)
                controller.playWhenReady = true
                updateState()
                prefetchNextLyrics()
                scheduleNextTrackPreload()
                if (!silent) {
                    AppToastManager.show("电台续播：${items.first().title}")
                }
            } finally {
                if (radioContinueJob === launchedJob) {
                    radioContinueInFlight = false
                    radioInFlightIsPrefetch = false
                    _uiState.update { if (it.isRadioPrefetching) it.copy(isRadioPrefetching = false) else it }
                }
            }
        }
        radioContinueJob = launchedJob
        launchedJob.start()
        return true
    }

    /**
     * 4 级防枯竭电台推荐瀑布流：
     * 1) `GetSimilarSongs`（基于种子单曲的真实相似曲目）
     * 2) `MbTrackRadioSvr`（真实猜你喜欢私人漫游 FM）
     * 3) 同歌手热门曲库 / 歌手搜索
     * 4) `GetRadarSong`（私人雷达精选兜底）
     */    private suspend fun fetchRadioRecommendations(
        seedTrack: PlaylistItem?,
        fallbackArtistId: String,
        fallbackArtistName: String,
        excludedIds: Set<String>,
        excludedTrackKeys: Set<String>,
        targetCount: Int,
        stopOnFirstNonEmptyStage: Boolean,
    ): List<com.ianmusica.android.domain.Song> {
        val chosen = ArrayList<com.ianmusica.android.domain.Song>(targetCount)
        val seenIds = HashSet<String>(excludedIds)
        val seenKeys = HashSet<String>(excludedTrackKeys)

        fun collectFrom(pool: List<com.ianmusica.android.domain.Song>) {
            val remaining = targetCount - chosen.size
            if (remaining <= 0 || pool.isEmpty()) return
            val picked = RadioPicker.pickBatch(
                pool = pool,
                excludedSongmids = seenIds,
                excludedTrackKeys = seenKeys,
                count = remaining,
            )
            for (song in picked) {
                chosen.add(song)
                seenIds.add(song.id)
                val key = RadioPicker.normalizeTrackKey(song.title, song.artist)
                if (key.isNotEmpty()) seenKeys.add(key)
            }
        }

        fun enough(): Boolean = chosen.size >= targetCount || (stopOnFirstNonEmptyStage && chosen.isNotEmpty())

        if (seedTrack != null) {
            try {
                collectFrom(playlistRepository.getSimilarSongs(seedTrack.songmid))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            if (enough()) return chosen
        }

        try {
            collectFrom(playlistRepository.getGuessYouLikeSongs(20))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        if (enough()) return chosen

        val artistId = seedTrack?.artistId?.ifBlank { fallbackArtistId } ?: fallbackArtistId
        val primaryArtist = (seedTrack?.artist?.ifBlank { fallbackArtistName } ?: fallbackArtistName)
            .substringBefore(" / ")
            .substringBefore("、")
            .trim()
        if (primaryArtist.isNotEmpty()) {
            radioPoolFor(artistId, primaryArtist).let(::collectFrom)
            if (enough()) return chosen
        }

        try {
            collectFrom(playlistRepository.getRadarSongs(page = 1))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }

        return chosen
    }

    private suspend fun radioPoolFor(
        artistId: String,
        artistName: String
    ): List<com.ianmusica.android.domain.Song> {
        if (artistId.isNotEmpty()) {
            try {
                val songs = albumArtistRepository.getArtistSongs(artistId, artistName, page = 1, limit = 100)
                if (songs.isNotEmpty()) return songs
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("MusicPlayerViewModel", "电台取歌手曲库失败，回退搜索", e)
            }
        }
        return try {
            searchRepository.search(artistName).filter { it.artist.contains(artistName) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("MusicPlayerViewModel", "电台搜索兜底失败", e)
            emptyList()
        }
    }

    override fun onCleared() {
        super.onCleared()
        nextTrackPreloader.cancel()
        cancelRadioPrefetch()
        savePlaybackStateNow()
        positionTracker.stop()
        sessionConnector.release(playerListener)
        mediaController = null
    }

    companion object {
        /** 首帧渲染完成后，等这么久再建立 MediaController（这段时间留给首屏布局与图片解码）。 */
        private const val CONNECT_DELAY_AFTER_FIRST_FRAME_MS = 500L
        /** 自动电台「最近播放」去重窗口，避免长时间连听出现重复。 */
        private const val RADIO_RECENT_MAX = 50
        /** 当当前曲之后剩余曲目不超过此数量时触发后台静默预加载（倒数 1–2 首）。 */
        private const val RADIO_PREFETCH_THRESHOLD = 1
        /** 每次自动电台预加载/续播的曲目数。 */
        private const val RADIO_PREFETCH_BATCH_SIZE = 3
        /** 单曲自动电台全部通道失败后的冷却窗口，防止弱网反复空刷。 */
        private const val RADIO_FAILURE_COOLDOWN_MS = 8_000L
        /** 播放出错后最多再补降级尝试的档位数（避免与 StreamProtocol 内部瀑布叠乘引发网络风暴）。 */
        private const val MAX_QUALITY_FALLBACK_ATTEMPTS = 2

        /** 同一播放请求在此窗口内的重复到达视为「连点」，忽略后一次（毫秒）。 */
        private const val PLAY_REQUEST_DEBOUNCE_MS = 400L

        /** 队列删除/清空后的撤销有效窗口（毫秒，略宽于 Toast 5s 以防边界点击落空）。 */
        private const val QUEUE_UNDO_WINDOW_MS = 6_000L
    }
}

/**
 * 判断切歌瞬间是否应当施加淡入起始低电平：
 * - 仅当用户开启了切歌淡入淡出（`crossfadeSeconds > 0`）、确实是从上一首真正切到另一首（非冷启动/恢复首曲）、
 *   且当前播放位置处于曲首淡入窗口内时才返回 `true`，彻底避免首首歌或断点续播被压到 `-22 dB`。
 */
internal fun shouldApplyInitialCrossfadeDuck(
    previousSongmid: String,
    targetSongmid: String,
    crossfadeSeconds: Int,
    currentPositionMs: Long,
): Boolean =
    crossfadeSeconds > 0 &&
        previousSongmid.isNotBlank() &&
        previousSongmid != targetSongmid &&
        currentPositionMs < crossfadeSeconds.coerceIn(1, 8) * 1000L

/**
 * 切歌平滑淡入淡出音量包络（纯函数，JVM 单测友好）：
 * - `fadeSeconds <= 0` 或曲目过短（`<= fadeMs * 2`）返回 `1f`；
 * - 曲首 `[0, fadeMs)` 与曲尾 `(durationMs - fadeMs, durationMs]` 使用柔和半正弦曲线平滑过渡，零爆音。
 */
internal fun computeCrossfadeGain(positionMs: Long, durationMs: Long, fadeSeconds: Int): Float {
    if (fadeSeconds <= 0 || durationMs <= 0L) return 1f
    val fadeMs = (fadeSeconds.coerceIn(1, 8) * 1000L)
    if (durationMs <= fadeMs * 2L + 2000L) return 1f
    val pos = positionMs.coerceIn(0L, durationMs)
    val ratio = when {
        pos < fadeMs -> pos.toFloat() / fadeMs.toFloat()
        pos > durationMs - fadeMs -> (durationMs - pos).toFloat() / fadeMs.toFloat()
        else -> 1f
    }.coerceIn(0f, 1f)
    if (ratio >= 1f) return 1f
    return kotlin.math.sin(ratio * (Math.PI / 2.0)).toFloat().coerceIn(0.06f, 1f)
}

/**
 * 将合作歌曲的拼接歌手名拆分为独立歌手列表（支持 `" / "`、`"/"`、`"、"`、`","`、`" & "`，去重保序）。
 */
internal fun splitArtistNames(raw: String): List<String> {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return emptyList()
    val parts = trimmed.split(" / ", "/", "、", " & ", " feat. ", " ft. ", " Feat. ", " FT. ")
        .flatMap { seg ->
            if (seg.contains("，")) seg.split("，") else listOf(seg)
        }
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val seen = LinkedHashSet<String>(parts.size)
    val out = ArrayList<String>(parts.size)
    for (p in parts) {
        if (seen.add(p.lowercase())) out += p
    }
    return out
}
