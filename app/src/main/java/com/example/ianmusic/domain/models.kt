package com.example.ianmusic.domain

import com.example.ianmusic.network.QQSong
import com.example.ianmusic.network.RecommendPlaylist
import com.example.ianmusic.network.ToplistItem

data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val albumUrl: String,
    val mediaMid: String = ""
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

// Extension functions to map from Network models
fun QQSong.toDomainModel() = Song(
    id = songmid,
    title = songname,
    artist = artistName,
    albumUrl = albumArtUrl,
    mediaMid = mediaMid
)

fun RecommendPlaylist.toDomainModel() = PlaylistPreview(
    id = dissId,
    title = dissName,
    coverUrl = imgUrl,
    playCount = listenNum.toLong()
)

fun ToplistItem.toDomainModel() = ToplistPreview(
    id = topId,
    title = topName,
    coverUrl = frontPicUrl,
    listenCount = 0L
)
