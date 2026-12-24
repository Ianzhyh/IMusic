package com.ianmusica.android.domain

import androidx.compose.runtime.Immutable

@Immutable
data class PlaylistDetailResult(
    val name: String,
    val coverUrl: String,
    val songs: List<Song>,
)

interface PlaylistRepository {
    suspend fun getPlaylistSongs(url: String): Pair<String, List<Song>>?
    suspend fun getRecommendPlaylists(): List<PlaylistPreview>
    suspend fun getToplist(): List<ToplistPreview>
    /** 官方分组排行榜（`musicToplist.ToplistInfoServer.GetAll` 保留巅峰榜/地区榜/特色榜/全球榜 4 组）。 */
    suspend fun getToplistGroups(): List<ToplistGroup> = emptyList()
    suspend fun getNewSongs(topId: Int = 27): List<Song>
    suspend fun getPlaylistDetail(dissId: String): List<Song>
    suspend fun getPlaylistDetailInfo(dissId: String): PlaylistDetailResult =
        PlaylistDetailResult(name = "", coverUrl = "", songs = getPlaylistDetail(dissId))

    /** 真实首页推荐流精选卡片（`music.recommend.RecommendFeed.get_recommend_feed`，Android 通道支持分页）。 */
    suspend fun getHomeRecommendFeed(maxPages: Int = 2): List<HomeFeedCard> = emptyList()

    /** 独立「编辑严选」真实歌单源（歌单广场第 2 页偏移 + 官方精选标签，不与「推荐歌单」复用切片）。 */
    suspend fun getEditorPickPlaylists(limit: Int = 24): List<PlaylistPreview> = emptyList()

    /** 真实个性化「猜你喜欢 / 私人漫游电台」（`music.radioProxy.MbTrackRadioSvr.get_radio_track`）。 */
    suspend fun getGuessYouLikeSongs(count: Int = 30): List<Song> = emptyList()

    /** 真实「私人雷达」推荐歌曲（`music.recommend.TrackRelationServer.GetRadarSong`）。 */
    suspend fun getRadarSongs(page: Int = 1): List<Song> = emptyList()

    /** 带用户红心/常听种子与 `HasMore` 信号的私人雷达分页接口。 */
    suspend fun getRadarSongsPage(
        page: Int = 1,
        favSongIds: List<Long> = emptyList(),
        entranceSongIds: List<Long> = emptyList(),
    ): RadarPageResult = RadarPageResult(songs = getRadarSongs(page), hasMore = false)

    /** 真实「新碟上架」（`newalbum.NewAlbumServer.get_new_album_info`）。 */
    suspend fun getRealNewAlbums(limit: Int = 20): List<AlbumPreview> = emptyList()

    /** 按地区拉取真实「新碟上架」（1=内地, 2=港台, 3=欧美, 4=韩国, 5=日本）。 */
    suspend fun getRealNewAlbumsByArea(area: Int, limit: Int = 20): List<AlbumPreview> =
        getRealNewAlbums(limit)

    /** 真实「推荐新歌」（`newsong.NewSongServer.get_new_song_info`：1=内地, 2=欧美, 3=日本, 4=韩国, 5=最新, 6=港台）。 */
    suspend fun getRealNewSongs(type: Int = 5): List<Song> = emptyList()

    /** 纯华语新歌（并行聚合 `type=1` 内地与 `type=6` 港台，杜绝全语种混入英文/日韩曲目）。 */
    suspend fun getChineseNewSongs(): List<Song> = getRealNewSongs(1)

    /** 查询本地缓存中已知的歌曲数字 songId（供私人雷达种子使用，零额外网络 RTT）。 */
    fun getCachedSongNumericIds(songmids: List<String>, maxCount: Int = 20): List<Long> = emptyList()

    /** 根据单曲获取「相似歌曲」推荐（`music.recommend.TrackRelationServer.GetSimilarSongs`）。 */
    suspend fun getSimilarSongs(songmid: String): List<Song> = emptyList()

    /** 发现页按真实 QQ 音乐歌单分类 ID 拉取热门歌单（`playlist.PlayListPlazaServer.get_playlist_by_category`）。 */
    suspend fun getCategoryPlaylists(categoryId: Int, limit: Int = 30): List<PlaylistPreview> = emptyList()

    /** 发现页热门分类标签列表（`music.web_category_svr.get_hot_category`）。 */
    suspend fun getHotCategories(): List<DiscoverCategory> = emptyList()
}
