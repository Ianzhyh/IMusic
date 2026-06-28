package com.example.ianmusic.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.ianmusic.MainActivity
import com.example.ianmusic.R
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.io.File
import androidx.glance.appwidget.updateAll
import androidx.glance.appwidget.state.updateAppWidgetState
import com.example.ianmusic.widget.MusicWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import java.io.FileOutputStream

import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import com.google.android.gms.cast.framework.CastContext
import androidx.media3.common.MediaItem

import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import com.example.ianmusic.network.RetrofitClient

@AndroidEntryPoint
class IanMusicService : MediaSessionService() {

    @Inject lateinit var retrofitClient: RetrofitClient

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var castPlayer: CastPlayer? = null
    private var forwardingPlayer: ForwardingPlayer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    companion object {
        @Volatile
        private var downloadCache: SimpleCache? = null

        @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
        fun getCache(context: android.content.Context): SimpleCache {
            return downloadCache ?: synchronized(this) {
                downloadCache ?: run {
                    val cacheDir = File(context.cacheDir, "media")
                    val databaseProvider = StandaloneDatabaseProvider(context)
                    val cache = SimpleCache(cacheDir, LeastRecentlyUsedCacheEvictor(1024L * 1024L * 200L), databaseProvider) // 200MB cache
                    downloadCache = cache
                    cache
                }
            }
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val cache = getCache(this)
        val dataSourceFactory = DefaultHttpDataSource.Factory()
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(dataSourceFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(cacheDataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true // 自动处理 Audio Focus
            )
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(5000)    // 快退 5 秒
            .setSeekForwardIncrementMs(5000) // 快进 5 秒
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

        forwardingPlayer = object : ForwardingPlayer(exoPlayer!!) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()
            }

            override fun hasNextMediaItem(): Boolean {
                // 单曲循环时始终返回true；有多首歌曲时返回true；否则委托给基类
                return mediaItemCount > 0
            }
            override fun hasPreviousMediaItem(): Boolean {
                return mediaItemCount > 0
            }

            override fun seekToNextMediaItem() {
                if (super.hasNextMediaItem()) {
                    super.seekToNextMediaItem()
                } else {
                    super.seekTo(0)
                }
            }

            override fun seekToPreviousMediaItem() {
                if (super.hasPreviousMediaItem()) {
                    super.seekToPreviousMediaItem()
                } else {
                    super.seekTo(0)
                }
            }
        }

        mediaSession = MediaSession.Builder(this, forwardingPlayer!!)
            .setSessionActivity(pendingIntent)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo
                ): MediaSession.ConnectionResult {
                    val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                        .add(SessionCommand("refresh", Bundle.EMPTY))
                        .add(SessionCommand("like", Bundle.EMPTY))
                        .build()
                    val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                        .add(Player.COMMAND_SEEK_TO_NEXT)
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                        .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                        .build()

                    @Suppress("DEPRECATION")
                    val likeButton = CommandButton.Builder()
                        .setDisplayName("Like")
                        .setIconResId(R.drawable.ic_favorite_border)
                        .setSessionCommand(SessionCommand("like", Bundle.EMPTY))
                        .build()

                    session.setCustomLayout(controller, ImmutableList.of(likeButton))

                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(sessionCommands)
                        .setAvailablePlayerCommands(playerCommands)
                        .build()
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle
                ): ListenableFuture<SessionResult> {
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }

