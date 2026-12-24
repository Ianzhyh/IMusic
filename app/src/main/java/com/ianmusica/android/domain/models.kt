package com.ianmusica.android.domain

import androidx.compose.runtime.Immutable

@Immutable
data class ArtistRef(
    val id: String,
    val name: String,
)

@Immutable
data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val albumUrl: String,
    val mediaMid: String = "",
    val interval: Int = 0,
    val albumUrlLarge: String = "",
    /** 歌手 mid（singermid），用于跳转歌手页。空表示该来源未提供。 */
    val artistId: String = "",
    /** 完整多歌手列表（保留每位合作歌手的 singermid 与姓名，用于多歌手分流选择）。 */
    val artists: List<ArtistRef> = emptyList(),
    /** 专辑 mid（albummid），用于跳转专辑页。空表示该来源未提供。 */
    val albumId: String = "",
    /** 专辑名。首页「新碟上架」与歌手页副标题展示使用。 */
    val albumName: String = "",
    /**
     * 本地文件的播放 URI（`content://`）。非空表示这是本地音乐，
     * 播放时由 [com.ianmusica.android.playback.MediaUriResolver] 直接使用、不走网络解析。
     */
    val localUri: String = "",
    /** 是否为 VIP 专享曲目（从 `pay.pay_play` 提取）。 */
    val isVip: Boolean = false,
    /** 最高品质标记（如 `HR` / `SQ`），空表示标准/高品。 */
    val qualityBadge: String = "",
)

/** 专辑条目（歌手页的「专辑」Tab、以及专辑搜索结果共用）。 */
@Immutable
data class AlbumPreview(
    val id: String,
    val name: String,
    val coverUrl: String,
    val date: String = "",
    /** 专辑歌手名（搜索结果会有；歌手页内的专辑列表为空）。 */
    val artist: String = "",
    val artistId: String = "",
    val songCount: Int = 0,
)

/** 歌手条目（歌手搜索结果）。 */
@Immutable
data class ArtistPreview(
    val id: String,
    val name: String,
    val coverUrl: String,
    val songCount: Int = 0,
    val albumCount: Int = 0
)

/** 专辑详情页数据，对齐桌面端 `/tencent/album` 的返回结构。 */
@Immutable
data class AlbumDetail(
    val id: String,
    val name: String,
    val coverUrl: String,
    val artist: String,
    val artistId: String,
    val date: String,
    val company: String,
    val desc: String,
    val songs: List<Song>,
    /** 专辑数字 ID（`AlbumFavWrite` 云端收藏接口需要传数字 ID 而非字符串 `albummid`）。 */
    val numericAlbumId: Long = 0L,
)

/** 歌手百科结构化基础档案条目（如外文名、国籍、出生地、代表作品）。 */
@Immutable
data class ArtistWikiFact(
    val label: String,
    val value: String,
)

/** 歌手百科结构化长段落章节（如从艺历程、荣誉记录）。 */
@Immutable
data class ArtistWikiSection(
    val title: String,
    val content: String,
)

/** 歌手详情页数据（含粉丝数、总歌曲数、总专辑数与结构化百科资料）。 */
@Immutable
data class ArtistDetail(
    val id: String,
    val name: String,
    val coverUrl: String,
    val desc: String,
    val albums: List<AlbumPreview>,
    val fanCount: Long = 0L,
    val totalSongs: Int = 0,
    val totalAlbums: Int = 0,
    val foreignName: String = "",
    val country: String = "",
    val birthday: String = "",
    val wikiSummary: String = "",
    val wikiFacts: List<ArtistWikiFact> = emptyList(),
    val wikiSections: List<ArtistWikiSection> = emptyList(),
)

@Immutable
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val chars: List<LyricChar>? = null,
    val trans: String? = null,
    /** 音译/注音整行文本（粤语注音、日语罗马音、韩语音译等；无逐字对齐或纯 LRC 时用于整行显示）。 */
    val roma: String? = null,
    /** 真实唱段结束时间（毫秒）。QRC 取末音节结束时间或行时长；0 表示来源未提供显式结束时间。 */
    val endTimeMs: Long = 0L,
    /** 对唱角色右对齐标记（男/女对唱行切换）。 */
    val isRightAligned: Boolean = false,
)

@Immutable
data class LyricChar(
    val text: String,
    val startMs: Long,
    val durationMs: Long,
    /** 单字/单音节顶标注音（如粤语 `zong`、`hoeng`，日语假名/罗马音 `yume`）。 */
    val phonetic: String? = null,
)

@Immutable
data class PlaylistPreview(
    val id: String,
    val title: String,
    val coverUrl: String,
    val playCount: Long = 0L
)

@Immutable
data class ToplistPreview(
    val id: Int,
    val title: String,
    val coverUrl: String,
    val listenCount: Long = 0L,
    /** 榜单前三首（"歌名 - 歌手"）。 */
    val topSongs: List<String> = emptyList()
)

@Immutable
data class ToplistGroup(
    val groupName: String,
    val toplists: List<ToplistPreview>,
)

@Immutable
data class PlaylistCard(
    val id: Long,
    val name: String,
    val coverUrl: String,
    val songCount: Int,
    val cloudDirId: Int = 0,
    val cloudDissId: String = "",
)

@Immutable
data class PlaylistItem(
    val songmid: String,
    val title: String,
    val artist: String,
    val albumUrl: String,
    val streamUrl: String = "",
    val mediaMid: String? = null,
    val playCount: Int = 0,
    /** 曲库给出的秒数；0 表示未知。本地播放 / 预加载不靠它，仅用于检测异常短的预览流。 */
    val durationSec: Int = 0,
    /** 歌手 mid（singermid）。用于相似歌曲电台及从播放页直接跳转歌手详情。 */
    val artistId: String = "",
    /** 专辑 mid（albummid），用于动态封面解析与跳转专辑详情。 */
    val albumId: String = "",
    /** 专辑名称，供播放器歌曲信息抽屉展示。 */
    val albumName: String = "",
)
