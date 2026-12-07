package com.ianmusica.android.domain

import androidx.compose.runtime.Immutable

/**
 * 单条歌曲评论，对齐 QQ 音乐 CommentRead 返回结构。
 *
 * 支持二级结构：顶层评论带 [replyCount]（服务端声明的回复总数）与 [previewReplies]
 * （服务端随主评论下发的少量「楼中楼」摘要），点开后再用 [CommentRepository.getReplies] 拉全量。
 */
@Immutable
data class Comment(
    val id: String,
    val nickname: String,
    val avatarUrl: String,
    val content: String,
    /** Unix 秒 */
    val timeSeconds: Long,
    val likedCount: Int,
    val isLiked: Boolean = false,
    val location: String = "",
    /** 服务端声明的回复总数（0 = 没有回复）。 */
    val replyCount: Int = 0,
    /** 服务端随主评论下发的回复摘要（通常 1~3 条），用于列表内直接预览。 */
    val previewReplies: List<Comment> = emptyList(),
    /** 该评论回复的是谁（楼中楼里显示「回复 @xxx」）。空 = 直接回复主评论。 */
    val replyToNickname: String = "",
    /** QQ 音乐表情贴图 URL（`EmoPic` 字段，例如评论区大表情）。 */
    val emojiPicUrl: String = "",
    /** 评论附带图片 URL（`Pic` 字段）。 */
    val imageUrl: String = "",
    /** 被回复原评论的摘要文本（`RepliedComments[0].Content`）。 */
    val repliedContent: String = "",
    /** 是否为当前登录用户本人发表的评论（`IsSelf == 1` 或本次发送成功）。 */
    val isSelf: Boolean = false,
) {
    /** 是否有楼中楼可以展开。（服务端总数或本地预览任一非空都算） */
    val hasReplies: Boolean get() = replyCount > 0 || previewReplies.isNotEmpty()
}

/** QQ 音乐发表评论/回复触发服务端安全校验（`VerifyUrl`）时抛出，UI 层可弹窗完成验证后自动重发。 */
class CommentVerifyRequiredException(
    val verifyUrl: String,
    message: String = "需要完成安全验证后才能发表评论",
) : IllegalStateException(message)

/** 一页评论（支持基于 `SeqNo` 的游标分页与精确 `hasMore`）。 */
@Immutable
data class CommentPage(
    val comments: List<Comment>,
    val total: Int,
    val nextCursor: String = "",
    val hasMore: Boolean = false,
)

/** 评论排序方式（对应 QQ 音乐 CommentRead 推荐 / 最热 / 最新）。 */
enum class CommentSortType {
    RECOMMEND,
    HOT,
    LATEST,
}

/**
 * 歌曲评论数据源（支持按排序方式游标分页读取、点赞、发表评论、读取/发表楼中楼回复）。
 */
interface CommentRepository {
    val isLoggedIn: Boolean get() = false

    suspend fun getComments(
        songmid: String,
        page: Int = 1,
        num: Int = 20,
        sortType: CommentSortType = CommentSortType.RECOMMEND,
        cursor: String = "",
    ): CommentPage

    suspend fun likeComment(songmid: String, commentId: String, like: Boolean): Result<Boolean> =
        Result.failure(UnsupportedOperationException("当前评论源不支持点赞"))

    suspend fun postComment(
        songmid: String,
        content: String,
        replyToCommentId: String = "",
    ): Result<Comment> = Result.failure(UnsupportedOperationException("当前评论源不支持发表评论"))

    /**
     * 拉取某条主评论下的全部回复（楼中楼）。
     *
     * @param parentCommentId 主评论的 `CmId`
     * @param page 从 1 开始
     */
    suspend fun getReplies(
        songmid: String,
        parentCommentId: String,
        page: Int = 1,
        num: Int = 20,
        cursor: String = "",
    ): CommentPage = CommentPage(emptyList(), 0)

    /** 回复某条评论（写入 `RepliedCmId`，落到对应主评论的楼中楼里）。 */
    suspend fun replyToComment(
        songmid: String,
        parentCommentId: String,
        content: String,
        replyToNickname: String = "",
    ): Result<Comment> = Result.failure(UnsupportedOperationException("当前评论源不支持回复"))

    /** 删除本人发表的评论或回复（`CommentWriteServer.DelComment`）。 */
    suspend fun deleteComment(
        songmid: String,
        commentId: String,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("当前评论源不支持删除"))
}
