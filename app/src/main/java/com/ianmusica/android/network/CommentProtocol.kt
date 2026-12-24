package com.ianmusica.android.network

import android.util.Log
import com.ianmusica.android.domain.Comment
import com.ianmusica.android.domain.CommentBizType
import com.ianmusica.android.domain.CommentPage
import com.ianmusica.android.domain.CommentRepository
import com.ianmusica.android.domain.CommentSortType
import com.ianmusica.android.domain.CommentVerifyRequiredException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 歌曲评论协议（全面升级至 `u.y.qq.com/cgi-bin/musics.fcg` `ag-1` + `zzc` 签名通道）：
 * - 读取：推荐（首屏 `GetRecCommentList` 精选 20 条，第 2 页起自动无缝去重续拉 `GetHotCommentList` → `GetNewCommentList`，彻底突破 Web 推荐口 20 条上限）、最热（`GetHotCommentList`）、最新（`GetNewCommentList`）；
 * - 楼中楼：`music.globalComment.CommentRead.GetReplyCommentList`（`RootCmId` + `LastCommentSeqNo`/`LastRankScore` 游标）；
 * - 点赞 / 取消点赞：`GlobalComment.GlobalCommentWriteServer.UpdateHotComment`（校验 `code == 0 && subcode == 0`）；
 * - 发表评论 / 回复：`music.globalComment.CommentWriteServer.AddComment`（严格校验 `code == 0 && SubCode == 0 && AddedCmId` 非空，命中 `VerifyUrl` 抛出 [CommentVerifyRequiredException] 供 UI 弹窗验证后重发）。
 */
