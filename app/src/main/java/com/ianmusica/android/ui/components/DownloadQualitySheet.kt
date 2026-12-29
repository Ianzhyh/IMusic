package com.ianmusica.android.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.domain.Song
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState

/**
 * 解析下载音质设置项的直接派发决策：
 * - `ask` → 弹出 [DownloadQualitySheet] 由用户逐次自选；
 * - `follow_playback` → 直接跟随当前播放音质；
 * - 合法音质 key → 按当前设备声道能力裁剪后直接以目标音质下载。
 */
internal sealed interface DirectDownloadDecision {
    data object Ask : DirectDownloadDecision
    data object FollowPlayback : DirectDownloadDecision
    data class Fixed(val quality: AudioQuality) : DirectDownloadDecision
}

internal fun resolveDirectDownloadPreference(
    prefKey: String?,
    deviceOutputChannels: Int,
): DirectDownloadDecision = when {
    prefKey.isNullOrBlank() || prefKey == AppPreferences.DOWNLOAD_QUALITY_ASK -> DirectDownloadDecision.Ask
    prefKey == AppPreferences.DOWNLOAD_QUALITY_FOLLOW_PLAYBACK -> DirectDownloadDecision.FollowPlayback
    else -> {
        val parsed = AudioQuality.fromPrefKeyOrNull(prefKey)
        if (parsed != null) {
            DirectDownloadDecision.Fixed(
                AudioQuality.clampToDeviceCapability(parsed, deviceOutputChannels),
            )
        } else {
            DirectDownloadDecision.Ask
        }
    }
}

/**
 * 计算下载音质弹层展示的有序档位（从高到低：臻品母带 → Hi-Res → SQ 无损 → HQ → 标准）：
 * - 始终按当前设备输出声道能力过滤（2 声道手机自动隐藏 12 声道 7.1 全景声）；
 * - 若单曲已探测出真实可用档位集合且与设备档位存在交集，优先展示该曲实测可用档位；
 * - 批量下载或未探测时展示全部设备可播放档位（下载阶段目标档位不可用会自动优雅回退）。
 */
internal fun resolveDownloadQualityOptions(
    deviceOutputChannels: Int,
    knownAvailable: Set<AudioQuality>? = null,
): List<AudioQuality> {
    val deviceTiers = AudioQuality.selectableTiersForDevice(deviceOutputChannels)
    val filtered = if (!knownAvailable.isNullOrEmpty()) {
        deviceTiers.filter { it in knownAvailable }.ifEmpty { deviceTiers }
    } else {
        deviceTiers
    }
    return filtered.sortedWith(
        compareByDescending<AudioQuality> { it.level }.thenBy { it.ordinal },
    )
}

/** 各下载音质档位的封装格式与码率/体积参考副标题。 */
internal fun downloadQualitySpecLabel(quality: AudioQuality): String = when (quality) {
    AudioQuality.MASTER -> "FLAC · 24bit 母带级"
    AudioQuality.ATMOS_71 -> "OGG · 7.1 空间音频"
    AudioQuality.ATMOS -> "FLAC · 5.1 全景声"
    AudioQuality.HIRES -> "FLAC · Hi-Res 高解析"
    AudioQuality.OGG_640 -> "OGG · 640 kbps 无损"
    AudioQuality.LOSSLESS -> "FLAC · 无损音质"
    AudioQuality.VERY_HIGH -> "MP3 · 320 kbps"
    AudioQuality.HIGH -> "MP3 · 128 kbps"
    AudioQuality.STANDARD -> "M4A · 标准 AAC"
    else -> quality.ext.uppercase()
}

/**
 * iOS 26 液态玻璃下载音质选择弹层（支持单曲与批量下载）：
 * - 复用 [IanBottomSheet] + [GlasmioGroupedList] + [GlasmioListRow]；
 * - 轻点任一音质立即开始下载；
 * - 支持勾选「记住为默认下载音质」（下次直接按该档位下载，随时可在设置 → 播放与音质中切回「每次询问」）。
 */
@Composable
fun DownloadQualitySheet(
    songs: List<Song>,
    deviceOutputChannels: Int,
    knownAvailableQualities: Set<AudioQuality>? = null,
    onDismiss: () -> Unit,
    onSelectQuality: (quality: AudioQuality, rememberAsDefault: Boolean) -> Unit,
) {
    val sheetState = rememberGlasmioSheetState(skipPartiallyExpanded = true)
    val colors = LocalGlassColors.current
    val options = remember(deviceOutputChannels, knownAvailableQualities) {
        resolveDownloadQualityOptions(
            deviceOutputChannels = deviceOutputChannels,
            knownAvailable = if (songs.size == 1) knownAvailableQualities else null,
        )
    }
    var rememberDefault by remember { mutableStateOf(false) }

    val targetSummary = if (songs.size == 1) {
        val s = songs.first()
        if (s.artist.isNotBlank()) "${s.title} · ${s.artist}" else s.title
    } else {
        stringResource(R.string.download_quality_batch_summary, songs.size)
    }

    IanBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        skipPartiallyExpanded = true,
        title = stringResource(R.string.download_quality_sheet_title),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            Text(
                text = targetSummary,
                style = IosTypography.footnote,
                color = colors.secondaryContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(6.dp))

            GlasmioGroupedList {
                options.forEachIndexed { index, quality ->
                    val isLosslessOrAbove = quality.level >= AudioQuality.LOSSLESS.level
                    GlasmioListRow(
                        title = quality.label,
                        subtitle = downloadQualitySpecLabel(quality),
                        leading = {
                            SfIcon(
                                systemName = if (isLosslessOrAbove) "waveform" else "arrow.down.circle",
                                contentDescription = null,
                                tint = if (isLosslessOrAbove) colors.accent else colors.secondaryContent,
                                size = 18.dp,
                                weight = FontWeight.SemiBold,
                            )
                        },
                        trailing = {
                            SfIcon(
                                systemName = "arrow.down.to.line",
                                contentDescription = null,
                                tint = colors.secondaryContent.copy(alpha = 0.72f),
                                size = 14.dp,
                                weight = FontWeight.SemiBold,
                            )
                        },
                        showTopSeparator = index > 0,
                        showDisclosure = false,
                        onClick = {
                            onDismiss()
                            onSelectQuality(quality, rememberDefault)
                        },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            GlasmioGroupedList {
                GlasmioListRow(
                    title = stringResource(R.string.download_quality_remember_default),
                    subtitle = stringResource(R.string.download_quality_remember_default_desc),
                    leading = {
                        SfIcon(
                            systemName = "checkmark.circle",
                            contentDescription = null,
                            tint = colors.accent,
                            size = 18.dp,
                        )
                    },
                    trailing = {
                        GlasmioSwitch(
                            checked = rememberDefault,
                            onCheckedChange = { rememberDefault = it },
                        )
                    },
                    showTopSeparator = false,
                    showDisclosure = false,
                    onClick = { rememberDefault = !rememberDefault },
                )
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.download_quality_fallback_hint),
                style = IosTypography.caption1,
                color = colors.secondaryContent.copy(alpha = 0.76f),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(14.dp))
        }
    }
}
