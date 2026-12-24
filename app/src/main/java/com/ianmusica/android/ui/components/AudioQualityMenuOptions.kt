package com.ianmusica.android.ui.components

import com.ianmusica.android.audio.OutputChannelProbe
import com.ianmusica.android.domain.AudioQuality

/**
 * 计算音质菜单应当显示哪些档位。
 *
 * 从 `PlayerOptionsBottomSheet` 里抽出来是为了可单测（Compose 内部逻辑难以直接覆盖）。
 * 规则与 UI 处完全一致：
 *
 * 1. 基础集合 = [AudioQuality.selectableTiersForDevice]，既排除播放器无法解码的档位
 *    （加密格式、`.mp4` 容器、`.nac` 私有编码），也排除当前设备声道能力不支持的档位
 *    （例如 2 声道立体声设备上隐藏 12 声道的「臻品全景声 7.1」）；
 * 2. [supported] 非空（已知本曲可用集合）时取其交集 —— **本曲没有的档位不显示**；
 * 3. 交集为空时退回基础集合，避免菜单空白（极端情况：本曲只支持不可播放档）；
 * 4. 结果按 level 升序，便于「由低到高」展示。
 *
 * @param supported 本曲可用档位；`null` 或空表示信息未知（尚未取过流）
 * @param deviceOutputChannels 设备当前输出声道数（默认按多声道保留兼容既有单测，生产 UI 必传实时探测值）
 */
internal fun computeAudioMenuOptions(
    supported: Set<AudioQuality>?,
    deviceOutputChannels: Int = OutputChannelProbe.MULTICHANNEL_CAPABLE,
): List<AudioQuality> {
    val base = AudioQuality.selectableTiersForDevice(deviceOutputChannels)
        .ifEmpty { AudioQuality.SELECTABLE_TIERS }
    if (supported.isNullOrEmpty()) return base
    return base.filter { it in supported }.ifEmpty { base }
}
