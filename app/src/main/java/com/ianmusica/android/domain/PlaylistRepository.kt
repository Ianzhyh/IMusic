package com.ianmusica.android.domain

data class PlaylistDetailResult(
    val name: String,
    val coverUrl: String,
    val songs: List<Song>,
)

interface PlaylistRepository {
    suspend fun getPlaylistSongs(url: String): Pair<String, List<Song>>?
    suspend fun getRecommendPlaylists(): List<PlaylistPreview>
    suspend fun getToplist(): List<ToplistPreview>
    suspend fun getNewSongs(topId: Int = 27): List<Song>
    suspend fun getPlaylistDetail(dissId: String): List<Song>
    suspend fun getPlaylistDetailInfo(dissId: String): PlaylistDetailResult =
        PlaylistDetailResult(name = "", coverUrl = "", songs = getPlaylistDetail(dissId))

    /** 真实个性化「猜你喜欢 / 私人漫游电台」（`music.radioProxy.MbTrackRadioSvr.get_radio_track`）。 */
    suspend fun getGuessYouLikeSongs(count: Int = 20): List<Song> = emptyList()

    /** 真实「私人雷达」推荐歌曲（`music.recommend.TrackRelationServer.GetRadarSong`）。 */
    suspend fun getRadarSongs(page: Int = 1): List<Song> = emptyList()

    /** 真实「新碟上架」（`newalbum.NewAlbumServer.get_new_album_info`）。 */
    suspend fun getRealNewAlbums(limit: Int = 20): List<AlbumPreview> = emptyList()

    /** 真实「推荐新歌」（`newsong.NewSongServer.get_new_song_info`）。 */
    suspend fun getRealNewSongs(type: Int = 5): List<Song> = emptyList()

    /** 根据单曲获取「相似歌曲」推荐（`music.recommend.TrackRelationServer.GetSimilarSongs`）。 */
    suspend fun getSimilarSongs(songmid: String): List<Song> = emptyList()

    /** 发现页按真实 QQ 音乐歌单分类 ID 拉取热门歌单（`playlist.PlayListPlazaServer.get_playlist_by_category`）。 */
    suspend fun getCategoryPlaylists(categoryId: Int, limit: Int = 30): List<PlaylistPreview> = emptyList()

    /** 发现页热门分类标签列表（`music.web_category_svr.get_hot_category`）。 */
    suspend fun getHotCategories(): List<DiscoverCategory> = emptyList()
}
