package com.ianmusica.android.network

import com.google.gson.annotations.SerializedName
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.ArtistPreview
import com.ianmusica.android.domain.ArtistRef
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.PlaylistPreview
import com.ianmusica.android.domain.ToplistPreview

data class QQMusicSearchResponse(
    val code: Int,
    val data: SearchData?
)

data class SearchData(
    val song: SongList? = null,
    /** t=9 歌手搜索 */
    val singer: SearchSingerList? = null,
    /** t=8 专辑搜索 */
    val album: SearchAlbumList? = null
)

data class SearchSingerList(
    val list: List<QQSearchSinger>? = null
)

data class QQSearchSinger(
    @SerializedName("singerMID") val singerMidUpper: String = "",
    @SerializedName("singer_mid") val singerMidLower: String = "",
    @SerializedName("singerName") val singerNameUpper: String = "",
    @SerializedName("singer_name") val singerNameLower: String = "",
    @SerializedName("singerPic") val singerPic: String = "",
    @SerializedName("songNum") val songNumUpper: Int = 0,
    @SerializedName("song_num") val songNumLower: Int = 0,
    @SerializedName("albumNum") val albumNumUpper: Int = 0,
    @SerializedName("album_num") val albumNumLower: Int = 0
) {
    val id: String get() = singerMidUpper.ifEmpty { singerMidLower }
    val name: String get() = singerNameUpper.ifEmpty { singerNameLower }
    val songCount: Int get() = if (songNumUpper != 0) songNumUpper else songNumLower
    val albumCount: Int get() = if (albumNumUpper != 0) albumNumUpper else albumNumLower
}

data class SearchAlbumList(
    val list: List<QQSearchAlbum>? = null
)

data class QQSearchAlbum(
    @SerializedName("albumMID") val albumMidUpper: String = "",
    @SerializedName("album_mid") val albumMidLower: String = "",
    @SerializedName("albumName") val albumNameUpper: String = "",
    @SerializedName("album_name") val albumNameLower: String = "",
    @SerializedName("albumPic") val albumPic: String = "",
    @SerializedName("singerName") val singerNameUpper: String = "",
    @SerializedName("singer_name") val singerNameLower: String = "",
    @SerializedName("singerMID") val singerMidUpper: String = "",
    @SerializedName("singer_mid") val singerMidLower: String = "",
    @SerializedName("publicTime") val publicTimeUpper: String = "",
    @SerializedName("public_time") val publicTimeLower: String = ""
) {
    val id: String get() = albumMidUpper.ifEmpty { albumMidLower }
    val name: String get() = albumNameUpper.ifEmpty { albumNameLower }
    val artist: String get() = singerNameUpper.ifEmpty { singerNameLower }
    val artistId: String get() = singerMidUpper.ifEmpty { singerMidLower }
    val date: String get() = publicTimeUpper.ifEmpty { publicTimeLower }
}

data class SongList(
    val list: List<QQSong>?
)

data class QQSong(
    val songname: String = "",
    val songmid: String = "",
    val singer: List<QQSinger>? = null,
    val albumname: String = "",
    val albummid: String = "",
    val interval: Int = 0,
    val file: QQSongFile? = null
)

data class QQSongFile(
    @SerializedName("media_mid")
    val mediaMid: String = ""
)

data class QQSinger(
    val name: String,
    val mid: String
)

// fcg_play_single_song.fcg 响应
data class PlaySingleSongResponse(
    val code: Int,
    val data: List<PlaySingleSongData>? = null
)

data class PlaySingleSongData(
    val id: Int? = null,
    val mid: String = "",
    val type: Int? = null,
    val file: PlaySingleSongFile? = null
)

/**
 * `fcg_play_single_song.fcg` 里的 `file` 节点。
 *
 * 除 `media_mid`（用于拼文件名）外，上游还会给**各档位文件字节数**；
 * 非 0 即代表这首歌在该档位有货。之前只解析 `media_mid`，导致音质菜单
 * 无法反映「这首歌到底有哪些档位」。
 *
 * 字段名与 `qqmusic_api/models/base.py::File` 一一对应。
 */
