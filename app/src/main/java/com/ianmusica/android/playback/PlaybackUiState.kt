package com.ianmusica.android.playback

import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.domain.PlaylistItem

enum class RepeatMode { OFF, ALL, ONE }

data class PlaybackUiState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentTitle: String = "",
    val currentArtist: String = "",
    val currentArtistId: String = "",
    val currentAlbumName: String = "",
    val currentAlbumUrl: String = "",
    val currentSongmid: String = "",
    val durationMs: Long = 0,
    val playlist: List<PlaylistItem> = emptyList(),
    val currentIndex: Int = 0,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleMode: Boolean = false,
    val playbackError: String? = null,
    val lyrics: List<LyricLine> = emptyList(),
    val lyricsLoading: Boolean = false,
    val isFavorite: Boolean = false,
    val audioQualityLabel: String = ""
)
