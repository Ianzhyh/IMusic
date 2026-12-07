package com.ianmusica.android.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ianmusica.android.domain.Comment
import com.ianmusica.android.domain.CommentRepository
import com.ianmusica.android.domain.CommentSortType
import com.ianmusica.android.domain.CommentVerifyRequiredException
import com.ianmusica.android.ui.components.AppToastManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface CommentUiState {
    data object Loading : CommentUiState
    data class Success(
        val comments: List<Comment>,
        val total: Int,
        val loadingMore: Boolean = false,
        val exhausted: Boolean = false,
        val isPosting: Boolean = false,
        /** 已展开楼中楼的回复（主评论 CmId → 回复列表）。 */
        val replies: Map<String, List<Comment>> = emptyMap(),
        /** 正在加载回复的主评论 CmId 集合。 */
        val loadingReplies: Set<String> = emptySet(),
        /** 还有下一页回复的主评论 CmId 集合。 */
        val repliesHasMore: Set<String> = emptySet(),
        /** 回复失败的提示（主评论 CmId → 错误文案）。 */
        val replyErrors: Map<String, String> = emptyMap(),
        /** 正在提交回复的主评论 CmId（null = 没有进行中的回复提交）。 */
        val replyingTo: String? = null,
        /** QQ 音乐安全验证弹窗 URL（命中 `VerifyUrl` 时由 UI 弹窗完成后自动重发）。 */
        val pendingVerifyUrl: String? = null,
    ) : CommentUiState

    data class Error(val message: String) : CommentUiState
}

/** 回复目标：主评论 + 具体被回复评论 + 被回复者昵称与原评论摘要。 */
data class CommentReplyTarget(
    val parentCommentId: String,
    val targetCommentId: String,
    val targetNickname: String,
    val targetContentPreview: String = "",
)

private data class PendingCommentAction(
    val songmid: String,
    val content: String,
    val target: CommentReplyTarget?,
    val authorNickname: String,
    val authorAvatarUrl: String,
    val onPosted: () -> Unit,
)

/**
 * 歌曲评论 ViewModel：支持推荐 / 最热 / 最新三档排序、分页加载、乐观点赞/取消点赞、楼中楼展开与翻页、
 * 真实云端发表评论/回复以及 `VerifyUrl` 安全验证后自动重发。
 */
