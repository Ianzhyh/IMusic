package com.ianmusica.android.ui.listen

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope

import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.domain.SearchRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

import com.ianmusica.android.domain.*

@Immutable
sealed interface HomeUiState {
    object Loading : HomeUiState
    @Immutable
    data class Error(val message: String) : HomeUiState
    @Immutable
    data class Success(
        val playlists: List<PlaylistPreview> = emptyList(),
        /** 独立「编辑严选」真实歌单源（歌单广场第 2 页 + 官方精选标签，不与「推荐歌单」复用）。 */
        val editorPicks: List<PlaylistPreview> = emptyList(),
        /** 真实 QQ 音乐首页推荐流卡片（Android 通道 RecommendFeed 下发的场景/精选歌单卡）。 */
        val heroFeedCards: List<HomeFeedCard> = emptyList(),
        val toplists: List<ToplistPreview> = emptyList(),
        /** 完整分组排行榜（巅峰榜 / 地区榜 / 特色榜 / 全球榜）。 */
        val toplistGroups: List<ToplistGroup> = emptyList(),
        /** 纯华语新歌（`type=1 内地` + `type=6 港台` 并行聚合，最多 30 首，绝不混入英文歌）。 */
        val newSongsCn: List<Song> = emptyList(),
        /** 懂你的新歌（在纯华语新歌中按用户红心/常听歌手加权前置排序）。 */
        val personalizedNewSongs: List<Song> = emptyList(),
        /** 欧美新歌（`type=2`，供顶部 Hero 分语种卡片使用）。 */
        val westernNewSongs: List<Song> = emptyList(),
        /** 私人雷达（带用户红心/常听种子按 `HasMore` 分页拉足 30 首，不足才用飙升榜兜底）。 */
        val risingSongs: List<Song> = emptyList(),
        /** 每日 30 首（Android 猜你喜欢电台多轮凑足 30 首，不足才用热歌榜兜底）。 */
        val hotSongs: List<Song> = emptyList(),
        /** 根据你常听的歌单推荐（相似推荐 + 猜你喜欢 + 私人雷达，拉足 30 首）。 */
        val forYouSongs: List<Song> = emptyList(),
        /** 新碟上架：真实 QQ 音乐新碟接口（不足时回退从华语新歌提取）。 */
        val newAlbums: List<AlbumPreview> = emptyList(),
        /**
         * 「常听」：账号云端真实听歌排行（周榜 ∪ 月榜，按 `listenCnt` 降序）；
         * 未登录或云端榜单为空时回退到本地真实播放次数倒序。
         */
        val frequentSongs: List<Song> = emptyList(),
        /** 常听模块的每条曲目对应的真实收听次数（songmid → count），供 UI 展示。 */
        val frequentListenCounts: Map<String, Int> = emptyMap(),
        /** 常听数据是否来自账号云端（false = 本地播放次数兜底）。 */
        val frequentFromCloud: Boolean = false,
    ) : HomeUiState
}

@Immutable
sealed interface CategorySearchState {
    object Idle : CategorySearchState
    object Loading : CategorySearchState
    @Immutable
    data class Success(
        val songs: List<Song> = emptyList(),
        val playlists: List<PlaylistPreview> = emptyList(),
    ) : CategorySearchState
    @Immutable
    data class Error(val message: String) : CategorySearchState
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val playlistProtocol: PlaylistRepository,
    private val searchProtocol: SearchRepository,
    private val appPreferences: com.ianmusica.android.data.AppPreferences,
    private val musicRepository: com.ianmusica.android.data.repository.MusicRepository,
    private val accountRepository: com.ianmusica.android.data.repository.QQAccountRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = combine(
        _uiState,
        musicRepository.playCountsFlow.onStart { emit(emptyMap()) },
    ) { state, localCounts ->
        mergeHomePlayCounts(state, localCounts)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState.Loading)

    private val _categorySearchState = MutableStateFlow<CategorySearchState>(CategorySearchState.Idle)
    val categorySearchState: StateFlow<CategorySearchState> = _categorySearchState.asStateFlow()

    /** 发现页「新碟与新歌」地区分栏状态（0=新碟 / 1=新歌；region: 0=内地, 1=港台, 2=欧美, 3=韩国, 4=日本）。 */
    @Immutable
    data class NewReleasesUiState(
        val tab: Int = 0,
        val regionIndex: Int = 0,
        val albums: List<AlbumPreview> = emptyList(),
        val songs: List<Song> = emptyList(),
        val loading: Boolean = false,
    )

    private val _newReleasesState = MutableStateFlow(NewReleasesUiState())
    val newReleasesState: StateFlow<NewReleasesUiState> = _newReleasesState.asStateFlow()
    private val newAlbumsCache = mutableMapOf<Int, List<AlbumPreview>>()
    private val newSongsCache = mutableMapOf<Int, List<Song>>()
    private var newReleasesJob: Job? = null

