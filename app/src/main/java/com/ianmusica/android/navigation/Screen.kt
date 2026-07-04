package com.ianmusica.android.navigation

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

    /** 是否为底部导航栏的主 tab。二级页面（Settings、详情页、Search）返回 false。 */
    val showsBottomNav: Boolean
        get() = this is Listen || this is Browse || this is Library

    /** 是否显示 MiniPlayer。主 tab + Search + 歌单详情页,不包括 Settings。 */
    val showsMiniPlayer: Boolean
        get() = this !is Settings
}
