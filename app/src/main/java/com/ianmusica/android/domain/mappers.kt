package com.ianmusica.android.domain

fun Song.toPlaylistItem() = PlaylistItem(
    songmid = id,
    title = title,
    artist = artist,
    albumUrl = albumUrl,
    streamUrl = "",
    mediaMid = mediaMid
)
