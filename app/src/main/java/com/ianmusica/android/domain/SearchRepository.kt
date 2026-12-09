package com.ianmusica.android.domain

interface SearchRepository {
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
}
