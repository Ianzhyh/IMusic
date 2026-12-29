package com.ianmusica.android.ui.main

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ianmusica.android.domain.Comment
import com.ianmusica.android.domain.CommentBizType
import com.ianmusica.android.domain.CommentRepository
import com.ianmusica.android.domain.CommentSortType
import com.ianmusica.android.domain.CommentVerifyRequiredException
import com.ianmusica.android.ui.components.AppToastManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
sealed interface CommentUiState {
    data object Loading : CommentUiState
    @Immutable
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
        /**
         * 已收起但保留缓存的楼中楼（主评论 CmId）。
         *
         * 与 `replies` 配合表达「有数据但收起」的状态：收起不再删除 `replies` 里的数据，
         * 再次展开无需重新请求。
         */
        val collapsedReplyIds: Set<String> = emptySet(),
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
@Immutable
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
    private var avatarHydrationJob: Job? = null
    private var activeSongmid: String = ""
    private var activeBizType: CommentBizType = CommentBizType.SONG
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
    /** 已补拉过预览回复头像的评论 id，避免重复请求。 */
    private val hydratedPreviewIds = mutableSetOf<String>()

    fun load(
        songmid: String,
        sort: CommentSortType = _sortType.value,
        bizType: CommentBizType = CommentBizType.SONG,
    ) {
        loadJob?.cancel()
        avatarHydrationJob?.cancel()
        activeSongmid = songmid
        activeBizType = bizType
        page = 1
        nextCursor = ""
        replyPages.clear()
        replyCursors.clear()
        // 换歌 / 换排序要重新补拉预览头像，否则去重集合会让新评论永远拿不到头像
        hydratedPreviewIds.clear()
        pendingAction = null
        val effectiveSort = if (bizType != CommentBizType.SONG && sort == CommentSortType.MOMENTS) {
            CommentSortType.RECOMMEND
        } else {
            sort
        }
        _sortType.value = effectiveSort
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
                sortType = effectiveSort,
                cursor = "",
                bizType = bizType,
            )
            nextCursor = result.nextCursor
            val baseComments = result.comments
                .filterNot { it.id.isNotEmpty() && it.id in deletedCommentIds }
                .map { parent ->
                    parent.copy(
                        previewReplies = parent.previewReplies.filterNot { it.id.isNotEmpty() && it.id in deletedCommentIds },
                    )
                }
            val mergedComments = if (effectiveSort == CommentSortType.LATEST) {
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
            hydratePreviewReplyAvatars(songmid, effectiveSort, mergedComments)
        }
    }

    /**
     * 为缺头像的评论补齐头像。
     *
     * 实测两类数据会缺头像：
     * 1. 折叠态预览回复（`SubComments` / `SubCmListV1`）——首屏推荐流带真 `Avatar`，
     *    但翻页接口返回精简结构（24 个字段 vs 69 个），`Avatar` 为空串；
     * 2. 翻页后的主评论同理。
     *
     * 楼中楼接口（`GetReplyCommentList`）返回的是完整结构，带真头像。所以这里对有回复、
     * 且预览回复缺头像的主评论补拉一次，把真头像填进去。
     */
    private fun hydratePreviewReplyAvatars(
        songmid: String,
        sortAtStart: CommentSortType,
        comments: List<Comment>,
    ) {
        val targets = comments.filter { parent ->
            parent.id.isNotBlank() &&
                parent.previewReplies.isNotEmpty() &&
                parent.previewReplies.any { it.avatarUrl.isBlank() } &&
                parent.id !in hydratedPreviewIds
        }
        if (targets.isEmpty()) return
        targets.forEach { parent -> hydratedPreviewIds += parent.id }
        avatarHydrationJob?.cancel()
        avatarHydrationJob = viewModelScope.launch {
            val songAtStart = songmid
            // 批量并发/顺序拉齐头像后仅做一次 O(C) 状态合并，避免旧版循环内 T 次整表拷贝与 T 次 UI 重组
            val hydratedByParent = HashMap<String, List<Comment>>(targets.size)
            for (parent in targets) {
                if (activeSongmid != songAtStart || _sortType.value != sortAtStart) return@launch
                val result = try {
                    repository.getReplies(
                        songmid = songAtStart,
                        parentCommentId = parent.id,
                        page = 1,
                        num = PAGE_SIZE,
                        cursor = "",
                        bizType = activeBizType,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    continue
                }
                if (result.comments.isNotEmpty()) {
                    hydratedByParent[parent.id] = result.comments
                }
            }
            if (hydratedByParent.isEmpty()) return@launch
            if (activeSongmid != songAtStart || _sortType.value != sortAtStart) return@launch
            val latest = _uiState.value as? CommentUiState.Success ?: return@launch
            var anyChanged = false
            val updatedComments = latest.comments.map { item ->
                val fetched = hydratedByParent[item.id] ?: return@map item
                val byId = fetched.associateBy { it.id }
                var rowChanged = false
                val nextPreviews = item.previewReplies.mapIndexed { idx, preview ->
                    val real = byId[preview.id] ?: fetched.getOrNull(idx)
                    if (real != null && preview.avatarUrl.isBlank() && real.avatarUrl.isNotBlank()) {
                        rowChanged = true
                        preview.copy(avatarUrl = real.avatarUrl)
                    } else {
                        preview
                    }
                }
                if (rowChanged) {
                    anyChanged = true
                    item.copy(previewReplies = nextPreviews)
                } else {
                    item
                }
            }
            if (anyChanged) {
                _uiState.value = latest.copy(comments = updatedComments)
            }
        }
    }

    fun setSortType(songmid: String, next: CommentSortType) {
        if (_sortType.value == next && _uiState.value is CommentUiState.Success) return
        load(songmid, sort = next, bizType = activeBizType)
    }

    fun loadMore(songmid: String) {
        val current = _uiState.value as? CommentUiState.Success ?: return
        if (current.loadingMore || current.exhausted) return
        val activeSort = _sortType.value
        val requestCursor = nextCursor
        val bizType = activeBizType
        loadJob = viewModelScope.launch {
            _uiState.value = current.copy(loadingMore = true)
            val nextPage = page + 1
            val result = repository.getComments(
                songmid = songmid,
                page = nextPage,
                num = PAGE_SIZE,
                sortType = activeSort,
                cursor = requestCursor,
                bizType = bizType,
            )
            val latest = _uiState.value as? CommentUiState.Success ?: return@launch
            if (_sortType.value != activeSort) return@launch
            val existingKeys = HashSet<String>(latest.comments.size * 2)
            for (c in latest.comments) {
                existingKeys.add(c.id.ifEmpty { "${c.nickname}_${c.timeSeconds}_${c.content}" })
            }
            val newUnique = ArrayList<Comment>(result.comments.size)
            for (c in result.comments) {
                val key = c.id.ifEmpty { "${c.nickname}_${c.timeSeconds}_${c.content}" }
                if (existingKeys.add(key)) newUnique.add(c)
            }
            val merged = if (newUnique.isEmpty()) latest.comments else latest.comments + newUnique
            val addedCount = newUnique.size
            val cursorStuck = result.nextCursor.isNotEmpty() && result.nextCursor == requestCursor
            val resolvedTotal = maxOf(latest.total, result.total)
            // 本页全是重复（addedCount == 0）不等于「没有更多了」：
            // 推荐流首屏（GetRecCommentList）已包含大量热评，接着翻 GetHotCommentList 时
            // 整页都可能是已存在的评论。旧实现把它当结束条件，于是「只有前几个评论能出来」。
            // 正确判据：服务端明确无更多数据（receivedThisPage <= 0）或游标卡住不动。
            val pageHasData = result.comments.isNotEmpty()
            val noMoreData = !pageHasData && result.nextCursor.isEmpty()
            page = nextPage
            if (result.nextCursor.isNotEmpty()) nextCursor = result.nextCursor
            _uiState.value = latest.copy(
                comments = merged,
                total = resolvedTotal,
                loadingMore = false,
                exhausted = noMoreData || cursorStuck ||
                    isLastPage(
                        receivedThisPage = result.comments.size,
                        accumulated = merged.size,
                        total = resolvedTotal,
                    ),
            )
            // 翻页接口返回的是精简结构：预览回复只有 24 个字段且 Avatar 为空串
            // （首屏推荐流有 69 个字段且带真头像）。所以翻页后同样要补拉一次。
            hydratePreviewReplyAvatars(songmid, activeSort, merged)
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
            val result = repository.postComment(songmid, trimmed, bizType = activeBizType)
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

    /**
     * 展开 / 收起某条主评论的回复。
     *
     * 收起只切换「是否可见」，**不丢弃已加载的回复**——再次展开直接复用缓存，
     * 不再重复打网络（旧实现用 `replies - parent.id` 删除数据，导致每次展开都重新请求）。
     * 可见性由 `collapsedReplyIds` 表达。
     */
    fun toggleReplies(songmid: String, parent: Comment) {
        val current = _uiState.value as? CommentUiState.Success ?: return
        if (parent.id in current.collapsedReplyIds) {
            // 已加载过 → 直接展开
            _uiState.value = current.copy(collapsedReplyIds = current.collapsedReplyIds - parent.id)
            return
        }
        if (current.replies.containsKey(parent.id)) {
            // 有缓存但当前是展开的 → 收起（保留数据）
            _uiState.value = current.copy(collapsedReplyIds = current.collapsedReplyIds + parent.id)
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
                bizType = activeBizType,
            )
            val latest = _uiState.value as? CommentUiState.Success ?: return@launch
            val pendingLocalReplies = recentlyRepliedByParent[parent.id].orEmpty()
                .filterNot { it.id.isNotEmpty() && it.id in deletedCommentIds }
            // 楼中楼接口返回空时才退回预览回复兜底。
            // 注意：预览回复在翻页场景是精简结构（无头像），只作为「至少有内容可看」的最后手段。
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
                // 首次加载成功即视为「展开」：从收起集合移除
                collapsedReplyIds = latest.collapsedReplyIds - parent.id,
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
                bizType = activeBizType,
            )
            val latest = _uiState.value as? CommentUiState.Success ?: return@launch
            val existing = latest.replies[parent.id].orEmpty()
            val seenReplyKeys = HashSet<String>(existing.size * 2)
            for (r in existing) {
                seenReplyKeys.add(r.id.ifEmpty { "${r.nickname}_${r.timeSeconds}_${r.content}" })
            }
            val freshReplies = ArrayList<Comment>(result.comments.size)
            for (r in result.comments) {
                val k = r.id.ifEmpty { "${r.nickname}_${r.timeSeconds}_${r.content}" }
                if (seenReplyKeys.add(k)) freshReplies.add(r)
            }
            val merged = if (freshReplies.isEmpty()) existing else existing + freshReplies
            val added = freshReplies.size
            val cursorStuck = result.nextCursor.isNotEmpty() && result.nextCursor == cursor
            replyPages[parent.id] = nextPage
            if (result.nextCursor.isNotEmpty()) replyCursors[parent.id] = result.nextCursor
            // 与主评论翻页同理：`added == 0`（整页重复）不代表到底。
            // 只有服务端明确不再返回数据、或游标卡住不动，才算没有更多回复。
            val noMoreData = result.comments.isEmpty() && result.nextCursor.isEmpty()
            val hasMore = !noMoreData && !cursorStuck && result.nextCursor.isNotEmpty()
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
                bizType = activeBizType,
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
                // 新回复同时进入「已展开的楼中楼」和「折叠态预览」，两处都立刻可见：
                // 只更新 replies 的话，收起后预览里看不到刚发的这条（要重新拉接口才出现）。
                val existing = latest.replies[target.parentCommentId].orEmpty()
                val nextReplies = latest.replies + (target.parentCommentId to (listOf(enriched) + existing))
                _uiState.value = latest.copy(
                    replies = nextReplies,
                    comments = latest.comments.map { item ->
                        if (item.id == target.parentCommentId) {
                            item.copy(
                                replyCount = item.replyCount + 1,
                                previewReplies = listOf(enriched) +
                                    item.previewReplies.filterNot { it.id == enriched.id },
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
            repository.deleteComment(songmid, target.id, bizType = activeBizType).onSuccess {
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
