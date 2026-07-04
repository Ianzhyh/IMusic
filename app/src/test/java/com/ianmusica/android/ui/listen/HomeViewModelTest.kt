@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.ui.listen

import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.domain.SearchRepository
import com.ianmusica.android.domain.PlaylistPreview
import com.ianmusica.android.domain.ToplistPreview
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
    private lateinit var viewModel: HomeViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        playlistProtocol = mockk()
        searchProtocol = mockk()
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
        coEvery { playlistProtocol.getToplist() } returns toplists
        coEvery { playlistProtocol.getNewSongs(5) } returns emptyList()
        coEvery { playlistProtocol.getNewSongs(3) } returns emptyList()
        coEvery { searchProtocol.search("热门") } returns emptyList()
    }

    @Test
    fun `初始状态为 Loading`() = runTest(testDispatcher) {
        stubRepoSuccess()
        viewModel = HomeViewModel(playlistProtocol, searchProtocol)

        // 构造时 fetchHomeData 同步置 Loading，协程尚未执行（StandardTestDispatcher）
        assertTrue(viewModel.uiState.value is HomeUiState.Loading)

        advanceUntilIdle() // 排空 init 启动的协程，避免 UncompletedCoroutinesError
    }

    @Test
    fun `fetchHomeData 成功后状态由 Loading 转为 Success`() = runTest(testDispatcher) {
        val playlists = listOf(PlaylistPreview("p1", "每日推荐", "cover"))
        val toplists = listOf(ToplistPreview(1, "飙升榜", "cover"))
        stubRepoSuccess(playlists, toplists)

        viewModel = HomeViewModel(playlistProtocol, searchProtocol)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("期望 Success，实际为 $state", state is HomeUiState.Success)
        assertEquals(playlists, (state as HomeUiState.Success).playlists)
        assertEquals(toplists, state.toplists)
    }

    @Test
    fun `fetchHomeData 失败后状态由 Loading 转为 Error`() = runTest(testDispatcher) {
        coEvery { playlistProtocol.getRecommendPlaylists() } throws RuntimeException("加载失败")
        coEvery { playlistProtocol.getToplist() } returns emptyList()
        coEvery { playlistProtocol.getNewSongs(any()) } returns emptyList()
        coEvery { searchProtocol.search(any()) } returns emptyList()

        viewModel = HomeViewModel(playlistProtocol, searchProtocol)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("期望 Error，实际为 $state", state is HomeUiState.Error)
        assertTrue((state as HomeUiState.Error).message.contains("加载失败"))
    }
}
