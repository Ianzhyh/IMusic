package com.ianmusica.android.network

import com.ianmusica.android.domain.Comment
import com.ianmusica.android.domain.CommentPage
import org.json.JSONArray
import org.json.JSONObject

/**
 * 评论报文的纯解析（只吃 [JSONObject]，便于用固定报文单测）。
 *
 * 兼容旧版 H5 `comment` 字段以及新版 `music.globalComment.CommentRead`
 * （`GetRecCommentList` / `GetHotCommentList` / `GetNewCommentList` / `GetReplyCommentList`）：
 * - 还原 QQ 评论中常见的字面 `\n` / `\r\n` 换行转义与过滤 `\uFFFC` 占位符；
 * - 完整提取多字段用户头像、楼中楼 `RepliedComments`、表情贴图 `EmoPic` 与配图 `Pic`；
 * - 绝不因纯表情贴图评论 `Content` 为空而整条丢弃。
 */
internal object CommentJson {

    /** 规范化评论正文：将字面转义 `\\n` / `\\r\\n` 与 `\r\n` 统一还原为真实换行，清除 `\uFFFC`。 */
    internal fun normalizeCommentText(raw: String): String {
        if (raw.isEmpty()) return ""
        return raw
            .replace("\\r\\n", "\n")
            .replace("\\n", "\n")
            .replace("\\r", "\n")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace("\uFFFC", "")
            .trim()
    }

