package com.ianmusica.android.domain

/**
 * 断点续传的纯逻辑：决定「从哪里接着下」「这次响应能不能续」。
 *
 * 抽成纯对象是为了可单测：断点续传最容易出错的不是 IO，而是
 * 「本地残片与远端文件是否还是同一个文件」这个判断。
 * 一旦判错，就会把两个不同文件的字节拼在一起，产出一个能播但内容是垃圾的文件。
 */
object DownloadResume {

    /** 一次续传决策的结果。 */
    sealed interface Decision {
        /**
         * 从头下载（清空本地残片）。
         *
         * 触发条件：没有残片 / 远端不支持 Range / 远端文件变了（ETag 或总长不符）。
         */
        data object Restart : Decision

        /**
         * 从 [offset] 字节处续传。
         *
         * [validators] 是上一次成功响应记下的 `ETag` / `Last-Modified`，
         * 续传请求应带上 `If-Range`，让服务端在文件已变时返回 200 而不是 206。
         */
        data class Resume(
            val offset: Long,
            val validators: Validators,
        ) : Decision
    }

    /** 远端文件的身份校验信息。 */
    data class Validators(
        val etag: String = "",
        val lastModified: String = "",
        val totalBytes: Long = 0L,
    ) {
        /** `If-Range` 头取值：优先 ETag（强校验），缺失时退回 Last-Modified。 */
        val ifRangeValue: String
            get() = etag.ifBlank { lastModified }

        val isEmpty: Boolean get() = etag.isBlank() && lastModified.isBlank()
    }

    /** 本地残片状态。 */
    data class LocalState(
        val bytesOnDisk: Long = 0L,
        val validators: Validators = Validators(),
    )

    /**
     * 计算续传决策。
     *
     * @param local 本地残片（大小 + 上次记录的身份校验）
     * @param remote 本次远端元信息（来自 HEAD 或 416 响应）
     * @param rangeSupported 远端是否声明支持 Range（`Accept-Ranges: bytes`）
     */
    fun decide(
        local: LocalState,
        remote: Validators,
        rangeSupported: Boolean,
    ): Decision {
        // 没有残片，或残片为 0 字节：必须从头下。
        if (local.bytesOnDisk <= 0L) return Decision.Restart

        // 远端明确不支持 Range：从头下（提前判断，省一次必然失败的 206 请求）。
        if (!rangeSupported) return Decision.Restart

        // 本地残片已经不小于远端总长：残片可能是上次下完但没落库的完整文件，
        // 也可能比远端还大（远端被替换成更短的版本）。两种情况都从头下最安全。
        if (remote.totalBytes > 0L && local.bytesOnDisk >= remote.totalBytes) {
            return Decision.Restart
        }

        // 身份校验：远端给了校验值且与本地记录不一致 → 文件已变，残片作废。
        if (!remote.isEmpty && !local.validators.isEmpty) {
            val etagChanged = remote.etag.isNotBlank() &&
                local.validators.etag.isNotBlank() &&
                remote.etag != local.validators.etag
            val lastModifiedChanged = remote.lastModified.isNotBlank() &&
                local.validators.lastModified.isNotBlank() &&
                remote.lastModified != local.validators.lastModified
            if (etagChanged || lastModifiedChanged) return Decision.Restart
        }

        // 远端总长与本地记录不一致（且远端确实给了长度）→ 文件已变。
        if (remote.totalBytes > 0L &&
            local.validators.totalBytes > 0L &&
            remote.totalBytes != local.validators.totalBytes
        ) {
            return Decision.Restart
        }

        return Decision.Resume(offset = local.bytesOnDisk, validators = local.validators)
    }

    /**
     * 校验 206 响应的 `Content-Range` 是否与请求的 offset 对齐。
     *
     * 格式：`bytes 200-999/1000`。返回 true 表示「从 200 开始，总长 1000」，
     * 与请求的 offset=200 一致。
     *
     * 服务端忽略 Range 直接返回 200 全量时，调用方应走 [Decision.Restart] 分支。
     */
    fun isContentRangeAligned(contentRange: String?, requestedOffset: Long): Boolean {
        if (contentRange.isNullOrBlank()) return false
        val match = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""").find(contentRange) ?: return false
        val start = match.groupValues[1].toLongOrNull() ?: return false
        return start == requestedOffset
    }

    /**
     * 解析 `Content-Range` 里的总长度；返回 0 表示未知（`*`）。
     */
    fun totalFromContentRange(contentRange: String?): Long {
        if (contentRange.isNullOrBlank()) return 0L
        val match = Regex("""bytes\s+\d+-\d+/(\d+|\*)""").find(contentRange) ?: return 0L
        return match.groupValues[1].toLongOrNull() ?: 0L
    }

    /**
     * 判断 416（Range Not Satisfiable）是否意味着「其实已经下完了」。
     *
     * 416 响应通常带 `Content-Range: bytes * /TOTAL`，若本地残片大小恰好等于
     * 该 TOTAL，说明上次其实完整下完了、只是没来得及改名落库——此时应直接收尾，
     * 而不是清空残片重下。
     */
    fun isAlreadyComplete(localBytes: Long, contentRange: String?): Boolean {
        if (localBytes <= 0L) return false
        if (contentRange.isNullOrBlank()) return false
        val match = Regex("""bytes\s+\*/(\d+)""").find(contentRange) ?: return false
        val total = match.groupValues[1].toLongOrNull() ?: return false
        return total > 0L && localBytes == total
    }
}
