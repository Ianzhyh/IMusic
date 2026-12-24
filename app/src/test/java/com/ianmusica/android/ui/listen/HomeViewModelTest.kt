@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.ui.listen

import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.domain.SearchRepository
import com.ianmusica.android.domain.PlaylistPreview
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.PlaylistCard
import com.ianmusica.android.domain.ToplistPreview
import io.mockk.coVerify
import com.ianmusica.android.domain.HomeLayout
import com.ianmusica.android.domain.HomeModuleId
import com.ianmusica.android.domain.HomePreset
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private lateinit var playlistProtocol: PlaylistRepository
    private lateinit var searchProtocol: SearchRepository
    private lateinit var appPreferences: com.ianmusica.android.data.AppPreferences
    private lateinit var musicRepository: com.ianmusica.android.data.repository.MusicRepository
    private lateinit var accountRepository: com.ianmusica.android.data.repository.QQAccountRepository
    private lateinit var viewModel: HomeViewModel

    /** 本地画像（最近播放 / 自建歌单），默认都是空的 —— 相当于新用户。 */
    private val recentSongsFlow = kotlinx.coroutines.flow.MutableStateFlow<List<PlaylistItem>>(emptyList())
    private val favoriteSongsFlow = kotlinx.coroutines.flow.MutableStateFlow<List<PlaylistItem>>(emptyList())
    private val customPlaylistsFlow = kotlinx.coroutines.flow.MutableStateFlow<List<PlaylistCard>>(emptyList())

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        playlistProtocol = mockk()
        searchProtocol = mockk()
        appPreferences = mockk(relaxed = true)
        // init 会收集 homeLayoutFlow，stub 为默认布局避免未打桩调用
        io.mockk.every { appPreferences.homeLayoutFlow } returns kotlinx.coroutines.flow.flowOf(com.ianmusica.android.domain.HomeLayout())
        // Cookie 变化会触发首页刷新，这里给一个真实的 StateFlow（默认空 Cookie 且已完成水合）
        io.mockk.every { appPreferences.cookieStateFlow } returns kotlinx.coroutines.flow.MutableStateFlow("")
        io.mockk.every { appPreferences.cookieHydratedFlow } returns kotlinx.coroutines.flow.MutableStateFlow(true)
        // 「根据你常听」会读本地画像，必须是真实 Flow（会 first()）
        musicRepository = mockk(relaxed = true)
        io.mockk.every { musicRepository.recentSongsFlow } returns recentSongsFlow
        io.mockk.every { musicRepository.customPlaylistsWithCoverFlow } returns customPlaylistsFlow
        io.mockk.every { musicRepository.favoriteSongsFlow } returns favoriteSongsFlow
        io.mockk.every { musicRepository.playCountsFlow } returns kotlinx.coroutines.flow.MutableStateFlow(emptyMap())
        // 云端真实听歌排行种子：默认未登录 → 空（测试各自按需打桩）
        accountRepository = mockk(relaxed = true)
        io.mockk.coEvery { accountRepository.fetchFrequentSeedSongmids(any()) } returns emptyList()
    }

    @After
    fun teardown() {
        Dispatchers.resetMain()
    }

    private fun stubRepoSuccess(
        playlists: List<PlaylistPreview> = emptyList(),
        toplists: List<ToplistPreview> = emptyList()
    ) {
        coEvery { playlistProtocol.getRecommendPlaylists() } returns playlists
        coEvery { playlistProtocol.getEditorPickPlaylists(any()) } returns emptyList()
        coEvery { playlistProtocol.getHomeRecommendFeed(any()) } returns emptyList()
        coEvery { playlistProtocol.getToplist() } returns toplists
        coEvery { playlistProtocol.getNewSongs(any()) } returns emptyList()
        coEvery { playlistProtocol.getChineseNewSongs() } returns emptyList()
        coEvery { playlistProtocol.getRealNewSongs(any()) } returns emptyList()
        coEvery { playlistProtocol.getRealNewAlbums(any()) } returns emptyList()
        coEvery { playlistProtocol.getGuessYouLikeSongs(any()) } returns emptyList()
        coEvery { playlistProtocol.getSimilarSongs(any()) } returns emptyList()
        coEvery { playlistProtocol.getRadarSongs(any()) } returns emptyList()
        coEvery { playlistProtocol.getRadarSongsPage(any(), any(), any()) } returns com.ianmusica.android.domain.RadarPageResult(emptyList(), false)
        coEvery { playlistProtocol.getCachedSongNumericIds(any()) } returns emptyList()
        coEvery { searchProtocol.search("热门") } returns emptyList()
    }

    /**
     * 「你的雷达」必须是**飙升榜 (62)**，而不是热门搜索的一段窗口。
     */
    @Test
    fun `你的雷达使用飙升榜数据源`() = runTest(testDispatcher) {
        stubRepoSuccess()
        coEvery { playlistProtocol.getRadarSongs(any()) } returns emptyList()
        coEvery { playlistProtocol.getNewSongs(62) } returns listOf(
            com.ianmusica.android.domain.Song(id = "r1", title = "飙升曲", artist = "A", albumUrl = "")
        )

        viewModel = newViewModel()
        advanceUntilIdle()

        coVerify(atLeast = 1) { playlistProtocol.getNewSongs(62) }
        val state = viewModel.uiState.value as HomeUiState.Success
        assertEquals(listOf("r1"), state.risingSongs.map { it.id })
    }

    /**
     * 回归：「雷达只显示 5 首」。
     *
     * 旧实现是 `radarSongs.ifEmpty { risingToplist }` —— `ifEmpty` 只在**完全为空**时回退，
     * 而 `GetRadarSong` 单页只回 3~5 首，于是雷达永远停在 5 首。现在必须累计翻页 + 逐源补齐。
     */
    @Test
    fun `雷达单页不足时按 HasMore 翻页并用飙升榜补满 30 首且无 9 首截断`() = runTest(testDispatcher) {
        stubRepoSuccess()
        coEvery { playlistProtocol.getRadarSongsPage(1, any(), any()) } returns com.ianmusica.android.domain.RadarPageResult(
            songs = (1..12).map {
                com.ianmusica.android.domain.Song(id = "radar$it", title = "雷达$it", artist = "A", albumUrl = "")
            },
            hasMore = true,
        )
        coEvery { playlistProtocol.getRadarSongsPage(2, any(), any()) } returns com.ianmusica.android.domain.RadarPageResult(
            songs = (13..22).map {
                com.ianmusica.android.domain.Song(id = "radar$it", title = "雷达$it", artist = "A", albumUrl = "")
            },
            hasMore = false,
        )
        coEvery { playlistProtocol.getNewSongs(62) } returns (1..15).map {
            com.ianmusica.android.domain.Song(id = "top$it", title = "飙升$it", artist = "B", albumUrl = "")
        }

        viewModel = newViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value as HomeUiState.Success
        assertEquals(
            "雷达必须翻页并由飙升榜补齐到 RADAR_MIN_COUNT(30) 首，彻底消除旧版 9 首截断",
            HomeViewModel.RADAR_MIN_COUNT,
            state.risingSongs.size,
        )
        assertEquals("radar1", state.risingSongs.first().id)
        assertTrue(state.risingSongs.any { it.id == "radar22" })
        assertTrue(state.risingSongs.any { it.id == "top1" })
    }

    /**
     * 回归：「推荐只显示 5 首」。
     *
     * 同理，相似推荐返回 5 首时不能被当成"够了"，必须继续用猜你喜欢/雷达把模块补满。
     */
    @Test
    fun `推荐相似结果不足时继续用其他源补齐`() = runTest(testDispatcher) {
        stubRepoSuccess()
        recentSongsFlow.value = listOf(
            PlaylistItem(songmid = "seed1", title = "种子", artist = "A", albumUrl = "")
        )
        coEvery { playlistProtocol.getSimilarSongs("seed1") } returns (1..5).map {
            com.ianmusica.android.domain.Song(id = "sim$it", title = "相似$it", artist = "A", albumUrl = "")
        }
        coEvery { playlistProtocol.getGuessYouLikeSongs(any()) } returns (6..25).map {
            com.ianmusica.android.domain.Song(id = "guess$it", title = "猜你$it", artist = "C", albumUrl = "")
        }

        viewModel = newViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value as HomeUiState.Success
        assertTrue(
            "相似推荐只有 5 首时必须用猜你喜欢补齐，实际=${state.forYouSongs.size}",
            state.forYouSongs.size >= HomeViewModel.FOR_YOU_FALLBACK_COUNT,
        )
        assertEquals("sim1", state.forYouSongs.first().id)
        // 补齐来的曲目也要出现，且不重复
        assertTrue(state.forYouSongs.any { it.id.startsWith("guess") })
        assertEquals(state.forYouSongs.size, state.forYouSongs.map { it.id }.distinct().size)
    }

    /**
     * 「常听」云端周榜通常只回 5 首 —— 不足时用本地真实播放次数补齐，不能只显示 5 首。
     */
    @Test
    fun `常听云端不足时用本地播放次数补齐`() = runTest(testDispatcher) {
        stubRepoSuccess()
        coEvery { accountRepository.fetchFrequentEntries(any()) } returns (1..5).map {
            com.ianmusica.android.domain.Song(id = "cloud$it", title = "云端$it", artist = "A", albumUrl = "") to (100 + it)
        }
        coEvery { accountRepository.fetchFrequentSeedSongmids(any()) } returns emptyList()
        recentSongsFlow.value = (1..8).map {
            PlaylistItem(songmid = "local$it", title = "本地$it", artist = "B", albumUrl = "", playCount = 50 - it)
        }

        viewModel = newViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value as HomeUiState.Success
        assertTrue(
            "常听必须补到 FREQUENT_MIN_COUNT 以上，实际=${state.frequentSongs.size}",
            state.frequentSongs.size >= HomeViewModel.FREQUENT_MIN_COUNT,
        )
        // 云端条目排在前且保留真实云端次数
        assertEquals("cloud1", state.frequentSongs.first().id)
        assertEquals(101, state.frequentListenCounts["cloud1"])
        // 补齐进来的本地条目带上本地真实播放次数
        assertTrue(state.frequentListenCounts.values.any { it in 42..49 })
        assertTrue(state.frequentFromCloud)
    }

    /**
     * 「新碟上架」= 把新歌榜曲目按专辑聚合出来的真实专辑（腾讯已无新碟列表接口）。
     */
    @Test
    fun `新碟上架按专辑聚合去重`() = runTest(testDispatcher) {
        stubRepoSuccess()
        coEvery { playlistProtocol.getChineseNewSongs() } returns listOf(
            com.ianmusica.android.domain.Song(
                id = "s1", title = "歌1", artist = "A", albumUrl = "cover1",
                albumId = "alb1", albumName = "专辑一", albumUrlLarge = "cover1big"
            ),
            com.ianmusica.android.domain.Song(
                id = "s2", title = "歌2", artist = "A", albumUrl = "cover1",
                albumId = "alb1", albumName = "专辑一"
            ),
            com.ianmusica.android.domain.Song(
                id = "s3", title = "歌3", artist = "B", albumUrl = "cover2",
                albumId = "alb2", albumName = "专辑二"
            ),
            // 没有 albumId 的（比如来源没给）不能变成一个空专辑
            com.ianmusica.android.domain.Song(id = "s4", title = "歌4", artist = "C", albumUrl = "cover3")
        )

        viewModel = newViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value as HomeUiState.Success
        assertEquals(listOf("alb1", "alb2"), state.newAlbums.map { it.id })
        assertEquals(listOf("专辑一", "专辑二"), state.newAlbums.map { it.name })
        assertEquals("cover1big", state.newAlbums.first().coverUrl)
    }

    /**
     * 「根据你常听的歌单推荐」：有本地画像时按"最常听的歌手"去搜作品，
     * 并过滤掉用户已经有的歌；没有画像时退回热门内容（不要让模块空着）。
     */
    @Test
    fun `根据你常听使用真实相似推荐并过滤已有歌曲`() = runTest(testDispatcher) {
        recentSongsFlow.value = listOf(
            PlaylistItem(songmid = "known1", title = "听过的", artist = "周杰伦", albumUrl = ""),
            PlaylistItem(songmid = "known2", title = "听过的2", artist = "周杰伦", albumUrl = "")
        )
        stubRepoSuccess()
        coEvery { playlistProtocol.getSimilarSongs("known1") } returns listOf(
            com.ianmusica.android.domain.Song(id = "known2", title = "听过的2", artist = "周杰伦", albumUrl = ""),
            com.ianmusica.android.domain.Song(id = "new1", title = "没听过的", artist = "周杰伦", albumUrl = "")
        )

        viewModel = newViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value as HomeUiState.Success
        // 已经听过的 known2 被过滤，剩下真实相似推荐 new1
        assertEquals(listOf("new1"), state.forYouSongs.map { it.id })
        // 不再使用关键词「热门」假搜索
        coVerify(exactly = 0) { searchProtocol.search("热门") }
    }

    @Test
    fun `没有本地画像时根据你常听退回猜你喜欢电台`() = runTest(testDispatcher) {
        stubRepoSuccess()
        coEvery { playlistProtocol.getGuessYouLikeSongs(any()) } returns listOf(
            com.ianmusica.android.domain.Song(id = "guess1", title = "猜你喜欢", artist = "X", albumUrl = "")
        )

        viewModel = newViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value as HomeUiState.Success
        assertEquals(listOf("guess1"), state.forYouSongs.map { it.id })
        coVerify(exactly = 0) { searchProtocol.search("热门") }
    }

    /**
     * 回归：登录 / 退出会改变 Cookie，首页应当自动重新加载。
     * 以前首页数据只在 ViewModel 初始化时拉一次，用户登录完回到主页看到的还是旧的空列表。
     */
    @Test
    fun `Cookie 变化后自动刷新首页`() = runTest(testDispatcher) {
        val cookieFlow = kotlinx.coroutines.flow.MutableStateFlow("")
        io.mockk.every { appPreferences.cookieStateFlow } returns cookieFlow

        stubRepoSuccess()
        viewModel = newViewModel()
        advanceUntilIdle()
        coVerify(exactly = 1) { playlistProtocol.getRecommendPlaylists() }

        cookieFlow.value = "uin=123456; qm_keyst=abcdef"
        advanceUntilIdle()

        coVerify(exactly = 2) { playlistProtocol.getRecommendPlaylists() }
    }

    @Test
    fun `同账号 Cookie token 轮换不触发首页刷新`() = runTest(testDispatcher) {
        val cookieFlow = kotlinx.coroutines.flow.MutableStateFlow("uin=123456; qm_keyst=old_key")
        io.mockk.every { appPreferences.cookieStateFlow } returns cookieFlow

        stubRepoSuccess()
        viewModel = newViewModel()
        advanceUntilIdle()
        coVerify(exactly = 1) { playlistProtocol.getRecommendPlaylists() }

        cookieFlow.value = "uin=o0123456; qm_keyst=new_key; qqmusic_key=new_key; refresh_token=r2"
        advanceUntilIdle()

        coVerify(exactly = 1) { playlistProtocol.getRecommendPlaylists() }
    }

    @Test
    fun `账号切换与退出登录触发首页刷新`() = runTest(testDispatcher) {
        val cookieFlow = kotlinx.coroutines.flow.MutableStateFlow("uin=123456; qm_keyst=key_a")
        io.mockk.every { appPreferences.cookieStateFlow } returns cookieFlow

        stubRepoSuccess()
        viewModel = newViewModel()
        advanceUntilIdle()
        coVerify(exactly = 1) { playlistProtocol.getRecommendPlaylists() }

        cookieFlow.value = "uin=654321; qm_keyst=key_b"
        advanceUntilIdle()
        coVerify(exactly = 2) { playlistProtocol.getRecommendPlaylists() }

        cookieFlow.value = ""
        advanceUntilIdle()
        coVerify(exactly = 3) { playlistProtocol.getRecommendPlaylists() }
    }

    @Test
    fun `冷启动等待 Cookie 水合后只拉取一次首页`() = runTest(testDispatcher) {
        val cookieFlow = kotlinx.coroutines.flow.MutableStateFlow("")
        val hydratedFlow = kotlinx.coroutines.flow.MutableStateFlow(false)
        io.mockk.every { appPreferences.cookieStateFlow } returns cookieFlow
        io.mockk.every { appPreferences.cookieHydratedFlow } returns hydratedFlow

        stubRepoSuccess()
        viewModel = newViewModel()
        testScheduler.runCurrent()
        coVerify(exactly = 0) { playlistProtocol.getRecommendPlaylists() }

        // 模拟 AppPreferences 先写入解密后的 Cookie 再标记 hydrated = true
        cookieFlow.value = "uin=123456; qm_keyst=persisted"
        hydratedFlow.value = true
        advanceUntilIdle()

        coVerify(exactly = 1) { playlistProtocol.getRecommendPlaylists() }
    }

    @Test
    fun `Main immediate 调度器下 init 同步触发首屏拉取不空指针`() {
        val immediate = kotlinx.coroutines.test.UnconfinedTestDispatcher()
        Dispatchers.setMain(immediate)
        try {
            stubRepoSuccess()
            val vm = newViewModel()
            assertTrue(vm.isRefreshing.value.not())
        } finally {
            Dispatchers.setMain(testDispatcher)
        }
    }

    @Test
    fun `并发刷新时旧请求不会覆盖新请求结果`() = runTest(testDispatcher) {
        val cookieFlow = kotlinx.coroutines.flow.MutableStateFlow("")
        io.mockk.every { appPreferences.cookieStateFlow } returns cookieFlow
        val oldGate = kotlinx.coroutines.CompletableDeferred<List<PlaylistPreview>>()
        var callCount = 0
        stubRepoSuccess()
        coEvery { playlistProtocol.getRecommendPlaylists() } coAnswers {
            callCount++
            if (callCount == 1) {
                oldGate.await()
            } else {
                listOf(PlaylistPreview("new_pl", "新账号歌单", "https://img/new.jpg"))
            }
        }

        viewModel = newViewModel()
        testScheduler.runCurrent()

        // 在首次游客请求未返回时发生登录，新请求应取消旧请求并独占状态更新
        cookieFlow.value = "uin=123456; qm_keyst=fresh"
        testScheduler.runCurrent()

        // 即使旧请求晚到返回，也不能覆盖新账号结果
        oldGate.complete(listOf(PlaylistPreview("old_pl", "旧游客歌单", "https://img/old.jpg")))
        advanceUntilIdle()

        val state = viewModel.uiState.value as HomeUiState.Success
        assertEquals(listOf("new_pl"), state.playlists.map { it.id })
    }

    /**
     * 回归：`getNewSongs(topId)` 的参数是**榜单 ID**，不是「取几首」。
     * 27 = 巅峰榜·新歌（「懂你的新歌」模块该用的），5 = 巅峰榜·内地。
     * 同时确认已经不再白白请求那份没人用的欧美榜（3）。
     */
    @Test
    fun `首页华语新歌严格走纯华语接口且编辑严选与官方精选流独立`() = runTest(testDispatcher) {
        stubRepoSuccess(
            playlists = listOf(PlaylistPreview("p1", "推荐歌单1", "c1")),
        )
        coEvery { playlistProtocol.getChineseNewSongs() } returns listOf(
            com.ianmusica.android.domain.Song(id = "cn1", title = "晴天", artist = "周杰伦", albumUrl = "c1"),
        )
        coEvery { playlistProtocol.getEditorPickPlaylists(any()) } returns listOf(
            PlaylistPreview("p1", "推荐歌单1", "c1"),
            PlaylistPreview("ed1", "编辑严选独享", "c2"),
        )
        coEvery { playlistProtocol.getHomeRecommendFeed(any()) } returns listOf(
            com.ianmusica.android.domain.HomeFeedCard(
                id = "feed_pl_1",
                title = "深夜车厢民谣",
                subtitle = "官方编辑精选",
                coverUrl = "https://img/feed.jpg",
                playlistId = "998877",
            ),
        )
        viewModel = newViewModel()
        advanceUntilIdle()

        coVerify(exactly = 1) { playlistProtocol.getChineseNewSongs() }
        coVerify(exactly = 0) { playlistProtocol.getRealNewSongs(5) }
        val state = viewModel.uiState.value as HomeUiState.Success
        assertEquals(listOf("cn1"), state.newSongsCn.map { it.id })
        assertEquals(listOf("ed1"), state.editorPicks.map { it.id })
        assertEquals(listOf("998877"), state.heroFeedCards.map { it.playlistId })
    }

    @Test
    fun `初始状态为 Loading`() = runTest(testDispatcher) {
        stubRepoSuccess()
        viewModel = HomeViewModel(playlistProtocol, searchProtocol, appPreferences, musicRepository, accountRepository)

        // 构造时 fetchHomeData 同步置 Loading，协程尚未执行（StandardTestDispatcher）
        assertTrue(viewModel.uiState.value is HomeUiState.Loading)

        advanceUntilIdle() // 排空 init 启动的协程，避免 UncompletedCoroutinesError
    }

    @Test
    fun `fetchHomeData 成功后状态由 Loading 转为 Success`() = runTest(testDispatcher) {
        val playlists = listOf(PlaylistPreview("p1", "每日推荐", "cover"))
        val toplists = listOf(ToplistPreview(1, "飙升榜", "cover"))
        stubRepoSuccess(playlists, toplists)

        viewModel = HomeViewModel(playlistProtocol, searchProtocol, appPreferences, musicRepository, accountRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("期望 Success，实际为 $state", state is HomeUiState.Success)
        assertEquals(playlists, (state as HomeUiState.Success).playlists)
        assertEquals(toplists, state.toplists)
    }

    @Test
    fun `全部数据源都失败时状态由 Loading 转为 Error`() = runTest(testDispatcher) {
        stubRepoSuccess()
        coEvery { playlistProtocol.getRecommendPlaylists() } throws RuntimeException("boom")
        coEvery { playlistProtocol.getEditorPickPlaylists(any()) } throws RuntimeException("boom")
        coEvery { playlistProtocol.getHomeRecommendFeed(any()) } throws RuntimeException("boom")
        coEvery { playlistProtocol.getToplist() } throws RuntimeException("boom")
        coEvery { playlistProtocol.getNewSongs(any()) } throws RuntimeException("boom")
        coEvery { playlistProtocol.getChineseNewSongs() } throws RuntimeException("boom")
        coEvery { playlistProtocol.getRealNewSongs(any()) } throws RuntimeException("boom")
        coEvery { playlistProtocol.getRealNewAlbums(any()) } throws RuntimeException("boom")
        coEvery { playlistProtocol.getGuessYouLikeSongs(any()) } throws RuntimeException("boom")
        coEvery { playlistProtocol.getRadarSongsPage(any(), any(), any()) } throws RuntimeException("boom")
        coEvery { searchProtocol.search(any()) } throws RuntimeException("boom")

        viewModel = HomeViewModel(playlistProtocol, searchProtocol, appPreferences, musicRepository, accountRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("期望 Error，实际为 $state", state is HomeUiState.Error)
    }

    /**
     * 关键回归：**单个数据源失败不能把整个首页打成错误页**。
     *
     * 之前 `fetchHomeData` 把 5 个 async 的 await 放在同一个 try 里，
     * 只要「热门单曲」用的搜索接口挂了（上游把 client_search_cp 关停返回 500），
     * 整个首页就变成错误页 —— 这就是线上「主页不加载」的根因。
     */
    @Test
    fun `单个数据源失败时首页降级而不是报错`() = runTest(testDispatcher) {
        val playlists = listOf(PlaylistPreview("p1", "每日推荐", "cover"))
        stubRepoSuccess(playlists = playlists)
        // 搜索接口与猜你喜欢挂掉（模拟上游 500）
        coEvery { playlistProtocol.getGuessYouLikeSongs(any()) } throws RuntimeException("HTTP 500")
        coEvery { searchProtocol.search(any()) } throws RuntimeException("HTTP 500")

        viewModel = HomeViewModel(playlistProtocol, searchProtocol, appPreferences, musicRepository, accountRepository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("应降级为 Success，实际为 $state", state is HomeUiState.Success)
        assertEquals(playlists, (state as HomeUiState.Success).playlists)
        // 挂掉的那个模块为空，其余不受影响
        assertTrue(state.hotSongs.isEmpty())
    }

    // ---- 首页可编辑布局：VM 操作 → 立即生效 + 落盘 ----

    private fun newViewModel() = HomeViewModel(playlistProtocol, searchProtocol, appPreferences, musicRepository, accountRepository)

    /**
     * 「根据你常听」必须优先用**账号云端真实听歌排行**当种子，而不是退化成最近播放/热歌。
     *
     * 云端榜单里 `listenCnt` 高的歌才是「常听」的权威含义；本地最近播放只能算兜底。
     */
    @Test
    fun `常听推荐优先使用云端听歌排行种子`() = runTest(testDispatcher) {
        stubRepoSuccess()
        coEvery { accountRepository.fetchFrequentEntries(any()) } returns listOf(
            com.ianmusica.android.domain.Song(id = "cloud_top", title = "云端常听", artist = "X", albumUrl = "") to 128,
        )
        // 相似推荐走的是 songmid 投影，两条路径都要打桩
        coEvery { accountRepository.fetchFrequentSeedSongmids(any()) } returns listOf("cloud_top")
        coEvery { playlistProtocol.getSimilarSongs("cloud_top") } returns listOf(
            com.ianmusica.android.domain.Song(id = "sim_1", title = "云端相似", artist = "X", albumUrl = "")
        )
        // 本地画像里也有别的歌，但云端种子应排在前面
        recentSongsFlow.value = listOf(
            PlaylistItem(songmid = "recent_seed", title = "本地最近", artist = "Y", albumUrl = "")
        )
        coEvery { playlistProtocol.getSimilarSongs("recent_seed") } returns listOf(
            com.ianmusica.android.domain.Song(id = "sim_recent", title = "本地相似", artist = "Y", albumUrl = "")
        )

        viewModel = newViewModel()
        advanceUntilIdle()

        // 云端种子排在种子列表最前（本地画像只在云端不足时才补位）
        coVerify(atLeast = 1) { playlistProtocol.getSimilarSongs("cloud_top") }
        val state = viewModel.uiState.value as HomeUiState.Success
        assertTrue("云端种子产出的相似曲应在结果里", state.forYouSongs.any { it.id == "sim_1" })
        // 「常听」模块：云端条目排最前且保留真实次数；云端不足时会用本地计数补齐（不是只有 1 首）
        assertEquals("cloud_top", state.frequentSongs.first().id)
        assertEquals(128, state.frequentListenCounts["cloud_top"])
        assertTrue(state.frequentFromCloud)
    }

    /**
     * 云端榜单不可用（未登录 / 接口挂）时必须安静回落本地画像，不能让「根据你常听」整块空掉。
     */
    @Test
    fun `云端排行榜不可用时回落到本地画像种子`() = runTest(testDispatcher) {
        stubRepoSuccess()
        coEvery { accountRepository.fetchFrequentEntries(any()) } throws RuntimeException("not logged in")
        recentSongsFlow.value = listOf(
            PlaylistItem(songmid = "recent_seed", title = "本地最近", artist = "Y", albumUrl = "")
        )
        coEvery { playlistProtocol.getSimilarSongs("recent_seed") } returns listOf(
            com.ianmusica.android.domain.Song(id = "sim_recent", title = "本地相似", artist = "Y", albumUrl = "")
        )

        viewModel = newViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value as HomeUiState.Success
        assertTrue(state.forYouSongs.any { it.id == "sim_recent" })
    }

    @Test
    fun `编辑模式开关`() = runTest(testDispatcher) {
        stubRepoSuccess()
        viewModel = newViewModel()
        advanceUntilIdle()

        assertTrue(!viewModel.editMode.value)

        viewModel.setEditMode(true)
        assertTrue(viewModel.editMode.value)

        viewModel.toggleEditMode()
        assertTrue(!viewModel.editMode.value)
    }

    @Test
    fun `moveModuleUp 立即生效并落盘`() = runTest(testDispatcher) {
        stubRepoSuccess()
        viewModel = newViewModel()
        advanceUntilIdle()

        val before = viewModel.homeLayout.value.modules.map { it.id }
        viewModel.moveModuleUp(before[2])
        advanceUntilIdle()

        val after = viewModel.homeLayout.value.modules.map { it.id }
        assertEquals(before[2], after[1])
        assertEquals(before[1], after[2])
        coVerify { appPreferences.saveHomeLayout(match { it.modules.map { m -> m.id } == after }) }
    }

    @Test
    fun `toggleModuleVisible 落盘隐藏状态`() = runTest(testDispatcher) {
        stubRepoSuccess()
        viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.toggleModuleVisible(HomeModuleId.TOPLIST)
        advanceUntilIdle()

        assertEquals(
            listOf(HomeModuleId.TOPLIST),
            viewModel.homeLayout.value.hiddenModules.map { it.id }
        )
        coVerify {
            appPreferences.saveHomeLayout(
                match { it.configFor(HomeModuleId.TOPLIST)?.visible == false }
            )
        }
    }

    @Test
    fun `updateModuleConfig 落盘标题与数量`() = runTest(testDispatcher) {
        stubRepoSuccess()
        viewModel = newViewModel()
        advanceUntilIdle()

        val cfg = viewModel.homeLayout.value.configFor(HomeModuleId.RADAR)!!
        viewModel.updateModuleConfig(cfg.copy(customTitle = "我的雷达", itemCount = 4))
        advanceUntilIdle()

        val saved = viewModel.homeLayout.value.configFor(HomeModuleId.RADAR)!!
        assertEquals("我的雷达", saved.customTitle)
        assertEquals(4, saved.itemCount)
        coVerify {
            appPreferences.saveHomeLayout(
                match { it.configFor(HomeModuleId.RADAR)?.customTitle == "我的雷达" }
            )
        }
    }

    @Test
    fun `applyPreset 落盘预设的可见集合`() = runTest(testDispatcher) {
        stubRepoSuccess()
        viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.applyPreset(HomePreset.MINIMAL)
        advanceUntilIdle()

        val visible = viewModel.homeLayout.value.visibleModules.map { it.id }.toSet()
        assertEquals(
            setOf(HomeModuleId.RECOMMEND_PLAYLIST, HomeModuleId.TOPLIST),
            visible
        )
        coVerify {
            appPreferences.saveHomeLayout(
                match { it.visibleModules.map { m -> m.id }.toSet() == visible }
            )
        }
    }

    @Test
    fun `resetHomeLayout 落盘默认布局`() = runTest(testDispatcher) {
        stubRepoSuccess()
        viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.toggleModuleVisible(HomeModuleId.BANNER)
        viewModel.applyPreset(HomePreset.MINIMAL)
        advanceUntilIdle()

        viewModel.resetHomeLayout()
        advanceUntilIdle()

        assertEquals(HomeLayout(), viewModel.homeLayout.value)
        coVerify { appPreferences.saveHomeLayout(HomeLayout()) }
    }

    @Test
    fun `连续两次排序不会丢更新`() = runTest(testDispatcher) {
        stubRepoSuccess()
        viewModel = newViewModel()
        advanceUntilIdle()

        val ids = viewModel.homeLayout.value.modules.map { it.id }
        // 连续下移同一个模块两位，中间不等待落盘
        viewModel.moveModuleDown(ids[0])
        viewModel.moveModuleDown(ids[0])
        advanceUntilIdle()

        val after = viewModel.homeLayout.value.modules.map { it.id }
        assertEquals(ids[0], after[2])
        // 最终落盘的是最后那次结果（乐观更新避免读旧值）
        coVerify { appPreferences.saveHomeLayout(match { it.modules.map { m -> m.id } == after }) }
    }

    /**
     * 回归：落盘还没完成时，DataStore 回流的**旧值**不能把界面拽回去。
     *
     * 否则连点 ↑/↓ 会看到「跳一下再跳回来」。
     */
    @Test
    fun `落盘期间回流旧值不会覆盖界面`() = runTest(testDispatcher) {
        val layoutFlow = kotlinx.coroutines.flow.MutableStateFlow(HomeLayout())
        io.mockk.every { appPreferences.homeLayoutFlow } returns layoutFlow

        // 卡住落盘，模拟「写入还没完成」
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        io.mockk.coEvery { appPreferences.saveHomeLayout(any()) } coAnswers { gate.await() }

        stubRepoSuccess()
        viewModel = newViewModel()
        advanceUntilIdle()

        val ids = viewModel.homeLayout.value.modules.map { it.id }
        viewModel.moveModuleDown(ids[0]) // 本地立即生效，落盘挂起
        advanceUntilIdle()
        val optimistic = viewModel.homeLayout.value.modules.map { it.id }
        assertEquals(ids[0], optimistic[1])

        // 此时 DataStore 回流一个「旧」布局（默认顺序）
        layoutFlow.value = HomeLayout()
        advanceUntilIdle()

        assertEquals(
            "落盘未完成时不应被回流值覆盖",
            optimistic,
            viewModel.homeLayout.value.modules.map { it.id }
        )

        gate.complete(Unit)
        advanceUntilIdle()
    }

    /**
     * 回归：磁盘布局读出来之前做的编辑，绝不能拿内存里的**默认布局**当基线写回磁盘。
     *
     * 之前的行为：`_homeLayout` 初值是默认布局，冷启动后立刻点「自定义 → 隐藏 / ↑↓」，
     * 新值由默认布局算出并落盘 → 用户存好的顺序、隐藏、标题、密度、圆角被静默清空。
     */
    @Test
    fun `存档读取完成前的编辑不会覆盖存档`() = runTest(testDispatcher) {
        // 磁盘上是一份被用户改过的布局：整份顺序反转 + 外观改成宽松/20dp
        val stored = com.ianmusica.android.domain.HomeLayout(
            modules = com.ianmusica.android.domain.HomeLayoutDefaults.modules().reversed(),
            appearance = com.ianmusica.android.domain.HomeAppearance(
                com.ianmusica.android.domain.HomeDensity.RELAXED,
                20
            )
        )
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        io.mockk.every { appPreferences.homeLayoutFlow } returns kotlinx.coroutines.flow.flow {
            gate.await()
            emit(stored)
        }

        stubRepoSuccess()
        viewModel = newViewModel()
        advanceUntilIdle()

        // 存档还没读到：用户此时点了「上移」。
        // 在存档顺序里 BANNER 排在最后（默认布局里它是第一个，上移是空操作）——
        // 所以「是否基于存档计算」在结果上可以直接区分。
        viewModel.moveModuleUp(HomeModuleId.BANNER)
        advanceUntilIdle()

        gate.complete(Unit)
        advanceUntilIdle()

        val layout = viewModel.homeLayout.value
        assertEquals(
            "外观必须保留存档里的值，而不是被默认布局覆盖",
            com.ianmusica.android.domain.HomeDensity.RELAXED,
            layout.appearance.density
        )
        assertEquals(20, layout.appearance.radiusDp)
        // 存档顺序反转后 BANNER 在最末；上移一个可见位后它应当紧邻 FREQUENT 之前，
        // 两者一起占据最后两位（不写死下标，避免新增模块时又要改测试）
        assertEquals(
            "顺序必须是存档顺序（反转）上再应用这次上移",
            listOf(HomeModuleId.BANNER, HomeModuleId.FREQUENT),
            layout.modules.takeLast(2).map { it.id },
        )
        coVerify {
            appPreferences.saveHomeLayout(
                match { it.appearance.density == com.ianmusica.android.domain.HomeDensity.RELAXED }
            )
        }
    }

    /**
     * 回归：DataStore 写失败（磁盘满 / IO 异常）时
     * 1) 不能把异常抛到 viewModelScope 外导致闪退；
     * 2) 之后同一 store 里任何一次无关写入导致的「旧布局回流」，不能把界面弹回旧布局。
     */
    @Test
    fun `落盘失败不抛异常且不被旧值回弹`() = runTest(testDispatcher) {
        val layoutFlow = kotlinx.coroutines.flow.MutableSharedFlow<HomeLayout>(replay = 1)
        layoutFlow.tryEmit(HomeLayout())
        io.mockk.every { appPreferences.homeLayoutFlow } returns layoutFlow
        io.mockk.coEvery { appPreferences.saveHomeLayout(any()) } throws java.io.IOException("disk full")

        stubRepoSuccess()
        viewModel = newViewModel()
        advanceUntilIdle()

        viewModel.toggleModuleVisible(HomeModuleId.TOPLIST)
        advanceUntilIdle()

        // 1) 没抛异常（抛了 runTest 会直接失败）+ 本地改动保留
        org.junit.Assert.assertFalse(
            viewModel.homeLayout.value.configFor(HomeModuleId.TOPLIST)!!.visible
        )
        coVerify { appPreferences.saveHomeLayout(match { !it.configFor(HomeModuleId.TOPLIST)!!.visible }) }

        // 2) 磁盘上的旧布局再次回流（模拟主题/Cookie 等共用同一 DataStore 的写入）
        layoutFlow.tryEmit(HomeLayout())
        advanceUntilIdle()

        org.junit.Assert.assertFalse(
            "落盘失败后界面不能被磁盘旧值拽回去",
            viewModel.homeLayout.value.configFor(HomeModuleId.TOPLIST)!!.visible
        )
    }
}
