package com.example.ianmusic.navigation

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

sealed class Screen : Parcelable {
    @Parcelize
    data object Listen : Screen()
    @Parcelize
    data object Browse : Screen()
    @Parcelize
    data object Search : Screen()
    @Parcelize
    data object Library : Screen()
    @Parcelize
    data object Settings : Screen()
    
    @Parcelize
    data class PlaylistDetail(val playlistId: Long, val playlistName: String) : Screen()
    @Parcelize
    data class OnlinePlaylist(val dissId: String, val playlistName: String) : Screen()
    @Parcelize
    data class ToplistDetail(val topId: Int, val playlistName: String, val cover: String) : Screen()
}
