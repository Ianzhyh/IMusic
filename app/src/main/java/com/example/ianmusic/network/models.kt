package com.example.ianmusic.network

import com.google.gson.annotations.SerializedName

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
) {
    val artistName: String get() = singer?.joinToString(" / ") { it.name } ?: ""
    val albumArtUrl: String get() = if (albummid.isNotEmpty())
        "https://y.gtimg.cn/music/photo_new/T002R300x300M000${albummid}.jpg"
    else ""
    val albumArtUrlLarge: String get() = if (albummid.isNotEmpty())
        "https://y.gtimg.cn/music/photo_new/T002R500x500M000${albummid}.jpg"
    else ""
    val mediaMid: String get() = file?.mediaMid ?: songmid
}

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

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val chars: List<LyricChar>? = null,
    val trans: String? = null
)

// QQ 歌单导入数据模型
data class QQPlaylistDetail(
    val name: String,
    val songs: List<QQSong>
)

data class LyricChar(
    val text: String,
    val startMs: Long,
    val durationMs: Long
)

// ========== 首页推荐歌单 ==========

data class RecommendPlaylist(
    @SerializedName("dissid")
    val dissId: String = "",
    @SerializedName("dissname")
    val dissName: String = "",
    @SerializedName("imgurl")
    val imgUrl: String = "",
    @SerializedName("listennum")
    val listenNum: Int = 0,
    @SerializedName("creator")
    val creator: PlaylistCreator? = null
) {
    val displayListenNum: String get() = when {
        listenNum >= 100000000 -> "${listenNum / 100000000}亿"
        listenNum >= 10000 -> "${listenNum / 10000}万"
        else -> listenNum.toString()
    }
}

data class PlaylistCreator(
    val name: String = ""
)

// ========== 排行榜 ==========

data class ToplistItem(
    @SerializedName("topId")
    val topId: Int = 0,
    @SerializedName("topName")
    val topName: String = "",
    @SerializedName("frontPicUrl")
    val frontPicUrl: String = "",
    @SerializedName("songList")
    val songList: List<ToplistSong>? = null
)

data class ToplistSong(
    @SerializedName("songName")
    val songName: String = "",
    @SerializedName("singerName")
    val singerName: String = ""
)

// ========== 新歌速递 ==========

data class NewSongTrack(
    @SerializedName("song_mid")
    val songMid: String = "",
    @SerializedName("song_name")
    val songName: String = "",
    @SerializedName("album_mid")
    val albumMid: String = "",
    @SerializedName("singer_list")
    val singerList: List<NewSongSinger>? = null
) {
    val artistName: String get() = singerList?.joinToString(" / ") { it.name } ?: ""
    val albumArtUrl: String get() = if (albumMid.isNotEmpty())
        "https://y.gtimg.cn/music/photo_new/T002R300x300M000${albumMid}.jpg"
    else ""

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
    @SerializedName("song_mid")
    val songMid: String = "",
    @SerializedName("song_name")
    val songName: String = "",
    @SerializedName("album_mid")
    val albumMid: String = "",
    @SerializedName("singer_list")
    val singerList: List<NewSongSinger>? = null,
    @SerializedName("interval")
    val interval: Int = 0
) {
    val artistName: String get() = singerList?.joinToString(" / ") { it.name } ?: ""
    val albumArtUrl: String get() = if (albumMid.isNotEmpty())
        "https://y.gtimg.cn/music/photo_new/T002R300x300M000${albumMid}.jpg"
    else ""
    fun toQQSong() = QQSong(
        songname = songName,
        songmid = songMid,
        albummid = albumMid,
        interval = interval,
        singer = singerList?.map { QQSinger(it.name, "") }
    )
}
