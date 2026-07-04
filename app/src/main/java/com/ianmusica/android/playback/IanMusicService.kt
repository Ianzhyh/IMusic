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
import com.ianmusica.android.MainActivity
import com.ianmusica.android.widget.WidgetState
import com.ianmusica.android.widget.WidgetSync
import dagger.hilt.android.AndroidEntryPoint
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

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var forwardingPlayer: IanMusicForwardingPlayer? = null

    companion object {
        const val ACTION_SLEEP_TIMER = "com.ianmusica.android.ACTION_SLEEP_TIMER"
        const val ACTION_TOGGLE_PLAY = "com.ianmusica.android.ACTION_TOGGLE_PLAY"
        const val ACTION_NEXT = "com.ianmusica.android.ACTION_NEXT"
        const val ACTION_PREV = "com.ianmusica.android.ACTION_PREV"
        private const val SEEK_INCREMENT_MS = 5000L
    }

    override fun onCreate() {
        super.onCreate()

        val dataSourceFactory = DefaultHttpDataSource.Factory()
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(mediaDownloadCache.cache)
            .setUpstreamDataSourceFactory(dataSourceFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val resolvingDataSourceFactory = ResolvingDataSource.Factory(cacheDataSourceFactory) { dataSpec ->
            val uriStr = dataSpec.uri.toString()
            if (streamResolver.isPlaceholderUri(uriStr)) {
                val songmid = streamResolver.extractSongmid(uriStr)
                val resolvedUrl = runBlocking {
                    withTimeout(10_000) {
                        streamResolver.resolve(songmid)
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
            .setCallback(MediaSessionCallback())
            .build()

        exoPlayer?.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                syncWidget()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                syncWidget()
            }
        })

        castPlayerManager.initialize(this, mediaSession!!, forwardingPlayer!!)
    }

    private fun syncWidget() {
        val player = exoPlayer ?: return
        val item = player.currentMediaItem
        val state = WidgetState(
            title = item?.mediaMetadata?.title?.toString() ?: "Not Playing",
            artist = item?.mediaMetadata?.artist?.toString() ?: "Melodix",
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
            stopSelf()
        }
    }

    override fun onDestroy() {
        castPlayerManager.release()
        mediaSession?.release()
        mediaSession = null
        exoPlayer?.release()
        exoPlayer = null
        forwardingPlayer = null
        super.onDestroy()
    }
}
