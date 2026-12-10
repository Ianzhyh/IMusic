package com.ianmusica.android.ui.components

import com.ianmusica.android.domain.AudioQuality

/**
 * 计算音质菜单应当显示哪些档位。
 *
 * 从 `PlayerOptionsBottomSheet` 里抽出来是为了可单测（Compose 内部逻辑难以直接覆盖）。
 * 规则与 UI 处完全一致：
 *
 * 1. 基础集合 = [AudioQuality.SELECTABLE_TIERS]，即播放器**能解码**的档位
 *    （已排除加密格式、`.mp4` 容器、`.nac` 私有编码）；
 * 2. [supported] 非空（已知本曲可用集合）时取其交集 —— **本曲没有的档位不显示**；
 * 3. 交集为空时退回基础集合，避免菜单空白（极端情况：本曲只支持不可播放档）；
 * 4. 结果按 level 升序，便于「由低到高」展示。
 *
 * @param supported 本曲可用档位；`null` 或空表示信息未知（尚未取过流）
 */
internal fun computeAudioMenuOptions(supported: Set<AudioQuality>?): List<AudioQuality> {
    val base = AudioQuality.SELECTABLE_TIERS
    if (supported.isNullOrEmpty()) return base
    return base.filter { it in supported }.ifEmpty { base }
}
