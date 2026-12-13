package com.ianmusica.android.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import com.ianmusica.android.domain.LyricSettings
import com.ianmusica.android.domain.LyricStyle
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle
import io.github.neoruaa.glasmio.ui.GlasmioSwitch

/**
 * 「歌词」设置分组 —— 纯 Glasmio 原生分组列表 + 液态开关/滑块/菜单。
 */
@Composable
internal fun LyricsSettingsSection(
    settings: LyricSettings,
    @Suppress("UNUSED_PARAMETER") backdrop: Backdrop?,
    onSave: (LyricSettings) -> Unit,
) {
    val colors = LocalGlassColors.current
    val karaokeLabel = stringResource(R.string.lyrics_style_karaoke)
    val jellyLabel = stringResource(R.string.lyrics_style_jelly)

    Column(modifier = Modifier.fillMaxWidth()) {
        GlasmioGroupedList {
            SettingsChoiceRow(
                title = stringResource(R.string.lyrics_style),
                description = stringResource(R.string.lyrics_style_desc),
                valueLabel = if (settings.style == LyricStyle.KARAOKE) karaokeLabel else jellyLabel,
                options = listOf(
                    LyricStyle.KARAOKE to karaokeLabel,
                    LyricStyle.JELLY to jellyLabel,
                ),
                current = settings.style,
                sfSymbol = "sparkles",
                showTopSeparator = false,
                onSelect = { onSave(settings.copy(style = it)) },
            )
            GlasmioSettingsSliderRow(
                title = stringResource(R.string.lyrics_font_scale),
                description = stringResource(R.string.lyrics_font_scale_desc),
                systemName = "textformat.size",
                value = settings.fontScale,
                valueRange = LyricSettings.MIN_FONT_SCALE..LyricSettings.MAX_FONT_SCALE,
                valueLabel = { "%.0f%%".format(it * 100) },
                onValueChange = { onSave(settings.copy(fontScale = it)) },
            )
            GlasmioSettingsSliderRow(
                title = stringResource(R.string.lyrics_active_size),
                description = stringResource(R.string.lyrics_active_size_desc),
                value = settings.activeSizeSp,
                valueRange = LyricSettings.MIN_ACTIVE_SP..LyricSettings.MAX_ACTIVE_SP,
                valueLabel = { "%.0f sp".format(it) },
                onValueChange = { onSave(settings.copy(activeSizeSp = it)) },
            )
            GlasmioSettingsSliderRow(
                title = stringResource(R.string.lyrics_inactive_size),
                description = stringResource(R.string.lyrics_inactive_size_desc),
                value = settings.inactiveSizeSp,
                valueRange = LyricSettings.MIN_INACTIVE_SP..LyricSettings.MAX_INACTIVE_SP,
                valueLabel = { "%.0f sp".format(it) },
                onValueChange = { onSave(settings.copy(inactiveSizeSp = it)) },
            )
            GlasmioSettingsSliderRow(
                title = stringResource(R.string.lyrics_translation_size),
                description = stringResource(R.string.lyrics_translation_size_desc),
                value = settings.translationSizeSp,
                valueRange = LyricSettings.MIN_TRANSLATION_SP..LyricSettings.MAX_TRANSLATION_SP,
                valueLabel = { "%.0f sp".format(it) },
                onValueChange = { onSave(settings.copy(translationSizeSp = it)) },
            )
            SettingsChoiceRow(
                title = stringResource(R.string.lyrics_weight_active),
                valueLabel = weightLabel(settings.activeWeight),
                options = LyricSettings.WEIGHT_STEPS.map { it to weightLabel(it) },
                current = settings.activeWeight,
                sfSymbol = "bold",
                onSelect = { onSave(settings.copy(activeWeight = it)) },
            )
            SettingsChoiceRow(
                title = stringResource(R.string.lyrics_weight_inactive),
                valueLabel = weightLabel(settings.inactiveWeight),
                options = LyricSettings.WEIGHT_STEPS.map { it to weightLabel(it) },
                current = settings.inactiveWeight,
                onSelect = { onSave(settings.copy(inactiveWeight = it)) },
            )
            SettingsChoiceRow(
                title = stringResource(R.string.lyrics_weight_translation),
                valueLabel = weightLabel(settings.translationWeight),
                options = LyricSettings.WEIGHT_STEPS.map { it to weightLabel(it) },
                current = settings.translationWeight,
                onSelect = { onSave(settings.copy(translationWeight = it)) },
            )
            GlasmioSettingsSliderRow(
                title = stringResource(R.string.lyrics_line_height),
                description = stringResource(R.string.lyrics_line_height_desc),
                value = settings.lineHeightEm,
                valueRange = LyricSettings.MIN_LINE_HEIGHT_EM..LyricSettings.MAX_LINE_HEIGHT_EM,
                valueLabel = { "%.2f×".format(it) },
                onValueChange = { onSave(settings.copy(lineHeightEm = it)) },
            )
        }

        GlasmioSectionTitle(stringResource(R.string.lyrics_animation))
        GlasmioGroupedList {
            GlasmioListRow(
                title = stringResource(R.string.lyrics_glow),
                subtitle = stringResource(R.string.lyrics_glow_desc),
                systemName = "sun.max",
                showTopSeparator = false,
                trailing = {
                    GlasmioSwitch(
                        checked = settings.glowEnabled,
                        onCheckedChange = { onSave(settings.copy(glowEnabled = it)) },
                    )
                },
            )
            GlasmioListRow(
                title = stringResource(R.string.lyrics_lift),
                subtitle = stringResource(R.string.lyrics_lift_desc),
                systemName = "arrow.up.circle",
                trailing = {
                    GlasmioSwitch(
                        checked = settings.liftEnabled,
                        onCheckedChange = { onSave(settings.copy(liftEnabled = it)) },
                    )
                },
            )
            GlasmioListRow(
                title = stringResource(R.string.lyrics_long_tone),
                subtitle = stringResource(R.string.lyrics_long_tone_desc),
                systemName = "waveform.path.ecg",
                trailing = {
                    GlasmioSwitch(
                        checked = settings.longToneEnabled,
                        onCheckedChange = { onSave(settings.copy(longToneEnabled = it)) },
                    )
                },
            )
            GlasmioListRow(
                title = stringResource(R.string.lyrics_blur),
                subtitle = stringResource(R.string.lyrics_blur_desc),
                systemName = "drop",
                trailing = {
                    GlasmioSwitch(
                        checked = settings.blurEnabled,
                        onCheckedChange = { onSave(settings.copy(blurEnabled = it)) },
                    )
                },
            )
            if (settings.blurEnabled) {
                GlasmioSettingsSliderRow(
                    title = stringResource(R.string.lyrics_blur_delta),
                    description = stringResource(R.string.lyrics_blur_delta_desc),
                    value = settings.blurDelta,
                    valueRange = LyricSettings.MIN_BLUR_DELTA..LyricSettings.MAX_BLUR_DELTA,
                    valueLabel = { "%.1f dp".format(it) },
                    onValueChange = { onSave(settings.copy(blurDelta = it)) },
                )
            }
            GlasmioSettingsSliderRow(
                title = stringResource(R.string.lyrics_inactive_brightness),
                description = stringResource(R.string.lyrics_inactive_brightness_desc),
                value = settings.inactiveBrightness,
                valueRange = LyricSettings.MIN_INACTIVE_BRIGHTNESS..LyricSettings.MAX_INACTIVE_BRIGHTNESS,
                valueLabel = { "%.0f%%".format(it * 100) },
                onValueChange = { onSave(settings.copy(inactiveBrightness = it)) },
            )
            GlasmioSettingsSliderRow(
                title = stringResource(R.string.lyrics_inactive_scale),
                description = stringResource(R.string.lyrics_inactive_scale_desc),
                value = settings.inactiveScale,
                valueRange = LyricSettings.MIN_INACTIVE_SCALE..LyricSettings.MAX_INACTIVE_SCALE,
                valueLabel = { "%.0f%%".format(it * 100) },
                onValueChange = { onSave(settings.copy(inactiveScale = it)) },
            )
        }

        GlasmioSectionTitle(stringResource(R.string.lyrics_content))
        GlasmioGroupedList {
            GlasmioListRow(
                title = stringResource(R.string.lyrics_show_translation),
                systemName = "translate",
                showTopSeparator = false,
                trailing = {
                    GlasmioSwitch(
                        checked = settings.showTranslation,
                        onCheckedChange = { onSave(settings.copy(showTranslation = it)) },
                    )
                },
            )
            GlasmioListRow(
                title = stringResource(R.string.lyrics_show_phonetic),
                systemName = "character.phonetic",
                trailing = {
                    GlasmioSwitch(
                        checked = settings.showPhonetic,
                        onCheckedChange = { onSave(settings.copy(showPhonetic = it)) },
                    )
                },
            )
        }

        GlasmioSectionTitle(stringResource(R.string.lyrics_layout))
        GlasmioGroupedList {
            GlasmioListRow(
                title = stringResource(R.string.lyrics_auto_follow),
                subtitle = stringResource(R.string.lyrics_auto_follow_desc),
                systemName = "arrow.down.to.line",
                showTopSeparator = false,
                trailing = {
                    GlasmioSwitch(
                        checked = settings.autoFollowEnabled,
                        onCheckedChange = { onSave(settings.copy(autoFollowEnabled = it)) },
                    )
                },
            )
            GlasmioSettingsSliderRow(
                title = stringResource(R.string.lyrics_offset),
                description = stringResource(R.string.lyrics_offset_desc),
                value = settings.offsetDp,
                valueRange = LyricSettings.MIN_OFFSET_DP..LyricSettings.MAX_OFFSET_DP,
                valueLabel = { "%.0f dp".format(it) },
                onValueChange = { onSave(settings.copy(offsetDp = it)) },
            )
            GlasmioSettingsSliderRow(
                title = stringResource(R.string.lyrics_reading_position),
                description = stringResource(R.string.lyrics_reading_position_desc),
                value = settings.readingPosition,
                valueRange = LyricSettings.MIN_READING_POSITION..LyricSettings.MAX_READING_POSITION,
                valueLabel = { "%.0f%%".format(it * 100) },
                onValueChange = { onSave(settings.copy(readingPosition = it)) },
            )
        }

        Spacer(Modifier.height(14.dp))
        GlasmioGroupedList {
            GlasmioListRow(
                title = stringResource(R.string.lyrics_apply_recommended_preset),
                subtitle = stringResource(R.string.lyrics_apply_recommended_preset_desc),
                systemName = "wand.and.stars",
                titleColor = colors.accent,
                showTopSeparator = false,
                showDisclosure = false,
                onClick = { onSave(LyricSettings()) },
            )
            GlasmioListRow(
                title = stringResource(R.string.lyrics_reset),
                systemName = "arrow.counterclockwise",
                titleColor = colors.destructive,
                showDisclosure = false,
                onClick = { onSave(LyricSettings()) },
            )
        }
    }
}

@Composable
private fun weightLabel(weight: Int): String = when (weight) {
    900 -> stringResource(R.string.lyrics_weight_black)
    800 -> stringResource(R.string.lyrics_weight_extrabold)
    700 -> stringResource(R.string.lyrics_weight_bold)
    600 -> stringResource(R.string.lyrics_weight_semibold)
    500 -> stringResource(R.string.lyrics_weight_medium)
    else -> stringResource(R.string.lyrics_weight_thin)
}
