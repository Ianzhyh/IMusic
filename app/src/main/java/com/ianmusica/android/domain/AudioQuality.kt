package com.ianmusica.android.domain

enum class AudioQuality(val label: String, val prefix: String, val ext: String, val level: Int, val prefKey: String) {
    MASTER("臻品母带", "AI00", "flac", 7, "master"),
    ATMOS("臻品全景声", "Q001", "flac", 6, "atmos"),
    HIRES("Hi-Res", "RS01", "flac", 5, "hires"),
    LOSSLESS("无损 FLAC", "F000", "flac", 4, "lossless"),
    VERY_HIGH("极高 320k", "M800", "mp3", 3, "very_high"),
    HIGH("较高 128k", "M500", "mp3", 2, "high"),
    STANDARD("标准", "C400", "m4a", 1, "standard"),
    LOW("低", "C200", "m4a", 0, "low"),
    LOWEST("极低", "C100", "m4a", -1, "lowest");

    companion object {
        val ALL_QUALITIES_DESC = entries.sortedByDescending { it.level }

        /** 设置与播放器音质菜单对外展示的可选档位（由低到高或由高到低）。 */
        val SELECTABLE_TIERS = listOf(
            STANDARD,
            HIGH,
            VERY_HIGH,
            LOSSLESS,
            HIRES,
            ATMOS,
            MASTER,
        )

        /**
         * 返回严格低于 [current] 的下一档可用音质；已到最低档（LOWEST）时返回 null。
         * 用于播放报错（解码失败、容器不支持或 CDN 403/404）时逐级自动降级重试。
         */
        fun nextLowerQuality(current: AudioQuality): AudioQuality? =
            ALL_QUALITIES_DESC.firstOrNull { it.level < current.level }

        fun fromPrefKey(key: String?): AudioQuality = when (key) {
            "master" -> MASTER
            "atmos" -> ATMOS
            "hires" -> HIRES
            "lossless" -> LOSSLESS
            "very_high" -> VERY_HIGH
            "high" -> HIGH
            "standard" -> STANDARD
            else -> HIGH
        }

        /**
         * 从实际流地址或本地文件名解析真实音质等级：
         * 1. 优先匹配 QQ 音乐真实文件名前缀（AI00 / Q001 / RS01 / F000 / M800 / M500 / C400 / C200 / C100）；
         * 2. 无前缀的本地文件/URI 依据扩展名兜底识别。
         */
        fun fromStreamUrl(url: String?): AudioQuality? {
            if (url.isNullOrBlank()) return null
            val filename = url.substringBefore('?').substringAfterLast('/').trim()
            if (filename.isEmpty()) return null
            ALL_QUALITIES_DESC.firstOrNull { filename.startsWith(it.prefix, ignoreCase = true) }?.let { return it }
            val lower = filename.lowercase()
            return when {
                lower.endsWith(".flac") -> LOSSLESS
                lower.endsWith(".ogg") || lower.endsWith(".mp3") -> {
                    if ("320" in lower) VERY_HIGH else HIGH
                }
                lower.endsWith(".m4a") || lower.endsWith(".aac") -> STANDARD
                else -> null
            }
        }
    }
}
