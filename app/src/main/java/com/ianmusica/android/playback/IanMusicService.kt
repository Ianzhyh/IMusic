package com.ianmusica.android.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.HeartRating
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.collect.ImmutableList
import com.ianmusica.android.MainActivity
import com.ianmusica.android.R
import com.ianmusica.android.data.repository.MusicRepository
import com.ianmusica.android.data.repository.QQAccountRepository
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.playback.vendor.VendorCapability
import com.ianmusica.android.playback.vendor.VendorId
import com.ianmusica.android.widget.WidgetState
import com.ianmusica.android.widget.WidgetSync
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@UnstableApi
@AndroidEntryPoint
class IanMusicService : MediaSessionService() {

    @Inject lateinit var streamResolver: StreamResolver
    @Inject lateinit var visualizerProcessor: VisualizerProcessor
    @Inject lateinit var widgetSync: WidgetSync
    @Inject lateinit var mediaDownloadCache: MediaDownloadCache
    @Inject lateinit var castPlayerManager: CastPlayerManager
    @Inject lateinit var appPreferences: com.ianmusica.android.data.AppPreferences
    @Inject lateinit var audioEffectsController: AudioEffectsController
    @Inject lateinit var equalizerState: EqualizerState
    @Inject lateinit var musicRepository: MusicRepository
    @Inject lateinit var qqAccountRepository: QQAccountRepository
    @Inject lateinit var vendorCoordinator: com.ianmusica.android.playback.vendor.VendorIslandCoordinator
    @Inject lateinit var floatingLyricsManager: com.ianmusica.android.playback.floating.FloatingLyricsManager
    @Inject lateinit var nextTrackPreloader: NextTrackPreloader
    @Inject lateinit var encryptedLocalDataSourceFactory: javax.inject.Provider<EncryptedLocalDataSource>

    /** 仅 vivo / iQOO 机型开启 vivo 锁屏音乐卡片元数据替换，避免其他机型切歌白跑 2 次 replaceMediaItem 与重下封面。 */
    private val isVivoMusicCardDevice: Boolean by lazy {
        VendorId.VIVO_MUSIC_CARD in VendorCapability.detect(
            manufacturer = Build.MANUFACTURER,
            brand = Build.BRAND,
            sdkInt = Build.VERSION.SDK_INT,
        )
    }

    /** 音频流专用 OkHttpClient（复用 HTTP/2 连接池 + 自动跨协议重定向，不向第三方 CDN 透传 QQ Cookie）。 */
    private val audioOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var forwardingPlayer: IanMusicForwardingPlayer? = null
    private var favoriteSongmids: Set<String> = emptySet()
    private var floatingLyricsEnabled: Boolean = false

    /** 上一次写进当前条目元数据的「歌曲|红心|循环模式|封面」，用于避免替换条目后自我递归。 */
    private var vivoMetadataKey: String = ""

    /** 正在由卡片指令改播放模式时，跳过中途的元数据刷新。 */
    private var suppressVivoMetadataRefresh: Boolean = false

    /** vivo 卡片要能直接绘制的封面字节（网络地址它读不到）。 */
    private var vivoCoverMediaId: String = ""
    private var vivoCoverBytes: ByteArray? = null

