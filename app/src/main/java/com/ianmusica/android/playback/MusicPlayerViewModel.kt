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
import com.ianmusica.android.data.repository.LyricsCacheRepository
import com.ianmusica.android.data.repository.MusicRepository
import com.ianmusica.android.data.repository.StreamUrlCacheRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.asStateFlow
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.toPlaylistItem
import com.ianmusica.android.playback.PlaybackConstants
import com.ianmusica.android.ui.components.AppToastManager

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
    private val albumPaletteExtractor: AlbumPaletteExtractor
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    val currentPositionMs: StateFlow<Long> = positionTracker.positionFlow

    private val _favoriteSongmidSet = MutableStateFlow<Set<String>>(emptySet())
    val favoriteSongmidSet: StateFlow<Set<String>> = _favoriteSongmidSet.asStateFlow()

    // Expose AppPreferences flows for UI consumption
    val showTranslationFlow = appPreferences.showTranslationFlow
    val audioQualityFlow = appPreferences.audioQualityFlow

    // Expose visualizer spectrum for audio-reactive background
    val audioSpectrumFlow = visualizerProcessor.audioSpectrum
    val rhythmEnergyFlow = visualizerProcessor.rhythmEnergy

    // 播放器背景参数
    val bgDriftSpeedFlow = appPreferences.bgDriftSpeedFlow
    val bgColorIntensityFlow = appPreferences.bgColorIntensityFlow

    // 封面调色板：用于播放器背景渐变（Apple Music 风格）
    private val _albumPalette = MutableStateFlow<AlbumPalette?>(null)
    val albumPaletteFlow: StateFlow<AlbumPalette?> = _albumPalette.asStateFlow()

    private var paletteJob: Job? = null

    private var mediaController: MediaController? = null

    init {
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
            streamUrlCacheRepository.currentActualQuality.collect { quality ->
                _uiState.update { it.copy(audioQualityLabel = quality.label) }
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

        sessionConnector.connect(
            onConnected = { controller ->
                mediaController = controller
                controller.addListener(playerListener)
                if (controller.isPlaying) {
                    positionTracker.start(controller)
                }
            },
            onPlaylistRestored = { queueManager.setPlaylist(it) },
            onPositionRestored = { positionTracker.setPosition(it) },
            onStateChanged = { updateState() },
            stateProvider = {
                val state = _uiState.value
                if (state.playlist.isNotEmpty()) {
                    PlaybackStateData(
                        playlist = state.playlist,
                        currentIndex = state.currentIndex,
                        positionMs = currentPositionMs.value
                    )
                } else null
            }
        )
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                mediaController?.let { positionTracker.start(it) }
            } else {
                positionTracker.stop()
                positionTracker.setPosition(mediaController?.currentPosition?.coerceAtLeast(0) ?: currentPositionMs.value)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            _uiState.update { it.copy(lyrics = emptyList(), lyricsLoading = true) }
            positionTracker.setPosition(0L)
            val currentIndex = mediaController?.currentMediaItemIndex ?: 0
            val currentItem = queueManager.playlist.value.getOrNull(currentIndex)
            if (currentItem != null) {
                viewModelScope.launch {
                    musicRepository.addRecentSong(currentItem)
                }
                viewModelScope.launch {
                    val lyrics = lyricsLoader.loadFor(currentItem.songmid)
                    _uiState.update { it.copy(lyrics = lyrics, lyricsLoading = false) }
                }
            }
            updateState()
            // Prefetch next song's lyrics into Room cache
            prefetchNextLyrics()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _uiState.update { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING) }
            if (playbackState == Player.STATE_READY) {
                updateState()
            }
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            updateState()
        }

        override fun onPlayerError(error: PlaybackException) {
            android.util.Log.e("MusicPlayerVM", "Player error: ${error.errorCodeName} - ${error.message}", error)
            val hasMore = mediaController?.hasNextMediaItem() == true
            when (val action = errorHandler.handle(error, hasMore)) {
                is PlaybackErrorHandler.Action.Retry -> {
                    _uiState.update { it.copy(playbackError = action.message) }
                    viewModelScope.launch {
                        delay(action.delayMs)
                        reloadCurrentTrack()
                    }
                }
                is PlaybackErrorHandler.Action.SkipToNext -> {
                    _uiState.update { it.copy(playbackError = action.message) }
                    if (action.hasMore) {
                        mediaController?.seekToNextMediaItem()
                    }
                }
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
        val albumUrl = currentItem?.albumUrl ?: ""
        _uiState.update { state ->
            state.copy(
                isPlaying = player.isPlaying,
                durationMs = player.duration.coerceAtLeast(0),
                currentTitle = title,
                currentArtist = artist,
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
                playbackError = null
            )
        }
        coverPrefetcher.prefetch(_uiState.value.playlist, _uiState.value.currentIndex)
    }

    /**
     * 提取封面调色板。新请求会取消旧请求，避免快速切歌时旧提取覆盖新结果。
     */
    private fun updatePalette(url: String) {
        paletteJob?.cancel()
        paletteJob = viewModelScope.launch {
            val palette = albumPaletteExtractor.extract(url) ?: return@launch
            _albumPalette.value = palette
        }
    }

    /**
     * Prefetch next song's lyrics into Room cache so they load instantly on transition.
     */
    private fun prefetchNextLyrics() {
        val player = mediaController ?: return
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex < 0 || nextIndex >= player.mediaItemCount) return

        val nextSongmid = player.getMediaItemAt(nextIndex).mediaId
        if (nextSongmid.isEmpty()) return

        viewModelScope.launch {
            try {
                lyricsCacheRepository.getLyrics(nextSongmid)
            } catch (e: Exception) {
                Log.w("MusicPlayerViewModel", "预取下一首歌词失败", e)
            }
        }
    }

    fun playOrPause() {
        val player = mediaController ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val player = mediaController ?: return
        player.seekTo(positionMs)
        positionTracker.setPosition(positionMs)
    }

    fun reloadCurrentTrack() {
        val player = mediaController ?: return
        val pos = player.currentPosition
        val currentItem = player.currentMediaItem ?: return
        val songmid = currentItem.mediaId

        viewModelScope.launch {
            val url = streamUrlCacheRepository.getStreamUrl(songmid) ?: return@launch
            val newItem = currentItem.buildUpon().setUri(android.net.Uri.parse(url)).build()

            player.replaceMediaItem(player.currentMediaItemIndex, newItem)
            player.prepare()
            player.seekTo(pos)
            player.playWhenReady = true
        }
    }

    fun playSong(title: String, artist: String, albumUrl: String, songmid: String = "", mediaMid: String? = null) {
        val player = mediaController ?: return
        viewModelScope.launch {
            val url = streamUrlCacheRepository.getStreamUrl(songmid, mediaMid) ?: run {
                playWithError(title, artist, albumUrl, "无法获取播放链接，请检查Cookie是否正确设置")
                return@launch
            }
            val playlistItem = PlaylistItem(songmid = songmid, title = title, artist = artist, albumUrl = albumUrl, streamUrl = url, mediaMid = mediaMid)
            queueManager.setPlaylist(listOf(playlistItem))
            val metadata = androidx.media3.common.MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setArtworkUri(android.net.Uri.parse(albumUrl))
                .build()
            val mediaItem = MediaItem.Builder()
                .setMediaId(songmid)
                .setUri(url)
                .setMediaMetadata(metadata)
                .build()
            player.setMediaItem(mediaItem)
            player.prepare()
            player.playWhenReady = true

            _uiState.update { it.copy(lyrics = emptyList()) }
            positionTracker.setPosition(0L)
            updateState()
            musicRepository.addRecentSong(playlistItem)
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
        val player = mediaController ?: return

        queueManager.setPlaylist(items)
        _uiState.update {
            it.copy(
                isBuffering = true,
                playbackError = null,
                lyrics = emptyList()
            )
        }
        coverPrefetcher.prefetch(items, startIndex)

        viewModelScope.launch {
            val mediaItems = items.map { item ->
                val metadata = androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(item.title)
                    .setArtist(item.artist)
                    .setArtworkUri(android.net.Uri.parse(item.albumUrl))
                    .build()
                MediaItem.Builder()
                    .setMediaId(item.songmid)
                    .setUri(if (item.streamUrl.isNotEmpty()) item.streamUrl else PlaybackConstants.buildPlaceholderUri(item.songmid))
                    .setMediaMetadata(metadata)
                    .build()
            }

            player.setMediaItems(mediaItems, startIndex, 0L)
            player.prepare()
            player.playWhenReady = true

            updateState()

            val currentItem = items.getOrNull(startIndex)
            if (currentItem != null) {
                musicRepository.addRecentSong(currentItem)
            }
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
                musicRepository.toggleFavoriteSong(songToToggle)
            }
        }
    }

    fun skipToNext() {
        val player = mediaController ?: return
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            player.play()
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
    }

    fun moveInPlaylist(fromIndex: Int, toIndex: Int) {
        val player = mediaController ?: return
        queueManager.moveInPlaylist(player, fromIndex, toIndex)
        updateState()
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

    override fun onCleared() {
        super.onCleared()
        positionTracker.stop()
        sessionConnector.release(playerListener)
        mediaController = null
    }
}
