package com.ianmusica.android.domain

fun Song.toPlaylistItem() = PlaylistItem(
    songmid = id,
    title = title,
    artist = artist,
    albumUrl = albumUrl,
    // 本地音乐把 content:// URI 带进队列，MediaUriResolver 会据此走本地播放路径
    streamUrl = localUri,
    mediaMid = mediaMid,
    playCount = 0,
    durationSec = interval,
    artistId = artistId,
    albumId = albumId,
    albumName = albumName,
)
