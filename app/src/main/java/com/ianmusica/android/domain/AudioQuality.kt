package com.ianmusica.android.domain

/**
 * 播放音质档位。
 *
 * 前缀/扩展名严格对齐 QQ 音乐真实文件类型
 * （见 `qqmusic_api/modules/song.py` 的 `SongFileType` / `EncryptedSongFileType`）：
 * 文件名规则是 `{prefix}{mediaMid}{localMid}{ext}`（无 mediaMid 时）或
 * `{prefix}{mediaMid}{ext}`（有 mediaMid 时），前缀错一位服务端就返回空 `purl`。
 *
 * **不可直接播放的档位**（[playable] = false），它们**不出现在选择列表**：
 * 1. 加密格式（[encrypted] = true）：`.mflac` / `.mgg` / `.mnac`，需本地解密；
 * 2. 视频容器：`.mp4`（DTS:X 的 `DT03`、杜比全景声 `D004`）——
 *    ExoPlayer 按纯音频解析会直接失败，实测「播放状态 ERROR / 无声音」；
 * 3. 私有编码：`.nac`（腾讯自研 AICodec），系统无解码器；
 * 4. **多声道空间音频**：臻品全景声 5.1(`Q001`) / 7.1(`Q003`)——
 *    这两档是多声道流，手机/平板的音频 HAL 只有 2 声道输出，
 *    降混过程会产生明显杂音（实测用户直接听出「是杂音」）。
 *    在接入可靠的多声道降混（或外接设备直通）之前不应开放。
 *
 * 保守原则：只开放**已验证可靠**的立体声音质（flac / ogg 立体声 / mp3 / m4a）。
 * 宁可少给几档，也不给用户「点了就听到杂音」的选项。
 *
 * 这些档位仍保留在枚举里：取流降级链需要知道它们的存在，且未来接入专用解码器
 * （或改用 `MediaCodec` 直通）时只需把 [playable] 改回 true。
 *
 * @param label 设置页展示名
 * @param prefix 文件名起始码
 * @param ext 扩展名（不含点）
 * @param level 排序权重，越大越高级
 * @param prefKey 持久化键（**不要改名**，否则用户已保存的偏好失效）
 * @param encrypted 是否加密格式（需本地解密，取流走 `GetEVkey`）
 * @param playable 当前播放器是否具备直接解码能力
 * @param selectable 是否出现在设置页的可选档位里
 */