@HiltViewModel
class CommentViewModel @Inject constructor(
    private val repository: CommentRepository
) : ViewModel() {

    companion object {
        /**
         * 单页条数。
         *
         * **不能调大**：QQ `CommentRead` 的 `PageSize > 20` 会被服务端整页拒答（返回空列表），
         * 要「拿到全部评论」靠的是列表懒加载持续翻页，20 条/页既能稳定拿到数据，首屏也更快。
         */
        const val PAGE_SIZE = 20
    }

    private val _uiState = MutableStateFlow<CommentUiState>(CommentUiState.Loading)
    val uiState: StateFlow<CommentUiState> = _uiState.asStateFlow()

    private val _sortType = MutableStateFlow(CommentSortType.RECOMMEND)
    val sortType: StateFlow<CommentSortType> = _sortType.asStateFlow()

    val isLoggedIn: Boolean
        get() = repository.isLoggedIn

    private var loadJob: Job? = null
    private var page = 1
    private var nextCursor = ""
    private val replyPages = mutableMapOf<String, Int>()
    private val replyCursors = mutableMapOf<String, String>()
    private var pendingAction: PendingCommentAction? = null
    /** 本会话刚发送成功的主评论（按 songmid 暂存），切换「最新」时立即合并置顶，避免 QQ 最新口延迟看不见。 */
    private val recentlyPostedBySong = mutableMapOf<String, MutableList<Comment>>()
    /** 本会话刚发送成功的楼中楼回复（按 parentCmId 暂存），展开回复时自动合并去重。 */
    private val recentlyRepliedByParent = mutableMapOf<String, MutableList<Comment>>()
    private val deletedCommentIds = mutableSetOf<String>()

    fun load(songmid: String, sort: CommentSortType = _sortType.value) {
        loadJob?.cancel()
        page = 1
        nextCursor = ""
        replyPages.clear()
        replyCursors.clear()
        pendingAction = null
        _sortType.value = sort
        if (songmid.isEmpty()) {
            _uiState.value = CommentUiState.Error("")
            return
        }
        loadJob = viewModelScope.launch {
            _uiState.value = CommentUiState.Loading
            val result = repository.getComments(
                songmid = songmid,
                page = 1,
                num = PAGE_SIZE,
                sortType = sort,
                cursor = "",
            )
            nextCursor = result.nextCursor
            val baseComments = result.comments
                .filterNot { it.id.isNotEmpty() && it.id in deletedCommentIds }
                .map { parent ->
                    parent.copy(
                        previewReplies = parent.previewReplies.filterNot { it.id.isNotEmpty() && it.id in deletedCommentIds },
                    )
                }
            val mergedComments = if (sort == CommentSortType.LATEST) {
                val recent = recentlyPostedBySong[songmid].orEmpty()
                    .filterNot { it.id.isNotEmpty() && it.id in deletedCommentIds }
                (recent + baseComments).distinctBy {
                    it.id.ifEmpty { "${it.nickname}_${it.timeSeconds}_${it.content}" }
                }
            } else {
                baseComments
            }
            val resolvedTotal = maxOf(result.total, mergedComments.size)
            _uiState.value = CommentUiState.Success(
                comments = mergedComments,
                total = resolvedTotal,
                exhausted = isLastPage(
                    receivedThisPage = result.comments.size,
                    accumulated = mergedComments.size,
                    total = resolvedTotal,
                ),
            )
        }
    }

    fun setSortType(songmid: String, next: CommentSortType) {
        if (_sortType.value == next && _uiState.value is CommentUiState.Success) return
        load(songmid, sort = next)
    }

    fun loadMore(songmid: String) {
        val current = _uiState.value as? CommentUiState.Success ?: return
        if (current.loadingMore || current.exhausted) return
        val activeSort = _sortType.value
        val requestCursor = nextCursor
        loadJob = viewModelScope.launch {
            _uiState.value = current.copy(loadingMore = true)
            val nextPage = page + 1
            val result = repository.getComments(
                songmid = songmid,
                page = nextPage,
                num = PAGE_SIZE,
                sortType = activeSort,
                cursor = requestCursor,
            )
            val latest = _uiState.value as? CommentUiState.Success ?: return@launch
            if (_sortType.value != activeSort) return@launch
            val merged = (latest.comments + result.comments).distinctBy {
                it.id.ifEmpty { "${it.nickname}_${it.timeSeconds}_${it.content}" }
            }
            val addedCount = merged.size - latest.comments.size
            val cursorStuck = result.nextCursor.isNotEmpty() && result.nextCursor == requestCursor
            val resolvedTotal = maxOf(latest.total, result.total)
            page = nextPage
            if (result.nextCursor.isNotEmpty()) nextCursor = result.nextCursor
            _uiState.value = latest.copy(
                comments = merged,
                total = resolvedTotal,
                loadingMore = false,
                exhausted = isLastPage(
                    receivedThisPage = result.comments.size,
                    accumulated = merged.size,
                    total = resolvedTotal,
                ) || addedCount == 0 || cursorStuck,
            )
        }
    }

    private fun isLastPage(
        receivedThisPage: Int,
        accumulated: Int,
        total: Int,
    ): Boolean {
        if (receivedThisPage <= 0) return true
        if (total > 0) return accumulated >= total
        return receivedThisPage < PAGE_SIZE
    }

    fun toggleLike(songmid: String, target: Comment, parentCommentId: String? = null) {
        val current = _uiState.value as? CommentUiState.Success ?: return
        val nextLiked = !target.isLiked
        val delta = if (nextLiked) 1 else -1

        fun Comment.withToggledLike(): Comment =
            if (id == target.id && id.isNotEmpty()) {
                copy(isLiked = nextLiked, likedCount = (likedCount + delta).coerceAtLeast(0))
            } else this

        _uiState.value = if (parentCommentId == null) {
            current.copy(comments = current.comments.map { it.withToggledLike() })
        } else {
            val updatedReplies = current.replies[parentCommentId]?.map { it.withToggledLike() }
            if (updatedReplies != null) {
                current.copy(replies = current.replies + (parentCommentId to updatedReplies))
            } else {
                current.copy(
                    comments = current.comments.map { parent ->
                        if (parent.id == parentCommentId) {
                            parent.copy(previewReplies = parent.previewReplies.map { it.withToggledLike() })
                        } else parent
                    }
                )
            }
        }

        viewModelScope.launch {
            val result = repository.likeComment(songmid, target.id, nextLiked)
            result.onFailure { err ->
                val latest = _uiState.value as? CommentUiState.Success ?: return@onFailure
                _uiState.value = if (parentCommentId == null) {
                    latest.copy(
                        comments = latest.comments.map { item ->
                            if (item.id == target.id && item.id.isNotEmpty()) target else item
                        }
                    )
                } else {
                    val existingReplies = latest.replies[parentCommentId]
                    if (existingReplies != null) {
                        latest.copy(
                            replies = latest.replies + (parentCommentId to existingReplies.map { item ->
                                if (item.id == target.id && item.id.isNotEmpty()) target else item
                            })
                        )
                    } else {
                        latest.copy(
                            comments = latest.comments.map { parent ->
                                if (parent.id == parentCommentId) {
                                    parent.copy(
                                        previewReplies = parent.previewReplies.map { item ->
                                            if (item.id == target.id && item.id.isNotEmpty()) target else item
                                        }
                                    )
                                } else parent
                            }
                        )
                    }
                }
                AppToastManager.show(err.message ?: "点赞失败")
            }
        }
    }

    fun postComment(
        songmid: String,
        content: String,
        authorNickname: String = "",
        authorAvatarUrl: String = "",
        onPosted: () -> Unit = {},
    ) {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return
        val current = _uiState.value as? CommentUiState.Success ?: CommentUiState.Success(emptyList(), 0)
        if (current.isPosting) return

        viewModelScope.launch {
            _uiState.value = current.copy(isPosting = true, pendingVerifyUrl = null)
            val result = repository.postComment(songmid, trimmed)
            val latest = _uiState.value as? CommentUiState.Success ?: current
            result.onSuccess { created ->
                val enriched = created.copy(
                    nickname = authorNickname.ifBlank { created.nickname },
                    avatarUrl = authorAvatarUrl.ifBlank { created.avatarUrl },
                    isSelf = true,
                )
                recentlyPostedBySong.getOrPut(songmid) { mutableListOf() }.add(0, enriched)
                pendingAction = null
                _uiState.value = latest.copy(
                    comments = listOf(enriched) + latest.comments.filterNot { it.id == enriched.id && enriched.id.isNotEmpty() },
                    total = latest.total + 1,
                    isPosting = false,
                    pendingVerifyUrl = null,
                )
                AppToastManager.show("评论已发送")
                onPosted()
            }.onFailure { err ->
                if (err is CommentVerifyRequiredException) {
                    pendingAction = PendingCommentAction(
                        songmid = songmid,
                        content = trimmed,
                        target = null,
                        authorNickname = authorNickname,
                        authorAvatarUrl = authorAvatarUrl,
                        onPosted = onPosted,
                    )
                    _uiState.value = latest.copy(
                        isPosting = false,
                        pendingVerifyUrl = err.verifyUrl,
                    )
                } else {
                    _uiState.value = latest.copy(isPosting = false, pendingVerifyUrl = null)
                    AppToastManager.show(err.message ?: "发送失败")
                }
            }
        }
    }

    // ---------------------------------------------------------------- 楼中楼回复

    /** 展开 / 收起某条主评论的回复。已加载过则只切换展开态，不重复打网络。 */
    fun toggleReplies(songmid: String, parent: Comment) {
        val current = _uiState.value as? CommentUiState.Success ?: return
        if (current.replies.containsKey(parent.id)) {
            _uiState.value = current.copy(
                replies = current.replies - parent.id,
                repliesHasMore = current.repliesHasMore - parent.id,
            )
            return
        }
        loadReplies(songmid, parent)
    }

    /** 拉取某条主评论下的回复首页。 */
    fun loadReplies(songmid: String, parent: Comment) {
        val current = _uiState.value as? CommentUiState.Success ?: return
        if (parent.id.isBlank()) return
        if (parent.id in current.loadingReplies) return
        _uiState.value = current.copy(
            loadingReplies = current.loadingReplies + parent.id,
            replyErrors = current.replyErrors - parent.id,
        )
        viewModelScope.launch {
            val result = repository.getReplies(
                songmid = songmid,
                parentCommentId = parent.id,
                page = 1,
                num = PAGE_SIZE,
                cursor = "",
            )
            val latest = _uiState.value as? CommentUiState.Success ?: return@launch
            val pendingLocalReplies = recentlyRepliedByParent[parent.id].orEmpty()
                .filterNot { it.id.isNotEmpty() && it.id in deletedCommentIds }
            val fetched = result.comments.ifEmpty { parent.previewReplies }
                .filterNot { it.id.isNotEmpty() && it.id in deletedCommentIds }
            val loaded = (pendingLocalReplies + fetched).distinctBy {
                it.id.ifEmpty { "${it.nickname}_${it.timeSeconds}_${it.content}" }
            }
            replyPages[parent.id] = 1
            replyCursors[parent.id] = result.nextCursor
            val hasMore = result.hasMore && result.nextCursor.isNotEmpty()
            _uiState.value = latest.copy(
                replies = latest.replies + (parent.id to loaded),
                loadingReplies = latest.loadingReplies - parent.id,
                repliesHasMore = if (hasMore) latest.repliesHasMore + parent.id else latest.repliesHasMore - parent.id,
                replyErrors = if (loaded.isEmpty() && result.total == 0) {
                    latest.replyErrors + (parent.id to "暂时没有回复")
                } else {
                    latest.replyErrors - parent.id
                },
            )
        }
    }

    /** 加载某条主评论的下一页楼中楼回复。 */
    fun loadMoreReplies(songmid: String, parent: Comment) {
        val current = _uiState.value as? CommentUiState.Success ?: return
        if (parent.id.isBlank() || parent.id in current.loadingReplies) return
        if (parent.id !in current.repliesHasMore) return
        val nextPage = (replyPages[parent.id] ?: 1) + 1
        val cursor = replyCursors[parent.id].orEmpty()
        _uiState.value = current.copy(loadingReplies = current.loadingReplies + parent.id)
        viewModelScope.launch {
            val result = repository.getReplies(
                songmid = songmid,
                parentCommentId = parent.id,
                page = nextPage,
                num = PAGE_SIZE,
                cursor = cursor,
            )
            val latest = _uiState.value as? CommentUiState.Success ?: return@launch
            val existing = latest.replies[parent.id].orEmpty()
            val merged = (existing + result.comments).distinctBy {
                it.id.ifEmpty { "${it.nickname}_${it.timeSeconds}_${it.content}" }
            }
            val added = merged.size - existing.size
            val cursorStuck = result.nextCursor.isNotEmpty() && result.nextCursor == cursor
            replyPages[parent.id] = nextPage
            if (result.nextCursor.isNotEmpty()) replyCursors[parent.id] = result.nextCursor
            val hasMore = result.hasMore && added > 0 && !cursorStuck && result.nextCursor.isNotEmpty()
            _uiState.value = latest.copy(
                replies = latest.replies + (parent.id to merged),
                loadingReplies = latest.loadingReplies - parent.id,
                repliesHasMore = if (hasMore) latest.repliesHasMore + parent.id else latest.repliesHasMore - parent.id,
            )
        }
    }

    /**
     * 回复某条评论（写入 `RepliedCmId`）：
     * 成功后立刻把新回复插到对应楼中楼顶部（附带当前用户真实昵称与头像），并同步抬升主评论的 `replyCount`。
     */
    fun replyToComment(
        songmid: String,
        target: CommentReplyTarget,
        content: String,
        authorNickname: String = "",
        authorAvatarUrl: String = "",
        onPosted: () -> Unit = {},
    ) {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return
        val current = _uiState.value as? CommentUiState.Success ?: return
        if (current.replyingTo != null) return

        val repliedCmId = target.targetCommentId.ifBlank { target.parentCommentId }

        viewModelScope.launch {
            _uiState.value = current.copy(replyingTo = target.parentCommentId, pendingVerifyUrl = null)
            val result = repository.replyToComment(
                songmid = songmid,
                parentCommentId = repliedCmId,
                content = trimmed,
                replyToNickname = target.targetNickname,
            )
            val latest = _uiState.value as? CommentUiState.Success ?: current
            result.onSuccess { created ->
                val enriched = created.copy(
                    nickname = authorNickname.ifBlank { created.nickname },
                    avatarUrl = authorAvatarUrl.ifBlank { created.avatarUrl },
                    replyToNickname = if (target.targetCommentId != target.parentCommentId) {
                        target.targetNickname
                    } else {
                        ""
                    },
                    isSelf = true,
                )
                recentlyRepliedByParent.getOrPut(target.parentCommentId) { mutableListOf() }.add(0, enriched)
                pendingAction = null
                val hasExpandedThread = latest.replies.containsKey(target.parentCommentId)
                val existing = latest.replies[target.parentCommentId].orEmpty()
                val nextReplies = if (hasExpandedThread) {
                    latest.replies + (target.parentCommentId to (listOf(enriched) + existing))
                } else {
                    latest.replies
                }
                _uiState.value = latest.copy(
                    replies = nextReplies,
                    comments = latest.comments.map { item ->
                        if (item.id == target.parentCommentId) {
                            item.copy(
                                replyCount = item.replyCount + 1,
                                previewReplies = if (hasExpandedThread) item.previewReplies else listOf(enriched) + item.previewReplies,
                            )
                        } else {
                            item
                        }
                    },
                    total = latest.total,
                    replyingTo = null,
                    pendingVerifyUrl = null,
                )
                AppToastManager.show("回复已发送")
                onPosted()
            }.onFailure { err ->
                if (err is CommentVerifyRequiredException) {
                    pendingAction = PendingCommentAction(
                        songmid = songmid,
                        content = trimmed,
                        target = target,
                        authorNickname = authorNickname,
                        authorAvatarUrl = authorAvatarUrl,
                        onPosted = onPosted,
                    )
                    _uiState.value = latest.copy(
                        replyingTo = null,
                        pendingVerifyUrl = err.verifyUrl,
                    )
                } else {
                    _uiState.value = latest.copy(replyingTo = null, pendingVerifyUrl = null)
                    AppToastManager.show(err.message ?: "回复失败")
                }
            }
        }
    }

    /** 删除自己发表的评论或回复（乐观移除，服务端失败自动回滚）。 */
    fun deleteComment(songmid: String, target: Comment, parentCommentId: String? = null) {
        val current = _uiState.value as? CommentUiState.Success ?: return
        if (target.id.isBlank()) return
        deletedCommentIds += target.id
        recentlyPostedBySong[songmid]?.removeAll { it.id == target.id }
        recentlyRepliedByParent[parentCommentId]?.removeAll { it.id == target.id }

        _uiState.value = if (parentCommentId == null) {
            current.copy(
                comments = current.comments.filterNot { it.id == target.id },
                total = (current.total - 1).coerceAtLeast(0),
            )
        } else {
            val nextReplies = current.replies[parentCommentId]?.let { list ->
                current.replies + (parentCommentId to list.filterNot { it.id == target.id })
            } ?: current.replies
            current.copy(
                replies = nextReplies,
                comments = current.comments.map { item ->
                    if (item.id == parentCommentId) {
                        item.copy(
                            replyCount = (item.replyCount - 1).coerceAtLeast(0),
                            previewReplies = item.previewReplies.filterNot { it.id == target.id },
                        )
                    } else item
                },
            )
        }

        viewModelScope.launch {
            repository.deleteComment(songmid, target.id).onSuccess {
                AppToastManager.show("评论已删除")
            }.onFailure { err ->
                deletedCommentIds -= target.id
                _uiState.value = current
                AppToastManager.show(err.message ?: "删除失败")
            }
        }
    }

    /** 关闭安全校验弹窗；若用户完成了滑块校验，自动重发刚才被拦截的评论/回复。 */
    fun onVerifyDismissed(retryAfterVerify: Boolean) {
        val current = _uiState.value as? CommentUiState.Success
        if (current != null) {
            _uiState.value = current.copy(pendingVerifyUrl = null)
        }
        val action = pendingAction
        pendingAction = null
        if (retryAfterVerify && action != null) {
            if (action.target == null) {
                postComment(
                    songmid = action.songmid,
                    content = action.content,
                    authorNickname = action.authorNickname,
                    authorAvatarUrl = action.authorAvatarUrl,
                    onPosted = action.onPosted,
                )
            } else {
                replyToComment(
                    songmid = action.songmid,
                    target = action.target,
                    content = action.content,
                    authorNickname = action.authorNickname,
                    authorAvatarUrl = action.authorAvatarUrl,
                    onPosted = action.onPosted,
                )
            }
        }
    }
}
