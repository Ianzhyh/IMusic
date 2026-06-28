package com.example.ianmusic.playback

import com.example.ianmusic.network.LyricLine

data class PlaylistItem(
    val songmid: String,
    val title: String,
    val artist: String,
    val albumUrl: String,
    val streamUrl: String = "",
    val mediaMid: String? = null
)

enum class RepeatMode { OFF, ALL, ONE }

data class PlaybackUiState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentTitle: String = "",
    val currentArtist: String = "",
    val currentAlbumUrl: String = "",
    val currentSongmid: String = "",
    val durationMs: Long = 0,
    val playlist: List<PlaylistItem> = emptyList(),
    val currentIndex: Int = 0,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleMode: Boolean = false,
    val playbackError: String? = null,
    val lyrics: List<LyricLine> = emptyList(),
    val isFavorite: Boolean = false,
    val audioQualityLabel: String = "无损"
)
