@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.ui.search

import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.SearchRepository
import com.ianmusica.android.domain.Song
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SearchViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private lateinit var appPreferences: AppPreferences
    private lateinit var searchProtocol: SearchRepository
    private lateinit var viewModel: SearchViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        appPreferences = mockk(relaxed = true)
        searchProtocol = mockk()
        // init 块会收集 searchHistoryFlow，stub 为空 Flow 避免未打桩调用
        every { appPreferences.searchHistoryFlow } returns emptyFlow()
        viewModel = SearchViewModel(appPreferences, searchProtocol)
    }

    @After
    fun teardown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `初始状态为空查询且非加载中`() = runTest(testDispatcher) {
        val state = viewModel.uiState.value
        assertEquals("", state.query)
        assertFalse(state.isLoading)
        assertTrue(state.songs.isEmpty())
        assertNull(state.error)
        advanceUntilIdle() // 排空 init 启动的收集协程
    }

    @Test
    fun `空白查询不触发加载并清空结果`() = runTest(testDispatcher) {
        viewModel.search("")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.songs.isEmpty())
    }

    @Test
    fun `非空查询经 debounce 后进入 Loading 再到 Success`() = runTest(testDispatcher) {
        val songs = listOf(Song(id = "1", title = "t", artist = "a", albumUrl = ""))
        // 用 gate 让 search 协程挂起在 musicRepository.search 上，从而能观察到 Loading 中间态
        val gate = CompletableDeferred<Unit>()
        coEvery { searchProtocol.search("test") } coAnswers {
            gate.await()
            songs
        }

        viewModel.search("test")
        // debounce 前尚未进入 Loading
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals("test", viewModel.uiState.value.query)

        // 经过 500ms debounce，runCurrent 执行到 gate.await() 处挂起
        advanceTimeBy(500)
        runCurrent()
        assertTrue("debounce 后应进入 Loading", viewModel.uiState.value.isLoading)

        // 放行 gate，搜索完成
        gate.complete(Unit)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(songs, state.songs)
    }

    @Test
    fun `search 抛异常时 uiState 转 error 状态`() = runTest(testDispatcher) {
        coEvery { searchProtocol.search("test") } throws java.io.IOException("network error")

        viewModel.search("test")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse("isLoading 应为 false", state.isLoading)
        assertEquals("network error", state.error)
    }

    @Test
    fun `addSearchHistory 失败时不崩溃且搜索继续工作`() = runTest(testDispatcher) {
        coEvery { appPreferences.addSearchHistory(any()) } throws java.io.IOException("datastore error")
        val songs = listOf(Song(id = "1", title = "t", artist = "a", albumUrl = ""))
        coEvery { searchProtocol.search("test") } returns songs

        viewModel.search("test")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        // 搜索应正常完成，不受 addSearchHistory 失败影响
        assertFalse("isLoading 应为 false", state.isLoading)
        assertEquals(songs, state.songs)
        assertNull("error 应为 null，搜索不应受 addSearchHistory 失败影响", state.error)
    }

    @Test
    fun `CancellationException 不被当错误处理`() = runTest(testDispatcher) {
        coEvery { searchProtocol.search("test") } throws kotlinx.coroutines.CancellationException("cancelled")

        viewModel.search("test")
        advanceTimeBy(500)
        runCurrent()

        // CancellationException 被重新抛出，不进入 error 分支
        assertNull("CancellationException 不应设置 error 状态", viewModel.uiState.value.error)
    }
}
