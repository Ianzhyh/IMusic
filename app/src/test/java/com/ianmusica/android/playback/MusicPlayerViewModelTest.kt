@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.playback

import androidx.media3.session.MediaController
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.repository.LyricsCacheRepository
import com.ianmusica.android.data.repository.MusicRepository
import com.ianmusica.android.data.repository.QQAccountRepository
import com.ianmusica.android.data.repository.StreamUrlCacheRepository
import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.theme.MelodixColors
import com.ianmusica.android.theme.ThemeColorController
import androidx.compose.ui.graphics.Color
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import io.mockk.verify
import io.mockk.coVerify
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 播放列表操作的单测：聚焦于 ViewModel 内部的播放列表与索引状态管理，
 * 不依赖真实的 MediaController / MediaSessionService。
 *
 * 关键点：
 * - PlaybackSessionConnector 用 relaxed mock，connect() 不执行真实逻辑，mediaController 保持 null。
 * - 通过反射注入 relaxed mock MediaController，使播放列表方法不再早退。
 * - playPlaylist / removeFromPlaylist / moveInPlaylist 在 mediaController == null 时会提前返回。
 */
class MusicPlayerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var musicRepository: MusicRepository
    private lateinit var appPreferences: AppPreferences
    private lateinit var coverPrefetcher: CoverPrefetcher
    private lateinit var sleepTimerManager: SleepTimerManager
    private lateinit var positionTracker: PositionTracker
    private lateinit var visualizerProcessor: VisualizerProcessor
    private lateinit var sessionConnector: PlaybackSessionConnector
    private lateinit var queueManager: PlaylistQueueManager
    private lateinit var errorHandler: PlaybackErrorHandler
    private lateinit var lyricsLoader: LyricsLoader
    private lateinit var lyricsCacheRepository: LyricsCacheRepository
    private lateinit var streamUrlCacheRepository: StreamUrlCacheRepository
    private lateinit var albumPaletteExtractor: AlbumPaletteExtractor
    private lateinit var themeColorController: ThemeColorController
    private lateinit var albumArtistRepository: com.ianmusica.android.domain.AlbumArtistRepository
    private lateinit var searchRepository: com.ianmusica.android.domain.SearchRepository
    private lateinit var songDownloadManager: SongDownloadManager
    private lateinit var qqAccountRepository: QQAccountRepository
    private lateinit var playlistRepository: PlaylistRepository
    private lateinit var mediaController: MediaController
    private lateinit var viewModel: MusicPlayerViewModel
    private val radioModeState = MutableStateFlow(false)

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)

        // ---- Repository & Preferences ----
        musicRepository = mockk(relaxed = true)
        every { musicRepository.favoriteSongsFlow } returns flowOf(emptyList())

        appPreferences = mockk(relaxed = true)
        every { appPreferences.showTranslationFlow } returns flowOf(false)
        every { appPreferences.showPhoneticFlow } returns flowOf(true)
        every { appPreferences.phoneticPositionFlow } returns flowOf(com.ianmusica.android.domain.LyricPhoneticPosition.AUTO)
        every { appPreferences.audioQualityFlow } returns flowOf("无损")
        every { appPreferences.audioQualityStateFlow } returns MutableStateFlow("无损")
        every { appPreferences.bgDriftSpeedFlow } returns flowOf(1f)
        every { appPreferences.bgColorIntensityFlow } returns flowOf(1f)
        every { appPreferences.playerVolumeFlow } returns flowOf(1f)
        every { appPreferences.playerVolumeStateFlow } returns MutableStateFlow(1f)
        every { appPreferences.crossfadeSecondsFlow } returns flowOf(0)
        every { appPreferences.crossfadeSecondsStateFlow } returns MutableStateFlow(0)
        radioModeState.value = false
        every { appPreferences.radioModeStateFlow } returns radioModeState

        coverPrefetcher = mockk(relaxed = true)
        sleepTimerManager = mockk(relaxed = true)
        positionTracker = PositionTracker(TestScope(testDispatcher))

        visualizerProcessor = mockk(relaxed = true)
        every { visualizerProcessor.audioSpectrum } returns MutableStateFlow(AudioSpectrum())
        every { visualizerProcessor.rhythmEnergy } returns MutableStateFlow(0f)

        errorHandler = mockk(relaxed = true)
        lyricsLoader = mockk(relaxed = true)
        sessionConnector = mockk(relaxed = true)
        queueManager = PlaylistQueueManager(TestScope(testDispatcher))
        lyricsCacheRepository = mockk(relaxed = true)
        streamUrlCacheRepository = mockk(relaxed = true)
        every { streamUrlCacheRepository.currentActualQuality } returns MutableStateFlow(AudioQuality.LOSSLESS)
        every { streamUrlCacheRepository.qualityUpdates } returns kotlinx.coroutines.flow.MutableSharedFlow(extraBufferCapacity = 16)
        every { streamUrlCacheRepository.getActualQuality(any()) } returns null

        albumPaletteExtractor = mockk(relaxed = true)
        coEvery { albumPaletteExtractor.extract(any()) } returns null

        // 真实实例（无依赖、纯 StateFlow），便于断言动态主色是否被写入
        themeColorController = ThemeColorController()
        albumArtistRepository = mockk(relaxed = true)
        searchRepository = mockk(relaxed = true)
        songDownloadManager = mockk(relaxed = true)
        qqAccountRepository = mockk(relaxed = true)
        playlistRepository = mockk(relaxed = true)
        // downloadedPaths 是 StateFlow：relaxed mock 会返回裸 Object 导致 ClassCastException，
        // 必须给一个真实的 StateFlow（空表示没有已下载曲目，行为与改动前一致）
        io.mockk.every { songDownloadManager.downloadedPaths } returns
            kotlinx.coroutines.flow.MutableStateFlow(emptyMap<String, String>())

        mediaController = mockk(relaxed = true)

        viewModel = MusicPlayerViewModel(
            musicRepository,
            appPreferences,
            coverPrefetcher,
            sleepTimerManager,
            positionTracker,
            visualizerProcessor,
            sessionConnector,
            queueManager,
            errorHandler,
            lyricsLoader,
            lyricsCacheRepository,
            streamUrlCacheRepository,
            albumPaletteExtractor,
            themeColorController,
            albumArtistRepository,
            searchRepository,
            songDownloadManager,
            qqAccountRepository,
            playlistRepository,
            mockk(relaxed = true),
            mockk(relaxed = true),
            PlaybackFailureTracker(),
            mockk(relaxed = true),
            mockk(relaxed = true),
            com.ianmusica.android.network.LyricParser(),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
        )

        // 反射注入 mediaController，使播放列表方法不再提前返回
        setMediaController(mediaController)
    }

    @After
    fun tearDown() {
        unmockkAll()
        Dispatchers.resetMain()
    }

    private fun setMediaController(mc: MediaController) {
        val field = MusicPlayerViewModel::class.java.getDeclaredField("mediaController")
        field.isAccessible = true
        field.set(viewModel, mc)
    }

    @Suppress("UNCHECKED_CAST")
    private fun setUiState(state: PlaybackUiState) {
        val field = MusicPlayerViewModel::class.java.getDeclaredField("_uiState")
        field.isAccessible = true
        (field.get(viewModel) as MutableStateFlow<PlaybackUiState>).value = state
    }

    private fun setPlaylist(items: List<PlaylistItem>, currentIndex: Int) {
        queueManager.setPlaylist(items)
        // 同时设置 _uiState 以兼容测试断言
        setUiState(PlaybackUiState(playlist = items, currentIndex = currentIndex))
        // mock mediaController.currentMediaItemIndex 返回 currentIndex
        every { mediaController.currentMediaItemIndex } returns currentIndex
        every { mediaController.mediaItemCount } returns items.size
    }

    private fun testItems() = listOf(
        PlaylistItem(songmid = "s1", title = "Song 1", artist = "A1", albumUrl = ""),
        PlaylistItem(songmid = "s2", title = "Song 2", artist = "A2", albumUrl = ""),
        PlaylistItem(songmid = "s3", title = "Song 3", artist = "A3", albumUrl = ""),
    )

    @Test
    fun `playPlaylist sets correct playlist and index`() = runTest(testDispatcher) {
        val items = testItems()
        every { mediaController.currentMediaItemIndex } returns 1
        every { mediaController.mediaItemCount } returns items.size
        viewModel.playPlaylist(items, startIndex = 1)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(3, state.playlist.size)
        assertEquals(1, state.currentIndex)
    }

    @Test
    fun `removeFromPlaylist adjusts index when removing item before current`() = runTest(testDispatcher) {
        setPlaylist(testItems(), 2)
        // removeFromPlaylist(0) 后，原 currentIndex=2 的歌曲变成 index=1
        every { mediaController.currentMediaItemIndex } returns 1
        every { mediaController.mediaItemCount } returns 2

        viewModel.removeFromPlaylist(0)
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.currentIndex)
    }

    @Test
    fun `removeFromPlaylist removes correct item`() = runTest(testDispatcher) {
        setPlaylist(testItems(), 2)
        every { mediaController.currentMediaItemIndex } returns 1
        every { mediaController.mediaItemCount } returns 2

        viewModel.removeFromPlaylist(0)
        advanceUntilIdle()

        val playlist = viewModel.uiState.value.playlist
        assertEquals(2, playlist.size)
        assertEquals("s2", playlist[0].songmid)
        assertEquals("s3", playlist[1].songmid)
    }

    @Test
    fun `moveInPlaylist reorders playlist and updates current index`() = runTest(testDispatcher) {
        // 初始: [s1, s2, s3], currentIndex = 0；把 s1 移到末尾
        setPlaylist(testItems(), 0)
        // moveMediaItem(0, 2) 后，当前播放的 s1 移到 index 2
        every { mediaController.currentMediaItemIndex } returns 2
        every { mediaController.mediaItemCount } returns 3

        viewModel.moveInPlaylist(fromIndex = 0, toIndex = 2)
        advanceUntilIdle()

        val playlist = viewModel.uiState.value.playlist
        assertEquals(3, playlist.size)
        assertEquals("s2", playlist[0].songmid)
        assertEquals("s3", playlist[1].songmid)
        assertEquals("s1", playlist[2].songmid)
        // fromIndex == currentIndex → newIndex = toIndex
        assertEquals(2, viewModel.uiState.value.currentIndex)
    }

    // ---- 队列管理（对齐桌面端 QueuePanel：清空 / 移除 / 排序）----

    @Test
    fun `clearQueue 清空队列并复位播放态`() = runTest(testDispatcher) {
        setPlaylist(testItems(), 1)

        viewModel.clearQueue()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(0, state.playlist.size)
        assertEquals("", state.currentSongmid)
        assertEquals("", state.currentTitle)
        assertEquals(0, state.currentIndex)
        assertEquals(false, state.isPlaying)
        verify { mediaController.stop() }
        verify { mediaController.clearMediaItems() }
        assertEquals(0, queueManager.playlist.value.size)
    }

    // ---- 动态主色：封面取色 → ThemeColorController（对齐桌面端 --color-primary）----
    private fun invokeUpdatePalette(url: String) {
        val m = MusicPlayerViewModel::class.java
            .getDeclaredMethod("updatePalette", String::class.java)
        m.isAccessible = true
        m.invoke(viewModel, url)
    }

    @Test
    fun `封面取色成功后把主色推给 ThemeColorController`() = runTest(testDispatcher) {
        val albumColor = Color(0xFF1DB954)
        coEvery { albumPaletteExtractor.extract(any()) } returns AlbumPalette(
            primary = albumColor,
            secondary = albumColor,
            tertiary = albumColor,
            base = Color.Black,
            themeColor = albumColor,
        )

        invokeUpdatePalette("https://example.com/cover.jpg")
        advanceUntilIdle()

        assertEquals(albumColor, themeColorController.themeColorFlow.value)
    }

    @Test
    fun `封面取色失败时主色保持品牌默认靛蓝`() = runTest(testDispatcher) {
        coEvery { albumPaletteExtractor.extract(any()) } returns null

        invokeUpdatePalette("https://example.com/cover.jpg")
        advanceUntilIdle()

        assertEquals(MelodixColors.Primary, themeColorController.themeColorFlow.value)
    }

    // ---- 防连点：首页卡片/横幅连点两下会触发两次 onClick ----

    @Test
    fun `同一首歌连点两次只跑一次播放`() = runTest(testDispatcher) {
        coEvery { streamUrlCacheRepository.getStreamUrl(any(), any()) } returns "https://cdn.example/s1.mp3"

        // 模拟连点：两次调用之间没有等待
        viewModel.playSong("Song 1", "A1", "cover", "s1")
        viewModel.playSong("Song 1", "A1", "cover", "s1")
        advanceUntilIdle()

        // 旧行为：两次都会各记一次（播放量翻倍 + 最近播放重复）
        io.mockk.coVerify(exactly = 1) { musicRepository.incrementPlayCount("s1") }
        io.mockk.coVerify(exactly = 1) { musicRepository.addRecentSong(any()) }
    }

    @Test
    fun `连点后换一首歌不受防连点影响`() = runTest(testDispatcher) {
        coEvery { streamUrlCacheRepository.getStreamUrl(any(), any()) } returns "https://cdn.example/x.mp3"

        viewModel.playSong("Song 1", "A1", "cover", "s1")
        // 让第一首起播协程启动并完成；墙钟仍在 600ms 防连点窗口内，切不同 songmid 不得被拦截
        runCurrent()
        viewModel.playSong("Song 2", "A2", "cover", "s2")
        advanceUntilIdle()

        io.mockk.coVerify(exactly = 1) { musicRepository.incrementPlayCount("s1") }
        io.mockk.coVerify(exactly = 1) { musicRepository.incrementPlayCount("s2") }
    }

    @Test
    fun `快速连切两首歌时取消上一首未完成的取流任务避免反向覆盖`() = runTest(testDispatcher) {
        coEvery { streamUrlCacheRepository.getStreamUrl("s1", any()) } coAnswers {
            kotlinx.coroutines.delay(500)
            "https://cdn.example/s1.mp3"
        }
        coEvery { streamUrlCacheRepository.getStreamUrl("s2", any()) } returns "https://cdn.example/s2.mp3"

        viewModel.playSong("Song 1", "A1", "cover", "s1")
        viewModel.playSong("Song 2", "A2", "cover", "s2")
        advanceUntilIdle()

        io.mockk.coVerify(exactly = 0) { musicRepository.incrementPlayCount("s1") }
        io.mockk.coVerify(exactly = 1) { musicRepository.incrementPlayCount("s2") }
        assertEquals("s2", queueManager.playlist.value.singleOrNull()?.songmid)
    }

    @Test
    fun `同一份播放列表连点两次只建一次队列`() = runTest(testDispatcher) {
        val items = testItems()
        every { mediaController.currentMediaItemIndex } returns 0
        every { mediaController.mediaItemCount } returns items.size

        viewModel.playPlaylist(items, startIndex = 0)
        viewModel.playPlaylist(items, startIndex = 0)
        advanceUntilIdle()

        verify(exactly = 1) { mediaController.setMediaItems(any(), any<Int>(), any<Long>()) }
    }

    @Test
    fun `qualityUpdates 仅更新当前播放曲目的音质铭牌，不被预缓冲下一首覆盖`() = runTest(testDispatcher) {
        val updatesFlow = kotlinx.coroutines.flow.MutableSharedFlow<Pair<String, AudioQuality>>(extraBufferCapacity = 16)
        val localRepo = mockk<StreamUrlCacheRepository>(relaxed = true)
        every { localRepo.currentActualQuality } returns MutableStateFlow(AudioQuality.LOSSLESS)
        every { localRepo.qualityUpdates } returns updatesFlow
        every { localRepo.getActualQuality(any()) } returns null

        val vm = MusicPlayerViewModel(
            musicRepository,
            appPreferences,
            coverPrefetcher,
            sleepTimerManager,
            positionTracker,
            visualizerProcessor,
            sessionConnector,
            queueManager,
            errorHandler,
            lyricsLoader,
            lyricsCacheRepository,
            localRepo,
            albumPaletteExtractor,
            themeColorController,
            albumArtistRepository,
            searchRepository,
            songDownloadManager,
            qqAccountRepository,
            playlistRepository,
            mockk(relaxed = true),
            mockk(relaxed = true),
            PlaybackFailureTracker(),
            mockk(relaxed = true),
            mockk(relaxed = true),
            com.ianmusica.android.network.LyricParser(),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true),
        )
        val uiStateField = MusicPlayerViewModel::class.java.getDeclaredField("_uiState").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val stateFlow = uiStateField.get(vm) as MutableStateFlow<PlaybackUiState>
        stateFlow.value = PlaybackUiState(currentSongmid = "cur_song", audioQualityLabel = AudioQuality.MASTER.label)

        advanceUntilIdle()
        // 下一首预缓冲解析出标准音质时，不得覆盖当前曲目的臻品母带铭牌
        updatesFlow.tryEmit("next_song" to AudioQuality.STANDARD)
        advanceUntilIdle()
        assertEquals(AudioQuality.MASTER.label, vm.uiState.value.audioQualityLabel)

        // 当前曲目自身命中 Hi-Res 时立刻刷新
        updatesFlow.tryEmit("cur_song" to AudioQuality.HIRES)
        advanceUntilIdle()
        assertEquals(AudioQuality.HIRES.label, vm.uiState.value.audioQualityLabel)
    }

    @Test
    fun `开启相似电台后在队列最后一首手动切下一首会自动静默续播`() = runTest(testDispatcher) {
        radioModeState.value = true
        coEvery { playlistRepository.getSimilarSongs("s3") } returns listOf(
            com.ianmusica.android.domain.Song(id = "sim1", title = "Similar 1", artist = "A1", albumUrl = ""),
        )
        setPlaylist(testItems(), 2)
        every { mediaController.hasNextMediaItem() } returns false
        every { mediaController.currentMediaItemIndex } returns 2

        viewModel.skipToNext()
        advanceUntilIdle()

        io.mockk.coVerify(exactly = 1) { playlistRepository.getSimilarSongs("s3") }
        assertEquals(4, queueManager.playlist.value.size)
        assertEquals("sim1", queueManager.playlist.value.last().songmid)
    }

    @Test
    fun `自动电台默认偏好为开启`() {
        assertEquals(true, AppPreferences.DEFAULT_RADIO_MODE)
    }

    @Test
    fun `接近队尾时后台静默预加载 3 首去重相似歌曲且不打断当前播放`() = runTest(testDispatcher) {
        radioModeState.value = true
        every { mediaController.repeatMode } returns androidx.media3.common.Player.REPEAT_MODE_OFF
        coEvery { playlistRepository.getSimilarSongs("s3") } returns listOf(
            com.ianmusica.android.domain.Song(id = "s2", title = "Song 2", artist = "A2", albumUrl = ""),
            com.ianmusica.android.domain.Song(id = "sim1", title = "New 1", artist = "B1", albumUrl = ""),
            com.ianmusica.android.domain.Song(id = "sim2", title = "New 2", artist = "B2", albumUrl = ""),
            com.ianmusica.android.domain.Song(id = "sim3", title = "New 3", artist = "B3", albumUrl = ""),
        )
        setPlaylist(testItems(), 2)

        viewModel.maybePrefetchRadioAhead()
        advanceUntilIdle()

        // 队内已有的 s2 应被过滤，仅追加 3 首新曲且不触发 seekToDefaultPosition 打断当前曲目
        assertEquals(6, queueManager.playlist.value.size)
        val appendedIds = queueManager.playlist.value.takeLast(3).map { it.songmid }.toSet()
        assertEquals(setOf("sim1", "sim2", "sim3"), appendedIds)
        verify(exactly = 0) { mediaController.seekToDefaultPosition(any()) }
    }

    @Test
    fun `单曲循环或播完本曲停止期间自动电台预加载自动避让`() = runTest(testDispatcher) {
        radioModeState.value = true
        setPlaylist(testItems(), 2)

        every { mediaController.repeatMode } returns androidx.media3.common.Player.REPEAT_MODE_ONE
        viewModel.maybePrefetchRadioAhead()
        advanceUntilIdle()
        assertEquals(3, queueManager.playlist.value.size)

        every { mediaController.repeatMode } returns androidx.media3.common.Player.REPEAT_MODE_OFF
        every { sleepTimerManager.isPlayUntilEndArmed() } returns true
        viewModel.maybePrefetchRadioAhead()
        advanceUntilIdle()
        assertEquals(3, queueManager.playlist.value.size)
    }

    @Test
    fun `相似歌曲为空时自动降级到猜你喜欢与私人雷达兜底不中断`() = runTest(testDispatcher) {
        radioModeState.value = true
        every { mediaController.repeatMode } returns androidx.media3.common.Player.REPEAT_MODE_OFF
        coEvery { playlistRepository.getSimilarSongs(any()) } returns emptyList()
        coEvery { playlistRepository.getGuessYouLikeSongs(any()) } returns listOf(
            com.ianmusica.android.domain.Song(id = "fm1", title = "FM Track 1", artist = "FM", albumUrl = ""),
        )
        coEvery { playlistRepository.getRadarSongs(any()) } returns listOf(
            com.ianmusica.android.domain.Song(id = "rad1", title = "Radar 1", artist = "R", albumUrl = ""),
            com.ianmusica.android.domain.Song(id = "rad2", title = "Radar 2", artist = "R", albumUrl = ""),
        )
        setPlaylist(testItems(), 2)

        viewModel.maybePrefetchRadioAhead()
        advanceUntilIdle()

        assertEquals(6, queueManager.playlist.value.size)
        val appendedIds = queueManager.playlist.value.takeLast(3).map { it.songmid }.toSet()
        assertEquals(setOf("fm1", "rad1", "rad2"), appendedIds)
    }

    @Test
    fun `切歌时歌词 L1 缓存同步命中且 currentSongmid 切换时不会卡在 lyricsLoading`() = runTest(testDispatcher) {
        val sampleLines = listOf(
            com.ianmusica.android.domain.LyricLine(timeMs = 1000L, text = "第一句歌词"),
        )
        coEvery { lyricsLoader.loadFor("mid_fast") } returns sampleLines
        setPlaylist(
            listOf(
                PlaylistItem(songmid = "mid_prev", title = "Prev", artist = "A", albumUrl = ""),
                PlaylistItem(songmid = "mid_fast", title = "Fast", artist = "B", albumUrl = ""),
            ),
            0,
        )
        setUiState(
            viewModel.uiState.value.copy(
                currentSongmid = "mid_prev",
                lyrics = emptyList(),
                lyricsLoading = false,
            ),
        )
        // 模拟切歌到 mid_fast：触发响应式兜底加载并校验 lyricsLoading 必须归位 false
        setUiState(
            viewModel.uiState.value.copy(
                currentSongmid = "mid_fast",
                lyrics = emptyList(),
                lyricsLoading = false,
            ),
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("mid_fast", state.currentSongmid)
        org.junit.Assert.assertFalse("歌词加载完成后绝不能卡在 lyricsLoading=true", state.lyricsLoading)
        assertEquals(sampleLines, state.lyrics)
    }

    @Test
    fun `应用内独立音量调节按人耳曲线写入播放器增益且仅在结束时落盘`() = runTest(testDispatcher) {
        viewModel.setAppVolume(0.5f, persist = false)
        assertEquals(0.5f, viewModel.appVolumeFlow.value, 1e-4f)
        val expectedHalfGain = AppPreferences.appVolumeToGain(0.5f)
        verify { mediaController.volume = expectedHalfGain }
        io.mockk.coVerify(exactly = 0) { appPreferences.savePlayerVolume(any()) }

        viewModel.setAppVolume(1.5f, persist = true)
        advanceUntilIdle()
        assertEquals(1f, viewModel.appVolumeFlow.value, 1e-4f)
        verify { mediaController.volume = 1f }
        io.mockk.coVerify(exactly = 1) { appPreferences.savePlayerVolume(1f) }
    }

    @Test
    fun `冷启动首曲重复触发同曲目 transition 时不自杀取消且完整显示歌词`() = runTest(testDispatcher) {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val expectedLyrics = listOf(
            com.ianmusica.android.domain.LyricLine(timeMs = 1000L, text = "冷启动首曲歌词"),
        )
        coEvery { lyricsLoader.loadFor("first_song") } coAnswers {
            gate.await()
            expectedLyrics
        }
        val item = PlaylistItem(songmid = "first_song", title = "首曲", artist = "歌手", albumUrl = "")
        queueManager.setPlaylist(listOf(item))
        every { mediaController.currentMediaItemIndex } returns 0

        // 1. 模拟 onTimelineChanged 触发 currentSongmid 变化，启动首次歌词加载（挂起在网络 IO）
        setUiState(viewModel.uiState.value.copy(currentSongmid = "first_song", lyrics = emptyList()))
        runCurrent()

        // 2. 紧接着触发 onMediaItemTransition（同曲目），旧实现会 cancel 任务1 并在 finally 清空歌词
        val listenerField = MusicPlayerViewModel::class.java.getDeclaredField("playerListener")
        listenerField.isAccessible = true
        val listener = listenerField.get(viewModel) as androidx.media3.common.Player.Listener
        listener.onMediaItemTransition(
            androidx.media3.common.MediaItem.Builder().setMediaId("first_song").build(),
            androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
        )
        runCurrent()

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(expectedLyrics, viewModel.uiState.value.lyrics)
        org.junit.Assert.assertFalse(viewModel.uiState.value.lyricsLoading)
        io.mockk.coVerify(exactly = 1) { lyricsLoader.loadFor("first_song") }
    }

    @Test
    fun `暂停或缓冲时进度条和总时长仍从真实播放器同步，不因isPlaying为false被禁用`() = runTest(testDispatcher) {
        setPlaylist(testItems(), 0)
        every { mediaController.currentMediaItem } returns MediaItem.Builder().setMediaId("s1").build()
        every { mediaController.duration } returns 180_000L
        every { mediaController.currentPosition } returns 42_500L
        every { mediaController.isPlaying } returns false
        every { mediaController.mediaItemCount } returns 3
        val listener = MusicPlayerViewModel::class.java.getDeclaredField("playerListener").apply { isAccessible = true }.get(viewModel) as Player.Listener
        listener.onEvents(mediaController, io.mockk.mockk(relaxed = true))
        assertEquals(180_000L, viewModel.uiState.value.durationMs)
        assertEquals(42_500L, viewModel.currentPositionMs.value)
        assertFalse(viewModel.uiState.value.isPlaying)
    }

    @Test
    fun `AAC已校验时长在播放器暂未给出duration时作为进度条兜底`() = runTest(testDispatcher) {
        setPlaylist(testItems(), 0)
        every { mediaController.currentMediaItem } returns MediaItem.Builder().setMediaId("s1").build()
        every { mediaController.duration } returns 0L
        every { streamUrlCacheRepository.lastResultFor("s1") } returns com.ianmusica.android.network.StreamResult(
            "https://isure6.stream.qqmusic.qq.com/C600s1.m4a?vkey=a", AudioQuality.STANDARD,
            source = com.ianmusica.android.network.StreamSource.XUNHUI, durationMs = 192_080L,
        )
        val listener = MusicPlayerViewModel::class.java.getDeclaredField("playerListener").apply { isAccessible = true }.get(viewModel) as Player.Listener
        listener.onPlaybackStateChanged(Player.STATE_READY)
        assertEquals(192_080L, viewModel.uiState.value.durationMs)
    }

    @Test
    fun `切音质立即用目标档严格取流并换新媒体源URI，失败不篡改当前真实档位`() = runTest(testDispatcher) {
        setPlaylist(testItems(), 0)
        val old = MediaItem.Builder().setMediaId("s1")
            .setUri("ianmusic://songmid/s1?mediaMid=mid1&streamRevision=1").build()
        every { mediaController.currentMediaItem } returns old
        every { mediaController.currentPosition } returns 30_000L
        every { mediaController.currentMediaItemIndex } returns 0
        every { mediaController.playWhenReady } returns true
        every { mediaController.isPlaying } returns true
        coEvery { streamUrlCacheRepository.getExactQualityStreamUrl("s1", AudioQuality.LOSSLESS, null) } returns
            "https://ws.stream.qqmusic.qq.com/F000s1.flac?vkey=flac"
        every { streamUrlCacheRepository.getActualQuality("s1") } returns AudioQuality.LOSSLESS
        every { streamUrlCacheRepository.getActualStreamUrl("s1") } returns "https://ws.stream.qqmusic.qq.com/F000s1.flac?vkey=flac"
        viewModel.reloadCurrentTrack(AudioQuality.LOSSLESS)
        advanceUntilIdle()
        val slot = io.mockk.slot<MediaItem>()
        coVerify(exactly = 1) { streamUrlCacheRepository.getExactQualityStreamUrl("s1", AudioQuality.LOSSLESS, null) }
        verify(exactly = 1) { mediaController.replaceMediaItem(0, capture(slot)) }
        assertEquals("s1", slot.captured.mediaId)
        // JVM 的 android.net.Uri.parse 是 stub；版本/目标串本身由纯 URI 测试覆盖。
        val rebuiltUri = MediaUriResolver.playbackUriFor(
            queueManager.playlist.value[0], streamRevision = 2L, maxQuality = AudioQuality.LOSSLESS,
        )
        assertTrue(rebuiltUri.contains("streamRevision=2"))
        assertTrue(rebuiltUri.contains("maxQuality=lossless"))
        verify(atLeast = 1) { mediaController.prepare() }
        verify(atLeast = 1) { mediaController.playWhenReady = true }
        assertEquals(AudioQuality.LOSSLESS.label, viewModel.uiState.value.audioQualityLabel)
        assertNull(viewModel.uiState.value.playbackError)
    }

    @Test
    fun `预取尚在途时自然播完不会被吞掉，预取返回后立即切入第一首新歌并播放`() = runTest(testDispatcher) {
        radioModeState.value = true
        every { mediaController.repeatMode } returns Player.REPEAT_MODE_OFF
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        coEvery { playlistRepository.getSimilarSongs("s3") } coAnswers {
            gate.await()
            listOf(com.ianmusica.android.domain.Song(id = "sim1", title = "Similar 1", artist = "A1", albumUrl = ""))
        }
        setPlaylist(testItems(), 2)
        every { mediaController.currentMediaItemIndex } returns 2
        every { mediaController.currentMediaItem } returns MediaItem.Builder().setMediaId("s3").build()
        val listener = MusicPlayerViewModel::class.java.getDeclaredField("playerListener").apply { isAccessible = true }.get(viewModel) as Player.Listener

        viewModel.maybePrefetchRadioAhead()
        runCurrent()
        // 预取尚未完成，最后一首自然播完；旧实现会被 inFlight 直接 return，然后永远停住。
        listener.onPlaybackStateChanged(Player.STATE_ENDED)
        runCurrent()
        assertEquals(3, queueManager.playlist.value.size)
        verify(exactly = 0) { mediaController.seekToDefaultPosition(any()) }

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(4, queueManager.playlist.value.size)
        assertEquals("sim1", queueManager.playlist.value.last().songmid)
        verify(exactly = 1) { mediaController.seekToDefaultPosition(3) }
        verify(atLeast = 1) { mediaController.playWhenReady = true }
    }

    @Test
    fun `预取失败时自然播完仍会立即请求续播并给出明确结果而非静默暂停`() = runTest(testDispatcher) {
        radioModeState.value = true
        every { mediaController.repeatMode } returns Player.REPEAT_MODE_OFF
        var calls = 0
        coEvery { playlistRepository.getSimilarSongs("s3") } coAnswers {
            calls++
            if (calls == 1) emptyList() else listOf(
                com.ianmusica.android.domain.Song(id = "sim2", title = "Similar 2", artist = "A2", albumUrl = ""),
            )
        }
        setPlaylist(testItems(), 2)
        every { mediaController.currentMediaItemIndex } returns 2
        every { mediaController.currentMediaItem } returns MediaItem.Builder().setMediaId("s3").build()
        val listener = MusicPlayerViewModel::class.java.getDeclaredField("playerListener").apply { isAccessible = true }.get(viewModel) as Player.Listener

        viewModel.maybePrefetchRadioAhead()
        advanceUntilIdle()
        assertEquals(3, queueManager.playlist.value.size)
        listener.onPlaybackStateChanged(Player.STATE_ENDED)
        advanceUntilIdle()
        assertEquals(4, queueManager.playlist.value.size)
        assertEquals("sim2", queueManager.playlist.value.last().songmid)
        verify(exactly = 1) { mediaController.seekToDefaultPosition(3) }
    }
}
