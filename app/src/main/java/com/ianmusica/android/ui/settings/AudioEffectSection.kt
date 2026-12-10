package com.ianmusica.android.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import com.ianmusica.android.domain.AudioEffectDefaults
import com.ianmusica.android.domain.AudioEffectSettings
import com.ianmusica.android.domain.EqPreset
import com.ianmusica.android.domain.formatFrequencyLabel
import com.ianmusica.android.playback.AudioEffectsController
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.segmentedControlBackground
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import io.github.neoruaa.glasmio.ui.glasmioGroupedListSeparator
import kotlin.math.roundToInt

/**
 * 设置页「音效」分组 —— Glasmio 原生分组卡片 + 液态开关/滑块。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioEffectSection(
    settings: AudioEffectSettings,
    bands: List<AudioEffectsController.BandInfo>,
    available: Boolean,
    onUpdate: (AudioEffectSettings) -> Unit,
    @Suppress("UNUSED_PARAMETER") backdrop: Backdrop? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current

    Column(modifier = modifier.fillMaxWidth()) {
        GlasmioGroupedList {
            GlasmioListRow(
                title = stringResource(R.string.effects_enable),
                subtitle = stringResource(R.string.effects_enable_desc),
                systemName = "slider.horizontal.3",
                showTopSeparator = false,
                trailing = {
                    GlasmioSwitch(
                        checked = settings.enabled,
                        onCheckedChange = { onUpdate(settings.copy(enabled = it)) },
                    )
                },
            )
        }

        if (!available) {
            GlasmioGroupedTableFooter(stringResource(R.string.effects_unsupported))
            return
        }

        GlasmioSectionTitle(stringResource(R.string.effects_preset))
        GlasmioGroupedList {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    EqPreset.FLAT to R.string.effects_preset_flat,
                    EqPreset.POP to R.string.effects_preset_pop,
                    EqPreset.ROCK to R.string.effects_preset_rock,
                    EqPreset.CLASSICAL to R.string.effects_preset_classical,
                    EqPreset.JAZZ to R.string.effects_preset_jazz,
                    EqPreset.VOCAL to R.string.effects_preset_vocal,
                    EqPreset.BASS_BOOST to R.string.effects_preset_bass,
                    EqPreset.ELECTRONIC to R.string.effects_preset_electronic,
                ).forEach { (preset, label) ->
                    val selected = settings.preset == preset
                    Text(
                        text = stringResource(label),
                        style = IosTypography.subheadline,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) Color.White else colors.content,
                        modifier = Modifier
                            .clip(Capsule())
                            .background(if (selected) colors.accent else colors.segmentedControlBackground)
                            .clickable(role = Role.Button) {
                                onUpdate(settings.copy(preset = preset, customBandGainsDb = emptyList()))
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }

        // 固定 10 段：与 TenBandEqualizerProcessor 的频段完全一致。
        // 不用系统 Equalizer 暴露的频段（多数设备只有 5 段），否则
        // 「设置页显示 5 段、实际处理 10 段」会对不上。
        if (true) {
            GlasmioSectionTitle(stringResource(R.string.effects_bands))
            val frequencies = AudioEffectDefaults.CURVE_FREQUENCIES
            val currentGains = if (settings.preset == EqPreset.CUSTOM &&
                settings.customBandGainsDb.size == frequencies.size
            ) {
                settings.customBandGainsDb
            } else {
                AudioEffectDefaults.gainsFor(settings.preset, frequencies)
            }

            GlasmioGroupedList {
                frequencies.forEachIndexed { index, centerHz ->
                    val gainDb = currentGains.getOrElse(index) { 0f }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glasmioGroupedListSeparator(colors.separator, visible = index > 0, horizontalInset = 16.dp)
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formatFrequencyLabel(centerHz),
                            style = IosTypography.caption,
                            color = colors.secondaryContent,
                            modifier = Modifier.width(50.dp),
                        )
                        GlasmioSlider(
                            value = gainDb,
                            onValueChange = { newGain ->
                                val updated = currentGains.toMutableList().apply {
                                    while (size <= index) add(0f)
                                    this[index] = newGain
                                }
                                onUpdate(
                                    settings.copy(
                                        preset = EqPreset.CUSTOM,
                                        customBandGainsDb = updated,
                                    ),
                                )
                            },
                            valueRange = AudioEffectDefaults.MIN_BAND_GAIN_DB..AudioEffectDefaults.MAX_BAND_GAIN_DB,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = formatGain(gainDb),
                            style = IosTypography.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.accent,
                            modifier = Modifier.width(48.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        GlasmioGroupedList {
            GlasmioSettingsSliderRow(
                title = stringResource(R.string.effects_bass_boost),
                value = settings.bassBoostPercent.toFloat(),
                valueRange = 0f..100f,
                showTopSeparator = false,
                valueLabel = { "${it.roundToInt()}%" },
                onValueChange = { onUpdate(settings.copy(bassBoostPercent = it.roundToInt().coerceIn(0, 100))) },
            )
            GlasmioSettingsSliderRow(
                title = stringResource(R.string.effects_virtualizer),
                value = settings.virtualizerPercent.toFloat(),
                valueRange = 0f..100f,
                valueLabel = { "${it.roundToInt()}%" },
                onValueChange = { onUpdate(settings.copy(virtualizerPercent = it.roundToInt().coerceIn(0, 100))) },
            )
            GlasmioListRow(
                title = stringResource(R.string.effects_loudness),
                systemName = "speaker.wave.3.fill",
                trailing = {
                    GlasmioSwitch(
                        checked = settings.loudnessEnabled,
                        onCheckedChange = { onUpdate(settings.copy(loudnessEnabled = it)) },
                    )
                },
            )
        }
    }
}

private fun formatGain(db: Float): String {
    val rounded = Math.round(db * 10) / 10f
    return if (rounded > 0) "+${rounded}dB" else "${rounded}dB"
}