    /** 服务生命周期内的协程作用域，用于观察「无缝播放」等播放器侧设置。 */
    private val serviceScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate
    )

    companion object {
        const val ACTION_SLEEP_TIMER = "com.ianmusica.android.ACTION_SLEEP_TIMER"
        const val ACTION_TOGGLE_PLAY = "com.ianmusica.android.ACTION_TOGGLE_PLAY"
        const val ACTION_NEXT = "com.ianmusica.android.ACTION_NEXT"
        const val ACTION_PREV = "com.ianmusica.android.ACTION_PREV"
        private const val SEEK_INCREMENT_MS = 5000L

        /** 本服务的日志标签（父类有一个同名私有常量，不能直接沿用）。 */
        private const val SERVICE_TAG = "IanMusicService"

        /** 播放通知渠道 id（与 App 品牌一致）。 */
        const val NOTIFICATION_CHANNEL_ID = "com.ianmusica.android.playback"

        /**
         * 缓存落盘分片大小。
         *
         * CacheDataSink 默认会把不足分片大小的数据先攒在内存里，
         * 高码率音频在 loader 被暂停时可能丢掉尚未落盘的部分。
         * 512KB 在「减少磁盘碎片」与「及时持久化」之间取平衡。
         */
        private const val CACHE_FRAGMENT_SIZE_BYTES = 512L * 1024L
        private const val AUDIO_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }

    /**
     * 按 URI 协议分流的数据源：
     * - 本地/已下载文件（`file://`、`content://`、`asset://`）直走 [localSource]，彻底绕过 `SimpleCache`，
     *   避免 2 倍磁盘写入与挤占在线音频缓存；
     * - 在线 HTTP(S) 流走 [onlineSource]（`CacheDataSource` + `OkHttpDataSource`）。
     */
    private class SchemeRoutingDataSource(
        private val localSource: DataSource,
        private val onlineSource: DataSource,
        private val encryptedSource: DataSource? = null,
    ) : DataSource {
        private var activeSource: DataSource? = null
        private var usingEncrypted = false
        override fun addTransferListener(transferListener: TransferListener) {
            localSource.addTransferListener(transferListener)
            onlineSource.addTransferListener(transferListener)
        }
        override fun open(dataSpec: DataSpec): Long {
            if (dataSpec.uri.scheme == "localcrypto") {
                val crypto = encryptedSource ?: throw java.io.IOException("encrypted local source unavailable")
                usingEncrypted = true; activeSource = crypto
                return crypto.open(dataSpec)
            }
            usingEncrypted = false
            val target = if (MediaUriResolver.isLocalUri(dataSpec.uri.toString())) localSource else onlineSource
            activeSource = target; return target.open(dataSpec)
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = activeSource?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
        override fun getUri(): Uri? = activeSource?.uri
        override fun getResponseHeaders(): Map<String, List<String>> = activeSource?.responseHeaders ?: emptyMap()
        override fun close() { val s = activeSource; activeSource = null; usingEncrypted = false; s?.close() }
    }

    override fun onCreate() {
        super.onCreate()

        // 在线音频走 OkHttpDataSource：复用 HTTP/2 连接池、原生支持 http↔https 跨协议重定向且不带 QQ Cookie
        val httpDataSourceFactory = OkHttpDataSource.Factory(audioOkHttpClient)
            .setUserAgent(AUDIO_USER_AGENT)
        val localDataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)

        // cache 为 null 时（缓存初始化失败）跳过 CacheDataSource，直接走上游，避免 NPE
        val onlineCacheFactory: DataSource.Factory = mediaDownloadCache.cache?.let { cache ->
            CacheDataSource.Factory()
                .setCache(cache)
                .setCacheWriteDataSinkFactory(
                    CacheDataSink.Factory()
                        .setCache(cache)
                        .setFragmentSize(CACHE_FRAGMENT_SIZE_BYTES)
                )
                .setUpstreamDataSourceFactory(httpDataSourceFactory)
                // 优先采用 ResolvingDataSource 注入的抗碰撞确定性键（song:<mid>:<quality>），
                // 杜绝第三方解析 URL 因 lastPathSegment 相同导致播放串歌。
                .setCacheKeyFactory { dataSpec ->
                    dataSpec.key?.takeIf { it.isNotBlank() }
                        ?: MediaDownloadCache.buildCacheKey("", dataSpec.uri.toString())
                }
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } ?: httpDataSourceFactory

        val routingFactory = DataSource.Factory {
            SchemeRoutingDataSource(
                localSource = localDataSourceFactory.createDataSource(),
                onlineSource = onlineCacheFactory.createDataSource(),
                encryptedSource = encryptedLocalDataSourceFactory.get(),
            )
        }

        val resolvingDataSourceFactory = ResolvingDataSource.Factory(routingFactory) { dataSpec ->
            val uriStr = dataSpec.uri.toString()
            if (streamResolver.isPlaceholderUri(uriStr)) {
                val songmid = streamResolver.extractSongmid(uriStr)
                val mediaMid = streamResolver.extractMediaMid(uriStr)
                val maxQualityOverride = streamResolver.extractMaxQualityOverride(uriStr)
                val resolvedUrl = runBlocking {
                    withTimeout(15_000) {
                        streamResolver.resolve(songmid, mediaMid, maxQualityOverride = maxQualityOverride)
                    }
                } ?: throw StreamResolutionUnavailableException(songmid)
                val builder = dataSpec.buildUpon().setUri(Uri.parse(resolvedUrl))
                if (!MediaUriResolver.isLocalUri(resolvedUrl)) {
                    builder.setKey(MediaDownloadCache.buildCacheKey(songmid, resolvedUrl))
                }
                builder.build()
            } else {
                dataSpec
            }
        }

        // 极速起播缓冲策略：600ms 起播、1.5s 恢复、15s 回退缓冲（-5s 快退或小幅拖动秒回零重拉）
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 50_000,
                /* bufferForPlaybackMs = */ 600,
                /* bufferForPlaybackAfterRebufferMs = */ 1_500,
            )
            .setBackBuffer(
                /* backBufferDurationMs = */ 15_000,
                /* retainBackBufferFromKeyframe = */ false,
            )
            .build()

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink? {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(
                        arrayOf(
                            // 均衡器放在频谱分析之前：视觉应当反映「用户实际听到的声音」，
                            // 而不是均衡前的原始信号。
                            TenBandEqualizerProcessor(equalizerState),
                            TeeAudioProcessor(visualizerProcessor),
                        ),
                    )
                    .build()
            }
        }

        exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(resolvingDataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true // 自动处理 Audio Focus
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(SEEK_INCREMENT_MS)
            .setSeekForwardIncrementMs(SEEK_INCREMENT_MS)
            .build()
            .apply {
                volume = com.ianmusica.android.data.AppPreferences.appVolumeToGain(
                    appPreferences.playerVolumeStateFlow.value,
                )
            }

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        forwardingPlayer = IanMusicForwardingPlayer(exoPlayer!!)

        mediaSession = MediaSession.Builder(this, forwardingPlayer!!)
            .setSessionActivity(pendingIntent)
            .setCallback(
                MediaSessionCallback(
                    isCurrentFavorite = { isCurrentTrackFavorite() },
                    onToggleLike = { toggleCurrentTrackLike() },
                    isFloatingLyricsEnabled = { floatingLyricsEnabled },
                    onToggleFloatingLyrics = { toggleFloatingLyricsFromMediaCard() },
                    onSetLiked = { liked -> setCurrentTrackLiked(liked) },
                    onLoopModeChange = { loopMode -> applyVivoLoopMode(loopMode) },
                )
            )
            .build()

        // 各厂商岛统一交给调度器：它每秒采一帧快照，按各家节流发布独立通知。
        // 媒体通知与它完全解耦，Media3 的默认 provider 保持不变。
        vendorCoordinator.attach(
            forwardingPlayer!!,
            mediaSession!!,
            favoriteProvider = { favoriteSongmids },
        )
        floatingLyricsManager.attach(forwardingPlayer!!)

        // 通知渠道与图标：默认 provider 用的是 Media3 自带的通用渠道名与图标，
        // 在系统通知栏里会显得跟 App 无关。这里改成自己的渠道 + 单色小图标。
        setMediaNotificationProvider(
            androidx.media3.session.DefaultMediaNotificationProvider(
                this,
                androidx.media3.session.DefaultMediaNotificationProvider.NotificationIdProvider {
                    androidx.media3.session.DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID
                },
                NOTIFICATION_CHANNEL_ID,
                R.string.notification_channel_playback
            ).apply {
                setSmallIcon(R.drawable.ic_notification)
            }
        )

        exoPlayer?.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                syncWidget()
                updateSessionLikeButton()
                vendorCoordinator.onTrackChanged()
                floatingLyricsManager.onTrackChanged()
                // 新歌元数据默认只有能力位，红心与循环模式要补上
                refreshVivoMusicCardMetadata()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                syncWidget()
                // 频谱平滑循环只在真正播放时跑（暂停 / 未播放时无人消费，纯浪费唤醒）
                visualizerProcessor.setActive(isPlaying)
                vendorCoordinator.onPlayStateChanged(isPlaying)
                floatingLyricsManager.onPlayStateChanged(isPlaying)
            }
            override fun onRepeatModeChanged(repeatMode: Int) {
                refreshVivoMusicCardMetadata()
            }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                refreshVivoMusicCardMetadata()
            }
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                // 音效必须绑定到实际播放的 audio session，session 变化时重建效果链
                audioEffectsController.attach(audioSessionId)
            }
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    vendorCoordinator.onSeeked()
                    floatingLyricsManager.onSeeked()
                }
            }
        })

        // 首次构建时 session 可能已就绪（不会再回调 onAudioSessionIdChanged）
        exoPlayer?.audioSessionId?.takeIf { it > 0 }?.let {
            audioEffectsController.attach(it)
        }

        // 把音效设置同步给十段均衡器（AudioProcessor 侧无锁读取快照）。
        // 放在 serviceScope 里持续收集：设置页改动后无需重启播放即可生效。
        serviceScope.launch {
            appPreferences.audioEffectsStateFlow.collect { settings ->
                equalizerState.update(settings)
            }
        }

        castPlayerManager.initialize(this, mediaSession!!, forwardingPlayer!!)

        // 同步应用内独立音量（仅作用于 ExoPlayer 音频链路，不改动系统媒体音量）
        serviceScope.launch {
            appPreferences.playerVolumeFlow.collect { fraction ->
                exoPlayer?.volume = com.ianmusica.android.data.AppPreferences.appVolumeToGain(fraction)
            }
        }

        // 「无缝播放」设置生效。
        // 注意：setPauseAtEndOfMediaItems 只存在于 ExoPlayer 接口上（Player / MediaController 都没有），
        // 因此必须在服务侧、对真实的播放器实例应用，客户端无法通过 MediaController 设置。
        // 关闭无缝播放 → 每首歌结尾插入停顿。
        serviceScope.launch {
            appPreferences.gaplessPlaybackFlow.collect { enabled ->
                exoPlayer?.setPauseAtEndOfMediaItems(!enabled)
            }
        }

        // 实时同步通知栏 / 媒体中心红心按钮（切歌或收藏集合变动时刷新图标）
        serviceScope.launch {
            musicRepository.favoriteSongsFlow.collect { favorites ->
                favoriteSongmids = favorites.map { it.songmid }.toSet()
                updateSessionLikeButton()
            }
        }

        // 实时同步系统媒体卡片右侧「词」按钮状态（开关桌面歌词即时响应）
        serviceScope.launch {
            appPreferences.floatingLyricsSettingsFlow.collect { settings ->
                if (floatingLyricsEnabled != settings.enabled) {
                    floatingLyricsEnabled = settings.enabled
                    updateSessionCustomLayout()
                }
            }
        }

        // 各厂商岛的统一推送循环（1 秒一帧，节流在 coordinator 内部按厂商区分）。
        // 原 4 秒 vivo 歌词循环已并入其中，vivo 卡片仍保持 4 秒最小间隔。
        vendorCoordinator.start()
    }

    private fun isCurrentTrackFavorite(): Boolean {
        val mediaId = exoPlayer?.currentMediaItem?.mediaId.orEmpty()
        return mediaId.isNotEmpty() && favoriteSongmids.contains(mediaId)
    }

    private fun updateSessionCustomLayout() {
        val session = mediaSession ?: return
        session.setCustomLayout(
            MediaSessionCallback.buildCustomLayout(
                isFavorite = isCurrentTrackFavorite(),
                floatingLyricsEnabled = floatingLyricsEnabled,
            ),
        )
    }

    private fun updateSessionLikeButton() {
        updateSessionCustomLayout()
        vendorCoordinator.onFavoriteChanged()
        refreshVivoMusicCardMetadata()
    }

    private fun toggleFloatingLyricsFromMediaCard() {
        val current = appPreferences.floatingLyricsSettingsStateFlow.value
        val nextEnabled = !current.enabled
        if (nextEnabled && !com.ianmusica.android.playback.floating.FloatingLyricsPermission.hasOverlayPermission(this)) {
            serviceScope.launch {
                appPreferences.saveFloatingLyricsSettings(current.copy(enabled = true, locked = false))
            }
            runCatching {
                android.widget.Toast.makeText(
                    this,
                    getString(R.string.floating_lyrics_permission_toast),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
            com.ianmusica.android.playback.floating.FloatingLyricsPermission.openOverlayPermissionSettings(this)
        } else {
            serviceScope.launch {
                appPreferences.saveFloatingLyricsSettings(
                    current.copy(
                        enabled = nextEnabled,
                        locked = if (!nextEnabled) false else current.locked,
                    ),
                )
            }
        }
    }

    /**
     * vivo 卡片只从**元数据**读红心状态与循环模式，而 Media3 没有单独改元数据的接口，
     * 只能替换当前条目；条目的播放地址（localConfiguration）完全不变，已实测播放不中断。
     *
     * 用「歌曲 + 红心 + 循环模式」做去重键：replaceMediaItem 会再触发一次
     * onMediaItemTransition，没有这个守卫就会无限替换下去。
     */
    private fun refreshVivoMusicCardMetadata() {
        if (!isVivoMusicCardDevice || suppressVivoMetadataRefresh) return
        val player = exoPlayer ?: return
        val item = player.currentMediaItem ?: return
        val liked = isCurrentTrackFavorite()
        val loopMode = VivoMusicCardProtocol.loopModeOf(
            repeatModeOne = player.repeatMode == Player.REPEAT_MODE_ONE,
            shuffleEnabled = player.shuffleModeEnabled,
        )
        val key = "${item.mediaId}|$liked|$loopMode|${vivoCoverBytes?.size ?: 0}"
        if (key == vivoMetadataKey) return
        vivoMetadataKey = key

        ensureVivoCover(item)
        val cover = vivoCoverBytes?.takeIf { vivoCoverMediaId == item.mediaId }
        val metadataBuilder = item.mediaMetadata.buildUpon()
            .setOverallRating(HeartRating(liked))
            .setExtras(VivoMusicCardProtocol.metadataExtras(loopMode))
        if (cover != null) {
            metadataBuilder.setArtworkData(cover, androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }
        val index = player.currentMediaItemIndex
        if (index !in 0 until player.mediaItemCount) return
        player.replaceMediaItem(
            index,
            item.buildUpon().setMediaMetadata(metadataBuilder.build()).build(),
        )
        Log.i(
            SERVICE_TAG,
            "vivo 卡片元数据已刷新: ${item.mediaId} liked=$liked loop=$loopMode cover=${cover?.size ?: 0}",
        )
    }

    /**
     * 卡片只能绘制元数据里的位图；我们的封面是网络地址，得先下载解码。
     * 下载完成后再触发一次元数据刷新，播放不受影响（只换元数据不换地址）。
     */
    private fun ensureVivoCover(item: androidx.media3.common.MediaItem) {
        val mediaId = item.mediaId
        if (mediaId == vivoCoverMediaId) return
        vivoCoverMediaId = mediaId
        vivoCoverBytes = null
        val url = item.mediaMetadata.artworkUri?.toString().orEmpty()
        if (url.isBlank()) return
        serviceScope.launch {
            val bytes = VivoMusicCardCoverLoader.load(url)
            if (mediaId != vivoCoverMediaId) return@launch
            if (bytes == null) {
                Log.w(SERVICE_TAG, "vivo 卡片封面加载失败: $url")
                return@launch
            }
            vivoCoverBytes = bytes
            vivoMetadataKey = ""
            refreshVivoMusicCardMetadata()
            Log.i(SERVICE_TAG, "vivo 卡片封面已就绪: $mediaId, ${bytes.size} 字节")
        }
    }

    /** 卡片红心是「目标状态」而不是切换，所以先比对再决定要不要翻转。 */
    private fun setCurrentTrackLiked(liked: Boolean) {
        if (isCurrentTrackFavorite() == liked) return
        toggleCurrentTrackLike()
    }

    private fun applyVivoLoopMode(loopMode: Int) {
        val player = exoPlayer ?: return
        // 两个模式分两步写，避免中途那一次触发多余的元数据替换
        suppressVivoMetadataRefresh = true
        try {
            when (loopMode) {
                VivoMusicCardProtocol.LOOP_MODE_SINGLE -> {
                    player.shuffleModeEnabled = false
                    player.repeatMode = Player.REPEAT_MODE_ONE
                }
                VivoMusicCardProtocol.LOOP_MODE_RANDOM -> {
                    player.repeatMode = Player.REPEAT_MODE_ALL
                    player.shuffleModeEnabled = true
                }
                VivoMusicCardProtocol.LOOP_MODE_LIST -> {
                    player.shuffleModeEnabled = false
                    player.repeatMode = Player.REPEAT_MODE_ALL
                }
                else -> return
            }
        } finally {
            suppressVivoMetadataRefresh = false
        }
        refreshVivoMusicCardMetadata()
    }

    private fun toggleCurrentTrackLike() {
        val item = exoPlayer?.currentMediaItem ?: return
        val songmid = item.mediaId
        if (songmid.isBlank()) return
        val meta = item.mediaMetadata
        val playlistItem = PlaylistItem(
            songmid = songmid,
            title = meta.title?.toString().orEmpty(),
            artist = meta.artist?.toString().orEmpty(),
            albumUrl = meta.artworkUri?.toString().orEmpty(),
        )
        serviceScope.launch {
            val liked = musicRepository.toggleFavoriteSong(playlistItem)
            qqAccountRepository.pushLikeChangeToCloud(songmid, liked)
        }
    }

    private fun syncWidget() {
        val player = exoPlayer ?: return
        val item = player.currentMediaItem
        val state = WidgetState(
            title = item?.mediaMetadata?.title?.toString() ?: "Not Playing",
            artist = item?.mediaMetadata?.artist?.toString() ?: "IMusic",
            isPlaying = player.isPlaying
        )
        val coverUrl = item?.mediaMetadata?.artworkUri?.toString()
        widgetSync.sync(state, coverUrl)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action != null) {
            when (action) {
                ACTION_TOGGLE_PLAY -> {
                    val player = mediaSession?.player
                    if (player?.isPlaying == true) {
                        player.pause()
                    } else {
                        player?.play()
                    }
                }
                ACTION_NEXT -> {
                    mediaSession?.player?.seekToNext()
                }
                ACTION_PREV -> {
                    mediaSession?.player?.seekToPrevious()
                }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0 || player.playbackState == Player.STATE_ENDED) {
            vendorCoordinator.stop()
            floatingLyricsManager.detach()
            stopSelf()
        }
    }

    override fun onDestroy() {
        // 先撤厂商通知再释放 session：adapter 清歌词要写 session extras
        visualizerProcessor.setActive(false)
        nextTrackPreloader.cancel()
        vendorCoordinator.stop()
        floatingLyricsManager.detach()
        serviceScope.cancel()
        audioEffectsController.release()
        castPlayerManager.release()
        mediaSession?.release()
        mediaSession = null
        exoPlayer?.release()
        exoPlayer = null
        forwardingPlayer = null
        super.onDestroy()
    }
}