    fun loadNewReleases(
        tab: Int = _newReleasesState.value.tab,
        regionIndex: Int = _newReleasesState.value.regionIndex,
        force: Boolean = false,
    ) {
        val safeRegion = regionIndex.coerceIn(0, 4)
        val albumArea = safeRegion + 1 // 1=内地 2=港台 3=欧美 4=韩国 5=日本
        val songType = when (safeRegion) {
            0 -> 1 // 内地
            1 -> 6 // 港台
            2 -> 2 // 欧美
            3 -> 4 // 韩国
            else -> 3 // 日本
        }
        val cachedAlbums = newAlbumsCache[safeRegion]
        val cachedSongs = newSongsCache[safeRegion]
        val needFetch = force || (tab == 0 && cachedAlbums == null) || (tab == 1 && cachedSongs == null)
        _newReleasesState.value = NewReleasesUiState(
            tab = tab,
            regionIndex = safeRegion,
            albums = cachedAlbums.orEmpty(),
            songs = cachedSongs.orEmpty(),
            loading = needFetch,
        )
        if (!needFetch) return
        newReleasesJob?.cancel()
        newReleasesJob = viewModelScope.launch {
            if (tab == 0) {
                val list = safeSource("区域新碟($albumArea)") {
                    playlistProtocol.getRealNewAlbumsByArea(area = albumArea, limit = 30)
                }
                if (list.isNotEmpty()) newAlbumsCache[safeRegion] = list
                val latest = _newReleasesState.value
                if (latest.tab == 0 && latest.regionIndex == safeRegion) {
                    _newReleasesState.value = latest.copy(albums = list, loading = false)
                }
            } else {
                val list = safeSource("区域新歌($songType)") {
                    playlistProtocol.getRealNewSongs(type = songType)
                }
                if (list.isNotEmpty()) newSongsCache[safeRegion] = list
                val latest = _newReleasesState.value
                if (latest.tab == 1 && latest.regionIndex == safeRegion) {
                    _newReleasesState.value = latest.copy(songs = list, loading = false)
                }
            }
        }
    }

    // ---- 首页可编辑布局 ----

    /**
     * 本地即时的布局状态。以它为准做增删改，再异步落盘，
     * 避免连续点击 ↑/↓ 时因为读取尚未回流的 DataStore 值而丢更新。
     */
    private val _homeLayout = MutableStateFlow(HomeLayout())
    val homeLayout: StateFlow<HomeLayout> = _homeLayout.asStateFlow()

    private val _editMode = MutableStateFlow(false)
    val editMode: StateFlow<Boolean> = _editMode.asStateFlow()

    // 所有被 init 协程立即读取/写入的状态属性必须声明在 init 块之前，
    // 否则 Dispatchers.Main.immediate 在构造期同步进入协程时会触发 NPE。
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    /** 当前进行中的首页拉取任务与单调代际号：确保新请求取消旧请求且旧结果绝不覆盖新状态。 */
    private var homeFetchJob: Job? = null
    private var homeFetchGeneration: Long = 0L
    private var lastObservedAccountIdentity: String? = null
    private var lastFetchAccountIdentity: String? = null

    /**
     * 是否已经从磁盘读到过布局。
     *
     * `_homeLayout` 的初值是默认布局，而 DataStore 的读取是异步的：在它到达之前
     * 用户如果做了任何改动（比如冷启动后立刻点「自定义 → 隐藏」），
     * 旧实现会基于**默认布局**算新值并落盘，把用户存好的顺序 / 隐藏 / 标题 / 密度 / 圆角全部覆盖掉。
     */
    private var layoutLoaded = false

    /** 尚未落盘的本地改动数量。 */
    private var pendingSaves = 0

    /**
     * 落盘失败时保留的本地布局。在写成功之前它是权威值：
     * 否则之后任意一次无关的 DataStore 写入（主题 / Cookie / 搜索历史与首页布局共用同一个 store）
     * 都会把磁盘上的旧 JSON 回流上来，界面会莫名其妙跳回旧布局。
     */
    private var unsavedLayout: HomeLayout? = null

    init {
        viewModelScope.launch {
            appPreferences.homeLayoutFlow.collect { stored ->
                // 读到过磁盘值之后才允许 mutate 写回（见 layoutLoaded）
                layoutLoaded = true
                // 有本地改动还没落盘时忽略回流值。
                // 否则连点 ↑/↓ 时：save#1 先落盘并回流，会把已经显示 save#2 结果的界面
                // 短暂拽回 save#1 的状态 —— 肉眼就是「点完跳一下再跳回来」。
                // 落盘失败时（unsavedLayout != null）同样忽略：磁盘上的旧 JSON 不能覆盖用户的新布局。
                if (pendingSaves == 0 && unsavedLayout == null) _homeLayout.value = stored
            }
        }
        // 冷启动先等 DataStore 完成首次 Cookie 解密（有超时兜底），避免游客态→登录态连拉两次首页；
        // 后续仅在账号身份（已登录 uin / 未登录 ""）真正变化时刷新，忽略同账号 token 轮换。
        viewModelScope.launch {
            startHomeDataObservation()
        }
    }