@Singleton
class CommentProtocol @Inject constructor(
    private val transport: HttpTransport,
    private val jsonParser: QQMusicJsonParser
) : CommentRepository {

    companion object {
        private const val TAG = "CommentProtocol"

        /**
         * 单页评论条数上限。
         *
         * QQ `music.globalComment.CommentRead` 的 `PageSize` 实测**超过 20 会被服务端整页拒答**
         * （返回空 `Comments`），因此锁死在 20，靠懒加载持续翻页拉全评论。
         */
        private const val MAX_PAGE_SIZE = 20

        /** 旧版 H5 兜底接口的单页硬上限。 */
        private const val MAX_H5_PAGE_SIZE = 25

        private const val CURSOR_REC_PREFIX = "rec:"
        private const val CURSOR_HOT_PREFIX = "hot:"
        private const val CURSOR_NEW_PREFIX = "new:"
    }

    private val fastClient: OkHttpClient by lazy {
        transport.okHttpClient.newBuilder()
            .connectTimeout(3500, TimeUnit.MILLISECONDS)
            .readTimeout(4500, TimeUnit.MILLISECONDS)
            .build()
    }

    override val isLoggedIn: Boolean
        get() = jsonParser.isLoggedIn()

    override suspend fun getComments(
        songmid: String,
        page: Int,
        num: Int,
        sortType: CommentSortType,
        cursor: String,
        bizType: CommentBizType,
    ): CommentPage = withContext(Dispatchers.IO) {
        if (songmid.isEmpty()) return@withContext CommentPage(emptyList(), 0)
        try {
            val numericId = resolveNumericBizId(songmid, bizType)
            if (numericId == null) {
                Log.w(TAG, "无法获取评论数字 ID: $songmid (bizType=$bizType)")
                return@withContext CommentPage(emptyList(), 0)
            }
            val safeNum = num.coerceIn(1, MAX_PAGE_SIZE)
            val safePage = page.coerceAtLeast(1)
            val effectiveSort = if (bizType != CommentBizType.SONG && sortType == CommentSortType.MOMENTS) {
                CommentSortType.RECOMMEND
            } else {
                sortType
            }

            // 推荐排序特殊处理：QQ Web GetRecCommentList 实测仅提供首屏精选 20 条，第 2 页会原地重复返回；
            // 因此第 1 页取真实 GetRecCommentList，第 2 页起自动无缝衔接 GetHotCommentList → GetNewCommentList，
            // 让「推荐」既保留官方精选首屏，又能像最热/最新一样无限翻页加载全部评论。
            if (effectiveSort == CommentSortType.MOMENTS) {
                return@withContext fetchMomentComments(numericId, safeNum, cursor)
            } else if (effectiveSort == CommentSortType.RECOMMEND) {
                val recPage = fetchRecommendWithContinuation(numericId, safePage, safeNum, cursor, bizType)
                if (recPage.comments.isNotEmpty() || recPage.total > 0) {
                    return@withContext recPage
                }
            } else {
                val musicuPage = fetchMusicuComments(numericId, safePage, safeNum, effectiveSort, cursor, bizType)
                if (musicuPage.comments.isNotEmpty() || musicuPage.total > 0) {
                    return@withContext musicuPage
                }
            }

            if (safePage > 1) return@withContext CommentPage(emptyList(), 0, hasMore = false)

            // 最终兜底：旧版 H5 接口（短超时避免 c.y.qq.com 阻塞）
            val h5PageSize = safeNum.coerceIn(1, MAX_H5_PAGE_SIZE)
            val url = "https://c.y.qq.com/base/fcgi-bin/fcg_global_comment_h5.fcg" +
                "?biztype=${bizType.value}&topid=$numericId&cmd=8&pagenum=$safePage&pagesize=$h5PageSize&reqtype=2"
            val raw = getFast(url)
            if (raw.isNotBlank()) CommentJson.parseComments(JSONObject(raw))
            else CommentPage(emptyList(), 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "getComments 失败: $songmid ($sortType, $bizType)", e)
            CommentPage(emptyList(), 0)
        }
    }

    private suspend fun fetchRecommendWithContinuation(
        numericId: String,
        safePage: Int,
        safeNum: Int,
        cursor: String,
        bizType: CommentBizType,
    ): CommentPage {
        if (safePage == 1) {
            val firstRec = fetchMusicuComments(numericId, 1, safeNum, CommentSortType.RECOMMEND, "", bizType)
            if (firstRec.comments.isNotEmpty()) {
                return firstRec.copy(
                    nextCursor = if (firstRec.nextCursor.isNotEmpty()) "$CURSOR_REC_PREFIX${firstRec.nextCursor}" else "${CURSOR_REC_PREFIX}",
                )
            }
            val fallbackHot = fetchMusicuComments(numericId, 1, safeNum, CommentSortType.HOT, "", bizType)
            if (fallbackHot.comments.isNotEmpty() || fallbackHot.total > 0) {
                return fallbackHot.copy(
                    nextCursor = encodeContinuationCursor(CURSOR_HOT_PREFIX, 2, fallbackHot.nextCursor),
                )
            }
            return firstRec
        }

        // 第 2 页起按游标阶段无缝接力：rec:seq -> hot:page:seq -> new:page:seq
        return when {
            cursor.startsWith(CURSOR_NEW_PREFIX) -> {
                val (newPageNum, newSeq) = decodeContinuationCursor(cursor, CURSOR_NEW_PREFIX, safePage)
                val next = fetchMusicuComments(numericId, newPageNum, safeNum, CommentSortType.LATEST, newSeq, bizType)
                next.copy(
                    nextCursor = encodeContinuationCursor(CURSOR_NEW_PREFIX, newPageNum + 1, next.nextCursor),
                )
            }

            cursor.startsWith(CURSOR_HOT_PREFIX) -> {
                val (hotPageNum, hotSeq) = decodeContinuationCursor(cursor, CURSOR_HOT_PREFIX, safePage)
                val nextHot = fetchMusicuComments(numericId, hotPageNum, safeNum, CommentSortType.HOT, hotSeq, bizType)
                if (nextHot.comments.isNotEmpty()) {
                    nextHot.copy(
                        nextCursor = encodeContinuationCursor(CURSOR_HOT_PREFIX, hotPageNum + 1, nextHot.nextCursor),
                    )
                } else {
                    // 热评翻完后自动切入最新评论，确保拿到全部评论
                    val nextNew = fetchMusicuComments(numericId, 1, safeNum, CommentSortType.LATEST, "", bizType)
                    nextNew.copy(
                        nextCursor = encodeContinuationCursor(CURSOR_NEW_PREFIX, 2, nextNew.nextCursor),
                    )
                }
            }

            else -> {
                val recSeq = cursor.removePrefix(CURSOR_REC_PREFIX)
                // 优先从 rec 首屏尾游标衔接热评第 2 页（实测 20 条中 19 条为全新高赞评论）
                val hotFromRec = fetchMusicuComments(numericId, 2, safeNum, CommentSortType.HOT, recSeq, bizType)
                if (hotFromRec.comments.isNotEmpty()) {
                    hotFromRec.copy(
                        nextCursor = encodeContinuationCursor(CURSOR_HOT_PREFIX, 3, hotFromRec.nextCursor),
                    )
                } else {
                    val hotFresh = fetchMusicuComments(numericId, 1, safeNum, CommentSortType.HOT, "", bizType)
                    if (hotFresh.comments.isNotEmpty()) {
                        hotFresh.copy(
                            nextCursor = encodeContinuationCursor(CURSOR_HOT_PREFIX, 2, hotFresh.nextCursor),
                        )
                    } else {
                        val newFresh = fetchMusicuComments(numericId, 1, safeNum, CommentSortType.LATEST, "", bizType)
                        newFresh.copy(
                            nextCursor = encodeContinuationCursor(CURSOR_NEW_PREFIX, 2, newFresh.nextCursor),
                        )
                    }
                }
            }
        }
    }

    private fun encodeContinuationCursor(prefix: String, nextPage: Int, seq: String): String =
        "$prefix$nextPage:$seq"

    private fun decodeContinuationCursor(cursor: String, prefix: String, fallbackPage: Int): Pair<Int, String> {
        val body = cursor.removePrefix(prefix)
        val sep = body.indexOf(':')
        if (sep <= 0) return fallbackPage to body
        val pageNum = body.substring(0, sep).toIntOrNull()?.coerceAtLeast(1) ?: fallbackPage
        val seq = body.substring(sep + 1)
        return pageNum to seq
    }

    override suspend fun likeComment(
        songmid: String,
        commentId: String,
        like: Boolean,
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) {
            return@withContext Result.failure(IllegalStateException("请先登录 QQ 音乐账号后再点赞"))
        }
        if (commentId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("评论 ID 无效"))
        }
        try {
            val uin = jsonParser.extractUin()
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildWebSocialCommJson())
                put("social", JSONObject().apply {
                    put("module", "GlobalComment.GlobalCommentWriteServer")
                    put("method", "UpdateHotComment")
                    put("param", JSONObject().apply {
                        put("comment_id", commentId)
                        put("type", if (like) 3 else 4)
                        put("uin", uin)
                    })
                })
            }
            val root = transport.postSignedMusicu(
                payload = payload,
                client = transport.okHttpClient,
                allowPlainFallback = false,
            )
            val req = root.optJSONObject("social")
            val code = req?.optInt("code", -1) ?: -1
            val data = req?.optJSONObject("data")
            val dataCode = data?.optInt("code", 0) ?: 0
            val dataSubCode = data?.optInt("subcode", 0) ?: 0
            if (code == 0 && dataCode == 0 && dataSubCode == 0) {
                Result.success(like)
            } else {
                val effectiveCode = if (code != 0) code else if (dataCode != 0) dataCode else dataSubCode
                val msg = when (effectiveCode) {
                    1000, 10018, 301 -> "登录已过期，请重新登录 QQ 音乐"
                    else -> "点赞失败 (错误码 $effectiveCode)"
                }
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "likeComment failed: $commentId", e)
            Result.failure(IllegalStateException("网络异常，点赞失败"))
        }
    }

    override suspend fun postComment(
        songmid: String,
        content: String,
        replyToCommentId: String,
        bizType: CommentBizType,
    ): Result<Comment> = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) {
            return@withContext Result.failure(IllegalStateException("请先登录 QQ 音乐账号后再发表评论"))
        }
        val trimmed = content.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("评论内容不能为空"))
        }
        try {
            val numericId = resolveNumericBizId(songmid, bizType)
                ?: return@withContext Result.failure(IllegalStateException("未找到评论目标 ID"))
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildWebSocialCommJson())
                put("social", JSONObject().apply {
                    put("module", "music.globalComment.CommentWriteServer")
                    put("method", "AddComment")
                    put("param", JSONObject().apply {
                        put("BizType", bizType.value)
                        put("BizId", numericId)
                        put("Content", trimmed)
                        if (replyToCommentId.isNotBlank()) {
                            put("RepliedCmId", replyToCommentId)
                        }
                    })
                })
            }
            val root = transport.postSignedMusicu(
                payload = payload,
                client = transport.okHttpClient,
                allowPlainFallback = false,
            )
            parseAddCommentResult(root, trimmed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "postComment failed: $songmid", e)
            Result.failure(IllegalStateException("网络异常，评论发送失败"))
        }
    }

    /**
     * 严格校验 `music.globalComment.CommentWriteServer.AddComment` 真实响应：
     * - 仅当 `social.code == 0`、`data.SubCode == 0` 且返回有效 `AddedCmId`（或 `CmId`/`CommentId`）才视为真正发出；
     * - 命中 `data.VerifyUrl` 时返回 [CommentVerifyRequiredException] 触发应用内安全校验窗；
     * - 杜绝任何「服务端静默拒收但本地伪造成功」的现象。
     */
    internal fun parseAddCommentResult(root: JSONObject, content: String): Result<Comment> {
        val req = root.optJSONObject("social")
        val code = req?.optInt("code", -1) ?: -1
        val data = req?.optJSONObject("data")

        val verifyUrl = data?.optString("VerifyUrl", "")
            ?.ifEmpty { data.optString("verifyUrl", "") }
            .orEmpty()
            .trim()
        if (verifyUrl.isNotEmpty()) {
            return Result.failure(
                CommentVerifyRequiredException(
                    verifyUrl = CommentJson.normalizeMediaUrl(verifyUrl),
                    message = "QQ 音乐需要完成安全验证，验证通过后将自动发送",
                )
            )
        }

        val subCode = when {
            data == null -> -1
            data.has("SubCode") -> data.optInt("SubCode", -1)
            data.has("subcode") -> data.optInt("subcode", -1)
            else -> 0
        }
        val addedId = data?.optString("AddedCmId", "")
            ?.ifEmpty { data.optString("CmId", "") }
            ?.ifEmpty { data.optString("CommentId", "") }
            .orEmpty()
            .trim()

        if (code == 0 && subCode == 0 && addedId.isNotEmpty()) {
            return Result.success(
                Comment(
                    id = addedId,
                    nickname = "我",
                    avatarUrl = "",
                    content = content,
                    timeSeconds = System.currentTimeMillis() / 1000L,
                    likedCount = 0,
                    isLiked = false,
                    isSelf = true,
                )
            )
        }

        val errMsg = data?.optString("Msg", "")
            ?.ifEmpty { data.optString("msg", "") }
            .orEmpty()
            .trim()
        val effectiveCode = if (code != 0) code else subCode
        Log.w(TAG, "AddComment rejected: code=$code, subCode=$subCode, addedId='$addedId', msg='$errMsg'")
        val friendly = when {
            effectiveCode in setOf(1000, 10018, 301, 2000) -> "登录状态已失效，请重新登录 QQ 音乐"
            errMsg.isNotBlank() -> errMsg
            code == 0 && subCode == 0 && addedId.isEmpty() -> "服务端未确认该评论发布，请检查登录状态后重试"
            else -> "发表评论失败 (错误码 $effectiveCode)"
        }
        return Result.failure(IllegalStateException(friendly))
    }

    override suspend fun getReplies(
        songmid: String,
        parentCommentId: String,
        page: Int,
        num: Int,
        cursor: String,
        bizType: CommentBizType,
    ): CommentPage = withContext(Dispatchers.IO) {
        if (parentCommentId.isBlank()) return@withContext CommentPage(emptyList(), 0)
        val safeNum = num.coerceIn(1, MAX_PAGE_SIZE)
        val safePage = page.coerceAtLeast(1)
        val cursorParts = cursor.split('|', limit = 2)
        val seqCursor = cursorParts.getOrNull(0).orEmpty()
        val rankScoreCursor = cursorParts.getOrNull(1).orEmpty()
        try {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildWebSocialCommJson())
                put("social", JSONObject().apply {
                    put("module", "music.globalComment.CommentRead")
                    put("method", "GetReplyCommentList")
                    put("param", JSONObject().apply {
                        put("RootCmId", parentCommentId)
                        put("LastCommentSeqNo", seqCursor)
                        put("LastRankScore", rankScoreCursor)
                        put("PageSize", safeNum)
                        put("PageNum", (safePage - 1).coerceAtLeast(0))
                        put("RankType", 0)
                        put("PicEnable", 1)
                    })
                })
            }
            val root = transport.postSignedMusicu(payload)
            val parsed = CommentJson.parseMusicuReplies(root, "social")
            if (parsed.comments.isNotEmpty() || parsed.total > 0) return@withContext parsed

            if (safePage > 1) return@withContext CommentPage(emptyList(), 0, hasMore = false)

            // 兜底：旧版 H5 楼中楼接口
            val numericId = resolveNumericBizId(songmid, bizType).orEmpty()
            val url = "https://c.y.qq.com/base/fcgi-bin/fcg_global_comment_h5.fcg" +
                "?biztype=${bizType.value}&topid=$numericId&cmd=9&pagenum=$safePage&pagesize=${safeNum.coerceIn(1, MAX_H5_PAGE_SIZE)}" +
                "&reqtype=2&commentid=$parentCommentId"
            val raw = getFast(url)
            if (raw.isNotBlank()) CommentJson.parseComments(JSONObject(raw))
            else CommentPage(emptyList(), 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "getReplies failed: $parentCommentId", e)
            CommentPage(emptyList(), 0)
        }
    }

    override suspend fun replyToComment(
        songmid: String,
        parentCommentId: String,
        content: String,
        replyToNickname: String,
        bizType: CommentBizType,
    ): Result<Comment> = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) {
            return@withContext Result.failure(IllegalStateException("请先登录 QQ 音乐账号后再回复"))
        }
        if (parentCommentId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("回复目标无效"))
        }
        val trimmed = content.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("回复内容不能为空"))
        }
        val posted = postComment(
            songmid = songmid,
            content = trimmed,
            replyToCommentId = parentCommentId,
            bizType = bizType,
        )
        posted.map { created ->
            created.copy(replyToNickname = replyToNickname, isSelf = true)
        }
    }

    override suspend fun deleteComment(
        songmid: String,
        commentId: String,
        bizType: CommentBizType,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!jsonParser.isLoggedIn()) {
            return@withContext Result.failure(IllegalStateException("请先登录 QQ 音乐账号"))
        }
        if (commentId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("评论 ID 无效"))
        }
        try {
            val numericId = resolveNumericBizId(songmid, bizType)
                ?: return@withContext Result.failure(IllegalStateException("未找到评论目标 ID"))
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildWebSocialCommJson())
                put("social", JSONObject().apply {
                    put("module", "music.globalComment.CommentWriteServer")
                    put("method", "DelComment")
                    put("param", JSONObject().apply {
                        put("BizType", bizType.value)
                        put("BizId", numericId)
                        put("CmId", commentId)
                    })
                })
            }
            val root = transport.postSignedMusicu(
                payload = payload,
                client = transport.okHttpClient,
                allowPlainFallback = false,
            )
            parseDeleteCommentResult(root)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "deleteComment failed: $commentId", e)
            Result.failure(IllegalStateException("网络异常，删除评论失败"))
        }
    }

    internal fun parseDeleteCommentResult(root: JSONObject): Result<Unit> {
        val req = root.optJSONObject("social")
        val code = req?.optInt("code", -1) ?: -1
        val data = req?.optJSONObject("data")
        val subCode = when {
            data == null -> if (code == 0) 0 else -1
            data.has("SubCode") -> data.optInt("SubCode", 0)
            data.has("subcode") -> data.optInt("subcode", 0)
            else -> 0
        }
        return if (code == 0 && subCode == 0) {
            Result.success(Unit)
        } else {
            val errMsg = data?.optString("Msg", "")
                ?.ifEmpty { data.optString("msg", "") }
                .orEmpty()
                .trim()
            val effectiveCode = if (code != 0) code else subCode
            val friendly = when {
                effectiveCode in setOf(1000, 10018, 301, 2000) -> "登录状态已失效，请重新登录 QQ 音乐"
                errMsg.isNotBlank() -> errMsg
                else -> "删除评论失败 (错误码 $effectiveCode)"
            }
            Result.failure(IllegalStateException(friendly))
        }
    }

    private suspend fun fetchMomentComments(
        numericId: String,
        safeNum: Int,
        cursor: String,
    ): CommentPage {
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildWebSocialCommJson())
            put("moment", JSONObject().apply {
                put("module", "music.globalComment.SongTsComment")
                put("method", "GetSongTsCmList")
                put("param", JSONObject().apply {
                    put("LastPos", cursor)
                    put("HashTagID", "")
                    put("SeekTs", -1)
                    put("Size", safeNum)
                    put("BizType", 1)
                    put("BizId", numericId)
                })
            })
        }
        val root = transport.postSignedMusicu(payload)
        return CommentJson.parseMomentComments(root, "moment")
    }

    override suspend fun getCommentCount(songmid: String): String = withContext(Dispatchers.IO) {
        if (songmid.isBlank() || com.ianmusica.android.domain.LocalTrackIds.isLocalTrackId(songmid)) {
            return@withContext ""
        }
        try {
            val numericId = resolveNumericSongId(songmid) ?: return@withContext ""
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildCommJson(ct = 24, cv = 4747474))
                put("cmCount", JSONObject().apply {
                    put("module", "music.globalComment.CommentCountSrv")
                    put("method", "GetCmCount")
                    put("param", JSONObject().apply {
                        put("request", JSONObject().apply {
                            put("biz_id", numericId)
                            put("biz_type", 1)
                            put("biz_sub_type", 2)
                        })
                    })
                })
            }
            val root = transport.postSignedMusicu(payload)
            CommentJson.parseCommentCount(root, "cmCount")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "getCommentCount 失败: $songmid: ${e.message}")
            ""
        }
    }

    internal fun buildMusicuCommentParam(
        bizType: CommentBizType,
        numericId: String,
        page: Int,
        num: Int,
        sortType: CommentSortType,
        cursor: String,
    ): JSONObject {
        val pageIndex = (page - 1).coerceAtLeast(0)
        return JSONObject().apply {
            put("BizType", bizType.value)
            put("BizId", numericId)
            put("PicEnable", 1)
            put("PageSize", num)
            put("PageNum", pageIndex)
            put("LastCommentSeqNo", cursor)
            when (sortType) {
                CommentSortType.RECOMMEND -> {
                    put("Flag", 1)
                    put("CmListUIVer", 1)
                    put("AudioEnable", 1)
                }
                CommentSortType.HOT -> {
                    put("HotType", 1)
                    put("WithAirborne", 0)
                }
                CommentSortType.LATEST -> {
                    put("FromCommentId", "")
                    put("WithHot", 0)
                    put("SelfSee", 1)
                }
                CommentSortType.MOMENTS -> {
                    put("Flag", 1)
                    put("CmListUIVer", 1)
                    put("AudioEnable", 1)
                }
            }
        }
    }

    private suspend fun fetchMusicuComments(
        numericId: String,
        page: Int,
        num: Int,
        sortType: CommentSortType,
        cursor: String,
        bizType: CommentBizType = CommentBizType.SONG,
    ): CommentPage {
        val method = when (sortType) {
            CommentSortType.RECOMMEND -> "GetRecCommentList"
            CommentSortType.HOT -> "GetHotCommentList"
            CommentSortType.LATEST -> "GetNewCommentList"
            CommentSortType.MOMENTS -> "GetRecCommentList"
        }
        val param = buildMusicuCommentParam(bizType, numericId, page, num, sortType, cursor)
        val payload = JSONObject().apply {
            put("comm", jsonParser.buildWebSocialCommJson())
            put("social", JSONObject().apply {
                put("module", "music.globalComment.CommentRead")
                put("method", method)
                put("param", param)
            })
            // 推荐/最热首屏有时不返回总评数，同包附带 GetNewCommentList(PageSize=1) 取精确总条数
            if (page == 1 && sortType != CommentSortType.LATEST) {
                put("total_probe", JSONObject().apply {
                    put("module", "music.globalComment.CommentRead")
                    put("method", "GetNewCommentList")
                    put("param", JSONObject().apply {
                        put("BizType", bizType.value)
                        put("BizId", numericId)
                        put("FromCommentId", "")
                        put("WithHot", 0)
                        put("PicEnable", 0)
                        put("PageSize", 1)
                        put("PageNum", 0)
                        put("LastCommentSeqNo", "")
                    })
                })
            }
        }
        val root = transport.postSignedMusicu(payload)
        val parsed = CommentJson.parseMusicuComments(root, "social")
        val probedTotal = if (page == 1 && sortType != CommentSortType.LATEST) {
            CommentJson.parseMusicuComments(root, "total_probe").total
        } else 0
        val resolvedTotal = maxOf(parsed.total, probedTotal)
        return parsed.copy(total = resolvedTotal)
    }

    internal suspend fun resolveNumericBizId(bizId: String, bizType: CommentBizType): String? {
        if (bizType == CommentBizType.SONG) return resolveNumericSongId(bizId)
        val trimmed = bizId.trim()
        return trimmed.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
    }

    private suspend fun resolveNumericSongId(songmid: String): String? {
        jsonParser.getCachedSongId(songmid)?.let { return it.toString() }
        runCatching {
            val payload = JSONObject().apply {
                put("comm", jsonParser.buildWebSocialCommJson())
                put("req_1", JSONObject().apply {
                    put("module", "music.pf_song_detail_svr")
                    put("method", "get_song_detail_yqq")
                    put("param", JSONObject().apply { put("song_mid", songmid) })
                })
            }
            val root = transport.postSignedMusicu(payload)
            val trackInfo = root.optJSONObject("req_1")
                ?.optJSONObject("data")
                ?.optJSONObject("track_info")
            val id = trackInfo?.optInt("id", 0) ?: 0
            val type = trackInfo?.optInt("type", 0)
            if (id > 0) {
                jsonParser.cacheSongId(songmid, id, type)
                return id.toString()
            }
        }
        return try {
            val url = "https://c.y.qq.com/v8/fcg-bin/fcg_play_single_song.fcg" +
                "?songmid=$songmid&platform=yqq&format=json"
            val raw = getFast(url)
            if (raw.isBlank()) return null
            val id = CommentJson.parseNumericSongId(JSONObject(raw))
            id?.toIntOrNull()?.let { jsonParser.cacheSongId(songmid, it) }
            id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "转换数字歌曲 ID 失败（忽略）: $songmid", e)
            null
        }
    }

    private fun getFast(url: String): String {
        val request = okhttp3.Request.Builder().url(url).build()
        fastClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return ""
            return response.body?.string().orEmpty()
        }
    }
}
