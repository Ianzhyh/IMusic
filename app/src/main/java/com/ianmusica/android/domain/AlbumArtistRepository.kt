package com.ianmusica.android.domain

/**
 * 专辑 / 歌手维度的数据源，对齐桌面端 Melodix 的 `/tencent/album`、
 * `/tencent/artist`、`/tencent/artist/songs` 三个端点。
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
}