    private suspend fun startHomeDataObservation() {
        withTimeoutOrNull(COOKIE_HYDRATION_WAIT_MS) {
            appPreferences.cookieHydratedFlow.first { it }
        }
        val initialIdentity = extractHomeAccountIdentity(appPreferences.cookieStateFlow.value)
        lastObservedAccountIdentity = initialIdentity
        if (homeFetchGeneration == 0L || initialIdentity != lastFetchAccountIdentity) {
            launchHomeFetch(
                isRefresh = _uiState.value is HomeUiState.Success,
                fromUserRefresh = false,
            )
        }
        appPreferences.cookieStateFlow
            .map(::extractHomeAccountIdentity)
            .distinctUntilChanged()
            .collect { identity ->
                if (identity == lastObservedAccountIdentity) return@collect
                lastObservedAccountIdentity = identity
                launchHomeFetch(isRefresh = true, fromUserRefresh = false)
            }
    }

    fun setEditMode(enabled: Boolean) {
        _editMode.value = enabled
    }

    fun toggleEditMode() {
        _editMode.value = !_editMode.value
    }

    fun moveModuleUp(id: HomeModuleId) = mutate { it.moveModuleUp(id) }

    fun moveModuleDown(id: HomeModuleId) = mutate { it.moveModuleDown(id) }

    fun moveVisibleModule(fromVisibleIndex: Int, toVisibleIndex: Int) =
        mutate { it.moveVisibleModule(fromVisibleIndex, toVisibleIndex) }

    fun toggleModuleVisible(id: HomeModuleId) = mutate { it.toggleVisible(id) }

    fun updateModuleConfig(config: HomeModuleConfig) = mutate { it.updateConfig(config) }

    fun setDensity(density: HomeDensity) = mutate { it.copy(appearance = it.appearance.copy(density = density)) }

    fun setRadius(radiusDp: Int) = mutate { it.copy(appearance = it.appearance.copy(radiusDp = radiusDp)) }

    /**
     * 应用预设：只改可见集合，保留外观与各模块的自定义配置。
     * 必须传当前布局作为 base，否则会把用户调好的密度/圆角/自定义标题一起重置。
     */
    fun applyPreset(preset: HomePreset) = mutate { HomeLayoutDefaults.preset(preset, it) }

    /** 恢复默认布局（顺序 + 全部可见 + 默认外观）。 */
    fun resetHomeLayout() = mutate { HomeLayout() }

    private fun mutate(block: (HomeLayout) -> HomeLayout) {
        viewModelScope.launch {
            // 布局还没从磁盘读出来时先等它（通常只有几毫秒）：
            // 绝不能拿内存里的默认布局当基线去覆盖用户的存档。
            if (!layoutLoaded) {
                val stored = appPreferences.homeLayoutFlow.first()
                layoutLoaded = true
                if (pendingSaves == 0 && unsavedLayout == null) _homeLayout.value = stored
            }
            val next = block(_homeLayout.value)
            _homeLayout.value = next
            pendingSaves++
            try {
                appPreferences.saveHomeLayout(next)
                unsavedLayout = null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // 旧实现是 try/finally 没有 catch：DataStore 写失败（磁盘满 / IO 异常）时
                // 异常会逃出 viewModelScope（Main.immediate）→ 未捕获异常 → 整个 App 闪退。
                // 现在只记日志并保留本地布局，下一次编辑会重新尝试落盘。
                android.util.Log.e("HomeViewModel", "首页布局保存失败，先保留本地布局", e)
                unsavedLayout = next
            } finally {
                // 落盘成功或失败都要递减，避免计数卡住导致后续回流值永远被忽略
                pendingSaves--
            }
        }
    }

    fun refresh() {
        if (_isRefreshing.value) return
        launchHomeFetch(isRefresh = true, fromUserRefresh = true)
    }

    fun fetchHomeData() {
        launchHomeFetch(isRefresh = false, fromUserRefresh = false)
    }

    private fun launchHomeFetch(isRefresh: Boolean, fromUserRefresh: Boolean) {
        val gen = ++homeFetchGeneration
        homeFetchJob?.cancel()
        lastFetchAccountIdentity = extractHomeAccountIdentity(appPreferences.cookieStateFlow.value)
        if (!isRefresh) {
            _uiState.update { HomeUiState.Loading }
        }
        _isRefreshing.value = fromUserRefresh
        homeFetchJob = viewModelScope.launch {
            try {
                fetchHomeDataInternal(isRefresh = isRefresh, generation = gen)
            } finally {
                if (gen == homeFetchGeneration) {
                    _isRefreshing.value = false
                }
            }
        }
    }

