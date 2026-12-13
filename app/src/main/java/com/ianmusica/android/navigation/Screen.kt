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

    /** 离线下载管理页。 */
    @Parcelize
    data object Downloads : Screen()

    /** QQ 音乐账号资料与云端同步中心。 */
    @Parcelize
    data object Account : Screen()
    
    @Parcelize
    data class PlaylistDetail(val playlistId: Long, val playlistName: String) : Screen()
    @Parcelize
    data class OnlinePlaylist(val dissId: String, val playlistName: String, val coverUrl: String = "") : Screen()
    @Parcelize
    data class ToplistDetail(val topId: Int, val playlistName: String, val cover: String) : Screen()

    /** 专辑详情页。albummid 为 QQ 音乐专辑 mid。 */
    @Parcelize
    data class AlbumDetail(val albummid: String, val albumName: String, val cover: String = "") : Screen()

    /** 歌手详情页。singermid 为 QQ 音乐歌手 mid。 */
    @Parcelize
    data class ArtistDetail(
        val singermid: String,
        val artistName: String,
        val cover: String = ""
    ) : Screen()

    /** 曲谱页。songmid 为 QQ 音乐歌曲 mid，songTitle 用于副标题展示。 */
    @Parcelize
    data class SheetMusic(val songmid: String, val songTitle: String) : Screen()

    /**
     * 曲谱详情：展示真实谱面图片。
     *
     * 只传 scoreMid，由详情页从 ViewModel 缓存的列表里找回完整的 SheetMusic，
     * 避免把图片 URL 列表塞进路由参数（可能有几十页，不适合放 navigation 参数）。
     */
    @Parcelize
    data class SheetMusicDetail(val songmid: String, val scoreMid: String) : Screen()

    /** 音乐视频 MV 广场页。 */
    @Parcelize
    data object Mv : Screen()

    /** 是否为底部导航栏的主 tab。二级页面（Settings、详情页、Search）返回 false。 */
    val showsBottomNav: Boolean
        // 设置页现在也是底栏一级 tab（对齐 MeiloX：首页/发现/媒体库/设置 + 搜索按钮）
        get() = this is Listen || this is Browse || this is Library || this is Settings

    /** 是否显示 MiniPlayer。主 tab、搜索页（位于悬浮搜索栏正上方）与详情页均显示，不包括下载页。 */
    val showsMiniPlayer: Boolean
        get() = this !is Downloads
}
