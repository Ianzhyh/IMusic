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
class MusicPlayerViewModel @Inject constructor(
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

    private val _uiState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    val currentPositionMs: StateFlow<Long> = positionTracker.positionFlow

    private val _favoriteSongmidSet = MutableStateFlow<Set<String>>(emptySet())
    val favoriteSongmidSet: StateFlow<Set<String>> = _favoriteSongmidSet.asStateFlow()

    // Expose AppPreferences flows for UI consumption
    val showTranslationFlow = appPreferences.showTranslationFlow
    val audioQualityFlow = appPreferences.audioQualityFlow

    /**
     * 当前歌曲实际支持的音质档位。
     *
     * 上游对不同歌曲开放的音质逐曲不同（老歌常常只有 128k，数字专辑才有臻品母带）。
     * 未取过流时返回 null 表示「信息未知」，UI 应显示全部可选档位而不是空列表。
     */
    fun availableQualitiesFor(songmid: String): List<com.ianmusica.android.domain.AudioQuality>? =
        streamUrlCacheRepository.getAvailableQualities(songmid)

    /** 可用音质更新的实时流，供音质菜单就地刷新。 */
    val availableQualityUpdates = streamUrlCacheRepository.availableQualityUpdates

    /** 睡眠定时「播完整首歌再停止播放」的武装状态，供 UI 回显。 */
    val playUntilEndFlow: StateFlow<Boolean> = sleepTimerManager.playUntilEndFlow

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
    private var lyricsLoadJob: Job? = null
    private var activeLyricsSongmid: String = ""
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
        if (songmid.isBlank()) return
        if (songmid == insightSongmid && _songInsight.value != null) return
        insightSongmid = songmid
        insightJob?.cancel()
        insightJob = viewModelScope.launch {
            _songInsight.value = null
            val insight = try {
                songInsightRepository.getInsight(songmid)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MusicPlayerViewModel", "loadSongInsight 失败: $songmid", e)
                null
            }
            if (insightSongmid == songmid) _songInsight.value = insight
        }
    }

    // ---- 自动电台 / 相似歌曲无限续播 ----

    /** 自动电台开关（默认开启，持久化）。 */
    val radioModeFlow: StateFlow<Boolean> = appPreferences.radioModeStateFlow

    /** 电台最近选过的歌，避免连续重复（窗口扩大至 50 首）。 */
    private val recentRadioPicks = ArrayDeque<String>()
    @Volatile
    private var radioContinueInFlight = false
    private var radioContinueJob: Job? = null
    private var lastRadioFailureKey: String? = null
    private var lastRadioFailureAtMs: Long = 0L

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

    /** 调节应用内独立音量：拖动过程零落盘直推 ExoPlayer 增益，松手或点击时持久化。 */
    fun setAppVolume(fraction: Float, persist: Boolean = true) {
        val clamped = fraction.coerceIn(0f, 1f)
        isAdjustingAppVolume = !persist
        _appVolume.value = clamped
        mediaController?.volume = AppPreferences.appVolumeToGain(clamped)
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
        val result = dynamicCoverProtocol.resolveCoverWithDiagnostic(
            songMid = songMid,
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

    private fun loadMultiStyleTranslationsFor(songmid: String) {
        multiStyleJob?.cancel()
        if (songmid.isBlank() || LocalTrackIds.isLocalTrackId(songmid)) return
        multiStyleJob = viewModelScope.launch {
            var songId = qqMusicJsonParser.getCachedSongId(songmid)
            if (songId == null || songId <= 0) {
                delay(600L)
                songId = qqMusicJsonParser.getCachedSongId(songmid)
            }
            if (songId == null || songId <= 0) return@launch
            val styles = try {
                lyricEnhanceRepository.getMultiStyleTranslations(songId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }.filter { it.lyricText.isNotBlank() }
            if (styles.isNotEmpty() && _uiState.value.currentSongmid == songmid) {
                _uiState.update { it.copy(availableTranslationStyles = styles) }
            }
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
    /** 当前曲目原始解析出的歌词基准（含官方默认翻译），切换回默认翻译时零网络瞬间恢复。 */
    private var baseLyrics: List<com.ianmusica.android.domain.LyricLine> = emptyList()

    private var mediaController: MediaController? = null

    init {
        // 健康判定：仅在存在未清零失败记录时才采样推进进度，正常健康播放期 0 分配 / 0 额外开销。
        // 用 elapsedRealtime 而不是 System.currentTimeMillis（后者会被系统时间调整影响）。
        viewModelScope.launch {
            var lastCheckedAtMs = 0L
            currentPositionMs.collect { position ->
                if (failureTracker.consecutiveFailures == 0) return@collect
                val nowMs = android.os.SystemClock.elapsedRealtime()
                if (nowMs - lastCheckedAtMs < 250L) return@collect
                lastCheckedAtMs = nowMs
                val state = _uiState.value
                if (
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
                    mediaController?.volume = AppPreferences.appVolumeToGain(clamped)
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
        sleepTimerManager.restore {
            mediaController?.pause()
            AppToastManager.show("睡眠定时结束，已暂停播放")
        }

        viewModelScope.launch {
            streamUrlCacheRepository.qualityUpdates.collect { (songmid, quality) ->
                if (songmid.isNotEmpty() && songmid == _uiState.value.currentSongmid) {
                    _uiState.update { it.copy(audioQualityLabel = quality.label) }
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

                    val livePrefKey = runCatching { appPreferences.audioQualityStateFlow.value }
                        .getOrNull()
                        .orEmpty()
                        .ifBlank {
                            runCatching { audioQualityFlow.first() }.getOrDefault("high")
                        }
                    val preferred = AudioQuality.fromPrefKey(livePrefKey)
                    val supported = runCatching {
                        streamUrlCacheRepository.getAvailableQualities(songmid)
                    }.getOrNull()
                    val label = if (supported.isNullOrEmpty()) {
                        preferred.label
                    } else {
                        runCatching {
                            SongQualityAvailability.clampToAvailable(preferred, supported).label
                        }.getOrDefault(preferred.label)
                    }
                    _uiState.update { it.copy(audioQualityLabel = label) }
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
                controller.volume = AppPreferences.appVolumeToGain(_appVolume.value)
                controller.addListener(playerListener)
                if (controller.isPlaying) {
                    positionTracker.start(controller)
                }
                // 排队中的播放请求在连上之后立刻执行
                pendingConnectAction?.invoke()
                pendingConnectAction = null
            },
            onPlaylistRestored = { queueManager.setPlaylist(it) },
            onPositionRestored = { positionTracker.setPosition(it) },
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
            if (isPlaying) {
                mediaController?.let { positionTracker.start(it) }
                // 听歌流水上报：恢复播放时重新起段（暂停时长不计入）
                playDurationTracker.resume()
            } else {
                positionTracker.stop()
                positionTracker.setPosition(mediaController?.currentPosition?.coerceAtLeast(0) ?: currentPositionMs.value)
                // 暂停时结算当前段，停止计时，并立即刷盘保存断点
                playDurationTracker.pause()
                savePlaybackStateNow()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // 切歌：先上报上一首的收听时长，再为新曲目起段
            playDurationTracker.finish()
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
            // 必须先同步刷新 UI 的 currentSongmid / 标题，再启动歌词加载，
            // 防止命中桌面歌词预热的 L1 缓存时因 currentSongmid 仍是上一首而把歌词丢弃并卡死在 lyricsLoading=true。
            updateState()
            if (currentItem != null) {
                qualityFallbackFloorBySongmid.keys.retainAll(setOf(currentItem.songmid))
                recordTrackPlayOnce(currentItem)
            }
            loadLyricsFor(targetSongmid, forceReload = false)
            // Prefetch next song's lyrics into Room cache & preload next stream/head bytes
            prefetchNextLyrics()
            scheduleNextTrackPreload()
            // 接近队列末尾时后台静默预加载下一批相似歌曲，实现 0ms 无缝电台续播
            maybePrefetchRadioAhead()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _uiState.update { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING) }
            if (playbackState == Player.STATE_READY) {
                val duration = mediaController?.duration ?: 0L
                if (duration > 0L) {
                    playDurationTracker.updateAudioTime(duration)
                }
                // 注意：这里**不再**直接 resetSkipCounter()。
                // 恢复健康交由 failureTracker 判定：同一首歌真的连续播够时长才算。
                updateState()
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
                maybeRadioContinue(silent = true)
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
        // 先让健康判定记账：连续失败达上限时直接停止，不再继续跳歌。
        val exhausted = failureTracker.recordFailure()
        when (val action = errorHandler.handle(error, hasMore)) {
            is PlaybackErrorHandler.Action.Retry -> {
                if (exhausted) {
                    _uiState.update { it.copy(playbackError = "多次重试播放失败，已停止") }
                    mediaController?.stop()
                    errorHandler.resetSkipCounter()
                    failureTracker.reset()
                } else {
                    _uiState.update { it.copy(playbackError = action.message) }
                    retryDelayJob?.cancel()
                    retryDelayJob = viewModelScope.launch {
                        delay(action.delayMs)
                        reloadCurrentTrack(bypassCache = true, isInternalRecovery = true)
                    }
                }
            }
            is PlaybackErrorHandler.Action.SkipToNext -> {
                if (exhausted) {
                    _uiState.update { it.copy(playbackError = "连续多首歌曲无法播放，已停止") }
                    mediaController?.stop()
                    errorHandler.resetSkipCounter()
                    failureTracker.reset()
                } else {
                    _uiState.update { it.copy(playbackError = action.message) }
                    if (action.hasMore) {
                        internalErrorRecoveryInFlight = true
                        mediaController?.seekToNextMediaItem()
                    }
                }
            }
            is PlaybackErrorHandler.Action.Stop -> {
                _uiState.update { it.copy(playbackError = action.message) }
                mediaController?.stop()
                errorHandler.resetSkipCounter()
                failureTracker.reset()
            }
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
                val placeholderUri = currentPlaylistItem?.let { MediaUriResolver.playbackUriFor(it) }
                    ?: PlaybackConstants.buildPlaceholderUri(songmid, mediaMid)
                val newItem = currentItem.buildUpon()
                    .setUri(android.net.Uri.parse(placeholderUri))
                    .build()
                internalErrorRecoveryInFlight = true
                player.replaceMediaItem(player.currentMediaItemIndex, newItem)
                player.prepare()
                if (resumePositionMs > 0L) player.seekTo(resumePositionMs)
                player.playWhenReady = true
                _uiState.update {
                    it.copy(
                        playbackError = null,
                        audioQualityLabel = resolvedQuality.label,
                    )
                }
                AppToastManager.show("当前音质不可用，已自动切换为 ${resolvedQuality.label}")
            } else {
                // 所有可降级音质均无可用流地址时，回退常规错误恢复（重试 / 跳下一首 / 停止）
                dispatchPlaybackErrorAction(originalError, hasMore)
            }
        }
    }

    private fun updateState() {
        val player = mediaController ?: return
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
                    ?: streamUrlCacheRepository.getActualQuality(songmid)?.label
                    ?: "本地"
            else -> streamUrlCacheRepository.getActualQuality(songmid)?.label
        }
        _uiState.update { state ->
            val nextQualityLabel = resolvedQualityLabel ?: if (songmid == state.currentSongmid) {
                state.audioQualityLabel
            } else {
                ""
            }
            state.copy(
                isPlaying = player.isPlaying,
                durationMs = player.duration.coerceAtLeast(0),
                currentTitle = title,
                currentArtist = artist,
                currentArtistId = artistId,
                currentAlbumId = albumId,
                currentAlbumName = albumName,
                currentAlbumUrl = albumUrl,
                currentSongmid = songmid,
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
            player.pause()
        } else {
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
        val pos = player.currentPosition.coerceAtLeast(0L)
        val currentIndex = player.currentMediaItemIndex
        val currentItem = player.currentMediaItem ?: return
        val songmid = currentItem.mediaId
        val playlistItem = queueManager.playlist.value.getOrNull(currentIndex)
        if (songmid.isBlank() ||
            LocalTrackIds.isLocalTrackId(songmid) ||
            MediaUriResolver.isLocalUri(playlistItem?.streamUrl.orEmpty())
        ) {
            return
        }
        val mediaMid = playlistItem?.mediaMid
        if (!isInternalRecovery) {
            qualityFallbackFloorBySongmid.remove(songmid)
        }

        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            if (bypassCache) {
                mediaDownloadCache.evictBySongmid(songmid)
                streamUrlCacheRepository.invalidateCache(songmid)
            }
            val url = streamUrlCacheRepository.getStreamUrl(
                songmid = songmid,
                mediaMid = mediaMid,
                maxQualityOverride = maxQualityOverride,
                bypassCache = bypassCache,
                cacheUnderPreferredKey = maxQualityOverride != null,
            ) ?: return@launch

            val activePlayer = mediaController ?: return@launch
            val activeItem = activePlayer.currentMediaItem ?: return@launch
            if (activeItem.mediaId != songmid) return@launch

            val placeholderUri = playlistItem?.let { MediaUriResolver.playbackUriFor(it) }
                ?: PlaybackConstants.buildPlaceholderUri(songmid, mediaMid)
            val newItem = activeItem.buildUpon()
                .setUri(android.net.Uri.parse(placeholderUri))
                .build()
            internalErrorRecoveryInFlight = isInternalRecovery
            activePlayer.replaceMediaItem(activePlayer.currentMediaItemIndex, newItem)
            activePlayer.prepare()
            activePlayer.seekTo(pos)
            activePlayer.playWhenReady = true
            updateState()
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
            val url = streamUrlCacheRepository.getStreamUrl(songmid, mediaMid) ?: run {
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
        if (songmid.isBlank() || LocalTrackIds.isLocalTrackId(songmid)) {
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
                )
            }
            return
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
            if (!cancelled && gen == lyricsLoadGeneration && activeLyricsSongmid == songmid && loaded.isNotEmpty()) {
                loadMultiStyleTranslationsFor(songmid)
            }
        }
    }

    fun playWithError(title: String, artist: String, albumUrl: String, error: String) {
        val player = mediaController ?: return
        player.stop()
        _uiState.update {
            it.copy(
                currentTitle = title,
                currentArtist = artist,
                currentAlbumUrl = albumUrl,
                playbackError = error,
                isBuffering = false,
            )
        }
    }

    fun playSongs(songs: List<Song>, startIndex: Int = 0) {
        playPlaylist(songs.map { it.toPlaylistItem() }, startIndex)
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
            val mediaItems = playableItems.map { item ->
                val metadata = androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(item.title)
                    .setArtist(item.artist)
                    .setArtworkUri(android.net.Uri.parse(item.albumUrl))
                    .setExtras(VivoMusicCardProtocol.metadataExtras())
                    .build()
                MediaItem.Builder()
                    .setMediaId(item.songmid)
                    // 已下载曲目直指本地文件，在线曲目走占位 URI + 15 分钟 TTL 缓存
                    .setUri(MediaUriResolver.playbackUriFor(item))
                    .setMediaMetadata(metadata)
                    .build()
            }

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
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            player.play()
        } else if (radioModeFlow.value) {
            maybeRadioContinue(silent = true)
        }
    }

    fun skipToPrevious() {
        val player = mediaController ?: return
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
        queueManager.playFromPlaylist(player, index)
    }

    fun removeFromPlaylist(index: Int) {
        val player = mediaController ?: return
        queueManager.removeFromPlaylist(player, index)
        updateState()
        scheduleNextTrackPreload()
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

    /** 下载指定歌曲到本地离线曲库。 */
    fun downloadSong(song: com.ianmusica.android.domain.Song) {
        if (song.id.isBlank()) return
        if (songDownloadManager.isDownloading(song.id)) {
            AppToastManager.show("该歌曲正在下载中")
            return
        }
        songDownloadManager.download(song)
    }

    /**
     * 清空播放队列（对齐桌面端 QueuePanel 的「清空」按钮）。
     * 清空后停止播放并复位当前曲目信息。
     */
    fun clearQueue() {
        val player = mediaController ?: return
        cancelRadioPrefetch()
        nextTrackPreloader.cancel()
        playSongJob?.cancel()
        reloadJob?.cancel()
        retryDelayJob?.cancel()
        qualityFallbackJob?.cancel()
        lyricsLoadJob?.cancel()
        activeLyricsSongmid = ""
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
                currentIndex = 0,
                playlist = emptyList(),
                lyrics = emptyList(),
                lyricsLoading = false,
                playbackError = null,
                audioQualityLabel = ""
            )
        }
        AppToastManager.show("已清空播放列表")
    }

    fun setSleepTimer(minutes: Int) {
        if (minutes <= 0) {
            sleepTimerManager.cancel()
            AppToastManager.show("已取消睡眠定时")
            return
        }
        sleepTimerManager.set(minutes) {
            mediaController?.pause()
            AppToastManager.show("睡眠定时结束，已暂停播放")
        }
        AppToastManager.show("将在 ${minutes} 分钟后暂停播放")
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

    fun toggleRadioMode() {
        val next = !radioModeFlow.value
        setRadioMode(next)
        AppToastManager.show(if (next) "已开启自动电台" else "已关闭自动电台")
    }
    // ---- 离线下载 ----

    /** 下载当前播放曲目。 */
    fun downloadCurrentTrack() {
        val current = _uiState.value
        if (current.currentSongmid.isEmpty()) return
        if (songDownloadManager.isDownloading(current.currentSongmid)) {
            AppToastManager.show("该歌曲正在下载中")
            return
        }
        val activeIndex = mediaController?.currentMediaItemIndex ?: current.currentIndex
        val activeItem = queueManager.playlist.value.getOrNull(activeIndex)
            ?.takeIf { it.songmid == current.currentSongmid }
        songDownloadManager.download(
            com.ianmusica.android.domain.Song(
                id = current.currentSongmid,
                title = current.currentTitle,
                artist = current.currentArtist,
                albumUrl = current.currentAlbumUrl,
                mediaMid = activeItem?.mediaMid.orEmpty(),
                artistId = activeItem?.artistId ?: current.currentArtistId,
                albumId = activeItem?.albumId ?: current.currentAlbumId,
                albumName = activeItem?.albumName ?: current.currentAlbumName,
            )
        )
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
        radioContinueJob?.cancel()
        radioContinueJob = null
        radioContinueInFlight = false
        _uiState.update { if (it.isRadioPrefetching) it.copy(isRadioPrefetching = false) else it }
    }

    /**
     * 后台静默预加载自动电台曲目：
     * 当队列剩余 <= [RADIO_PREFETCH_THRESHOLD] 首（倒数第 1–2 首）、且未开启单曲/列表循环与「播完本曲停止」时，
     * 提前在后台按 4 级推荐瀑布流追加 [RADIO_PREFETCH_BATCH_SIZE] 首去重相似歌曲，实现 0ms 无缝续播并让「待播清单」提前可见。
     */
    internal fun maybePrefetchRadioAhead(forceEnabled: Boolean = false) {
        if ((!forceEnabled && !radioModeFlow.value) || radioContinueInFlight) return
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
        ) {
            return
        }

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
        _uiState.update { it.copy(isRadioPrefetching = true) }
        var launchedJob: Job? = null
        launchedJob = viewModelScope.launch {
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
                // 追加前二次校验：用户期间未关电台、未切循环、未清空队列或换新队列
                val activePlaylist = queueManager.playlist.value
                val activeIndex = controller.currentMediaItemIndex
                val activeCurrent = activePlaylist.getOrNull(activeIndex)
                if ((!forceEnabled && !radioModeFlow.value) ||
                    controller.repeatMode != Player.REPEAT_MODE_OFF ||
                    sleepTimerManager.isPlayUntilEndArmed() ||
                    activeCurrent?.songmid != anchorSongmid
                ) {
                    return@launch
                }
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
            } finally {
                if (radioContinueJob === launchedJob) {
                    radioContinueInFlight = false
                    _uiState.update { if (it.isRadioPrefetching) it.copy(isRadioPrefetching = false) else it }
                }
            }
        }
        radioContinueJob = launchedJob
    }

    /**
     * 队列播完兜底或手动切到最后一首的下一首时即时续播：
     * 按 4 级瀑布流（相似歌曲 -> 猜你喜欢 FM -> 同歌手曲库 -> 私人雷达）拉取首批相似歌曲并立即切入第一首，
     * 同时把同批其余曲目追加在后面供后续无缝播放。
     */
    internal fun maybeRadioContinue(silent: Boolean = true) {
        if (!radioModeFlow.value || radioContinueInFlight) return
        val controller = mediaController ?: return
        if (controller.repeatMode != Player.REPEAT_MODE_OFF) return
        if (sleepTimerManager.isPlayUntilEndArmed()) return
        val playlist = queueManager.playlist.value
        val currentIndex = controller.currentMediaItemIndex
        val current = playlist.getOrNull(currentIndex) ?: return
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
        _uiState.update { it.copy(isRadioPrefetching = true) }

        var launchedJob: Job? = null
        launchedJob = viewModelScope.launch {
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
                    if (!silent) AppToastManager.show("没有找到可续播的相似歌曲")
                    return@launch
                }
                // 追加前二次校验：用户期间未关电台、未切循环、未清空队列或已手动切到新歌
                val activePlaylist = queueManager.playlist.value
                val activeIndex = controller.currentMediaItemIndex
                val activeCurrent = activePlaylist.getOrNull(activeIndex)
                if (!radioModeFlow.value ||
                    controller.repeatMode != Player.REPEAT_MODE_OFF ||
                    sleepTimerManager.isPlayUntilEndArmed() ||
                    activeCurrent?.songmid != anchorSongmid
                ) {
                    return@launch
                }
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
                    _uiState.update { if (it.isRadioPrefetching) it.copy(isRadioPrefetching = false) else it }
                }
            }
        }
        radioContinueJob = launchedJob
    }

    /**
     * 4 级防枯竭电台推荐瀑布流：
     * 1) `GetSimilarSongs`（基于种子单曲的真实相似曲目）
     * 2) `MbTrackRadioSvr`（真实猜你喜欢私人漫游 FM）
     * 3) 同歌手热门曲库 / 歌手搜索
     * 4) `GetRadarSong`（私人雷达精选兜底）
     */
    private suspend fun fetchRadioRecommendations(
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
    }
}
