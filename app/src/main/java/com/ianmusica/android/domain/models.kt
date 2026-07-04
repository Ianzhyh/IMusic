package com.ianmusica.android.domain

data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val albumUrl: String,
    val mediaMid: String = "",
    val interval: Int = 0,
    val albumUrlLarge: String = ""
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val chars: List<LyricChar>? = null,
    val trans: String? = null
)

data class LyricChar(
    val text: String,
    val startMs: Long,
    val durationMs: Long
)

data class PlaylistPreview(
    val id: String,
    val title: String,
    val coverUrl: String,
    val playCount: Long = 0L
)

data class ToplistPreview(
    val id: Int,
    val title: String,
    val coverUrl: String,
    val listenCount: Long = 0L
)

data class PlaylistCard(
    val id: Long,
    val name: String,
    val coverUrl: String,
    val songCount: Int
)

data class PlaylistItem(
    val songmid: String,
    val title: String,
    val artist: String,
    val albumUrl: String,
    val streamUrl: String = "",
    val mediaMid: String? = null
)