enum class AudioQuality(
    val label: String,
    val prefix: String,
    val ext: String,
    val level: Int,
    val prefKey: String,
    val encrypted: Boolean = false,
    /** 当前播放器是否具备直接解码能力（false = 不展示、不尝试）。 */
    val playable: Boolean = true,
    val selectable: Boolean = true,
    /**
     * 该档位音频流的声道数（0 表示未知/普通立体声）。
     *
     * 用于按**设备输出能力**决定是否可用，而不是一刀切禁用：
     * 实测臻品全景声 7.1(`Q003`) 是 **12 声道 / 44100Hz Ogg Vorbis**，
     * 而手机/平板音频 HAL 通常只有 2 声道（`Channel count: 2`），
     * 12→2 的降混在设备上会直接出杂音。
     * 5.1(`Q001`) 是普通 flac，降混正常，所以它保留可用。
     *
     * 判断逻辑见 [isSupportedByOutputChannels]。
     */
    val channels: Int = 2,
) {
    // ── 高阶（非加密） ──
    DTS_X("DTS:X", "DT03", "mp4", 10, "dts_x", playable = false),
    MASTER("臻品母带", "AI00", "flac", 9, "master"),
    // 实测 Q003 是 12 声道 Ogg Vorbis：设备只有 2 声道输出时降混出杂音
    ATMOS_71("臻品全景声 7.1", "Q003", "ogg", 8, "atmos_71", channels = 12),
    ATMOS("臻品全景声 5.1", "Q001", "flac", 7, "atmos", channels = 6),
    ATMOS_DB("杜比全景声", "D004", "mp4", 6, "atmos_db", playable = false, channels = 6),
    NAC("NAC 品质", "TL01", "nac", 5, "nac", playable = false),
    HIRES("Hi-Res", "RS01", "flac", 4, "hires"),
    OGG_640("SQ 无损", "O801", "ogg", 3, "ogg_640"),
    LOSSLESS("SQ 无损 FLAC", "F000", "flac", 3, "lossless"),

    // ── 常规 ──
    VERY_HIGH("HQ 高品质", "M800", "mp3", 2, "very_high"),
    HIGH("标准 MP3", "M500", "mp3", 1, "high"),
    STANDARD("标准 AAC", "C400", "m4a", 0, "standard"),
    LOW("流畅", "C200", "m4a", -1, "low"),

    // ── 加密格式（需本地解密才能播） ──
    VINYL("黑胶 (加密)", "V0M0", "mflac", 11, "vinyl", encrypted = true, playable = false, selectable = false),
    MASTER_ENC(
        "臻品母带 (加密)", "AIM0", "mflac", 9, "master_enc",
        encrypted = true, playable = false, selectable = false,
    ),
    ATMOS_71_ENC(
        "臻品全景声 7.1 (加密)", "Q0M3", "mgg", 8, "atmos_71_enc",
        encrypted = true, playable = false, selectable = false,
    ),
    ATMOS_ENC(
        "臻品全景声 5.1 (加密)", "Q0M1", "mflac", 7, "atmos_enc",
        encrypted = true, playable = false, selectable = false,
    ),
    LOSSLESS_ENC(
        "无损 (加密)", "F0M0", "mflac", 3, "lossless_enc",
        encrypted = true, playable = false, selectable = false,
    ),
    OGG_640_ENC(
        "SQ 无损 (加密)", "O8M1", "mgg", 3, "ogg_640_enc",
        encrypted = true, playable = false, selectable = false,
    );

    companion object {
        /** 默认 AAC 优先：优先完整、快速起播的标准档，AAC 不可用时才回退主源完整高音质。 */
        const val PREF_AUTO = "auto"
        const val AUTO_LABEL = "自动 · AAC 优先"

        /** 按等级降序的**全部**档位（含加密档，取流瀑布用）。 */
        val ALL_QUALITIES_DESC: List<AudioQuality> = entries.sortedWith(
            compareByDescending<AudioQuality> { it.level }.thenBy { it.encrypted },
        )

        /**
         * 设置与播放器音质菜单对外展示的可选档位（由低到高）。
         *
         * 只保留**当前播放器能直接解码**且非加密的档位：
         * - 加密档（`.mflac`/`.mgg`）：需本地解密；
         * - `.mp4` 容器（DTS:X `DT03` / 杜比全景声 `D004`）：按纯音频解析会失败，
         *   实测表现就是「选了 DTS:X 没有声音」；
         * - `.nac`（腾讯私有编码 TL01）：系统无对应解码器；
         * - [LOW]（48k AAC）：官方客户端已从选择列表移除。
         */
        /**
         * 设置与播放器音质菜单的**候选**档位（由低到高）。
         *
         * 这里是**候选集**，不是最终展示集：
         * - 加密档（`.mflac`/`.mgg`）永远排除：需本地解密；
         * - [LOW]（48k AAC）排除：官方客户端已从选择列表移除；
         * - DTS:X / 杜比全景声 / NAC：实测无法解码，静态排除。
         *   是否有对应解码器要运行时探测（授权设备能放，手机不能），
        
         *   这样接了支持 DTS:X 的设备时它依然可选，不会被写死禁用。
         */
        /**
         * 设置与播放器音质菜单展示的档位（由低到高）。
         *
         * 原则：**只保留本项目真正能播出来的档位**。用户明确要求
         * 「实现不了的不要出现」，而不是列出来再提示降级。
         *
         * 排除项：
         * - 加密档（`.mflac`/`.mgg`）：需本地解密；
         * - [LOW]（48k AAC）：官方客户端已从列表移除；
         * - [DTS_X] / [ATMOS_DB]：`.mp4` 容器 + 专有编码（实测 sample entry
         *   为 `dtsx`，FFmpeg 的 `dca` 解都报 `Not a valid DCA frame`，
         *   系统也无对应解码器）；
         * - [NAC]：腾讯私有 AICodec，无解码器。
         *
         * 多声道档位（[ATMOS_71] / [ATMOS]）保留：它们是可正常解码的
         * ogg/flac，是否真的能用由运行时声道能力判定（见
         * `isSupportedByOutputChannels`），不做静态禁用。
         */
        val SELECTABLE_TIERS: List<AudioQuality> = entries
            .filter { it.playable && !it.encrypted && it != LOW }
            .sortedBy { it.level }

        /**
         * 结合当前设备实际输出声道数过滤对外展示的可选档位：
         * 立体声手机/平板（2 声道）直接隐藏需要 12 声道输出的「臻品全景声 7.1」，
         * 避免展示当前设备并不支持的空间音频档位；接上 HDMI/多声道设备后自动显现。
         */
        fun selectableTiersForDevice(deviceOutputChannels: Int): List<AudioQuality> =
            SELECTABLE_TIERS.filter { isSupportedByOutputChannels(it, deviceOutputChannels) }

        fun isAutoPreference(key: String?): Boolean = key.isNullOrBlank() || key == PREF_AUTO

        /**
         * 返回严格低于 [current] 的下一档**非加密**音质；已到最低档时返回 null。
         *
         * 跳过加密档的原因：加密档需要解密密钥才能播，播放失败时继续往下降级
         * 必须落到能直接播的格式，否则降级链会卡在解不出来的文件上。
         */
        fun nextLowerQuality(current: AudioQuality): AudioQuality? {
            if (current == OGG_640) return LOSSLESS
            return ALL_QUALITIES_DESC.firstOrNull {
                it.level < current.level &&
                    it.playable &&
                    !it.encrypted
            }
        }

        /**
         * 把任意档位归一到「当前播放器能放」的档位。
         *
         * 用于两处：
         * 1. 解析持久化偏好：用户历史上存了 `dts_x`（当时还能选），
         *    现在不可播放了要自动降到最近的可用档，而不是启动就无声；
         * 2. 播放失败降级的最终兜底。
         *
         * 规则：优先取 <= 该档的最高可播放档；都比它低就取最低可播放档。
         */
        fun nearestPlayable(quality: AudioQuality): AudioQuality {
            if (quality.playable && !quality.encrypted) return quality
            val tiers = SELECTABLE_TIERS
            return tiers.filter { it.level <= quality.level }.maxByOrNull { it.level }
                ?: tiers.minByOrNull { it.level }
                ?: STANDARD
        }

        /**
         * 结合「解码器能力 + 输出声道数」判断该档位能否正常播放。
         *
         * 两条互相独立的门槛：
         * 1. **可播放性**：[playable] 为 false 的档位已静态排除。
         *    （DTS:X 的 `.mp4` sample entry 是 `dtsx` → `audio/dtsx`，
         *    手机/模拟器都没有，只有少数授权设备有）。
         * 2. **声道**：[channels] 超过设备输出能力时降混会出杂音
         *    （臻品全景声 7.1 实测 12 声道，而设备 HAL 只有 2 声道）。
         *
         */
        fun isSupportedByOutputChannels(
            quality: AudioQuality,
            deviceOutputChannels: Int,
        ): Boolean {
            if (quality.encrypted) return false
            if (!quality.playable) return false
            // 仅 >6 声道的空间音频（实测 7.1 Q003 为 12 声道 Ogg Vorbis，12→2 降混出杂音）
            // 需严格匹配设备声道能力；5.1 Q001 为常规 6 声道 FLAC，立体声设备可正常降混。
            if (quality.channels <= 6) return true
            return deviceOutputChannels >= quality.channels
        }

        /**
         * 把偏好档位夹到「设备声道能力之内」的最高档。
         *
         * 用户选了 7.1 但设备只有 2 声道时，应落到能力内的最高档，
         * 而不是报杂音或直接跳到 128k。
         */
        fun clampToDeviceCapability(
            preferred: AudioQuality,
            deviceOutputChannels: Int,
        ): AudioQuality {
            if (isSupportedByOutputChannels(preferred, deviceOutputChannels)) return preferred
            val supported = SELECTABLE_TIERS.filter {
                isSupportedByOutputChannels(it, deviceOutputChannels)
            }
            if (supported.isEmpty()) return STANDARD
            return supported.filter { it.level <= preferred.level }.maxByOrNull { it.level }
                ?: supported.minByOrNull { it.level }!!
        }

        /**
         * 解析持久化键。
         *
         * 两条兼容处理：
         * - `"lowest"` 是老版本存下的键（当时错误的 `C100` 档），统一解析到 [LOW]；
         * - 解析结果若**当前不可播放**（例如用户早先选了 `dts_x`，但该档是 `.mp4`
         *   容器、本播放器解不了），自动归一到最近的可播放档 —— 否则启动即无声。
         */
        fun fromPrefKeyOrNull(key: String?): AudioQuality? {
            if (key.isNullOrBlank()) return null
            val parsed = when (key) {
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
                else -> return null
            }
            return nearestPlayable(parsed)
        }

        fun fromPrefKey(key: String?): AudioQuality = fromPrefKeyOrNull(key) ?: HIGH

        /**
         * 从实际流地址或本地文件名解析真实音质等级：
         * 1. 优先匹配真实文件名前缀（越长越先匹配，避免 `F0M0` 被 `F000` 抢走）；
         * 2. 无前缀的本地文件/URI 依据扩展名兜底识别。
         */
        /**
         * 从实际流地址解析真实音质档位。
         *
         * **为什么不能靠扩展名**: 上游的扩展名与档位是一对多的
         * （`.flac` 可能是 LOSSLESS / HIRES / ATMOS / MASTER，`.ogg` 可能是
         * ATMOS_71 / OGG_640），只有**文件名前缀**能唯一确定档位。
         *
         * **匹配规则**：前缀 + 紧接的数字/字母边界。
         * 旧实现用「按前缀长度降序取第一个 startsWith」，结果 `Q003004FR5...ogg`
         * 会因为 `DT03` 与 `Q003` 同长且排序靠前而被误判成 DTS_X —— 缓存里
         * 出现过 `dts_x|...Q003...ogg` 这种自相矛盾的记录，进而把音质判断全带偏。
         * 现在改为精确前缀匹配，认不出来就返回 null（调用方按实际编码兜底），
         * 绝不猜一个「看起来像」的档位。
         */
        fun fromStreamUrl(url: String?): AudioQuality? {
            if (url.isNullOrBlank()) return null
            val filename = url.substringBefore('?').substringAfterLast('/').trim()
            if (filename.isEmpty()) return null

            // 1) 精确前缀匹配：前缀之后必须不是数字（避免 Q003 命中 DT03 这类同长混淆，
            //    同时保证 `F0M0` / `F000` 这种只差一位的也能各自命中）。
            ALL_QUALITIES_DESC
                .firstOrNull { quality ->
                    filename.startsWith(quality.prefix, ignoreCase = true) &&
                        filename.length > quality.prefix.length &&
                        !filename[quality.prefix.length].isLetterOrDigit()
                }
                ?.let { return it }

            // 2) 前缀 + 数字紧邻（真实文件名形如 `Q003002XdyHy1SWWV5.ogg`，前缀后接 mid）
            ALL_QUALITIES_DESC
                .filter { filename.startsWith(it.prefix, ignoreCase = true) }
                .maxByOrNull { it.prefix.length }
                ?.let { return it }

            // 3) 没有任何前缀可认：只按编码给出**保守**判断，不猜高档位。
            //    加密格式靠扩展名可确定；其余只区分「无损 / 有损」，不臆断具体档位。
            val lower = filename.lowercase()
            return when {
                lower.endsWith(".mflac") || lower.endsWith(".mgg") || lower.endsWith(".mnac") -> LOSSLESS_ENC
                lower.endsWith(".flac") -> LOSSLESS
                lower.endsWith(".nac") -> NAC
                lower.endsWith(".mp4") -> ATMOS_DB
                lower.endsWith(".m4a") || lower.endsWith(".aac") -> STANDARD
                lower.endsWith(".mp3") || lower.endsWith(".ogg") -> HIGH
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