                override fun onAddMediaItems(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<androidx.media3.common.MediaItem>
                ): ListenableFuture<MutableList<androidx.media3.common.MediaItem>> {
                    // Return the media items as-is since they already have URIs set
                    return Futures.immediateFuture(mediaItems)
                }
            })
            .build()

        exoPlayer?.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                updateWidgetState()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateWidgetState()
            }
        })

        // 仅在有 Google Play Services 的设备上初始化 Cast
        val isGmsAvailable = try {
            com.google.android.gms.common.GoogleApiAvailability.getInstance()
                .isGooglePlayServicesAvailable(this) == com.google.android.gms.common.ConnectionResult.SUCCESS
        } catch (e: Exception) {
            false
        }

        if (isGmsAvailable) {
            try {
                val castContext = CastContext.getSharedInstance(this)
                castPlayer = CastPlayer(castContext)
                castPlayer?.setSessionAvailabilityListener(object : SessionAvailabilityListener {
                    override fun onCastSessionAvailable() {
                        val currentPlayer = mediaSession?.player
                        if (currentPlayer != castPlayer) {
                            val item = currentPlayer?.currentMediaItem
                            val pos = currentPlayer?.currentPosition ?: 0
                            val playWhenReady = currentPlayer?.playWhenReady ?: false
                            
                            if (item != null) {
                                serviceScope.launch {
                                    val uriStr = item.localConfiguration?.uri?.toString() ?: ""
                                    val finalItem = if (uriStr.startsWith("ianmusic://songmid/")) {
                                        val songmid = uriStr.substringAfterLast("/").substringBefore("?")
                                        val streamUrl = retrofitClient.getStreamUrl(songmid)
                                        if (streamUrl != null) {
                                            item.buildUpon().setUri(streamUrl).build()
                                        } else item
                                    } else item

                                    castPlayer?.setMediaItem(finalItem)
                                    castPlayer?.seekTo(pos)
                                    castPlayer?.playWhenReady = playWhenReady
                                    castPlayer?.prepare()

                                    currentPlayer.pause()
                                    mediaSession?.player = castPlayer!!
                                }
                            } else {
                                currentPlayer?.pause()
                                mediaSession?.player = castPlayer!!
                            }
                        }
                    }

                    override fun onCastSessionUnavailable() {
                        if (mediaSession?.player == castPlayer && forwardingPlayer != null) {
                            val pos = castPlayer?.currentPosition ?: 0
                            val playWhenReady = castPlayer?.playWhenReady ?: false
                            mediaSession?.player = forwardingPlayer!!
                            forwardingPlayer?.seekTo(pos)
                            forwardingPlayer?.playWhenReady = playWhenReady
                            castPlayer?.stop()
                        }
                    }
                })
            } catch (e: Exception) {
                android.util.Log.w("IanMusicService", "Cast init failed (no GMS?)", e)
            }
        }
    }

    private fun updateWidgetState() {
        val player = exoPlayer ?: return
        val currentItem = player.currentMediaItem
        val title = currentItem?.mediaMetadata?.title?.toString() ?: "Not Playing"
        val artist = currentItem?.mediaMetadata?.artist?.toString() ?: "Melodix"
        val isPlaying = player.isPlaying
        val artUri = currentItem?.mediaMetadata?.artworkUri?.toString()

        serviceScope.launch(Dispatchers.IO) {
            var localArtPath: String? = null
            if (artUri != null) {
                try {
                    val request = ImageRequest.Builder(this@IanMusicService)
                        .data(artUri)
                        .size(300)
                        .build()
                    val result = this@IanMusicService.imageLoader.execute(request)
                    if (result is SuccessResult) {
                        val drawable = result.drawable
                        val bitmap = if (drawable is android.graphics.drawable.BitmapDrawable) {
                            drawable.bitmap
                        } else {
                            null
                        }
                        if (bitmap != null) {
                            val cacheFile = File(cacheDir, "widget_art_cache.png")
                            FileOutputStream(cacheFile).use { out ->
                                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                            }
                            localArtPath = cacheFile.absolutePath
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            launch(Dispatchers.Main) {
                androidx.glance.appwidget.GlanceAppWidgetManager(this@IanMusicService).getGlanceIds(MusicWidget::class.java).forEach { glanceId ->
                    updateAppWidgetState(this@IanMusicService, glanceId) { prefs ->
                        prefs[MusicWidget.titleKey] = title
                        prefs[MusicWidget.artistKey] = artist
                        prefs[MusicWidget.isPlayingKey] = isPlaying
                        if (localArtPath != null) {
                            prefs[MusicWidget.albumArtPathKey] = localArtPath
                        } else {
                            prefs.remove(MusicWidget.albumArtPathKey)
                        }
                    }
                }
                MusicWidget().updateAll(this@IanMusicService)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action != null) {
            when (action) {
                "com.example.ianmusic.ACTION_TOGGLE_PLAY" -> {
                    val player = mediaSession?.player
                    if (player?.isPlaying == true) {
                        player.pause()
                    } else {
                        player?.play()
                    }
                }
                "com.example.ianmusic.ACTION_NEXT" -> {
                    mediaSession?.player?.seekToNext()
                }
                "com.example.ianmusic.ACTION_PREV" -> {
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
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        castPlayer?.release()
        castPlayer = null
        exoPlayer = null
        forwardingPlayer = null
        serviceScope.cancel()
        super.onDestroy()
    }
}
