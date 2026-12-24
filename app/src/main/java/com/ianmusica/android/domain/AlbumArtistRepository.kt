package com.ianmusica.android.domain

import androidx.compose.runtime.Immutable

/** 歌手 MV 分页结果（`MvService.MvInfoProServer.GetSingerMvList`）。 */
@Immutable
data class ArtistMvPage(
    val items: List<MvPreview>,
    val total: Int = 0,
    val hasMore: Boolean = false,
)

/** 歌手页专辑类型筛选常量（对齐 `music.musichallAlbum.AlbumListServer.GetAlbumList.types`）。 */
object ArtistAlbumFilter {
    const val ALL = -1
    const val STUDIO = 0
    const val LIVE = 1
    const val EP = 11
}

/** 歌手广场分类筛选常量（对齐 `music.musichallSinger.SingerList.GetSingerListIndex`）。 */
object SingerPlazaFilter {
    const val AREA_ALL = -100
    const val AREA_MAINLAND = 200
    const val AREA_HK_TW = 2
    const val AREA_WEST = 5
    const val AREA_JAPAN = 4
    const val AREA_KOREA = 3

    const val SEX_ALL = -100
    const val SEX_MALE = 0
    const val SEX_FEMALE = 1
    const val SEX_GROUP = 2

    const val GENRE_ALL = -100
    const val GENRE_POP = 7
    const val GENRE_RAP = 3
    const val GENRE_CHINESE_STYLE = 19
    const val GENRE_ROCK = 4
    const val GENRE_ELECTRONIC = 2
    const val GENRE_FOLK = 8
    const val GENRE_RNB = 11
    const val GENRE_JAZZ = 14
    const val GENRE_CLASSICAL = 33
}

/** 歌手广场分页结果（`music.musichallSinger.SingerList.GetSingerListIndex`）。 */
@Immutable
data class SingerPlazaPage(
    val items: List<ArtistPreview>,
    val total: Int = 0,
    val hasMore: Boolean = false,
)

/**
 * 专辑 / 歌手维度的数据源，对齐桌面端 Melodix 的 `/tencent/album`、
 * `/tencent/artist`、`/tencent/artist/songs` 及官方歌手 MV / 歌手广场端点。
 */
interface AlbumArtistRepository {
    /** 专辑详情：元信息 + 曲目。albummid 无效或接口无数据时返回 null。 */
    suspend fun getAlbumDetail(albummid: String): AlbumDetail?

    /** 歌手信息：简介 + 全量专辑列表（按时间倒序）。 */
    suspend fun getArtistDetail(singermid: String, name: String = ""): ArtistDetail?

    /**
     * 歌手歌曲分页列表（`order = 1` 热门排序，`order = 0` 最新排序）。
     */
    suspend fun getArtistSongs(
        singermid: String,
        name: String,
        page: Int = 1,
        limit: Int = 50,
        order: Int = 1,
    ): List<Song>

    /** 相似歌手（`music.SimilarSingerSvr.GetSimilarSingerList`），用于歌手页底部推荐。 */
    suspend fun getSimilarArtists(singermid: String, limit: Int = 12): List<ArtistPreview>

    /** 歌手 MV 分页列表（`MvService.MvInfoProServer.GetSingerMvList`）。 */
    suspend fun getArtistMvs(
        singermid: String,
        artistName: String = "",
        page: Int = 1,
        limit: Int = 20,
        order: Int = 1,
    ): ArtistMvPage = ArtistMvPage(emptyList())

    /** 歌手按类型筛选专辑列表（`music.musichallAlbum.AlbumListServer.GetAlbumList`）。 */
    suspend fun getArtistAlbums(
        singermid: String,
        artistName: String = "",
        filterType: Int = ArtistAlbumFilter.ALL,
        page: Int = 1,
        limit: Int = 60,
    ): List<AlbumPreview> = emptyList()

    /** 发现页歌手广场分类浏览（`music.musichallSinger.SingerList.GetSingerListIndex`）。 */
    suspend fun getSingerPlazaList(
        area: Int = SingerPlazaFilter.AREA_ALL,
        sex: Int = SingerPlazaFilter.SEX_ALL,
        genre: Int = SingerPlazaFilter.GENRE_ALL,
        index: Int = -100,
        page: Int = 1,
        limit: Int = 40,
    ): SingerPlazaPage = SingerPlazaPage(emptyList())
}
