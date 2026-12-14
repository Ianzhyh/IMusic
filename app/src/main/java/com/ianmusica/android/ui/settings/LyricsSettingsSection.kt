package com.ianmusica.android.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ianmusica.android.R
import com.ianmusica.android.domain.FloatingLyricsSettings
import com.ianmusica.android.domain.FloatingLyricsStyle
import com.ianmusica.android.domain.LyricSettings
import com.ianmusica.android.domain.LyricStyle
import com.ianmusica.android.playback.floating.FloatingLyricsPermission
import com.ianmusica.android.ui.components.AppToastManager
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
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
    floatingLyrics: FloatingLyricsSettings,
    @Suppress("UNUSED_PARAMETER") backdrop: Backdrop?,
    onSave: (LyricSettings) -> Unit,
    onSaveFloatingLyrics: (FloatingLyricsSettings) -> Unit,
) {
    val colors = LocalGlassColors.current
    val context = LocalContext.current
    val karaokeLabel = stringResource(R.string.lyrics_style_karaoke)
    val jellyLabel = stringResource(R.string.lyrics_style_jelly)
    val floatingFrostedLabel = stringResource(R.string.floating_lyrics_style_frosted)
    val floatingBorderlessLabel = stringResource(R.string.floating_lyrics_style_borderless)
    val overlayPermissionToast = stringResource(R.string.floating_lyrics_permission_toast)
    val lifecycleOwner = LocalLifecycleOwner.current
    var permissionCheckTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionCheckTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val hasOverlayPermission = remember(permissionCheckTick, floatingLyrics.enabled) {
        FloatingLyricsPermission.hasOverlayPermission(context)
    }
    val needsXiaomiBgPerm = remember(permissionCheckTick, floatingLyrics.enabled) {
        FloatingLyricsPermission.isXiaomiFamilyDevice() &&
            !FloatingLyricsPermission.hasXiaomiBackgroundPopupPermission(context)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // ── 实时歌词排版预览卡（改字号、字重、行高、亮度、景深模糊与译文即时所见即所得）──
        LyricsLivePreviewCard(
            settings = settings,
            weightLabel = weightLabel(settings.activeWeight),
        )
        Spacer(Modifier.height(14.dp))

        // ── 独立悬浮窗桌面歌词分组 ──
        GlasmioSectionTitle(stringResource(R.string.floating_lyrics_section_title))
        GlasmioGroupedList {
            GlasmioListRow(
                title = stringResource(R.string.floating_lyrics_title),
                subtitle = stringResource(R.string.floating_lyrics_desc),
                systemName = "quote.bubble",
                showTopSeparator = false,
                trailing = {
                    GlasmioSwitch(
                        checked = floatingLyrics.enabled,
                        onCheckedChange = { enabled ->
                            if (enabled && !FloatingLyricsPermission.hasOverlayPermission(context)) {
                                onSaveFloatingLyrics(floatingLyrics.copy(enabled = true, locked = false))
                                AppToastManager.show(overlayPermissionToast)
                                FloatingLyricsPermission.openOverlayPermissionSettings(context)
                            } else {
                                onSaveFloatingLyrics(
                                    floatingLyrics.copy(
                                        enabled = enabled,
                                        locked = if (!enabled) false else floatingLyrics.locked,
                                    ),
                                )
                            }
                        },
                    )
                },
            )
            if (floatingLyrics.enabled && !hasOverlayPermission) {
                GlasmioListRow(
                    title = stringResource(R.string.floating_lyrics_grant_permission),
                    subtitle = stringResource(R.string.floating_lyrics_grant_permission_desc),
                    systemName = "exclamationmark.triangle.fill",
                    titleColor = colors.accent,
                    onClick = { FloatingLyricsPermission.openOverlayPermissionSettings(context) },
                )
            }
            if (floatingLyrics.enabled && needsXiaomiBgPerm) {
                GlasmioListRow(
                    title = stringResource(R.string.floating_lyrics_xiaomi_bg_permission),
                    subtitle = stringResource(R.string.floating_lyrics_xiaomi_bg_permission_desc),
                    systemName = "gearshape",
                    titleColor = colors.accent,
                    onClick = { FloatingLyricsPermission.openXiaomiPermissionEditor(context) },
                )
            }
            if (floatingLyrics.enabled) {
                SettingsChoiceRow(
                    title = stringResource(R.string.floating_lyrics_style_title),
                    description = stringResource(R.string.floating_lyrics_style_desc),
                    valueLabel = if (floatingLyrics.style == FloatingLyricsStyle.FROSTED_CAPSULE) {
                        floatingFrostedLabel
                    } else {
                        floatingBorderlessLabel
                    },
                    options = listOf(
                        FloatingLyricsStyle.FROSTED_CAPSULE to floatingFrostedLabel,
                        FloatingLyricsStyle.BORDERLESS_GLOW to floatingBorderlessLabel,
                    ),
                    current = floatingLyrics.style,
                    sfSymbol = "sparkles",
                    onSelect = { onSaveFloatingLyrics(floatingLyrics.copy(style = it)) },
                )
                GlasmioListRow(
                    title = stringResource(R.string.floating_lyrics_show_translation),
                    subtitle = stringResource(R.string.floating_lyrics_show_translation_desc),
                    systemName = "translate",
                    trailing = {
                        GlasmioSwitch(
                            checked = floatingLyrics.showTranslation,
                            onCheckedChange = { onSaveFloatingLyrics(floatingLyrics.copy(showTranslation = it)) },
                        )
                    },
                )
                GlasmioSettingsSliderRow(
                    title = stringResource(R.string.floating_lyrics_font_size),
                    description = stringResource(R.string.floating_lyrics_font_size_desc),
                    systemName = "textformat.size",
                    value = floatingLyrics.fontSizeSp,
                    valueRange = FloatingLyricsSettings.MIN_FONT_SP..FloatingLyricsSettings.MAX_FONT_SP,
                    valueLabel = { "%.0f sp".format(it) },
                    onValueChange = { onSaveFloatingLyrics(floatingLyrics.copy(fontSizeSp = it)) },
                )
                if (floatingLyrics.style == FloatingLyricsStyle.FROSTED_CAPSULE) {
                    GlasmioSettingsSliderRow(
                        title = stringResource(R.string.floating_lyrics_bg_opacity),
                        description = stringResource(R.string.floating_lyrics_bg_opacity_desc),
                        value = floatingLyrics.backgroundAlpha,
                        valueRange = FloatingLyricsSettings.MIN_BG_ALPHA..FloatingLyricsSettings.MAX_BG_ALPHA,
                        valueLabel = { "%.0f%%".format(it * 100) },
                        onValueChange = { onSaveFloatingLyrics(floatingLyrics.copy(backgroundAlpha = it)) },
                    )
                }
                GlasmioListRow(
                    title = stringResource(R.string.floating_lyrics_lock_title),
                    subtitle = stringResource(R.string.floating_lyrics_lock_desc),
                    systemName = if (floatingLyrics.locked) "lock.fill" else "lock.open.fill",
                    trailing = {
                        GlasmioSwitch(
                            checked = floatingLyrics.locked,
                            onCheckedChange = { onSaveFloatingLyrics(floatingLyrics.copy(locked = it)) },
                        )
                    },
                )
            }
        }
        Spacer(Modifier.height(14.dp))

        GlasmioSectionTitle(stringResource(R.string.lyrics_in_app_section_title))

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
private fun LyricsLivePreviewCard(
    settings: LyricSettings,
    weightLabel: String,
) {
    val colors = LocalGlassColors.current
    val density = LocalDensity.current
    val cardShape = remember { ContinuousRoundedRectangle(22.dp) }
    // 预览卡按紧凑比例映射字号（0.76×），确保在设置页内完整呈现三行景深层次
    val previewScale = 0.76f
    val activePreviewSp = (settings.activeSp * previewScale).coerceIn(16f, 34f)
    val inactivePreviewSp = (settings.inactiveSp * previewScale).coerceIn(14f, 30f)
    val transPreviewSp = (settings.translationSp * previewScale).coerceIn(11f, 20f)
    val blurPx = if (settings.blurEnabled) {
        with(density) { settings.blurDelta.dp.toPx() }.coerceIn(0f, 14f)
    } else 0f
    val blurEffect = remember(blurPx) {
        if (blurPx > 0.5f) BlurEffect(blurPx, blurPx, TileMode.Clamp) else null
    }
    val glowShadow = remember(settings.glowEnabled) {
        if (settings.glowEnabled) {
            Shadow(color = Color.White.copy(alpha = 0.40f), offset = Offset.Zero, blurRadius = 8f)
        } else Shadow.None
    }
    val inactivePreviewAlpha = (settings.inactiveBrightness * 0.72f).coerceIn(0.14f, 0.80f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF14151B),
                        Color(0xFF1C1F2B),
                    ),
                ),
            )
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        colors.accent.copy(alpha = 0.24f),
                        Color.Transparent,
                    ),
                ),
            )
            .homeArtworkBorder(cardShape)
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.lyrics_preview_title),
                    style = IosTypography.caption1,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.58f),
                )
                Box(
                    modifier = Modifier
                        .clip(Capsule())
                        .background(Color.White.copy(alpha = 0.12f))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "%.0fsp · %s · %.2f×".format(settings.activeSp, weightLabel, settings.lineHeightEm),
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.Both,
                            ),
                        ),
                        color = Color.White.copy(alpha = 0.84f),
                        maxLines = 1,
                    )
                }
            }

            // 上一句（非焦点行：景深模糊 + 缩放 + 亮度）
            Text(
                text = stringResource(R.string.lyrics_preview_line_prev),
                style = TextStyle(
                    fontSize = inactivePreviewSp.sp,
                    fontWeight = settings.inactiveFontWeight,
                    lineHeight = settings.lineHeightEm.em,
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer {
                    alpha = inactivePreviewAlpha
                    scaleX = settings.inactiveScale
                    scaleY = settings.inactiveScale
                    transformOrigin = TransformOrigin(0f, 1f)
                    renderEffect = blurEffect
                },
            )

            // 当前焦点行 + 可选译文
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.lyrics_preview_line_active),
                    style = TextStyle(
                        fontSize = activePreviewSp.sp,
                        fontWeight = settings.activeFontWeight,
                        lineHeight = settings.lineHeightEm.em,
                        letterSpacing = (-0.01).em,
                        shadow = glowShadow,
                    ),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (settings.showTranslation) {
                    Text(
                        text = stringResource(R.string.lyrics_preview_line_translation),
                        style = TextStyle(
                            fontSize = transPreviewSp.sp,
                            fontWeight = settings.translationFontWeight,
                            lineHeight = 1.20.em,
                        ),
                        color = Color.White.copy(alpha = 0.48f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 下一句（非焦点行）
            Text(
                text = stringResource(R.string.lyrics_preview_line_next),
                style = TextStyle(
                    fontSize = inactivePreviewSp.sp,
                    fontWeight = settings.inactiveFontWeight,
                    lineHeight = settings.lineHeightEm.em,
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer {
                    alpha = (inactivePreviewAlpha * 0.90f).coerceIn(0.12f, 0.78f)
                    scaleX = settings.inactiveScale
                    scaleY = settings.inactiveScale
                    transformOrigin = TransformOrigin(0f, 1f)
                    renderEffect = blurEffect
                },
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
