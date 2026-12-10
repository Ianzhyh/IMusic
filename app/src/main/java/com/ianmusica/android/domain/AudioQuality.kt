package com.ianmusica.android.domain

/**
 * 播放音质档位。
 *
 * 前缀/扩展名严格对齐 QQ 音乐真实文件类型
 * （见 `qqmusic_api/modules/song.py` 的 `SongFileType` / `EncryptedSongFileType`）：
 * 文件名规则是 `{prefix}{mediaMid}{localMid}{ext}`（无 mediaMid 时）或
 * `{prefix}{mediaMid}{ext}`（有 mediaMid 时），前缀错一位服务端就返回空 `purl`。
 *
 * **加密格式**（[encrypted] = true）的地址以 `.mflac` / `.mgg` / `.mnac` 结尾，
 * 需要本地解密才能播放；当前只做「可见但不默认选 + 播放失败自动跳过回落」。
 *
 * @param label 设置页展示名
 * @param prefix 文件名起始码
 * @param ext 扩展名（不含点）
 * @param level 排序权重，越大越高级
 * @param prefKey 持久化键（**不要改名**，否则用户已保存的偏好失效）
 * @param encrypted 是否加密格式（需本地解密，取流走 `GetEVkey`）
 * @param selectable 是否出现在设置页的可选档位里
 */
