@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.repository.LyricsCacheRepository
import com.ianmusica.android.data.repository.MusicRepository
import com.ianmusica.android.data.repository.QQAccountRepository
import com.ianmusica.android.data.repository.StreamUrlCacheRepository
import com.ianmusica.android.domain.AlbumArtistRepository
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.domain.SearchRepository
import com.ianmusica.android.domain.Song
import com.ianmusica.android.network.LyricParser
import com.ianmusica.android.network.QQMusicJsonParser
import com.ianmusica.android.theme.ThemeColorController
import com.ianmusica.android.ui.components.AppToastManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import io.mockk.verify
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 播放层行为：游客/非会员无完整流跳过，VIP 或无权益确认不走跳过，切歌和资源识别仍工作。 */
class MusicPlayerUnavailableSkipTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var controller: MediaController
    private lateinit var queue: PlaylistQueueManager
    private lateinit var repository: StreamUrlCacheRepository
    private lateinit var account: QQAccountRepository
    private lateinit var parser: QQMusicJsonParser
    private lateinit var downloads: SongDownloadManager
    private lateinit var musicRepository: MusicRepository
    private lateinit var audioPrefs: AppPreferences
    private lateinit var playlistRepository: PlaylistRepository
    private lateinit var vm: MusicPlayerViewModel
    private var index = 0
    private var item: MediaItem? = null
    private var repeat = Player.REPEAT_MODE_OFF

    private fun request(id: String, title: String = "Track $id") = PlaylistItem(id, title, "Artist", "")

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        controller = mockk(relaxed = true)
        queue = PlaylistQueueManager(TestScope(dispatcher))
        repository = mockk(relaxed = true)
        account = mockk(relaxed = true)
        parser = mockk(relaxed = true)
        downloads = mockk(relaxed = true)
        musicRepository = mockk(relaxed = true)
        audioPrefs = mockk(relaxed = true)
        playlistRepository = mockk(relaxed = true)
        every { musicRepository.favoriteSongsFlow } returns flowOf(emptyList())
        every { downloads.downloadedPaths } returns MutableStateFlow(emptyMap())
        every { account.profile } returns MutableStateFlow(null)
        every { parser.isLoggedIn() } returns false
        every { parser.expectedDurationMsFor(any()) } returns 0L
        every { parser.buildCommJson() } returns org.json.JSONObject()
        every { audioPrefs.bgDriftSpeedFlow } returns flowOf(1f)
        every { audioPrefs.bgColorIntensityFlow } returns flowOf(1f)
        every { audioPrefs.showPhoneticFlow } returns flowOf(true)
        every { audioPrefs.phoneticPositionFlow } returns flowOf(com.ianmusica.android.domain.LyricPhoneticPosition.AUTO)
        every { audioPrefs.playerVolumeFlow } returns flowOf(1f)
        every { audioPrefs.playerVolumeStateFlow } returns MutableStateFlow(1f)
        every { audioPrefs.crossfadeSecondsFlow } returns flowOf(0)
        every { audioPrefs.crossfadeSecondsStateFlow } returns MutableStateFlow(0)
        every { audioPrefs.radioModeStateFlow } returns MutableStateFlow(false)
        every { audioPrefs.radioModeFlow } returns flowOf(false)
        every { audioPrefs.audioQualityFlow } returns flowOf("high")
        every { audioPrefs.audioQualityStateFlow } returns MutableStateFlow("high")
        every { repository.currentActualQuality } returns MutableStateFlow(AudioQuality.HIGH)
        every { repository.qualityUpdates } returns kotlinx.coroutines.flow.MutableSharedFlow(extraBufferCapacity = 4)
        every { repository.availableQualityUpdates } returns kotlinx.coroutines.flow.MutableSharedFlow(extraBufferCapacity = 4)
        every { controller.currentMediaItemIndex } answers { index }
        every { controller.currentMediaItem } answers { item }
        every { controller.mediaItemCount } answers { queue.playlist.value.size }
        every { controller.hasNextMediaItem() } answers { index < queue.playlist.value.lastIndex }
        every { controller.repeatMode } answers { repeat }
        every { controller.duration } returns 0L
        every { controller.currentPosition } returns 0L
        vm = MusicPlayerViewModel(
            musicRepository, audioPrefs, mockk(relaxed = true), mockk(relaxed = true),
            PositionTracker(TestScope(dispatcher)), mockk(relaxed = true), mockk(relaxed = true),
            queue, PlaybackErrorHandler(), mockk(relaxed = true), mockk(relaxed = true),
            repository, mockk(relaxed = true), ThemeColorController(), mockk(relaxed = true),
            mockk(relaxed = true), downloads, account, playlistRepository,
            mockk(relaxed = true), mockk(relaxed = true), PlaybackFailureTracker(),
            mockk(relaxed = true), mockk(relaxed = true), LyricParser(), parser,
            mockk(relaxed = true), mockk(relaxed = true),
        )
        val field = MusicPlayerViewModel::class.java.getDeclaredField("mediaController")
        field.isAccessible = true
        field.set(vm, controller)
        AppToastManager.clear()
    }

    @After
    fun tearDown() {
        unmockkAll()
        Dispatchers.resetMain()
    }

    private fun load(items: List<PlaylistItem>, at: Int = 0) {
        queue.setPlaylist(items)
        index = at
        item = MediaItem.Builder().setMediaId(items[at].songmid)
            .setUri(PlaybackConstants.buildPlaceholderUri(items[at].songmid, items[at].mediaMid)).build()
    }

    private fun listener(): Player.Listener {
        val field = MusicPlayerViewModel::class.java.getDeclaredField("playerListener")
        field.isAccessible = true
        return field.get(vm) as Player.Listener
    }

    private fun playbackError(code: Int, cause: Throwable? = null): PlaybackException =
        PlaybackException("test $code", cause, code)

    @Test
    fun `游客取流空响应后直接切下一首，不继续请求官方或空白报错`() = runTest(dispatcher) {
        val items = listOf(request("vip1"), request("free2"))
        coEvery { repository.getStreamUrl("vip1", null) } returns null
        every { repository.lastResultFor("vip1") } returns StreamProtocolForTest.unavailable()
        every { controller.seekTo(any<Int>(), any()) } answers { index = firstArg(); item = MediaItem.Builder().setMediaId(items[index].songmid).build() }
        load(items)
        listener().onPlayerError(playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, StreamResolutionUnavailableException("vip1")))
        advanceUntilIdle()
        assertEquals(1, index)
        assertNotNull("跳歌后继续准备下一首", vm.uiState.value.skippableNotice)
        verify(exactly = 0) { controller.pause() }
        verify(atLeast = 1) { controller.prepare() }
        verify(exactly = 1) { controller.playWhenReady = true }
    }

    @Test
    fun `VIP 的坏流走旧恢复而不是自动跳过`() = runTest(dispatcher) {
        every { parser.isLoggedIn() } returns true
        every { account.profile } returns MutableStateFlow(userProfile(true))
        load(listOf(request("vip1"), request("vip2")))
        listener().onPlayerError(playbackError(PlaybackException.ERROR_CODE_DECODING_FAILED))
        advanceUntilIdle()
        assertEquals(0, index)
        verify(exactly = 0) { controller.seekTo(any<Int>(), any()) }
    }

    @Test
    fun `已确认非 VIP 无流地址走跳过，未确认权益的登录用户不等同非VIP`() = runTest(dispatcher) {
        every { parser.isLoggedIn() } returns true
        every { account.profile } returns MutableStateFlow(userProfile(false))
        every { controller.seekTo(any<Int>(), any()) } answers { index = firstArg() }
        load(listOf(request("vip1"), request("vip2")))
        listener().onPlayerError(playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, StreamResolutionUnavailableException("vip1")))
        advanceUntilIdle()
        assertEquals(1, index)
        assertTrue(vm.uiState.value.skippableNotice.isNotEmpty())
        // 权益未确认时不调用线上策略去做误跳过。通过纯策略断言，避免额外伪造登录状态。
        assertEquals(PlaybackAccess.LOGGED_IN_UNCHECKED, UnavailableTrackPolicy.access(true, null))
        assertFalse(UnavailableTrackPolicy.shouldSkipUnavailable(PlaybackAccess.LOGGED_IN_UNCHECKED))
    }

    @Test
    fun `瞬时断网和未解析的 io unspecified 不错误跳完整歌单`() = runTest(dispatcher) {
        load(listOf(request("s1"), request("s2")))
        listener().onPlayerError(playbackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        listener().onPlayerError(playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED))
        advanceUntilIdle()
        assertEquals(0, index)
        verify(exactly = 0) { controller.seekTo(any<Int>(), any()) }
    }

    @Test
    fun `离线本地歌曲解码失败也不会被跳过入口针对`() = runTest(dispatcher) {
        val local = PlaylistItem("local_123", "Local", "", "", streamUrl = "content://music/123")
        load(listOf(local, request("s2")))
        listener().onPlayerError(playbackError(PlaybackException.ERROR_CODE_DECODING_FAILED))
        advanceUntilIdle()
        assertEquals(0, index)
        verify(exactly = 0) { controller.seekTo(any<Int>(), any()) }
    }

    @Test
    fun `队列末自动跳过直接暂停不循环回第一个失败条目`() = runTest(dispatcher) {
        repeat = Player.REPEAT_MODE_ALL
        load(listOf(request("vipLast")))
        listener().onPlayerError(playbackError(PlaybackException.ERROR_CODE_DECODING_FAILED))
        advanceUntilIdle()
        verify(atLeast = 1) { controller.pause() }
        assertTrue(vm.uiState.value.skippableNotice.isNotEmpty())
        assertEquals(0, index)
    }

    @Test
    fun `自动跳过有界，达到二十首后暂停且不再继续换源消耗`() = runTest(dispatcher) {
        val items = (0 until 22).map { request("vip$it") }
        every { controller.seekTo(any<Int>(), any()) } answers {
            index = firstArg()
            item = MediaItem.Builder().setMediaId(items[index].songmid).build()
        }
        load(items)
        for (round in 0 until 22) {
            listener().onPlayerError(playbackError(PlaybackException.ERROR_CODE_DECODING_FAILED))
            advanceUntilIdle()
        }
        assertEquals(20, index)
        verify(atLeast = 1) { controller.pause() }
    }

    @Test
    fun `已播足够时长的成功新曲才清掉跳过提示，普通自动换曲不算`() = runTest(dispatcher) {
        load(listOf(request("vip1"), request("good2")))
        listener().onPlayerError(playbackError(PlaybackException.ERROR_CODE_DECODING_FAILED))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.skippableNotice.isNotEmpty())
        val good = item!!.buildUpon().setMediaId("good2").build()
        index = 1
        item = good
        // 自动换曲或手动切歌不能假阳性清掉本次链。
        listener().onMediaItemTransition(good, Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
        assertTrue(vm.uiState.value.skippableNotice.isNotEmpty())
    }

    @Test
    fun `预解析无完整源且存在下一首时直接跳到下一首，原始队列不删歌`() = runTest(dispatcher) {
        val items = listOf(request("vip1"), request("vip2"))
        coEvery { repository.getStreamUrl(any(), any()) } returns null
        every { repository.lastResultFor(any()) } answers {
            if (firstArg<String>() == "vip1") StreamProtocolForTest.unavailable(rejectedTrial = true) else null
        }
        every { controller.seekTo(any<Int>(), any()) } answers { index = firstArg(); item = MediaItem.Builder().setMediaId(items[index].songmid).build() }
        vm.playPlaylist(items, 0)
        advanceUntilIdle()
        verify(atLeast = 1) { controller.playWhenReady = true }
        assertNotNull(vm.uiState.value.skippableNotice)
    }

    private fun userProfile(vip: Boolean) = com.ianmusica.android.domain.QQUserProfile(
        uin = "1", encryptUin = "x", nickname = "test", avatarUrl = "", isVip = vip,
    )
}

private object StreamProtocolForTest {
    fun unavailable(rejectedTrial: Boolean = false) = com.ianmusica.android.network.StreamResult(
        url = null, quality = AudioQuality.LOSSLESS, exhaustedFallback = true, trialRejected = rejectedTrial,
        source = com.ianmusica.android.network.StreamSource.NONE,
    )
}
