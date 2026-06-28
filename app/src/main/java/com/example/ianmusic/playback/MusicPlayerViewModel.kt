package com.example.ianmusic.playback

import android.content.ComponentName
import android.content.Context
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.ianmusic.data.repository.MusicRepository
import com.example.ianmusic.network.RetrofitClient
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import com.example.ianmusic.data.local.PlaylistEntity
import kotlinx.coroutines.flow.asStateFlow
import com.example.ianmusic.playback.PlaylistItem

import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import coil.imageLoader
import coil.request.ImageRequest

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MusicPlayerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val retrofitClient: RetrofitClient,
    internal val appPreferences: com.example.ianmusic.data.AppPreferences
) : ViewModel() {
    private val _uiState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    private val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs: StateFlow<Long> = _currentPositionMs

    private val _customPlaylists = MutableStateFlow<List<com.example.ianmusic.data.local.PlaylistWithCover>>(emptyList())
    val customPlaylists: StateFlow<List<com.example.ianmusic.data.local.PlaylistWithCover>> = _customPlaylists.asStateFlow()

    private val _recentSongsFlow = MutableStateFlow<List<PlaylistItem>>(emptyList())
    val recentSongsFlow: StateFlow<List<PlaylistItem>> = _recentSongsFlow.asStateFlow()

    private val _favoriteSongsFlow = MutableStateFlow<List<PlaylistItem>>(emptyList())
    val favoriteSongsFlow: StateFlow<List<PlaylistItem>> = _favoriteSongsFlow.asStateFlow()

    // Expose AppPreferences flows for UI consumption
    val showTranslationFlow = appPreferences.showTranslationFlow
    val audioQualityFlow = appPreferences.audioQualityFlow

    private var mediaController: MediaController? = null

    init {
        viewModelScope.launch {
            musicRepository.favoriteSongsFlow.collect { favorites ->
                _favoriteSongsFlow.value = favorites
                val currentSongmid = _uiState.value.currentSongmid
                _uiState.update { it.copy(isFavorite = favorites.any { fav -> fav.songmid == currentSongmid }) }
            }
        }
        viewModelScope.launch {
            musicRepository.recentSongsFlow.collect { recents ->
                _recentSongsFlow.value = recents
            }
        }

        // Restore sleep timer from preferences
        viewModelScope.launch {
            val savedEndMs = appPreferences.sleepTimerEndMsFlow.first()
            if (savedEndMs > 0) {
                val remainingMs = savedEndMs - System.currentTimeMillis()
                if (remainingMs > 0) {
                    sleepTimerEndMs = savedEndMs
                    sleepTimerJob = viewModelScope.launch {
                        delay(remainingMs)
                        sleepTimerEndMs = 0L
                        appPreferences.saveSleepTimerEndMs(0L)
                        mediaController?.pause()
                        com.example.ianmusic.ui.components.AppToastManager.show("睡眠定时结束，已暂停播放")
                    }
                } else {
                    appPreferences.saveSleepTimerEndMs(0L)
                }
            }
        }

        connectToSession()
    }

    private fun connectToSession() {
        if (mediaController != null) return
        val sessionToken = SessionToken(context, ComponentName(context, IanMusicService::class.java))
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        future.addListener({
            val controller = future.get()
            mediaController = controller
            mediaController?.addListener(playerListener)
            updateState()
            viewModelScope.launch {
                mediaController?.let { player ->
                    while (isActive) {
                        delay(200L)
                        _currentPositionMs.value = player.currentPosition.coerceAtLeast(0)
                    }
                }
            }
            viewModelScope.launch {
                retrofitClient.currentActualQuality.collect { quality ->
                    _uiState.update { it.copy(audioQualityLabel = quality.label) }
                }
            }
            viewModelScope.launch {
                musicRepository.playbackStateFlow.firstOrNull()?.let { (savedPlaylist, index, position) ->
                    if (savedPlaylist.isNotEmpty()) {
                        _uiState.update { it.copy(playlist = savedPlaylist, currentIndex = index) }
                        _currentPositionMs.value = position
                        val mediaItems = savedPlaylist.map {
                            MediaItem.Builder()
                                .setMediaId(it.songmid)
                                .setUri(it.streamUrl)
                                .setMediaMetadata(
                                    androidx.media3.common.MediaMetadata.Builder()
                                        .setTitle(it.title)
                                        .setArtist(it.artist)
                                        .setArtworkUri(android.net.Uri.parse(it.albumUrl))
                                        .build()
                                )
                                .build()
                        }
                        mediaController?.setMediaItems(mediaItems)
                        mediaController?.prepare()
                        if (position > 0) {
                            mediaController?.seekTo(index, position)
                        } else {
                            mediaController?.seekToDefaultPosition(index)
                        }
                    }
                }
            }
            viewModelScope.launch {
                musicRepository.customPlaylistsWithCoverFlow.collect { playlists ->
                    _customPlaylists.value = playlists
                }
            }
            viewModelScope.launch {
                var lastSavedState: PlaybackUiState? = null
                while (isActive) {
                    delay(5000L)
                    val state = _uiState.value
                    if (state != lastSavedState && state.playlist.isNotEmpty()) {
                        musicRepository.savePlaybackState(
                            playlist = state.playlist,
                            currentIndex = state.currentIndex,
                            positionMs = _currentPositionMs.value
                        )
                        lastSavedState = state
                    }
                }
            }
        }, MoreExecutors.directExecutor())
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            _uiState.update { it.copy(lyrics = emptyList()) }
            _currentPositionMs.value = 0L
            mediaItem?.let { item ->
                val songmid = item.mediaId
                val title = item.mediaMetadata.title?.toString() ?: ""
                val albumUrl = item.mediaMetadata.artworkUri?.toString() ?: ""
                val artist = item.mediaMetadata.artist?.toString() ?: ""
                viewModelScope.launch {
                    musicRepository.addRecentSong(
                        PlaylistItem(songmid = songmid, title = title, artist = artist, albumUrl = albumUrl)
                    )
                }
                viewModelScope.launch {
                    if (songmid.isNotEmpty()) {
                        try {
                            val lyrics = musicRepository.getLyrics(songmid)
                            _uiState.update { it.copy(lyrics = lyrics) }
                        } catch (_: Exception) {}
                    }
                }
            }
            updateState()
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

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            android.util.Log.e("MusicPlayerVM", "Player error: ${error.errorCodeName} - ${error.message}", error)
            val hasMore = mediaController != null && mediaController!!.hasNextMediaItem()

            when (error.errorCode) {
                androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                androidx.media3.common.PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE -> {
                    _uiState.update { it.copy(playbackError = "网络错误，正在重试...") }
                    viewModelScope.launch {
                        kotlinx.coroutines.delay(3000)
                        reloadCurrentTrack()
                    }
                }
                androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED -> {
                    _uiState.update { it.copy(playbackError = "该歌曲格式不支持，已跳过") }
                    if (hasMore) {
                        mediaController?.seekToNextMediaItem()
                    }
                }
                else -> {
                    _uiState.update { it.copy(playbackError = "播放出错: ${error.message}") }
                    if (hasMore) {
                        mediaController?.seekToNextMediaItem()
                    }
                }
            }
        }
    }

    private fun updateState() {
        val player = mediaController ?: return
        val mediaItem = player.currentMediaItem
        val songmid = mediaItem?.mediaId ?: ""
        val index = player.currentMediaItemIndex
        _uiState.update { state ->
            state.copy(
                isPlaying = player.isPlaying,
                durationMs = player.duration.coerceAtLeast(0),
                currentTitle = mediaItem?.mediaMetadata?.title?.toString() ?: "",
                currentArtist = mediaItem?.mediaMetadata?.artist?.toString() ?: "",
                currentAlbumUrl = mediaItem?.mediaMetadata?.artworkUri?.toString() ?: "",
                currentSongmid = songmid,
                currentIndex = index,
                repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                    else -> RepeatMode.OFF
                },
                shuffleMode = player.shuffleModeEnabled,
                playbackError = null
            )
        }
        prefetchNextCover()
    }

    private fun prefetchNextCover() {
        val state = _uiState.value
        val playlist = state.playlist
        val currentIndex = state.currentIndex

        if (playlist.isEmpty() || currentIndex < 0 || currentIndex >= playlist.size - 1) return

        val nextItem = playlist[currentIndex + 1]
        val coverUrl = nextItem.albumUrl
        if (coverUrl.isBlank()) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(coverUrl)
                    .build()
                context.imageLoader.execute(request)
            } catch (_: Exception) {
                // 预加载失败不影响正常播放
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
        _currentPositionMs.value = positionMs
    }

    fun reloadCurrentTrack() {
        val player = mediaController ?: return
        val pos = player.currentPosition
        val currentItem = player.currentMediaItem ?: return
        val songmid = currentItem.mediaId
        
        viewModelScope.launch {
            val url = musicRepository.getStreamUrl(songmid) ?: return@launch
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
            val url = musicRepository.getStreamUrl(songmid, mediaMid) ?: run {
                playWithError(title, artist, albumUrl, "无法获取播放链接，请检查Cookie是否正确设置")
                return@launch
            }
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

            val playlistItem = PlaylistItem(songmid = songmid, title = title, artist = artist, albumUrl = albumUrl, streamUrl = url)
            _uiState.update {
                it.copy(
                    currentArtist = artist,
                    playbackError = null,
                    lyrics = emptyList(),
                    playlist = listOf(playlistItem),
                    currentIndex = 0
                )
            }
            _currentPositionMs.value = 0L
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

    fun playPlaylist(items: List<PlaylistItem>, startIndex: Int = 0) {
        val player = mediaController ?: return
        
        _uiState.update {
            it.copy(
                playlist = items,
                currentIndex = startIndex,
                isBuffering = true,
                playbackError = null,
                lyrics = emptyList()
            )
        }
        prefetchNextCover()

        viewModelScope.launch {
            // Concurrently pre-fetch URLs for the whole playlist
            val deferredItems = items.map { item ->
                async {
                    val streamUrl = retrofitClient.getStreamUrl(item.songmid, "")
                    item.copy(streamUrl = streamUrl ?: "")
                }
            }
            
            val itemsWithUrls = kotlinx.coroutines.awaitAll(*deferredItems.toTypedArray())

            val mediaItems = itemsWithUrls.map { item ->
                val metadata = androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(item.title)
                    .setArtist(item.artist)
                    .setArtworkUri(android.net.Uri.parse(item.albumUrl))
                    .build()
                MediaItem.Builder()
                    .setMediaId(item.songmid)
                    // If streamUrl is empty, it will fail gracefully instead of breaking the player
                    .setUri(if (item.streamUrl.isNotEmpty()) item.streamUrl else "ianmusic://songmid/${item.songmid}")
                    .setMediaMetadata(metadata)
                    .build()
            }

            player.setMediaItems(mediaItems, startIndex, 0L)
            player.prepare()
            player.playWhenReady = true

            _uiState.update {
                it.copy(
                    playlist = itemsWithUrls,
                    currentIndex = startIndex,
                    isBuffering = true
                )
            }

            val currentItem = itemsWithUrls.getOrNull(startIndex)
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

    fun createCustomPlaylist(name: String) {
        viewModelScope.launch {
            musicRepository.createCustomPlaylist(name)
        }
    }

    fun importSongsToNewPlaylist(name: String, songs: List<PlaylistItem>) {
        viewModelScope.launch {
            val playlistId = musicRepository.createCustomPlaylist(name)
            if (playlistId > 0) {
                songs.forEach { song ->
                    musicRepository.addSongToPlaylist(playlistId, song)
                }
            }
        }
    }

    fun getSongsInPlaylistFlow(playlistId: Long): Flow<List<PlaylistItem>> {
        return musicRepository.getSongsInPlaylistFlow(playlistId)
    }

    fun importQQPlaylist(url: String, onResult: (String?, Int) -> Unit) {
        viewModelScope.launch {
            try {
                val detail = retrofitClient.getPlaylistSongs(url)
                val tracks = detail?.songs ?: emptyList()
                if (detail == null || tracks.isEmpty()) {
                    onResult(null, 0)
                    return@launch
                }
                val playlistId = musicRepository.createCustomPlaylist(detail.name) ?: return@launch
                var added = 0
                for (song in tracks) {
                    val item = PlaylistItem(
                        songmid = song.songmid,
                        title = song.songname,
                        artist = song.artistName,
                        albumUrl = song.albumArtUrl,
                        streamUrl = ""
                    )
                    musicRepository.addSongToPlaylist(playlistId, item)
                    added++
                }
                onResult(detail.name, added)
            } catch (e: Exception) {
                onResult(null, 0)
            }
        }
    }

    fun deleteCustomPlaylist(id: Long) {
        viewModelScope.launch {
            musicRepository.deleteCustomPlaylist(id)
        }
    }

    fun addSongToPlaylist(playlistId: Long, item: PlaylistItem) {
        viewModelScope.launch {
            musicRepository.addSongToPlaylist(playlistId, item)
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, songmid: String) {
        viewModelScope.launch {
            musicRepository.removeSongFromPlaylist(playlistId, songmid)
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

    fun setLyrics(newLyrics: List<com.example.ianmusic.network.LyricLine>) {
        _uiState.update { it.copy(lyrics = newLyrics) }
    }

    fun clearError() {
        _uiState.update { it.copy(playbackError = null) }
    }

    fun playFromPlaylist(index: Int) {
        val player = mediaController ?: return
        player.seekToDefaultPosition(index)
        player.playWhenReady = true
    }

    fun removeFromPlaylist(index: Int) {
        val player = mediaController ?: return
        val currentPlaylist = _uiState.value.playlist
        if (index !in currentPlaylist.indices) return
        val newPlaylist = currentPlaylist.toMutableList()
        newPlaylist.removeAt(index)
        player.removeMediaItem(index)
        val newIndex = when {
            index < _uiState.value.currentIndex -> _uiState.value.currentIndex - 1
            index == _uiState.value.currentIndex -> _uiState.value.currentIndex.coerceAtMost(newPlaylist.size - 1)
            else -> _uiState.value.currentIndex
        }
        _uiState.update { it.copy(playlist = newPlaylist, currentIndex = newIndex) }
    }

    fun moveInPlaylist(fromIndex: Int, toIndex: Int) {
        val player = mediaController ?: return
        val currentPlaylist = _uiState.value.playlist
        if (fromIndex !in currentPlaylist.indices || toIndex !in currentPlaylist.indices) return

        val newPlaylist = currentPlaylist.toMutableList()
        val item = newPlaylist.removeAt(fromIndex)
        newPlaylist.add(toIndex, item)

        player.moveMediaItem(fromIndex, toIndex)

        val currentIndex = _uiState.value.currentIndex
        val newIndex = when {
            fromIndex == currentIndex -> toIndex
            fromIndex < currentIndex && toIndex >= currentIndex -> currentIndex - 1
            fromIndex > currentIndex && toIndex <= currentIndex -> currentIndex + 1
            else -> currentIndex
        }
        _uiState.update { it.copy(playlist = newPlaylist, currentIndex = newIndex) }
    }

    private var sleepTimerJob: kotlinx.coroutines.Job? = null
    private var sleepTimerEndMs: Long = 0L

    fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            sleepTimerEndMs = 0L
            viewModelScope.launch { appPreferences.saveSleepTimerEndMs(0L) }
            com.example.ianmusic.ui.components.AppToastManager.show("已取消睡眠定时")
            return
        }

        sleepTimerEndMs = System.currentTimeMillis() + (minutes * 60 * 1000L)
        viewModelScope.launch { appPreferences.saveSleepTimerEndMs(sleepTimerEndMs) }
        com.example.ianmusic.ui.components.AppToastManager.show("将在 ${minutes} 分钟后暂停播放")
        sleepTimerJob = viewModelScope.launch {
            delay(minutes * 60 * 1000L)
            sleepTimerEndMs = 0L
            appPreferences.saveSleepTimerEndMs(0L)
            mediaController?.pause()
            com.example.ianmusic.ui.components.AppToastManager.show("睡眠定时结束，已暂停播放")
        }
    }

    override fun onCleared() {
        super.onCleared()
        sleepTimerJob?.cancel()
        mediaController?.removeListener(playerListener)
        mediaController?.release()
        mediaController = null
    }
}
