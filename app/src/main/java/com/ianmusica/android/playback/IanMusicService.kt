package com.ianmusica.android.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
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
import com.ianmusica.android.widget.WidgetState
import com.ianmusica.android.widget.WidgetSync
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
    @Inject lateinit var musicRepository: MusicRepository
    @Inject lateinit var qqAccountRepository: QQAccountRepository
    @Inject lateinit var vendorCoordinator: com.ianmusica.android.playback.vendor.VendorIslandCoordinator

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var forwardingPlayer: IanMusicForwardingPlayer? = null
    private var favoriteSongmids: Set<String> = emptySet()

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

        /** 播放通知渠道 id（与 App 品牌一致）。 */
        const val NOTIFICATION_CHANNEL_ID = "com.ianmusica.android.playback"
    }

    override fun onCreate() {
        super.onCreate()

        // 上游用 DefaultDataSource 而不是 DefaultHttpDataSource：
        // 它是后者的严格超集——http(s) 仍走 DefaultHttpDataSource，
        // 另外多了 file:// / content:// / asset:// 的支持，本地音乐才能播放。
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
        val dataSourceFactory = androidx.media3.datasource.DefaultDataSource.Factory(
            this,
            httpDataSourceFactory
        )
        // cache 为 null 时（缓存初始化失败）跳过 CacheDataSource，直接走上游，避免 NPE
        val upstreamFactory = mediaDownloadCache.cache?.let { cache ->
            CacheDataSource.Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory(dataSourceFactory)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } ?: dataSourceFactory

        val resolvingDataSourceFactory = ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
            val uriStr = dataSpec.uri.toString()
            if (streamResolver.isPlaceholderUri(uriStr)) {
                val songmid = streamResolver.extractSongmid(uriStr)
                val mediaMid = streamResolver.extractMediaMid(uriStr)
                val resolvedUrl = runBlocking {
                    withTimeout(10_000) {
                        streamResolver.resolve(songmid, mediaMid)
                    }
                } ?: throw java.io.IOException("无法解析流地址: $songmid")
                dataSpec.withUri(android.net.Uri.parse(resolvedUrl))
            } else {
                dataSpec
            }
        }

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink? {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(TeeAudioProcessor(visualizerProcessor)))
                    .build()
            }
        }

        exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(resolvingDataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true // 自动处理 Audio Focus
            )
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(SEEK_INCREMENT_MS)
            .setSeekForwardIncrementMs(SEEK_INCREMENT_MS)
            .build()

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
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                syncWidget()
                // 频谱平滑循环只在真正播放时跑（暂停 / 未播放时无人消费，纯浪费唤醒）
                visualizerProcessor.setActive(isPlaying)
                vendorCoordinator.onPlayStateChanged(isPlaying)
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
                }
            }
        })

        // 首次构建时 session 可能已就绪（不会再回调 onAudioSessionIdChanged）
        exoPlayer?.audioSessionId?.takeIf { it > 0 }?.let {
            audioEffectsController.attach(it)
        }

        castPlayerManager.initialize(this, mediaSession!!, forwardingPlayer!!)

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

        // 各厂商岛的统一推送循环（1 秒一帧，节流在 coordinator 内部按厂商区分）。
        // 原 4 秒 vivo 歌词循环已并入其中，vivo 卡片仍保持 4 秒最小间隔。
        vendorCoordinator.start()
    }

    private fun isCurrentTrackFavorite(): Boolean {
        val mediaId = exoPlayer?.currentMediaItem?.mediaId.orEmpty()
        return mediaId.isNotEmpty() && favoriteSongmids.contains(mediaId)
    }

    private fun updateSessionLikeButton() {
        val session = mediaSession ?: return
        val button = MediaSessionCallback.buildLikeButton(isCurrentTrackFavorite())
        session.setCustomLayout(ImmutableList.of(button))
        vendorCoordinator.onFavoriteChanged()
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
            stopSelf()
        }
    }

    override fun onDestroy() {
        // 先撤厂商通知再释放 session：adapter 清歌词要写 session extras
        vendorCoordinator.stop()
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