data class PlaySingleSongFile(
    @SerializedName("media_mid")
    val mediaMid: String = "",
    @SerializedName("size_24aac")
    val size24aac: Int = 0,
    @SerializedName("size_48aac")
    val size48aac: Int = 0,
    @SerializedName("size_96aac")
    val size96aac: Int = 0,
    @SerializedName("size_192aac")
    val size192aac: Int = 0,
    @SerializedName("size_128mp3")
    val size128mp3: Int = 0,
    @SerializedName("size_320mp3")
    val size320mp3: Int = 0,
    @SerializedName("size_192ogg")
    val size192ogg: Int = 0,
    @SerializedName("size_96ogg")
    val size96ogg: Int = 0,
    @SerializedName("size_flac")
    val sizeFlac: Int = 0,
    @SerializedName("size_hires")
    val sizeHires: Int = 0,
    @SerializedName("size_dolby")
    val sizeDolby: Int = 0,
    @SerializedName("size_dts")
    val sizeDts: Int = 0,
    @SerializedName("size_try")
    val sizeTry: Int = 0,
    @SerializedName("size_new")
    val sizeNew: List<Int> = emptyList(),
) {
    /** 转成领域层的尺寸快照，供 [SongQualityAvailability] 计算可用档位。 */
    fun toSizes(): com.ianmusica.android.domain.SongQualityAvailability.FileSizes =
        com.ianmusica.android.domain.SongQualityAvailability.FileSizes(
            size24aac = size24aac,
            size48aac = size48aac,
            size96aac = size96aac,
            size128mp3 = size128mp3,
            size320mp3 = size320mp3,
            sizeFlac = sizeFlac,
            sizeHires = sizeHires,
            sizeDolby = sizeDolby,
            sizeDts = sizeDts,
            sizeNew = sizeNew,
        )
}

// vkey.GetVkeyServer 响应
data class MusicuResponse(
    val code: Int,
    @SerializedName("req_0")
    val req0: MusicuReqResponse? = null
)

data class MusicuReqResponse(
    val code: Int,
    val data: VkeyData? = null
)

data class VkeyData(
    val sip: List<String>?,
    val midurlinfo: List<MidUrlInfo>?
)

data class MidUrlInfo(
    val songmid: String,
    val purl: String?,
    val vkey: String?,
    /** 官方/第三方返回的试听标记；优先用文件前缀识别，字段只做附加证据。 */
    @SerializedName("is_trial")
    val isTrial: Boolean = false,
    @SerializedName("isTry")
    val isTry: Boolean = false,
)

// 歌词响应
data class LyricResponse(
    val code: Int? = null,
    val req: LyricReq? = null
)

data class LyricReq(
    val data: LyricData? = null
)

data class LyricData(
    val lyric: String? = null,
    val trans: String? = null,
    val roma: String? = null,
    val qrc: Any? = null  // API 可能返回整数 1（标志位）或加密字符串
) {
    /** 获取 QRC 加密字符串，如果 qrc 是整数标志则返回 null */
    val qrcString: String? get() = qrc as? String
}

// QQ 歌单导入数据模型
data class QQPlaylistDetail(
    val name: String,
    val songs: List<QQSong>
)

// ========== 首页推荐歌单 ==========

data class RecommendPlaylist(
    val dissId: String = "",
    val dissName: String = "",
    val imgUrl: String = "",
    val listenNum: Int = 0,
    val creator: PlaylistCreator? = null
)

data class PlaylistCreator(
    val name: String = ""
)

// ========== 排行榜 ==========

data class ToplistItem(
    val topId: Int = 0,
    val topName: String = "",
    val frontPicUrl: String = "",
    val songList: List<ToplistSong>? = null
)

data class ToplistSong(
    val songName: String = "",
    val singerName: String = ""
)

// ========== 新歌速递 ==========

data class NewSongTrack(
    val songMid: String = "",
    val songName: String = "",
    val albumMid: String = "",
    /** 专辑名（接口里的 albumname）：首页「新碟上架」用它聚合出专辑卡片。 */
    val albumName: String = "",
    val singerList: List<NewSongSinger>? = null
) {
    fun toQQSong() = QQSong(
        songname = songName,
        songmid = songMid,
        albummid = albumMid,
        singer = singerList?.map { QQSinger(it.name, "") }
    )
}

data class NewSongSinger(
    val name: String = "",
    /** 歌手 mid：用于跳转歌手页 / 同歌手电台，之前解析时被丢掉了。 */
    val mid: String = ""
)

// ========== 歌单详情曲目 ==========