    private suspend fun fetchHomeDataInternal(isRefresh: Boolean, generation: Long) {
        try {
            // 使用 supervisorScope 避免单个请求失败导致 "Parent job is Cancelling" 连锁崩溃
            kotlinx.coroutines.supervisorScope {
                // 100% 真实 QQ 音乐 API：Android 通道 RecommendFeed / 独立编辑严选 / 猜你喜欢电台(30首) /
                // 带种子 HasMore 分页私人雷达(30首) / 纯华语新歌(type=1 内地 + type=6 港台) / 欧美新歌(type=2) / 真实新碟 / 巅峰榜
                val playlistsDeferred = async { safeSource("推荐歌单") { playlistProtocol.getRecommendPlaylists() } }
                val editorPicksDeferred = async { safeSource("编辑严选") { playlistProtocol.getEditorPickPlaylists(24) } }
                val heroFeedDeferred = async { safeSource("首页精选流") { playlistProtocol.getHomeRecommendFeed(maxPages = 2) } }
                val toplistGroupsDeferred = async { safeSource("分组排行榜") { playlistProtocol.getToplistGroups() } }
                val guessDeferred = async { safeSource("猜你喜欢电台") { playlistProtocol.getGuessYouLikeSongs(DAILY_30_LIMIT) } }
                val chineseNewSongsDeferred = async { safeSource("纯华语新歌") { playlistProtocol.getChineseNewSongs() } }
                val westernNewSongsDeferred = async { safeSource("欧美新歌") { playlistProtocol.getRealNewSongs(2) } }
                val realNewAlbumsDeferred = async { safeSource("真实新碟") { playlistProtocol.getRealNewAlbums(NEW_ALBUM_LIMIT) } }
                val mainlandToplistDeferred = async { safeSource("内地榜") { playlistProtocol.getNewSongs(MAINLAND_TOPLIST_ID) } }
                val risingToplistDeferred = async { safeSource("飙升榜") { playlistProtocol.getNewSongs(RISING_TOPLIST_ID) } }
                val hotToplistDeferred = async { safeSource("热歌榜") { playlistProtocol.getNewSongs(HOT_SONG_TOPLIST_ID) } }
                val similarForYouDeferred = async { safeSource("相似推荐") { loadSongsForYou() } }
                val frequentDeferred = async { safeFrequent() }
                val radarDeferred = async { safeSource("私人雷达") { loadRadarSongs() } }

                val playlists = playlistsDeferred.await()
                val rawEditorPicks = editorPicksDeferred.await()
                val heroFeedCards = heroFeedDeferred.await()
                val fetchedGroups = toplistGroupsDeferred.await()
                val toplists = if (fetchedGroups.isNotEmpty()) {
                    fetchedGroups.flatMap { it.toplists }
                } else {
                    safeSource("排行榜") { playlistProtocol.getToplist() }
                }
                val toplistGroups = if (fetchedGroups.isNotEmpty()) {
                    fetchedGroups
                } else if (toplists.isNotEmpty()) {
                    listOf(ToplistGroup(groupName = "巅峰榜", toplists = toplists))
                } else {
                    emptyList()
                }
                val guessSongs = guessDeferred.await()
                val chineseNewSongs = chineseNewSongsDeferred.await()
                val westernNewSongs = westernNewSongsDeferred.await().take(DAILY_30_LIMIT)
                val realNewAlbums = realNewAlbumsDeferred.await()
                val mainlandToplist = mainlandToplistDeferred.await()
                val risingToplist = risingToplistDeferred.await()
                val hotToplist = hotToplistDeferred.await()
                val similarForYou = similarForYouDeferred.await()
                val frequent = frequentDeferred.await()
                val radarSongs = radarDeferred.await()

                // 纯华语新歌：仅使用 type=1(内地)+type=6(港台)，空时才回落内地榜(topId=5)，彻底杜绝英文歌混入
                val newSongsCn = mergeSongs(
                    minCount = DAILY_30_LIMIT,
                    limit = DAILY_30_LIMIT,
                    chineseNewSongs,
                    mainlandToplist,
                )
                // 「懂你的新歌」：把用户红心/常听歌手的作品在纯华语新歌中置顶加权，打造差异化体验
                val preferredArtists = buildPreferredArtistSet(frequent.songs)
                val personalizedNewSongs = personalizeNewSongs(newSongsCn, preferredArtists)

                // 「私人雷达」：真实雷达按 HasMore 拉足 30 首，不足才由飙升榜与内地榜补齐
                val risingSongs = mergeSongs(
                    minCount = RADAR_MIN_COUNT,
                    limit = FOR_YOU_LIMIT,
                    radarSongs,
                    risingToplist,
                    mainlandToplist,
                )
                // 「每日 30 首」：猜你喜欢电台拉满 30 首，不足由热歌榜补齐
                val hotSongs = mergeSongs(
                    minCount = DAILY_30_LIMIT,
                    limit = DAILY_30_LIMIT,
                    guessSongs,
                    hotToplist,
                    newSongsCn,
                )
                // 「根据你常听的歌单推荐」：相似推荐 + 猜你喜欢 + 私人雷达，拉足 30 首
                val forYouSongs = mergeSongs(
                    minCount = FOR_YOU_LIMIT,
                    limit = FOR_YOU_LIMIT,
                    similarForYou,
                    guessSongs,
                    radarSongs,
                    hotToplist,
                )
                // 独立「编辑严选」：剔除已出现在推荐歌单前 15 的重复歌单，确保两大板块内容独立
                val primaryPlaylistIds = playlists.take(15).mapTo(HashSet()) { it.id }
                val editorPicks = rawEditorPicks.filterNot { it.id in primaryPlaylistIds }
                    .ifEmpty { rawEditorPicks }
                val newAlbums = realNewAlbums.ifEmpty { buildNewAlbums(newSongsCn) }

                // 全部为空说明网络/接口整体不可用，此时报错才有意义
                if (generation != homeFetchGeneration) return@supervisorScope
                if (playlists.isEmpty() && toplists.isEmpty() &&
                    newSongsCn.isEmpty() && risingSongs.isEmpty() && hotSongs.isEmpty() &&
                    forYouSongs.isEmpty() && frequent.songs.isEmpty()
                ) {
                    if (!isRefresh || _uiState.value !is HomeUiState.Success) {
                        _uiState.update { HomeUiState.Error("没有加载到任何内容，请检查网络或 Cookie") }
                    }
                } else {
                    _uiState.update {
                        HomeUiState.Success(
                            playlists = playlists,
                            editorPicks = editorPicks,
                            heroFeedCards = heroFeedCards,
                            toplists = toplists,
                            toplistGroups = toplistGroups,
                            newSongsCn = newSongsCn,
                            personalizedNewSongs = personalizedNewSongs,
                            westernNewSongs = westernNewSongs,
                            risingSongs = risingSongs,
                            hotSongs = hotSongs,
                            forYouSongs = forYouSongs,
                            newAlbums = newAlbums,
                            frequentSongs = frequent.songs,
                            frequentListenCounts = frequent.counts,
                            frequentFromCloud = frequent.fromCloud,
                        )
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (generation != homeFetchGeneration) return
            if (!isRefresh || _uiState.value !is HomeUiState.Success) {
                _uiState.update { HomeUiState.Error(message = e.message ?: "加载失败") }
            }
        }
    }

    /**
     * 多源渐进式合并：按 [sources] 顺序追加，去重（按 `Song.id`），直到攒够 [minCount] 首或源用尽。
     *
     * 为什么不是 `a.ifEmpty { b }`：`ifEmpty` 只看「**完全**为空」。相似推荐/雷达这类接口单次
     * 只给 3~5 首，一旦它们返回非空，`ifEmpty` 就永不回退，模块会永远停在 5 首 —— 这正是
     * 「雷达和推荐只显示 5 首」的根因。改成累计合并后，主源不足会自动用下一源补齐。
     *
     * @param minCount 达到该数量即停止合并（避免把推荐做成全是榜单）
     * @param limit 最终展示上限
     */
    private fun mergeSongs(
        minCount: Int,
        limit: Int,
        vararg sources: List<Song>,
    ): List<Song> {
        val out = LinkedHashMap<String, Song>()
        for (source in sources) {
            // 仅在切换到下一个兜底源之前检查是否已攒够 minCount：
            // 主源本身若已有 30 首应完整保留至 limit，绝不在内层循环按 minCount 腰斩。
            if (out.size >= minCount) break
            for (song in source) {
                if (song.id.isBlank()) continue
                out.putIfAbsent(song.id, song)
                if (out.size >= limit) break
            }
        }
        return out.values.take(limit)
    }

    /**
     * 私人雷达：从用户红心与最近播放中提取已知数字 songId 作为 `FavSongs` / `EntranceSongs` 种子，
     * 依据服务端 `HasMore` 分页拉足 [RADAR_MIN_COUNT]（30 首），单源不足或无更多时平滑停止。
     */
    private suspend fun loadRadarSongs(): List<Song> {
        val favSeedMids = runCatching {
            musicRepository.favoriteSongsFlow.first().take(20).map { it.songmid }
        }.getOrDefault(emptyList())
        val recentSeedMids = runCatching {
            musicRepository.recentSongsFlow.first().take(20).map { it.songmid }
        }.getOrDefault(emptyList())
        val favIds = playlistProtocol.getCachedSongNumericIds(favSeedMids, maxCount = 20)
        val entranceIds = playlistProtocol.getCachedSongNumericIds(recentSeedMids, maxCount = 20)

        val out = LinkedHashMap<String, Song>()
        for (page in 1..RADAR_MAX_PAGES) {
            val pageResult = runCatching {
                playlistProtocol.getRadarSongsPage(
                    page = page,
                    favSongIds = favIds,
                    entranceSongIds = entranceIds,
                )
            }.getOrNull() ?: break
            val pageSongs = pageResult.songs
            if (pageSongs.isEmpty()) break
            var added = 0
            for (song in pageSongs) {
                if (song.id.isBlank()) continue
                if (out.putIfAbsent(song.id, song) == null) added++
            }
            if (out.size >= RADAR_MIN_COUNT || added == 0 || !pageResult.hasMore) break
        }
        return out.values.toList()
    }

    private suspend fun buildPreferredArtistSet(frequentSongs: List<Song>): Set<String> {
        val artists = LinkedHashSet<String>()
        frequentSongs.take(15).forEach { song ->
            song.artist.split("/", "、", ",").forEach { part ->
                part.trim().lowercase().takeIf { it.isNotEmpty() }?.let(artists::add)
            }
        }
        runCatching { musicRepository.favoriteSongsFlow.first().take(20) }
            .getOrDefault(emptyList())
            .forEach { fav ->
                fav.artist.split("/", "、", ",").forEach { part ->
                    part.trim().lowercase().takeIf { it.isNotEmpty() }?.let(artists::add)
                }
            }
        return artists
    }

    private fun personalizeNewSongs(newSongs: List<Song>, preferredArtists: Set<String>): List<Song> {
        if (newSongs.size <= 3 || preferredArtists.isEmpty()) return newSongs
        val matched = mutableListOf<Song>()
        val others = mutableListOf<Song>()
        for (song in newSongs) {
            val hit = song.artist.split("/", "、", ",").any { it.trim().lowercase() in preferredArtists }
            if (hit) matched += song else others += song
        }
        return if (matched.isNotEmpty()) matched + others else newSongs
    }

    /** 单个数据源失败或超时时返回空列表并记录，防止单个慢接口拖垮整个首页首屏渲染。 */
    private suspend fun <T> safeSource(label: String, block: suspend () -> List<T>): List<T> =        try {
            kotlinx.coroutines.withTimeoutOrNull(7_000L) { block() } ?: run {
                android.util.Log.w("HomeViewModel", "$label 加载超时，已降级为空")
                emptyList()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("HomeViewModel", "$label 加载失败，已降级为空", e)
            emptyList()
        }

    /**
     * 「常听」数据源：
     * 1. **账号云端真实听歌排行**（`ListenReportSvr.GetRank` 周榜 ∪ 月榜，`listenCnt` 降序）——登录后第一优先级；
     * 2. 未登录 / 云端为空时，用本地真实播放次数（Room `songs.playCount`）倒序兜底。
     *
     * 两种情况都带真实次数，UI 可以显示「听过 N 次」，而不是拿热门榜冒充「我常听」。
     */
    private suspend fun safeFrequent(): FrequentBundle {
        // 云端优先：一次拿到 (曲目, 真实 listenCnt)，无需再回查两个 StateFlow。
        // 注意云端周榜通常只回 5~20 首，不足时仍要用本地真实播放次数补齐，否则「常听」会长期只有 5 首。
        val cloudEntries = runCatching { accountRepository.fetchFrequentEntries(FREQUENT_LIMIT) }
            .getOrDefault(emptyList())

        // 本地真实计数：单趟去重 + O(N log K) 最小堆只取 Top FREQUENT_LIMIT，避免对 15,000 首做全量 O(N log N) 排序
        val recentPool = runCatching { musicRepository.recentSongsFlow.first() }.getOrDefault(emptyList())
        val favPool = runCatching { musicRepository.favoriteSongsFlow.first() }.getOrDefault(emptyList())
        val seenLocalMids = HashSet<String>((recentPool.size + favPool.size).coerceAtLeast(16))
        val topHeap = java.util.PriorityQueue<com.ianmusica.android.domain.PlaylistItem>(
            FREQUENT_LIMIT + 1,
            compareBy<com.ianmusica.android.domain.PlaylistItem> { it.playCount },
        )
        fun considerLocal(list: List<com.ianmusica.android.domain.PlaylistItem>) {
            for (item in list) {
                val mid = item.songmid
                if (mid.isBlank() || LocalTrackIds.isLocalTrackId(mid) || !seenLocalMids.add(mid)) continue
                if (topHeap.size < FREQUENT_LIMIT) {
                    topHeap.offer(item)
                } else if (item.playCount > (topHeap.peek()?.playCount ?: Int.MIN_VALUE)) {
                    topHeap.poll()
                    topHeap.offer(item)
                }
            }
        }
        considerLocal(recentPool)
        considerLocal(favPool)
        val localSorted = ArrayList<com.ianmusica.android.domain.PlaylistItem>(topHeap.size).apply {
            while (topHeap.isNotEmpty()) add(topHeap.poll())
            reverse()
        }

        if (cloudEntries.isNotEmpty()) {
            // 先把云端常听基数以只升不降方式落盘到 Room，随后本地每次播放 +1 才能从云端基数继续往上累加
            runCatching { musicRepository.seedCloudPlayCounts(cloudEntries) }
            val localCounts = runCatching { musicRepository.playCountsFlow.first() }.getOrDefault(emptyMap())
            val songs = LinkedHashMap<String, Song>()
            val counts = LinkedHashMap<String, Int>()
            cloudEntries.forEach { (song, count) ->
                if (song.id.isBlank()) return@forEach
                songs[song.id] = song
                counts[song.id] = maxOf(count, localCounts[song.id] ?: 0)
            }
            // 云端不足 FREQUENT_MIN_COUNT 首时用本地计数补齐（不覆盖云端已有条目）
            if (songs.size < FREQUENT_MIN_COUNT) {
                for (item in localSorted) {
                    if (songs.size >= FREQUENT_MIN_COUNT) break
                    if (songs.containsKey(item.songmid)) continue
                    songs[item.songmid] = Song(
                        id = item.songmid,
                        title = item.title,
                        artist = item.artist,
                        albumUrl = item.albumUrl,
                        mediaMid = item.mediaMid.orEmpty(),
                        artistId = item.artistId,
                    )
                    counts[item.songmid] = maxOf(item.playCount, localCounts[item.songmid] ?: 0)
                }
            }
            return FrequentBundle(
                songs = songs.values.take(FREQUENT_LIMIT),
                counts = counts,
                fromCloud = true,
            )
        }

        val fallback = localSorted.take(FREQUENT_LIMIT)
        return FrequentBundle(
            songs = fallback.map { item ->
                Song(
                    id = item.songmid,
                    title = item.title,
                    artist = item.artist,
                    albumUrl = item.albumUrl,
                    mediaMid = item.mediaMid.orEmpty(),
                    artistId = item.artistId,
                )
            },
            counts = fallback.associate { it.songmid to it.playCount },
            fromCloud = false,
        )
    }

    private data class FrequentBundle(
        val songs: List<Song>,
        val counts: Map<String, Int>,
        val fromCloud: Boolean,
    )

    /**
     * 「根据你常听的歌单推荐」的真实协同过滤推荐来源（优先级从高到低）：
     * 1. **账号云端真实听歌排行**（`music.individuation.ListenReportSvr.GetRank` 周榜 ∪ 月榜，按 `listenCnt` 降序）
     *    —— 这是「常听」最精确的数据源，登录后必定存在；
     * 2. 本地「最近播放 + 我喜欢」（未登录 / 云端榜单不可用时）；
     * 对种子曲目并行调用 `music.recommend.TrackRelationServer.GetSimilarSongs` 取真实相似曲目；
     * 最后过滤已听过/已收藏歌曲并去重，返回真正的个性化新发现。
     */
    private suspend fun loadSongsForYou(): List<Song> {
        val recent = runCatching { musicRepository.recentSongsFlow.first() }.getOrDefault(emptyList())
        val favorites = runCatching { musicRepository.favoriteSongsFlow.first() }.getOrDefault(emptyList())
        // 单次 HashSet 填充，避免拼接与链式 map/filter 分配 3 份 15k 中间列表
        val knownSongIds = HashSet<String>(recent.size + favorites.size).apply {
            for (item in recent) if (item.songmid.isNotEmpty()) add(item.songmid)
            for (item in favorites) if (item.songmid.isNotEmpty()) add(item.songmid)
        }

        // 云端真实听歌排行优先（「常听」的权威数据），空则回落本地画像
        val cloudSeeds = runCatching { accountRepository.fetchFrequentSeedSongmids(SEED_ARTIST_LIMIT) }
            .getOrDefault(emptyList())
        val localSeeds = (recent.take(5) + favorites.take(5))
            .map { it.songmid }
            .filter { it.isNotBlank() && !LocalTrackIds.isLocalTrackId(it) }

        val seedSongmids = (cloudSeeds + localSeeds)
            .distinct()
            .take(SEED_ARTIST_LIMIT)

        if (seedSongmids.isEmpty()) return emptyList()

        return kotlinx.coroutines.coroutineScope {
            seedSongmids.map { mid ->
                async { runCatching { playlistProtocol.getSimilarSongs(mid) }.getOrDefault(emptyList()) }
            }.flatMap { it.await() }
        }
            .filter { it.id.isNotEmpty() && it.id !in knownSongIds }
            .distinctBy { it.id }
            .take(FOR_YOU_LIMIT)
    }

    /**
     * 「新碟上架」的数据：把新歌榜的曲目按专辑聚合。
     *
     * 腾讯已经没有可用的「新碟列表」接口了（`music.newalbum.*` / `fcg_v8_newest_album_svr` 全部下线，
     * 实测返回 module not exist / 404），但新歌榜里每首歌都带 albummid + albumname
     * —— 这些正是"刚上架新歌的专辑"，聚合去重后就是一份真实的新碟列表。
     */
    private fun buildNewAlbums(songs: List<Song>): List<AlbumPreview> =
        songs.asSequence()
            .filter { it.albumId.isNotEmpty() }
            .distinctBy { it.albumId }
            .take(NEW_ALBUM_LIMIT)
            .map { song ->
                AlbumPreview(
                    id = song.albumId,
                    name = song.albumName.ifBlank { song.title },
                    coverUrl = song.albumUrlLarge.ifEmpty { song.albumUrl },
                    artist = song.artist,
                    artistId = song.artistId
                )
            }
            .toList()

    fun searchCategory(category: String, categoryId: Int? = null) {
        _categorySearchState.update { CategorySearchState.Loading }
        viewModelScope.launch {
            try {
                kotlinx.coroutines.supervisorScope {
                    val playlistsDef = async {
                        if (categoryId != null && categoryId > 0) {
                            safeSource("分类歌单") { playlistProtocol.getCategoryPlaylists(categoryId, 30) }
                        } else emptyList()
                    }
                    val songsDef = async {
                        safeSource("分类歌曲") { searchProtocol.search(category) }
                    }
                    val playlists = playlistsDef.await()
                    val songs = songsDef.await()
                    if (playlists.isEmpty() && songs.isEmpty()) {
                        _categorySearchState.update { CategorySearchState.Success(emptyList(), emptyList()) }
                    } else {
                        _categorySearchState.update { CategorySearchState.Success(songs = songs, playlists = playlists) }
                    }
                }
            } catch (e: Exception) {
                _categorySearchState.update { CategorySearchState.Error(e.message ?: "加载失败") }
            }
        }
    }

    fun clearCategorySearch() {
        _categorySearchState.update { CategorySearchState.Idle }
    }

    suspend fun getPlaylistDetail(dissId: String): List<Song> {
        return playlistProtocol.getPlaylistDetail(dissId)
    }

    suspend fun getToplistDetail(topId: Int): List<Song> {
        return playlistProtocol.getNewSongs(topId)
    }

    /**
     * 首页数据源的展示常量。
     *
     * 设为 `internal`（而非 `private`）是为了让单元测试能钉住这些数字：
     * 「雷达/推荐/常听只显示 5 首」这类回归一旦发生，测试必须在 CI 里直接失败。
     */
    internal companion object {
        /**
         * 巅峰榜·新歌 的 topId。
         *
         * 注意 `getNewSongs(topId)` 的参数是**榜单 ID**（不是「取几首」，URL 里 song_num 固定 30）：
         * 27=新歌榜、26=热歌榜、62=飙升榜、3=欧美榜、5=内地榜。
         */
        const val NEW_SONG_TOPLIST_ID = 27
        const val HOT_SONG_TOPLIST_ID = 26
        /** 巅峰榜·内地：作为纯华语新歌接口不可用时的华语兜底榜，避免全语种新歌榜混入外语歌。 */
        const val MAINLAND_TOPLIST_ID = 5

        /** 巅峰榜·飙升：字面意义就是"正在往上冲"，作为「你的雷达」的回退源。 */
        const val RISING_TOPLIST_ID = 62

        /** 本地画像最多取几位歌手去搜作品（每次搜索都是一次网络请求）。 */
        const val SEED_ARTIST_LIMIT = 3

        /** 画像最多读几个自建歌单（避免首页加载被大量本地 IO 拖慢）。 */
        const val PLAYLIST_SEED_LIMIT = 5

        /** 「每日 30 首」与各推荐曲目池的完整拉取上限（解除 9/12 首硬截断）。 */
        const val DAILY_30_LIMIT = 30

        /** 「根据你常听」数据池上限（完整 30 首，主页默认展示 18 首、播放入队 30 首）。 */
        const val FOR_YOU_LIMIT = 30

        /** 没有本地画像时退回热门内容的保底条数。 */
        const val FOR_YOU_FALLBACK_COUNT = 18

        /** 「你的雷达」目标凑够 30 首（按 HasMore 分页累加，不足才用飙升榜补齐）。 */
        const val RADAR_MIN_COUNT = 30

        /** 雷达最多补拉页数（每页约 4~6 首，8 页稳定覆盖 30 首）。 */
        const val RADAR_MAX_PAGES = 8

        /** 「新碟上架」最多聚合多少张专辑。 */
        const val NEW_ALBUM_LIMIT = 30

        /** 「常听」模块最多取多少首。 */
        const val FREQUENT_LIMIT = 30

        /** 「常听」至少凑够多少首：云端周榜常只回 5 首，不足时用本地真实播放次数补齐。 */
        const val FREQUENT_MIN_COUNT = 12

        /** 冷启动等待 DataStore Cookie 首次解密的最长时间（ms），超时后降级游客态先渲染首屏。 */
        const val COOKIE_HYDRATION_WAIT_MS = 500L
    }

}

private val HOME_REGEX_UIN = Regex("""(?:^|;\s*)(?:uin|qqmusic_uin|musicid|p_uin|wxuin)=o?(\d+)""")
private val HOME_REGEX_AUTHST = Regex("""(?:^|;\s*)(?:qm_keyst|qqmusic_key|musickey)=([^;\s]+)""")

/**
 * 提取首页自动刷新所关心的账号身份（与 `QQMusicJsonParser.isLoggedIn()` / `extractUinFrom()` 语义一致）：
 * - 登录态返回去除前导 `0` / `o` 后的 `uin`；
 * - 未登录或缺少有效 authst 时返回 `""`。
 *
 * 同一账号续期轮换 `qm_keyst` / `refresh_token` / `g_tk` 时返回值不变，避免后台续期静默重刷主页。
 */
internal fun extractHomeAccountIdentity(cookie: String): String {
    if (cookie.isBlank()) return ""
    val uin = HOME_REGEX_UIN.find(cookie)?.groupValues?.get(1)?.trimStart('0')?.ifEmpty { "0" } ?: "0"
    val authst = HOME_REGEX_AUTHST.find(cookie)?.groupValues?.get(1).orEmpty()
    return if (uin != "0" && uin.isNotBlank() && authst.isNotBlank()) uin else ""
}

/**
 * 将本地实时 Room 播放次数以只增不减 (`maxOf`) 方式合并到首页「常听」状态中，
 * 确保每次切歌/播完首页立即 +1，且云端刷新返回的旧计数绝不倒扣本地已累加的次数。
 */
internal fun mergeHomePlayCounts(
    state: HomeUiState,
    localCounts: Map<String, Int>,
): HomeUiState {
    if (state !is HomeUiState.Success || localCounts.isEmpty()) return state
    var changed = false
    val mergedCounts = LinkedHashMap<String, Int>(state.frequentListenCounts.size)
    for ((songmid, existing) in state.frequentListenCounts) {
        val local = localCounts[songmid] ?: 0
        val next = maxOf(existing, local)
        if (next != existing) changed = true
        mergedCounts[songmid] = next
    }
    if (!changed) return state
    return state.copy(
        frequentListenCounts = mergedCounts,
    )
}
