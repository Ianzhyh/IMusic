package com.ianmusica.android.network

/**
 * QQ 音乐 CDN 封面高清化工具（严格白名单防 404）：
 * - 仅对官方已验证支持 `{300, 500, 800}` 多挡尺寸的 `y.gtimg.cn/music/photo_new/T00[12]R...M000` 升档；
 * - **严禁**改写 `qpic.cn/music_cover/.../300` 等歌单封面路径中的尺寸数字（`/600` 在部分歌单上会返回 404 导致白块）；
 * - 统一把 `http://` 规范为 `https://`。
 */
internal object QqCoverUrlUtils {

    private val gtimgSizeRegex = Regex("""(y\.gtimg\.cn/music/photo_new/T00[12]R)(\d+)x(\d+)(M000)""")

    fun albumArtUrl(albumMid: String, size: Int = 500): String =
        if (albumMid.isNotBlank()) {
            val safeSize = sanitizeGtimgSize(size)
            "https://y.gtimg.cn/music/photo_new/T002R${safeSize}x${safeSize}M000${albumMid.trim()}.jpg"
        } else ""

    fun artistArtUrl(singerMid: String, size: Int = 800): String =
        if (singerMid.isNotBlank()) {
            val safeSize = sanitizeGtimgSize(size)
            "https://y.gtimg.cn/music/photo_new/T001R${safeSize}x${safeSize}M000${singerMid.trim()}.jpg"
        } else ""

    fun upgradeCoverUrl(rawUrl: String, targetSize: Int = 800): String {
        val normalized = rawUrl.trim().replace("http://", "https://")
        if (normalized.isEmpty()) return ""
        val safeTarget = sanitizeGtimgSize(targetSize)
        return gtimgSizeRegex.replace(normalized) { match ->
            val current = match.groupValues[2].toIntOrNull() ?: 0
            val next = maxOf(current, safeTarget)
            "${match.groupValues[1]}${next}x${next}${match.groupValues[4]}"
        }
    }

    private fun sanitizeGtimgSize(requested: Int): Int = when {
        requested >= 800 -> 800
        requested >= 500 -> 500
        else -> 300
    }
}
