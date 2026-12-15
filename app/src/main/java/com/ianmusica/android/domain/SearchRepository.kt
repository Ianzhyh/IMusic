package com.ianmusica.android.domain

interface SearchRepository {
    companion object {
        /** 类型搜索（歌单 / 用户）每页默认条数。 */
        const val DEFAULT_SEARCH_PAGE_SIZE = 10
    }

    /** 单曲搜索（腾讯 t=0）。 */
    suspend fun search(query: String): List<Song>

    /** 歌手搜索（腾讯 t=9）。 */
    suspend fun searchArtists(query: String): List<ArtistPreview>

    /** 专辑搜索（腾讯 t=8）。 */
    suspend fun searchAlbums(query: String): List<AlbumPreview>

    /** 热搜词（空搜索页展示，来自 `GetHotkeyForQQMusicMobile`）。 */
    suspend fun hotSearchWords(): List<String>

    /** 输入联想补全（`music.smartboxCgi.SmartBoxCgi.GetSmartBoxResult`）。 */
    suspend fun suggestions(query: String): List<String>

    // ------------------------------------------------------------ 类型搜索（可翻页）

    /**
     * 歌单搜索（CGI `DoSearchForQQMusicMobile`，`search_type=3`）。
     *
     * 返回 [SearchPage] 信封：调用方拿 [SearchPage.searchId] 与 [SearchPage.nextPage]
     * 原样回传即可连续翻页，[SearchPage.hasNext] 为 `false` 时终止。
     *
     * 默认实现返回空页 —— 既有的实现类与 mock 无需改动即可编译。
     */
    suspend fun searchPlaylists(
        query: String,
        page: Int = 1,
        num: Int = DEFAULT_SEARCH_PAGE_SIZE,
        searchId: String = "",
    ): SearchPage<PlaylistPreview> = SearchPage()

    /**
     * 用户搜索（CGI `DoSearchForQQMusicMobile`，`search_type=8`）。
     *
     * 默认实现返回空页，理由同上。
     */
    suspend fun searchUsers(
        query: String,
        page: Int = 1,
        num: Int = DEFAULT_SEARCH_PAGE_SIZE,
        searchId: String = "",
    ): SearchPage<SearchUserPreview> = SearchPage()

    /** 歌单搜索首页快捷方式（只要条目，丢弃翻页游标）。 */
    suspend fun searchPlaylistPreviews(query: String): List<PlaylistPreview> = emptyList()

    /** 用户搜索首页快捷方式（只要条目，丢弃翻页游标）。 */
    suspend fun searchUserPreviews(query: String): List<SearchUserPreview> = emptyList()

    /** MV 搜索（CGI `DoSearchForQQMusicMobile`，`search_type=4`）。 */
    suspend fun searchMvs(
        query: String,
        page: Int = 1,
        num: Int = 20,
        searchId: String = "",
    ): SearchPage<MvPreview> = SearchPage()

    /** MV 搜索快捷方式（只要条目）。 */
    suspend fun searchMvPreviews(query: String): List<MvPreview> = emptyList()

    /** 歌词搜索（CGI `DoSearchForQQMusicMobile`，`search_type=7`，按歌词片段反查歌曲）。 */
    suspend fun searchLyrics(
        query: String,
        page: Int = 1,
        num: Int = 20,
        searchId: String = "",
    ): SearchPage<LyricSearchMatch> = SearchPage()

    /** 歌词搜索快捷方式（只要条目）。 */
    suspend fun searchLyricMatches(query: String): List<LyricSearchMatch> = emptyList()
}
