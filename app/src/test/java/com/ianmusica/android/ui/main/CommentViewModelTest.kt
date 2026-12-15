@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.ui.main

import com.ianmusica.android.domain.Comment
import com.ianmusica.android.domain.CommentPage
import com.ianmusica.android.domain.CommentRepository
import com.ianmusica.android.domain.CommentSortType
import com.ianmusica.android.domain.CommentVerifyRequiredException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 评论懒加载的连续性。
 *
 * 回归点：旧实现用「返回条数 < PAGE_SIZE」判定到底。服务端正好按页大小返回一页时
 * （高赞热歌非常常见），首屏就会被误判成「没有更多评论了」，用户再也翻不到第二页。
 */
class CommentViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: CommentRepository
    private lateinit var viewModel: CommentViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        repository = mockk(relaxed = true)
        coEvery { repository.isLoggedIn } returns false
        viewModel = CommentViewModel(repository)
    }

    @After
    fun teardown() {
        Dispatchers.resetMain()
    }

    private fun comment(id: String) = Comment(
        id = id,
        nickname = "n$id",
        avatarUrl = "",
        content = "内容$id",
        timeSeconds = 1L,
        likedCount = 0,
    )

    @Test
    fun `单页条数不得超过 QQ CommentRead 的 20 条上限`() {
        // 回归：把 PAGE_SIZE 从 20 调大到 50 会让 QQ 服务端整页拒答（返回空 Comments），
        // 评论区直接变成「暂无评论」。要拿全评论只能靠懒加载翻页，不能靠加大单页。
        assertTrue(
            "PAGE_SIZE=${CommentViewModel.PAGE_SIZE} 超过服务端上限，会导致评论整页为空",
            CommentViewModel.PAGE_SIZE in 1..20,
        )
    }

    @Test
    fun `整页返回且仍有下一页时不被误判为到底`() = runTest(testDispatcher) {
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(
                comments = (1..CommentViewModel.PAGE_SIZE).map { comment("c$it") },
                total = 500,
                nextCursor = "seq-50",
                hasMore = true,
            )

        viewModel.load("mid")
        advanceUntilIdle()

        val state = viewModel.uiState.value as CommentUiState.Success
        assertFalse("满页且有游标时必须还能继续加载", state.exhausted)
        assertEquals(500, state.total)
    }

    /**
     * 回归：「评论只显示 20 个」。
     *
     * QQ `CommentRead` 对部分曲目不返回 `SeqNo`、`HasMore` 也常年缺失。
     * 旧实现把「没有游标 + 没有 HasMore」当成到底，导致首屏 20 条直接被锁死，
     * 用户无论怎么往下滚都不会再请求第 2 页。现在必须只看 PageNum 分页事实。
     */
    @Test
    fun `服务端不给 SeqNo 与 HasMore 时仍能继续翻页`() = runTest(testDispatcher) {
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(
                comments = (1..CommentViewModel.PAGE_SIZE).map { comment("c$it") },
                total = 500,
                nextCursor = "",
                hasMore = false,
            )
        coEvery { repository.getComments("mid", 2, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(
                comments = (21..40).map { comment("c$it") },
                total = 500,
                nextCursor = "",
                hasMore = false,
            )

        viewModel.load("mid")
        advanceUntilIdle()

        val first = viewModel.uiState.value as CommentUiState.Success
        assertFalse("没有游标但仍有 480 条未读，必须允许继续翻页", first.exhausted)

        viewModel.loadMore("mid")
        advanceUntilIdle()

        val second = viewModel.uiState.value as CommentUiState.Success
        assertEquals("第二页要真的追加进来", 40, second.comments.size)
        assertFalse(second.exhausted)
    }

    /**
     * 回归：只拿到 20 条却显示「已到底」。
     *
     * 只要服务端声明 total=500 而本地只有 20 条，就不能判定到底。
     */
    @Test
    fun `未拿满声明总数时绝不判定到底`() = runTest(testDispatcher) {
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(
                comments = (1..CommentViewModel.PAGE_SIZE).map { comment("c$it") },
                total = 500,
                nextCursor = "seq-1",
                hasMore = false,
            )

        viewModel.load("mid")
        advanceUntilIdle()

        assertFalse((viewModel.uiState.value as CommentUiState.Success).exhausted)
    }

    // ------------------------------------------------------------ 楼中楼回复

    @Test
    fun `展开回复会加载并缓存到对应主评论下`() = runTest(testDispatcher) {
        val parent = comment("p1").copy(replyCount = 3)
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(listOf(parent), total = 1, nextCursor = "", hasMore = false)
        coEvery { repository.getReplies("mid", "p1", 1, CommentViewModel.PAGE_SIZE, "") } returns
            CommentPage(
                comments = listOf(comment("r1"), comment("r2"), comment("r3")),
                total = 3,
                hasMore = false,
            )

        viewModel.load("mid")
        advanceUntilIdle()
        viewModel.toggleReplies("mid", parent)
        advanceUntilIdle()

        val state = viewModel.uiState.value as CommentUiState.Success
        assertEquals(3, state.replies["p1"]?.size)
        assertTrue(state.loadingReplies.isEmpty())
    }

    @Test
    fun `再次点击展开会收起但不重复请求且保留缓存`() = runTest(testDispatcher) {
        val parent = comment("p1").copy(replyCount = 2)
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(listOf(parent), total = 1, nextCursor = "", hasMore = false)
        coEvery { repository.getReplies("mid", "p1", 1, CommentViewModel.PAGE_SIZE, "") } returns
            CommentPage(listOf(comment("r1"), comment("r2")), total = 2)

        viewModel.load("mid")
        advanceUntilIdle()
        viewModel.toggleReplies("mid", parent)
        advanceUntilIdle()
        viewModel.toggleReplies("mid", parent)
        advanceUntilIdle()

        val state = viewModel.uiState.value as CommentUiState.Success
        assertTrue("收起后必须标记为 collapsed", "p1" in state.collapsedReplyIds)
        assertEquals("收起不应丢弃已加载的回复", 2, state.replies["p1"]?.size)
        coVerify(exactly = 1) { repository.getReplies("mid", "p1", 1, CommentViewModel.PAGE_SIZE, "") }

        // 再次展开：复用缓存，不打网络
        viewModel.toggleReplies("mid", parent)
        advanceUntilIdle()
        val reopened = viewModel.uiState.value as CommentUiState.Success
        assertTrue("再次展开必须从 collapsed 移除", "p1" !in reopened.collapsedReplyIds)
        coVerify(exactly = 1) { repository.getReplies("mid", "p1", 1, CommentViewModel.PAGE_SIZE, "") }
    }

    @Test
    fun `没有回复时给出提示而不是空转`() = runTest(testDispatcher) {
        val parent = comment("p1").copy(replyCount = 0, previewReplies = emptyList())
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(listOf(parent), total = 1, nextCursor = "", hasMore = false)
        coEvery { repository.getReplies("mid", "p1", 1, CommentViewModel.PAGE_SIZE, "") } returns
            CommentPage(emptyList(), 0)

        viewModel.load("mid")
        advanceUntilIdle()
        viewModel.loadReplies("mid", parent)
        advanceUntilIdle()

        val state = viewModel.uiState.value as CommentUiState.Success
        assertEquals("暂时没有回复", state.replyErrors["p1"])
        assertTrue(state.loadingReplies.isEmpty())
    }

    /**
     * 整页重复不等于到底。
     *
     * 回归点：推荐流首屏 `GetRecCommentList` 已含大量热评，第 2 页起接 `GetHotCommentList`
     * 时整页都可能与首屏重复。旧实现用 `addedCount == 0` 判结束，于是翻两页就停，
     * 表现为「只有前面几个评论能加载出来」。
     */
    @Test
    fun `本页全是重复评论时不应停止翻页`() = runTest(testDispatcher) {
        val firstPage = (1..3).map { comment("c$it") }
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(firstPage, total = 100, nextCursor = "seq-1", hasMore = true)
        // 第二页返回的全是首屏已有的评论（服务端高度重叠）
        coEvery { repository.getComments("mid", 2, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "seq-1") } returns
            CommentPage(firstPage, total = 100, nextCursor = "seq-2", hasMore = true)

        viewModel.load("mid")
        advanceUntilIdle()
        viewModel.loadMore("mid")
        advanceUntilIdle()

        val state = viewModel.uiState.value as CommentUiState.Success
        assertFalse(
            "整页重复但服务端仍有游标时，必须继续允许翻页",
            state.exhausted,
        )
    }

    @Test
    fun `服务端不再返回数据且无游标时判定到底`() = runTest(testDispatcher) {
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage((1..3).map { comment("c$it") }, total = 100, nextCursor = "seq-1", hasMore = true)
        coEvery { repository.getComments("mid", 2, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "seq-1") } returns
            CommentPage(emptyList(), total = 100, nextCursor = "", hasMore = false)

        viewModel.load("mid")
        advanceUntilIdle()
        viewModel.loadMore("mid")
        advanceUntilIdle()

        assertTrue((viewModel.uiState.value as CommentUiState.Success).exhausted)
    }

    /**
     * 折叠态预览回复的头像补齐。
     *
     * 服务端随主评论下发的 `SubCmListV1` 预览回复 Avatar 恒为空（实测 Avatar / IdentityPic /
     * PdStaticPic / VipIcon 全空），只有 GetReplyCommentList 才有真头像。所以 `load()` 完成后
     * 必须自动补拉一次，把真头像填进 `previewReplies`，否则折叠态只显示首字母圆圈。
     */
    @Test
    fun `加载完成后自动补拉预览回复头像`() = runTest(testDispatcher) {
        val previewNoAvatar = comment("r1").copy(avatarUrl = "")
        val parent = comment("p1").copy(replyCount = 1, previewReplies = listOf(previewNoAvatar))
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(listOf(parent), total = 1, nextCursor = "", hasMore = false)
        coEvery { repository.getReplies("mid", "p1", 1, CommentViewModel.PAGE_SIZE, "") } returns
            CommentPage(
                comments = listOf(comment("r1").copy(avatarUrl = "https://img/r1.jpg")),
                total = 1,
            )

        viewModel.load("mid")
        advanceUntilIdle()

        val state = viewModel.uiState.value as CommentUiState.Success
        val hydrated = state.comments.single().previewReplies.single()
        assertEquals("https://img/r1.jpg", hydrated.avatarUrl)
    }

    @Test
    fun `预览回复 id 对不上时按位置兜底补头像`() = runTest(testDispatcher) {
        // 预览回复的 CmId 与楼中楼接口返回的 CmId 未必同一个值，必须能按位置兜底
        val parent = comment("p1").copy(
            replyCount = 1,
            previewReplies = listOf(comment("preview-only-id").copy(avatarUrl = "")),
        )
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(listOf(parent), total = 1, nextCursor = "", hasMore = false)
        coEvery { repository.getReplies("mid", "p1", 1, CommentViewModel.PAGE_SIZE, "") } returns
            CommentPage(
                comments = listOf(comment("api-id").copy(avatarUrl = "https://img/real.jpg")),
                total = 1,
            )

        viewModel.load("mid")
        advanceUntilIdle()

        val state = viewModel.uiState.value as CommentUiState.Success
        assertEquals(
            "https://img/real.jpg",
            state.comments.single().previewReplies.single().avatarUrl,
        )
    }

    @Test
    fun `预览回复已有头像时不重复请求`() = runTest(testDispatcher) {
        val parent = comment("p1").copy(
            replyCount = 1,
            previewReplies = listOf(comment("r1").copy(avatarUrl = "https://img/existing.jpg")),
        )
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(listOf(parent), total = 1, nextCursor = "", hasMore = false)

        viewModel.load("mid")
        advanceUntilIdle()

        coVerify(exactly = 0) { repository.getReplies("mid", "p1", 1, CommentViewModel.PAGE_SIZE, "") }
    }

    @Test
    fun `回复成功后立刻插入楼中楼并抬升回复数`() = runTest(testDispatcher) {
        val parent = comment("p1").copy(replyCount = 1)
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(listOf(parent), total = 1, nextCursor = "", hasMore = false)
        coEvery { repository.getReplies("mid", "p1", 1, CommentViewModel.PAGE_SIZE, "") } returns
            CommentPage(listOf(comment("r1")), total = 1)
        coEvery {
            repository.replyToComment("mid", "r1", "我的回复", "小明")
        } returns Result.success(comment("mine").copy(content = "我的回复"))

        viewModel.load("mid")
        advanceUntilIdle()
        viewModel.loadReplies("mid", parent)
        advanceUntilIdle()
        viewModel.replyToComment(
            songmid = "mid",
            target = CommentReplyTarget(parentCommentId = "p1", targetCommentId = "r1", targetNickname = "小明"),
            content = "我的回复",
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value as CommentUiState.Success
        assertEquals("mine", state.replies["p1"]?.first()?.id)
        assertEquals(2, state.replies["p1"]?.size)
        assertNull(state.replyingTo)
        // 主评论的回复数同步 +1，UI 上的「展开 N 条回复」才会更新
        assertEquals(2, state.comments.single().replyCount)
    }

    @Test
    fun `发评触发 VerifyUrl 时进入安全校验态并在验证完成后自动重发`() = runTest(testDispatcher) {
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(listOf(comment("c1")), total = 1, nextCursor = "", hasMore = false)
        coEvery { repository.postComment("mid", "真实评论") } returnsMany listOf(
            Result.failure(CommentVerifyRequiredException("https://y.qq.com/verify")),
            Result.success(comment("real_cm_id").copy(content = "真实评论")),
        )

        viewModel.load("mid")
        advanceUntilIdle()
        viewModel.postComment("mid", "真实评论", authorNickname = "Ian", authorAvatarUrl = "https://img/me.jpg")
        advanceUntilIdle()

        val waiting = viewModel.uiState.value as CommentUiState.Success
        assertEquals("https://y.qq.com/verify", waiting.pendingVerifyUrl)
        assertEquals("未通过验证前绝不能把评论假装插进列表", 1, waiting.comments.size)

        viewModel.onVerifyDismissed(retryAfterVerify = true)
        advanceUntilIdle()

        val done = viewModel.uiState.value as CommentUiState.Success
        assertNull(done.pendingVerifyUrl)
        assertEquals(2, done.comments.size)
        assertEquals("real_cm_id", done.comments.first().id)
        assertEquals("Ian", done.comments.first().nickname)
        assertEquals("https://img/me.jpg", done.comments.first().avatarUrl)
    }

    @Test
    fun `回复目标是空内容时不发请求`() = runTest(testDispatcher) {
        val parent = comment("p1")
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(listOf(parent), total = 1, nextCursor = "", hasMore = false)

        viewModel.load("mid")
        advanceUntilIdle()
        viewModel.replyToComment(
            songmid = "mid",
            target = CommentReplyTarget("p1", "p1", "小明"),
            content = "   ",
        )
        advanceUntilIdle()

        coVerify(exactly = 0) { repository.replyToComment(any(), any(), any(), any()) }
    }

    @Test
    fun `回复失败会清掉进行中状态并可重试`() = runTest(testDispatcher) {
        val parent = comment("p1")
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(listOf(parent), total = 1, nextCursor = "", hasMore = false)
        coEvery { repository.replyToComment("mid", "p1", "内容", "小明") } returns
            Result.failure(IllegalStateException("登录已过期"))

        viewModel.load("mid")
        advanceUntilIdle()
        viewModel.replyToComment("mid", CommentReplyTarget("p1", "p1", "小明"), "内容")
        advanceUntilIdle()

        val state = viewModel.uiState.value as CommentUiState.Success
        assertNull("失败后必须解除 replyingTo，否则再点回复没反应", state.replyingTo)
        assertTrue(state.replies["p1"].isNullOrEmpty())
    }

    @Test
    fun `服务端明确没有更多时首屏即可判定到底`() = runTest(testDispatcher) {
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(comments = listOf(comment("c1")), total = 1, nextCursor = "", hasMore = false)

        viewModel.load("mid")
        advanceUntilIdle()

        assertTrue((viewModel.uiState.value as CommentUiState.Success).exhausted)
    }

    @Test
    fun `没有评论时判定为空并到底`() = runTest(testDispatcher) {
        coEvery { repository.getComments(any(), any(), any(), any(), any()) } returns CommentPage(emptyList(), 0)

        viewModel.load("mid")
        advanceUntilIdle()

        val state = viewModel.uiState.value as CommentUiState.Success
        assertTrue(state.comments.isEmpty())
        assertTrue(state.exhausted)
    }

    @Test
    fun `翻页按游标拼接并去重`() = runTest(testDispatcher) {
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(
                comments = listOf(comment("c1"), comment("c2")),
                total = 4,
                nextCursor = "seq-2",
                hasMore = true,
            )
        coEvery { repository.getComments("mid", 2, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "seq-2") } returns
            CommentPage(
                // c2 重复返回（服务端游标边界常见），必须去重
                comments = listOf(comment("c2"), comment("c3")),
                total = 4,
                nextCursor = "seq-3",
                hasMore = true,
            )

        viewModel.load("mid")
        advanceUntilIdle()
        viewModel.loadMore("mid")
        advanceUntilIdle()

        val state = viewModel.uiState.value as CommentUiState.Success
        assertEquals(listOf("c1", "c2", "c3"), state.comments.map { it.id })
        coVerify(exactly = 1) { repository.getComments("mid", 2, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "seq-2") }
    }

    @Test
    fun `游标不再前进时停止继续加载避免死循环`() = runTest(testDispatcher) {
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(listOf(comment("c1")), total = 100, nextCursor = "stuck", hasMore = true)
        coEvery { repository.getComments("mid", 2, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "stuck") } returns
            CommentPage(listOf(comment("c1")), total = 100, nextCursor = "stuck", hasMore = true)

        viewModel.load("mid")
        advanceUntilIdle()
        viewModel.loadMore("mid")
        advanceUntilIdle()

        assertTrue(
            "同一游标重复返回时必须结束，否则滚到底会无限打网络",
            (viewModel.uiState.value as CommentUiState.Success).exhausted,
        )
    }

    @Test
    fun `发评成功后切换至最新排序立刻显示本人评论，删除本人评论成功立即移除、失败自动回滚`() = runTest(testDispatcher) {
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(listOf(comment("c1")), total = 1, hasMore = false)
        coEvery { repository.postComment("mid", "刚发的评论") } returns
            Result.success(comment("mine_new").copy(content = "刚发的评论", isSelf = true))
        // 模拟 QQ 最新评论接口尚有延迟暂未返回 mine_new
        coEvery { repository.getComments("mid", 1, CommentViewModel.PAGE_SIZE, CommentSortType.LATEST, "") } returns
            CommentPage(listOf(comment("c_old")), total = 1, hasMore = false)
        coEvery { repository.deleteComment("mid", "mine_new") } returnsMany listOf(
            Result.failure(IllegalStateException("删除失败")),
            Result.success(Unit),
        )

        viewModel.load("mid", CommentSortType.RECOMMEND)
        advanceUntilIdle()
        viewModel.postComment("mid", "刚发的评论", authorNickname = "Ian")
        advanceUntilIdle()

        viewModel.setSortType("mid", CommentSortType.LATEST)
        advanceUntilIdle()

        val latest = viewModel.uiState.value as CommentUiState.Success
        assertEquals(listOf("mine_new", "c_old"), latest.comments.map { it.id })
        assertTrue(latest.comments.first().isSelf)

        // 删除失败自动回滚保留
        viewModel.deleteComment("mid", latest.comments.first(), parentCommentId = null)
        advanceUntilIdle()
        val rolledBack = viewModel.uiState.value as CommentUiState.Success
        assertTrue(rolledBack.comments.any { it.id == "mine_new" })

        // 删除成功立即移除
        viewModel.deleteComment("mid", rolledBack.comments.first(), parentCommentId = null)
        advanceUntilIdle()
        val deleted = viewModel.uiState.value as CommentUiState.Success
        assertFalse(deleted.comments.any { it.id == "mine_new" })
    }

    @Test
    fun `切歌时取消在途预览回复头像补拉避免串台污染新歌评论`() = runTest(testDispatcher) {
        val gate = kotlinx.coroutines.CompletableDeferred<CommentPage>()
        val songAParent = comment("pA").copy(
            replyCount = 1,
            previewReplies = listOf(comment("rA").copy(avatarUrl = "")),
        )
        val songBParent = comment("pB").copy(
            replyCount = 1,
            previewReplies = listOf(comment("rB").copy(avatarUrl = "https://img/songB.jpg")),
        )
        coEvery { repository.getComments("songA", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(listOf(songAParent), total = 1, hasMore = false)
        coEvery { repository.getReplies("songA", "pA", 1, CommentViewModel.PAGE_SIZE, "") } coAnswers { gate.await() }
        coEvery { repository.getComments("songB", 1, CommentViewModel.PAGE_SIZE, CommentSortType.RECOMMEND, "") } returns
            CommentPage(listOf(songBParent), total = 1, hasMore = false)

        viewModel.load("songA")
        testScheduler.runCurrent()

        // 在 songA 预览头像补拉挂起期间切到 songB
        viewModel.load("songB")
        gate.complete(CommentPage(listOf(comment("rA").copy(avatarUrl = "https://img/songA.jpg")), total = 1))
        advanceUntilIdle()

        val state = viewModel.uiState.value as CommentUiState.Success
        assertEquals(listOf("pB"), state.comments.map { it.id })
        assertEquals("https://img/songB.jpg", state.comments.single().previewReplies.single().avatarUrl)
    }
}
