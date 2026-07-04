@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.playback

import androidx.media3.session.MediaController
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.repository.LyricsCacheRepository
import com.ianmusica.android.data.repository.MusicRepository
import com.ianmusica.android.data.repository.StreamUrlCacheRepository
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.AudioQuality
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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
    private lateinit var mediaController: MediaController
    private lateinit var viewModel: MusicPlayerViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)

        // ---- Repository & Preferences ----
        musicRepository = mockk(relaxed = true)
        every { musicRepository.favoriteSongsFlow } returns flowOf(emptyList())

        appPreferences = mockk(relaxed = true)
        every { appPreferences.showTranslationFlow } returns flowOf(false)
        every { appPreferences.audioQualityFlow } returns flowOf("无损")
        every { appPreferences.bgDriftSpeedFlow } returns flowOf(1f)
        every { appPreferences.bgColorIntensityFlow } returns flowOf(1f)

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

        albumPaletteExtractor = mockk(relaxed = true)
        every { albumPaletteExtractor.extract(any()) } returns null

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
}
