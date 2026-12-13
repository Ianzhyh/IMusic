package com.ianmusica.android.domain

/**
 * 一首歌实际可用的音质集合。
 *
 * 背景：QQ 音乐对不同歌曲开放的音质是**逐曲不同**的。老歌可能只有 128k，
 * 新发的数字专辑才有臻品母带；用户选了 `atmos` 后播放器只能逐级降级，
 * 但界面上仍然把 13 个档位全列出来，等于骗人。
 *
 * 上游 `fcg_play_single_song.fcg` 的 `file` 节点会给出各档位文件大小，
 * **非 0 即代表该档位这首歌有货**。本对象只做「文件大小 → 档位」的映射，
 * 不碰网络，便于单测。
 *
 * 字段与档位的对应关系（对照 `qqmusic_api/models/base.py::File`）：
 * | 字段 | 档位 |
 * |---|---|
 * | `size_48aac` / `size_24aac` | LOW (ACC_48) |
 * | `size_96aac` | STANDARD? —— 与 C400 语义对齐，归 STANDARD |
 * | `size_128mp3` | HIGH (M500) |
 * | `size_320mp3` | VERY_HIGH (M800) |
 * | `size_flac` | LOSSLESS (F000) |
 * | `size_dolby` | ATMOS_DB (杜比全景声) |
 * | `size_dts` | DTS_X |
 * | `size_new[0]` | MASTER (臻品母带) |
 * | `size_new[2]` | ATMOS (臻品全景声 5.1) |
 * | `size_new[5]` | OGG_640 (SQ 无损 OGG) |
 * | `size_new[6]` | ATMOS_71 (臻品全景声 7.1) |
 * | `size_new[7]` | NAC (TQ 标准音质) |
 * | `size_new[9]` | DTS_X（与 size_dts 同义，取并集） |
 */
object SongQualityAvailability {

    /**
     * 上游 `file` 节点的音质尺寸字段。
     *
     * 全为 0 表示「未提供该字段」（部分老接口/第三方兜底不返回），
     * 此时调用方应视为**信息未知**而不是「这首歌什么都没有」。
     */
    data class FileSizes(
        val size24aac: Int = 0,
        val size48aac: Int = 0,
        val size96aac: Int = 0,
        val size128mp3: Int = 0,
        val size320mp3: Int = 0,
        val sizeFlac: Int = 0,
        val sizeHires: Int = 0,
        val sizeDolby: Int = 0,
        val sizeDts: Int = 0,
        val sizeNew: List<Int> = emptyList(),
    ) {
        /** 是否完全没有任何尺寸信息（无法判断可用档位）。 */
        val isEmpty: Boolean
            get() = size24aac <= 0 && size48aac <= 0 && size96aac <= 0 &&
                size128mp3 <= 0 && size320mp3 <= 0 && sizeFlac <= 0 && sizeHires <= 0 &&
                sizeDolby <= 0 && sizeDts <= 0 && sizeNew.all { it <= 0 }

        /** 安全读取 `size_new[index]`，越界或负值返回 0。 */
        fun new(index: Int): Int = sizeNew.getOrElse(index) { 0 }.coerceAtLeast(0)
    }

    /**
     * 由文件尺寸算出可用档位集合（按 level 降序，含最低档兜底）。
     *
     * @return 可用档位；[FileSizes.isEmpty] 为真时返回**全部可选档位**
     *   （信息未知时不该缩小用户的选择范围）。
     */
    fun availableQualities(sizes: FileSizes): List<AudioQuality> {
        if (sizes.isEmpty) return AudioQuality.SELECTABLE_TIERS.sortedByDescending { it.level }

        val available = LinkedHashSet<AudioQuality>()
        fun addIf(condition: Boolean, vararg qualities: AudioQuality) {
            if (condition) qualities.forEach { available.add(it) }
        }

        // 常规档位
        addIf(sizes.size48aac > 0 || sizes.size24aac > 0, AudioQuality.LOW)
        addIf(sizes.size96aac > 0, AudioQuality.STANDARD)
        addIf(sizes.size128mp3 > 0, AudioQuality.HIGH)
        addIf(sizes.size320mp3 > 0, AudioQuality.VERY_HIGH)
        addIf(sizes.sizeFlac > 0, AudioQuality.LOSSLESS)
        addIf(sizes.sizeHires > 0 || sizes.new(1) > 0, AudioQuality.HIRES)
        addIf(sizes.sizeDolby > 0, AudioQuality.ATMOS_DB)
        addIf(sizes.sizeDts > 0 || sizes.new(9) > 0, AudioQuality.DTS_X)

        // 臻品系列（size_new 索引见类注释）
        addIf(sizes.new(0) > 0, AudioQuality.MASTER)
        addIf(sizes.new(2) > 0, AudioQuality.ATMOS)
        addIf(sizes.new(5) > 0, AudioQuality.OGG_640)
        addIf(sizes.new(6) > 0, AudioQuality.ATMOS_71)
        addIf(sizes.new(7) > 0, AudioQuality.NAC)

        // 兜底：连最低档尺寸都没给，但整体不是全空（例如只给了 flac），
        // 说明至少能播，补上 STANDARD 避免菜单出现空列表。
        if (available.isEmpty()) available.add(AudioQuality.STANDARD)

        return available.sortedByDescending { it.level }
    }

    /**
     * 把用户偏好夹到「这首歌实际支持的最高档」。
     *
     * 用户选了 `atmos`，但这首歌只有 128k，这里应返回 `HIGH`，
     * 而不是让播放器先请求 atmos 失败再降级（白等 2~5 秒）。
     *
     * @param preferred 用户设置
     * @param available [availableQualities] 的结果
     */
    fun clampToAvailable(preferred: AudioQuality, available: List<AudioQuality>): AudioQuality {
        if (available.isEmpty()) return preferred
        if (preferred in available) return preferred
        // 找 <= preferred 的最高可用档；若 preferred 比所有可用档都低（罕见），
        // 退回可用档里的最低档，保证至少能出声。
        return available.filter { it.level <= preferred.level }.maxByOrNull { it.level }
            ?: available.minByOrNull { it.level }
            ?: preferred
    }
}
