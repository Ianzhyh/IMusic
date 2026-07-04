package com.ianmusica.android.network

import com.google.gson.annotations.SerializedName
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.PlaylistPreview
import com.ianmusica.android.domain.ToplistPreview

data class QQMusicSearchResponse(
    val code: Int,
    val data: SearchData?
)

data class SearchData(
    val song: SongList?
)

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

data class PlaySingleSongFile(
    @SerializedName("media_mid")
    val mediaMid: String = ""
)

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
    val vkey: String?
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
    val name: String = ""
)

// ========== 歌单详情曲目 ==========

data class PlaylistTrack(
    val songMid: String = "",
    val songName: String = "",
    val albumMid: String = "",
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
    albumUrl = albumArtUrl(albummid, 300),
    mediaMid = file?.mediaMid ?: songmid,
    interval = interval,
    albumUrlLarge = albumArtUrl(albummid, 500)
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

fun NewSongTrack.toDomainModel() = Song(
    id = songMid,
    title = songName,
    artist = singerList?.joinToString(" / ") { it.name } ?: "",
    albumUrl = albumArtUrl(albumMid, 300),
    mediaMid = songMid,
    interval = 0,
    albumUrlLarge = albumArtUrl(albumMid, 500)
)

fun PlaylistTrack.toDomainModel() = Song(
    id = songMid,
    title = songName,
    artist = singerList?.joinToString(" / ") { it.name } ?: "",
    albumUrl = albumArtUrl(albumMid, 300),
    mediaMid = songMid,
    interval = interval,
    albumUrlLarge = albumArtUrl(albumMid, 500)
)