enum class AudioQuality(
    val label: String,
    val prefix: String,
    val ext: String,
    val level: Int,
    val prefKey: String,
    val encrypted: Boolean = false,
    val selectable: Boolean = true,
) {
    // ── 高阶（非加密） ──
    DTS_X("DTS:X", "DT03", "mp4", 10, "dts_x"),
    MASTER("臻品母带", "AI00", "flac", 9, "master"),
    ATMOS_71("臻品全景声 7.1", "Q003", "ogg", 8, "atmos_71"),
    ATMOS("臻品全景声 5.1", "Q001", "flac", 7, "atmos"),
    ATMOS_DB("杜比全景声", "D004", "mp4", 6, "atmos_db"),
    NAC("NAC 品质", "TL01", "nac", 5, "nac"),
    HIRES("Hi-Res", "RS01", "flac", 4, "hires"),
    OGG_640("SQ 无损", "O801", "ogg", 3, "ogg_640"),
    LOSSLESS("SQ 无损 FLAC", "F000", "flac", 3, "lossless"),

    // ── 常规 ──
    VERY_HIGH("HQ 高品质", "M800", "mp3", 2, "very_high"),
    HIGH("标准 MP3", "M500", "mp3", 1, "high"),
    STANDARD("标准 AAC", "C400", "m4a", 0, "standard"),
    LOW("流畅", "C200", "m4a", -1, "low"),

    // ── 加密格式（需本地解密才能播） ──
    VINYL("黑胶 (加密)", "V0M0", "mflac", 11, "vinyl", encrypted = true, selectable = false),
    MASTER_ENC("臻品母带 (加密)", "AIM0", "mflac", 9, "master_enc", encrypted = true, selectable = false),
    ATMOS_71_ENC("臻品全景声 7.1 (加密)", "Q0M3", "mgg", 8, "atmos_71_enc", encrypted = true, selectable = false),
    ATMOS_ENC("臻品全景声 5.1 (加密)", "Q0M1", "mflac", 7, "atmos_enc", encrypted = true, selectable = false),
    LOSSLESS_ENC("无损 (加密)", "F0M0", "mflac", 3, "lossless_enc", encrypted = true, selectable = false),
    OGG_640_ENC("SQ 无损 (加密)", "O8M1", "mgg", 3, "ogg_640_enc", encrypted = true, selectable = false);

    companion object {
        /** 按等级降序的**全部**档位（含加密档，取流瀑布用）。 */
        val ALL_QUALITIES_DESC: List<AudioQuality> = entries.sortedWith(
            compareByDescending<AudioQuality> { it.level }.thenBy { it.encrypted },
        )

        /**
         * 设置与播放器音质菜单对外展示的可选档位（由低到高）。
         *
         * 排除两类档位：
         * - 加密档 `selectable = false`：选了也播不出来（需本地解密）；
         * - [LOW]（ACC 48k）：官方客户端已把这一档从选择列表移除，
         *   这里同样不暴露，只在降级链末端作为「实在没别的」兜底。
         *   （上游 `size_48aac` 字段仍在，所以 [SongQualityAvailability] 依然能识别它）
         */
        val SELECTABLE_TIERS: List<AudioQuality> = listOf(
            STANDARD,
            HIGH,
            VERY_HIGH,
            OGG_640,
            LOSSLESS,
            HIRES,
            NAC,
            ATMOS_DB,
            ATMOS,
            ATMOS_71,
            MASTER,
            DTS_X,
        )

        /**
         * 返回严格低于 [current] 的下一档**非加密**音质；已到最低档时返回 null。
         *
         * 跳过加密档的原因：加密档需要解密密钥才能播，播放失败时继续往下降级
         * 必须落到能直接播的格式，否则降级链会卡在解不出来的文件上。
         */
        fun nextLowerQuality(current: AudioQuality): AudioQuality? =
            ALL_QUALITIES_DESC.firstOrNull { it.level < current.level && !it.encrypted }

        /**
         * 解析持久化键。
         *
         * 兼容点：`"lowest"` 是老版本存下的键（当时错误的 `C100` 档），
         * 现在统一解析到 [LOW]，避免用户升级后音质选项突然跳到 `HIGH`。
         */
        fun fromPrefKey(key: String?): AudioQuality = when (key) {
            "dts_x" -> DTS_X
            "master" -> MASTER
            "atmos_71" -> ATMOS_71
            "atmos" -> ATMOS
            "atmos_db" -> ATMOS_DB
            "nac" -> NAC
            "hires" -> HIRES
            "ogg_640" -> OGG_640
            "lossless" -> LOSSLESS
            "very_high" -> VERY_HIGH
            "high" -> HIGH
            "standard" -> STANDARD
            "low", "lowest" -> LOW
            else -> HIGH
        }

        /**
         * 从实际流地址或本地文件名解析真实音质等级：
         * 1. 优先匹配真实文件名前缀（越长越先匹配，避免 `F0M0` 被 `F000` 抢走）；
         * 2. 无前缀的本地文件/URI 依据扩展名兜底识别。
         */
        fun fromStreamUrl(url: String?): AudioQuality? {
            if (url.isNullOrBlank()) return null
            val filename = url.substringBefore('?').substringAfterLast('/').trim()
            if (filename.isEmpty()) return null
            // 按前缀长度降序匹配：`F0M0`(4) 必须先于 `F000`(4) 判等、`O8M1` 先于 `O801`。
            ALL_QUALITIES_DESC
                .sortedByDescending { it.prefix.length }
                .firstOrNull { filename.startsWith(it.prefix, ignoreCase = true) }
                ?.let { return it }
            val lower = filename.lowercase()
            return when {
                lower.endsWith(".mflac") || lower.endsWith(".mgg") || lower.endsWith(".mnac") -> LOSSLESS_ENC
                lower.endsWith(".flac") -> LOSSLESS
                lower.endsWith(".nac") -> NAC
                lower.endsWith(".mp4") -> ATMOS_DB
                lower.endsWith(".ogg") || lower.endsWith(".mp3") -> {
                    if ("320" in lower) VERY_HIGH else HIGH
                }
                lower.endsWith(".m4a") || lower.endsWith(".aac") -> STANDARD
                else -> null
            }
        }

        /** 取某档位对应的「非加密等价档」，用于加密档不可解时回落。 */
        fun nonEncryptedFallback(quality: AudioQuality): AudioQuality? = when (quality) {
            VINYL, MASTER_ENC -> MASTER
            ATMOS_71_ENC -> ATMOS_71
            ATMOS_ENC -> ATMOS
            LOSSLESS_ENC -> LOSSLESS
            OGG_640_ENC -> OGG_640
            else -> if (quality.encrypted) LOSSLESS else quality
        }
    }
}
