package com.ianmusica.android.ui.listen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.AlbumArtistRepository
import com.ianmusica.android.domain.AlbumDetail
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.ArtistAlbumFilter
import com.ianmusica.android.domain.ArtistDetail
import com.ianmusica.android.domain.ArtistPreview
import com.ianmusica.android.domain.MvPreview
import com.ianmusica.android.domain.SingerPlazaFilter
import com.ianmusica.android.domain.Song
import com.ianmusica.android.network.DynamicCoverProtocol
import com.ianmusica.android.network.ResolvedDynamicCover
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 专辑详情的加载状态。 */
sealed interface AlbumUiState {
    data object Loading : AlbumUiState
    data class Success(val detail: AlbumDetail) : AlbumUiState
    data class Error(val message: String) : AlbumUiState
}

/** 歌手详情 + 歌曲懒加载与排序状态（order: 1=热门，0=最新）。 */
sealed interface ArtistUiState {
    data object Loading : ArtistUiState
    data class Success(
        val detail: ArtistDetail,
        val songs: List<Song> = emptyList(),
        val songsLoading: Boolean = false,
        val songsExhausted: Boolean = false,
        val sortOrder: Int = 1,
        val mvs: List<MvPreview> = emptyList(),
        val mvsTotal: Int = 0,
        val mvsLoading: Boolean = false,
        val mvsExhausted: Boolean = false,
        val albumFilterType: Int = ArtistAlbumFilter.ALL,
        val filteredAlbums: List<AlbumPreview>? = null,
        val albumsLoading: Boolean = false,
    ) : ArtistUiState

    data class Error(val message: String) : ArtistUiState
}

/**
 * 专辑页 / 歌手页的数据加载与排序切换。
 */