data class PlaylistTrack(
    val songMid: String = "",
    val songName: String = "",
    val albumMid: String = "",
    /** 专辑名（歌单详情报文里的 album.name）。 */
    val albumName: String = "",
    val singerList: List<NewSongSinger>? = null,
    val interval: Int = 0
) {
    fun toQQSong() = QQSong(
        songname = songName,
        songmid = songMid,
        albummid = albumMid,
        interval = interval,
        singer = singerList?.map { QQSinger(it.name, "") }
    )
}

// ========== Domain mappers ==========

private fun albumArtUrl(albummid: String, size: Int): String =
    if (albummid.isNotEmpty()) "https://y.gtimg.cn/music/photo_new/T002R${size}x${size}M000${albummid}.jpg" else ""

fun QQSong.toDomainModel() = Song(
    id = songmid,
    title = songname,
    artist = singer?.joinToString(" / ") { it.name } ?: "",
    albumUrl = albumArtUrl(albummid, 500),
    mediaMid = file?.mediaMid ?: songmid,
    interval = interval,
    albumUrlLarge = albumArtUrl(albummid, 800),
    artistId = singer?.firstOrNull()?.mid.orEmpty(),
    artists = singer.orEmpty().filter { it.name.isNotBlank() }.map { ArtistRef(id = it.mid, name = it.name) },
    albumId = albummid
)

fun QQSearchSinger.toDomainModel() = ArtistPreview(
    id = id,
    name = name,
    coverUrl = if (id.isNotEmpty()) {
        "https://y.gtimg.cn/music/photo_new/T001R500x500M000$id.jpg"
    } else {
        QqCoverUrlUtils.upgradeCoverUrl(singerPic, 500)
    },
    songCount = songCount,
    albumCount = albumCount
)

fun QQSearchAlbum.toDomainModel() = AlbumPreview(
    id = id,
    name = name,
    coverUrl = if (id.isNotEmpty()) albumArtUrl(id, 500) else QqCoverUrlUtils.upgradeCoverUrl(albumPic, 500),
    date = date,
    artist = artist,
    artistId = artistId
)

fun RecommendPlaylist.toDomainModel() = PlaylistPreview(
    id = dissId,
    title = dissName,
    coverUrl = QqCoverUrlUtils.upgradeCoverUrl(imgUrl, 600),
    playCount = listenNum.toLong()
)

fun ToplistItem.toDomainModel() = ToplistPreview(
    id = topId,
    title = topName,
    coverUrl = QqCoverUrlUtils.upgradeCoverUrl(frontPicUrl, 600),
    listenCount = 0L,
    // 榜单前三首：排行榜卡片上直接显示，别浪费已经解析出来的数据
    topSongs = songList.orEmpty()
        .filter { it.songName.isNotBlank() }
        .map { song ->
            if (song.singerName.isBlank()) song.songName else "${song.songName} - ${song.singerName}"
        }
)

fun NewSongTrack.toDomainModel() = Song(
    id = songMid,
    title = songName,
    artist = singerList?.joinToString(" / ") { it.name } ?: "",
    albumUrl = albumArtUrl(albumMid, 500),
    mediaMid = songMid,
    interval = 0,
    albumUrlLarge = albumArtUrl(albumMid, 800),
    // 接口里本来就有 singer.mid / albummid / albumname，之前没带出来 →
    // 首页点歌手跳不过去、同歌手电台拿不到候选人，也没法聚合「新碟上架」
    artistId = singerList?.firstOrNull()?.mid.orEmpty(),
    artists = singerList.orEmpty().filter { it.name.isNotBlank() }.map { ArtistRef(id = it.mid, name = it.name) },
    albumId = albumMid,
    albumName = albumName
)

fun PlaylistTrack.toDomainModel() = Song(
    id = songMid,
    title = songName,
    artist = singerList?.joinToString(" / ") { it.name } ?: "",
    albumUrl = albumArtUrl(albumMid, 500),
    mediaMid = songMid,
    interval = interval,
    albumUrlLarge = albumArtUrl(albumMid, 800),
    artistId = singerList?.firstOrNull()?.mid.orEmpty(),
    artists = singerList.orEmpty().filter { it.name.isNotBlank() }.map { ArtistRef(id = it.mid, name = it.name) },
    albumId = albumMid,
    albumName = albumName
)