    internal fun normalizeMediaUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://") -> "https://${trimmed.removePrefix("http://")}"
            else -> trimmed
        }
    }

    private fun extractAvatarUrl(c: JSONObject): String {
        val direct = c.optString("Avatar", "")
            .ifEmpty { c.optString("AvatarUrl", "") }
            .ifEmpty { c.optString("HeadUrl", "") }
            .ifEmpty { c.optString("avatarurl", "") }
            .ifEmpty { c.optString("EncAvatar", "") }
            .ifEmpty { c.optString("ReplyAvatar", "") }
            .ifEmpty { c.optString("UserAvatar", "") }
            .ifEmpty { c.optString("HeadImgUrl", "") }
            .ifEmpty { c.optString("Photo", "") }
            .ifEmpty { c.optJSONObject("UserInfo")?.optString("Avatar", "").orEmpty() }
            .ifEmpty { c.optJSONObject("UserInfo")?.optString("AvatarUrl", "").orEmpty() }
            .ifEmpty { c.optJSONObject("User")?.optString("Avatar", "").orEmpty() }
            .ifEmpty { c.optJSONObject("User")?.optString("AvatarUrl", "").orEmpty() }
            .ifEmpty { c.optJSONObject("UserInfo")?.optString("HeadUrl", "").orEmpty() }
        return normalizeMediaUrl(direct)
    }

    private fun extractPicUrl(c: JSONObject): String {
        val raw = c.opt("Pic")
        val candidate = when (raw) {
            is String -> raw.split(',').firstOrNull { it.trim().startsWith("http") || it.trim().startsWith("//") }.orEmpty()
            is JSONArray -> {
                var found = ""
                for (i in 0 until raw.length()) {
                    val item = raw.opt(i)
                    val url = when (item) {
                        is String -> item
                        is JSONObject -> item.optString("Url", "").ifEmpty { item.optString("PicUrl", "") }
                        else -> ""
                    }
                    if (url.isNotBlank()) {
                        found = url
                        break
                    }
                }
                found
            }
            else -> ""
        }
        return normalizeMediaUrl(candidate)
    }

    fun parseComments(json: JSONObject): CommentPage {
        val commentObj = json.optJSONObject("comment")
        val total = commentObj?.optInt("commenttotal", 0) ?: 0
        val list = commentObj?.optJSONArray("commentlist") ?: return CommentPage(emptyList(), total)

        val out = mutableListOf<Comment>()
        for (i in 0 until list.length()) {
            val c = list.optJSONObject(i) ?: continue
            val content = normalizeCommentText(
                c.optString("rootcommentcontent").ifEmpty { c.optString("content") }
            )
            if (content.isEmpty()) continue
            out.add(
                Comment(
                    id = c.optString("commentid"),
                    nickname = c.optString("nick").ifEmpty { c.optString("nickname") },
                    avatarUrl = normalizeMediaUrl(c.optString("avatarurl")),
                    content = content,
                    timeSeconds = c.optLong("time", 0L),
                    likedCount = c.optInt("praisenum", 0),
                    isLiked = c.optInt("ispraise", 0) == 1,
                )
            )
        }
        return CommentPage(out, total, hasMore = out.isNotEmpty() && out.size < total)
    }

    /** 解析新版 `music.globalComment.CommentRead`（推荐 / 最热 / 最新）报文并提取下一页 `SeqNo` 游标。 */
    fun parseMusicuComments(json: JSONObject, reqKey: String = "req_1"): CommentPage {
        val data = json.optJSONObject(reqKey)?.optJSONObject("data")
            ?: return CommentPage(emptyList(), 0)
        val commentList = data.optJSONObject("CommentList")
            ?: data.optJSONObject("CommentList2")
            ?: data.optJSONObject("RecCommentList")
            ?: data.optJSONObject("HotCommentList")
            ?: return CommentPage(emptyList(), 0)
        val total = maxOf(
            commentList.optInt("Total", 0),
            data.optInt("TotalCmNum", 0),
            data.optInt("CommentTotal", 0),
            data.optInt("Total", 0),
            data.optJSONObject("CommentList")?.optInt("Total", 0) ?: 0,
            data.optJSONObject("CommentList2")?.optInt("Total", 0) ?: 0,
        )
        val arr = commentList.optJSONArray("Comments") ?: return CommentPage(emptyList(), total)
        val out = mutableListOf<Comment>()
        var lastSeqNo = ""
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val seq = c.optString("SeqNo", "").trim()
            if (seq.isNotEmpty()) lastSeqNo = seq
            parseMusicuCommentObject(c)?.let(out::add)
        }
        val explicitHasMore = when (val hm = commentList.opt("HasMore")) {
            is Boolean -> hm
            is Number -> hm.toInt() != 0
            null -> null
            else -> null
        }
        val hasMore = when {
            out.isEmpty() -> false
            explicitHasMore != null -> explicitHasMore && lastSeqNo.isNotEmpty()
            else -> lastSeqNo.isNotEmpty()
        }
        return CommentPage(
            comments = out,
            total = total,
            nextCursor = lastSeqNo,
            hasMore = hasMore,
        )
    }

    /**
     * 解析单条 `CommentRead` 评论对象（顶层评论与楼中楼回复共用同一结构）。
     *
     * 回复与媒体字段：
     * - `ReplyCnt` / `RepliesNum` / `SubCommentNum`：该评论下的回复总数；
     * - `Replies` / `SubComments` / `PreviewReplies` / `SubCmListV1`：服务端随主评论下发的回复摘要；
     * - `RepliedComments[0]` / `RepliedNick` / `ReplyNick`：楼中楼里被回复者昵称与原句摘要；
     * - `EmoPic` / `Pic`：QQ 评论表情贴图与配图 URL。
     */
    fun parseMusicuCommentObject(c: JSONObject): Comment? {
        val content = normalizeCommentText(c.optString("Content"))
        val emoPicUrl = normalizeMediaUrl(c.optString("EmoPic", ""))
        val imageUrl = extractPicUrl(c)
        if (content.isEmpty() && emoPicUrl.isEmpty() && imageUrl.isEmpty()) return null

        val cmId = c.optString("CmId").ifEmpty { c.optString("CommentId") }

        // 注意：**必须取第一个非空数组**，不能用 `?:` 链。
        // 实测主评论同时带 `SubComments`（空数组）与 `SubCmListV1`（真正的预览回复），
        // `?:` 会因 `SubComments` 非 null 而短路，导致预览回复永远是空列表 ——
        // 表现就是折叠态既没有头像、也看不到回复摘要。
        val previewArr = listOf("Replies", "SubComments", "PreviewReplies", "ReplyList", "SubCmListV1")
            .asSequence()
            .mapNotNull { c.optJSONArray(it) }
            .firstOrNull { it.length() > 0 }
        val previews = if (previewArr != null) {
            (0 until previewArr.length()).mapNotNull { idx ->
                previewArr.optJSONObject(idx)?.let { sub ->
                    // 临时诊断：预览回复子项的完整字段值（排查完删掉）
                    android.util.Log.i(
                        "CommentSubDiag",
                        "nick=${sub.optString("Nick")} " +
                            "Avatar='${sub.optString("Avatar")}' " +
                            "keys=${sub.keys().asSequence().toList()}",
                    )
                    parseMusicuCommentObject(sub)
                }
            }
        } else {
            emptyList()
        }

        val replyCount = maxOf(
            c.optInt("ReplyCnt", 0),
            c.optInt("RepliesNum", 0),
            c.optInt("SubCommentNum", 0),
            c.optInt("CommentReplyCnt", 0),
            previews.size,
        )
        // 临时诊断：主评论的回复相关数组到底是什么状态（排查完删掉）
        if (replyCount > 0) {
            android.util.Log.i(
                "CommentDiag",
                "cmId=$cmId nick=${c.optString("Nick")} replyCount=$replyCount previews=${previews.size} " +
                    "arrays=" + listOf("Replies", "SubComments", "PreviewReplies", "ReplyList", "SubCmListV1")
                    .joinToString { k ->
                        val a = c.optJSONArray(k)
                        "$k=${if (a == null) "null" else a.length().toString()}"
                    },
            )
        }

        val firstReplied = c.optJSONArray("RepliedComments")?.optJSONObject(0)
        val repliedNick = c.optString("RepliedNick", "")
            .ifEmpty { c.optString("ReplyNick", "") }
            .ifEmpty { firstReplied?.optString("Nick", "").orEmpty() }
            .ifEmpty { firstReplied?.optString("NickName", "").orEmpty() }
            .ifEmpty { c.optJSONObject("ParentComment")?.optString("Nick", "").orEmpty() }
            .ifEmpty { c.optJSONObject("RepliedUser")?.optString("Nick", "").orEmpty() }
        val repliedContent = normalizeCommentText(firstReplied?.optString("Content", "").orEmpty())
        val isSelf = c.optInt("IsSelf", 0) == 1 || c.optBoolean("IsSelf", false)

        return Comment(
            id = cmId,
            nickname = c.optString("Nick").ifEmpty { c.optString("NickName") },
            avatarUrl = extractAvatarUrl(c),
            content = content,
            timeSeconds = c.optLong("PubTime", 0L),
            likedCount = c.optInt("PraiseNum", 0),
            isLiked = c.optInt("IsPraised", 0) == 1,
            location = c.optString("Location", ""),
            replyCount = replyCount,
            previewReplies = previews,
            replyToNickname = repliedNick,
            emojiPicUrl = emoPicUrl,
            imageUrl = imageUrl,
            repliedContent = repliedContent,
            isSelf = isSelf,
        )
    }

    /**
     * 解析楼中楼回复列表（`music.globalComment.CommentRead.GetReplyCommentList`）。
     *
     * 提取 `SeqNo` 与 `RankScore` 组合成下一页游标（若 `RankScore` 非空则编码为 `seq|rankScore`），
     * 兼容 `data.CommentList` / `data.ReplyList` / `data.List`。
     */
    fun parseMusicuReplies(json: JSONObject, reqKey: String = "req_1"): CommentPage {
        val data = json.optJSONObject(reqKey)?.optJSONObject("data")
            ?: return CommentPage(emptyList(), 0)
        val container = data.optJSONObject("CommentList")
            ?: data.optJSONObject("ReplyList")
            ?: data
        val total = maxOf(
            container.optInt("Total", 0),
            data.optInt("Total", 0),
            data.optInt("ReplyTotal", 0),
        )
        val arr = container.optJSONArray("Comments")
            ?: container.optJSONArray("Replies")
            ?: container.optJSONArray("List")
            ?: return CommentPage(emptyList(), total)

        val out = mutableListOf<Comment>()
        var lastSeqNo = ""
        var lastRankScore = ""
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val seq = c.optString("SeqNo", "").trim()
            if (seq.isNotEmpty()) lastSeqNo = seq
            val score = c.optString("RankScore", "").trim()
            if (score.isNotEmpty()) lastRankScore = score
            parseMusicuCommentObject(c)?.let(out::add)
        }
        val explicitHasMore = when (val hm = container.opt("HasMore")) {
            is Boolean -> hm
            is Number -> hm.toInt() != 0
            else -> null
        }
        val nextCursor = when {
            lastSeqNo.isEmpty() -> ""
            lastRankScore.isNotEmpty() -> "$lastSeqNo|$lastRankScore"
            else -> lastSeqNo
        }
        val hasMore = when {
            out.isEmpty() -> false
            explicitHasMore != null -> explicitHasMore && lastSeqNo.isNotEmpty()
            else -> total > out.size
        }
        return CommentPage(
            comments = out,
            total = maxOf(total, out.size),
            nextCursor = nextCursor,
            hasMore = hasMore,
        )
    }

    /** 从 `fcg_play_single_song` 报文里取数字歌曲 ID（评论接口的 topid）。 */
    fun parseNumericSongId(json: JSONObject): String? {
        val data = json.optJSONArray("data") ?: return null
        val first = data.optJSONObject(0) ?: return null
        val id = first.optInt("id", 0)
        if (id > 0) return id.toString()
        val asString = first.optString("songid").ifEmpty { first.optString("id") }
        return asString.takeIf { it.isNotEmpty() && it.all { ch -> ch.isDigit() } }
    }
}