@HiltViewModel
class AlbumArtistViewModel @Inject constructor(
    private val repository: AlbumArtistRepository,
    private val dynamicCoverProtocol: DynamicCoverProtocol,
    private val appPreferences: AppPreferences,
) : ViewModel() {

    companion object {
        const val ARTIST_SONGS_PAGE_SIZE = 50
        const val SORT_HOT = 1
        const val SORT_LATEST = 0
    }

    private val _albumState = MutableStateFlow<AlbumUiState>(AlbumUiState.Loading)
    val albumState: StateFlow<AlbumUiState> = _albumState.asStateFlow()

    /** 专辑详情页 1:1 动态封面（静默异步解析，不阻塞曲目渲染）。 */
    private val _albumDynamicCover = MutableStateFlow<ResolvedDynamicCover?>(null)
    val albumDynamicCover: StateFlow<ResolvedDynamicCover?> = _albumDynamicCover.asStateFlow()
    private var albumDynamicCoverJob: Job? = null

    private val _artistState = MutableStateFlow<ArtistUiState>(ArtistUiState.Loading)
    val artistState: StateFlow<ArtistUiState> = _artistState.asStateFlow()

    /** 相似歌手：歌手页底部推荐，加载失败保持空列表（不阻塞主内容）。 */
    private val _similarArtists = MutableStateFlow<List<ArtistPreview>>(emptyList())
    val similarArtists: StateFlow<List<ArtistPreview>> = _similarArtists.asStateFlow()
    private var similarJob: Job? = null

    /** 歌手广场状态（发现页「热门歌手」横栏 + 分类筛选抽屉共用）。 */
    data class SingerPlazaUiState(
        val items: List<ArtistPreview> = emptyList(),
        val total: Int = 0,
        val area: Int = SingerPlazaFilter.AREA_ALL,
        val sex: Int = SingerPlazaFilter.SEX_ALL,
        val genre: Int = SingerPlazaFilter.GENRE_ALL,
        val page: Int = 1,
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        val hasMore: Boolean = true,
    )

    private val _singerPlazaState = MutableStateFlow(SingerPlazaUiState())
    val singerPlazaState: StateFlow<SingerPlazaUiState> = _singerPlazaState.asStateFlow()
    private var singerPlazaJob: Job? = null

    private var albumJob: Job? = null
    private var artistJob: Job? = null
    private var artistSongsJob: Job? = null
    private var artistMvsJob: Job? = null
    private var artistAlbumsJob: Job? = null
    private var artistPage = 1
    private var artistMvPage = 0

    fun loadAlbum(albummid: String) {
        if (albummid.isEmpty()) {
            _albumState.value = AlbumUiState.Error("专辑信息不完整")
            return
        }
        albumJob?.cancel()
        albumDynamicCoverJob?.cancel()
        _albumDynamicCover.value = null
        albumJob = viewModelScope.launch {
            _albumState.value = AlbumUiState.Loading
            val detail = repository.getAlbumDetail(albummid)
            _albumState.value = if (detail != null) {
                AlbumUiState.Success(detail)
            } else {
                AlbumUiState.Error("专辑加载失败，请重试")
            }
            if (detail != null) {
                loadAlbumDynamicCover(albummid, detail)
            }
        }
    }

    private fun loadAlbumDynamicCover(albummid: String, detail: AlbumDetail) {
        if (!appPreferences.dynamicCoverEnabledStateFlow.value) return
        albumDynamicCoverJob?.cancel()
        albumDynamicCoverJob = viewModelScope.launch {
            val firstSongMid = detail.songs.firstOrNull()?.id.orEmpty()
            val resolved = runCatching {
                dynamicCoverProtocol.resolveCover(
                    songMid = firstSongMid,
                    albumMid = albummid,
                    coverUrl = detail.coverUrl,
                    title = detail.songs.firstOrNull()?.title.orEmpty(),
                    albumName = detail.name,
                    artist = detail.artist,
                    wifiOnly = appPreferences.dynamicCoverWifiOnlyStateFlow.value,
                    preferSquare = true,
                )
            }.getOrNull()
            _albumDynamicCover.value = resolved
        }
    }

    fun loadArtist(singermid: String, name: String) {
        if (singermid.isEmpty()) {
            _artistState.value = ArtistUiState.Error("歌手信息不完整")
            return
        }
        artistJob?.cancel()
        artistSongsJob?.cancel()
        artistMvsJob?.cancel()
        artistAlbumsJob?.cancel()
        artistPage = 1
        artistMvPage = 0
        artistJob = viewModelScope.launch {
            _artistState.value = ArtistUiState.Loading
            val detail = repository.getArtistDetail(singermid, name)
            if (detail == null) {
                _artistState.value = ArtistUiState.Error("歌手信息加载失败，请重试")
                return@launch
            }
            _artistState.value = ArtistUiState.Success(detail, sortOrder = SORT_HOT)
            loadArtistSongsPage(singermid, detail.name, nextPage = false, order = SORT_HOT)
            loadArtistMvsPage(singermid, detail.name, nextPage = false)
            loadSimilarArtists(singermid)
        }
    }

    /** 懒加载歌手真实 MV 列表（`MvService.MvInfoProServer.GetSingerMvList`）。 */
    fun loadArtistMvsPage(singermid: String, artistName: String, nextPage: Boolean = false) {
        val current = _artistState.value as? ArtistUiState.Success ?: return
        if (current.mvsLoading || (nextPage && current.mvsExhausted)) return
        val targetPage = if (nextPage) artistMvPage + 1 else 1
        artistMvsJob?.cancel()
        artistMvsJob = viewModelScope.launch {
            _artistState.value = current.copy(mvsLoading = true)
            val result = try {
                repository.getArtistMvs(
                    singermid = singermid,
                    artistName = artistName,
                    page = targetPage,
                    limit = 20,
                    order = SORT_HOT,
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                com.ianmusica.android.domain.ArtistMvPage(emptyList())
            }
            val latest = _artistState.value as? ArtistUiState.Success ?: return@launch
            if (latest.detail.id != singermid) return@launch
            artistMvPage = targetPage
            val merged = if (nextPage) {
                val seen = HashSet<String>(latest.mvs.size * 2)
                for (m in latest.mvs) seen.add(m.vid)
                val fresh = result.items.filter { seen.add(it.vid) }
                if (fresh.isEmpty()) latest.mvs else latest.mvs + fresh
            } else {
                result.items
            }
            _artistState.value = latest.copy(
                mvs = merged,
                mvsTotal = maxOf(latest.mvsTotal, result.total, merged.size),
                mvsLoading = false,
                mvsExhausted = !result.hasMore || result.items.isEmpty(),
            )
        }
    }

    /** 加载/筛选发现页歌手广场（`music.musichallSinger.SingerList.GetSingerListIndex`）。 */
    fun loadSingerPlaza(
        area: Int = _singerPlazaState.value.area,
        sex: Int = _singerPlazaState.value.sex,
        genre: Int = _singerPlazaState.value.genre,
        force: Boolean = false,
    ) {
        val cur = _singerPlazaState.value
        if (!force && cur.items.isNotEmpty() && cur.area == area && cur.sex == sex && cur.genre == genre) return
        singerPlazaJob?.cancel()
        _singerPlazaState.value = cur.copy(
            area = area,
            sex = sex,
            genre = genre,
            page = 1,
            loading = true,
            loadingMore = false,
            items = if (cur.area == area && cur.sex == sex && cur.genre == genre) cur.items else emptyList(),
        )
        singerPlazaJob = viewModelScope.launch {
            val result = try {
                repository.getSingerPlazaList(area = area, sex = sex, genre = genre, page = 1, limit = 40)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                com.ianmusica.android.domain.SingerPlazaPage(emptyList())
            }
            _singerPlazaState.value = SingerPlazaUiState(
                items = result.items,
                total = result.total,
                area = area,
                sex = sex,
                genre = genre,
                page = 1,
                loading = false,
                loadingMore = false,
                hasMore = result.hasMore,
            )
        }
    }

    fun loadMoreSingerPlaza() {
        val cur = _singerPlazaState.value
        if (cur.loading || cur.loadingMore || !cur.hasMore) return
        val nextPage = cur.page + 1
        _singerPlazaState.value = cur.copy(loadingMore = true)
        singerPlazaJob = viewModelScope.launch {
            val result = try {
                repository.getSingerPlazaList(
                    area = cur.area,
                    sex = cur.sex,
                    genre = cur.genre,
                    page = nextPage,
                    limit = 40,
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                com.ianmusica.android.domain.SingerPlazaPage(emptyList())
            }
            val latest = _singerPlazaState.value
            if (latest.area != cur.area || latest.sex != cur.sex || latest.genre != cur.genre) return@launch
            val seen = HashSet<String>(latest.items.size * 2)
            for (s in latest.items) seen.add(s.id)
            val fresh = result.items.filter { seen.add(it.id) }
            val merged = if (fresh.isEmpty()) latest.items else latest.items + fresh
            _singerPlazaState.value = latest.copy(
                items = merged,
                total = maxOf(latest.total, result.total),
                page = nextPage,
                loadingMore = false,
                hasMore = result.hasMore && result.items.isNotEmpty(),
            )
        }
    }

    /** 相似歌手与主内容并行加载，失败静默（列表保持为空）。 */
    fun loadSimilarArtists(singermid: String) {
        if (singermid.isEmpty()) return
        similarJob?.cancel()
        similarJob = viewModelScope.launch {
            _similarArtists.value = emptyList()
            _similarArtists.value = try {
                repository.getSimilarArtists(singermid)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    /** 切换歌手专辑类型筛选（全部 / 录音室 / 现场 / EP），真实调用 `GetAlbumList(types=[...])`。 */
    fun setArtistAlbumFilter(singermid: String, artistName: String, filterType: Int) {
        val current = _artistState.value as? ArtistUiState.Success ?: return
        if (current.albumFilterType == filterType && !current.albumsLoading) return
        artistAlbumsJob?.cancel()
        if (filterType == ArtistAlbumFilter.ALL) {
            _artistState.value = current.copy(
                albumFilterType = ArtistAlbumFilter.ALL,
                filteredAlbums = null,
                albumsLoading = false,
            )
            return
        }
        _artistState.value = current.copy(
            albumFilterType = filterType,
            filteredAlbums = null,
            albumsLoading = true,
        )
        artistAlbumsJob = viewModelScope.launch {
            val loaded = try {
                repository.getArtistAlbums(
                    singermid = singermid,
                    artistName = artistName,
                    filterType = filterType,
                    page = 1,
                    limit = 60,
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            val latest = _artistState.value as? ArtistUiState.Success ?: return@launch
            if (latest.detail.id != singermid || latest.albumFilterType != filterType) return@launch
            _artistState.value = latest.copy(
                filteredAlbums = loaded,
                albumsLoading = false,
            )
        }
    }

    fun setArtistSortOrder(singermid: String, name: String, order: Int) {
        val current = _artistState.value as? ArtistUiState.Success ?: return
        if (current.sortOrder == order && current.songs.isNotEmpty()) return
        artistPage = 1
        _artistState.value = current.copy(
            sortOrder = order,
            songs = emptyList(),
            songsExhausted = false,
            songsLoading = false,
        )
        loadArtistSongsPage(singermid, name, nextPage = false, order = order)
    }

    fun loadArtistSongsPage(
        singermid: String,
        name: String,
        nextPage: Boolean = false,
        order: Int? = null,
    ) {
        val current = _artistState.value as? ArtistUiState.Success ?: return
        val effectiveOrder = order ?: current.sortOrder
        if (current.songsLoading || (nextPage && current.songsExhausted)) return
        artistSongsJob?.cancel()
        artistSongsJob = viewModelScope.launch {
            _artistState.value = current.copy(songsLoading = true, sortOrder = effectiveOrder)
            val page = if (nextPage) artistPage + 1 else 1
            val songs = repository.getArtistSongs(
                singermid = singermid,
                name = name,
                page = page,
                limit = ARTIST_SONGS_PAGE_SIZE,
                order = effectiveOrder,
            )
            val latest = _artistState.value as? ArtistUiState.Success ?: return@launch
            if (latest.sortOrder != effectiveOrder) return@launch
            if (songs.isEmpty()) {
                _artistState.value = latest.copy(
                    songsLoading = false,
                    songsExhausted = true,
                )
            } else {
                artistPage = page
                val merged = if (nextPage) {
                    val seen = HashSet<String>(latest.songs.size * 2)
                    for (s in latest.songs) seen.add(s.id)
                    val fresh = songs.filter { seen.add(it.id) }
                    if (fresh.isEmpty()) latest.songs else latest.songs + fresh
                } else {
                    songs
                }
                _artistState.value = latest.copy(
                    songs = merged,
                    songsLoading = false,
                    songsExhausted = songs.size < ARTIST_SONGS_PAGE_SIZE,
                )
            }
        }
    }
}
