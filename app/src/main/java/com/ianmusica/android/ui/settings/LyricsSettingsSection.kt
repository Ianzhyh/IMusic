package com.ianmusica.android.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.ianmusica.android.domain.LyricFontPreset
import com.ianmusica.android.domain.LyricPhoneticPosition
import com.ianmusica.android.domain.LyricSettings
import com.ianmusica.android.domain.LyricStyle
import com.ianmusica.android.playback.floating.FloatingLyricsPermission
import com.ianmusica.android.ui.components.AppToastManager
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.lyrics.LyricTypography
import com.ianmusica.android.ui.lyrics.rememberResolvedLyricFontFamily
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import io.github.neoruaa.glasmio.ui.glasmioGroupedListSeparator
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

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
    val coroutineScope = rememberCoroutineScope()
    val karaokeLabel = stringResource(R.string.lyrics_style_karaoke)
    val jellyLabel = stringResource(R.string.lyrics_style_jelly)
    val fontAppleLabel = stringResource(R.string.lyrics_font_preset_apple)
    val fontSystemLabel = stringResource(R.string.lyrics_font_preset_system)
    val fontCustomImportedToast = stringResource(R.string.lyrics_font_import_ok)
    val fontCustomFailedToast = stringResource(R.string.lyrics_font_import_fail)
    val fontCustomClearedToast = stringResource(R.string.lyrics_font_cleared_toast)
    val fontImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val imported = LyricTypography.importCustomFontFromUri(context, uri)
                if (imported != null) {
                    onSave(
                        settings.copy(
                            fontPreset = LyricFontPreset.CUSTOM,
                            customFontPath = imported.path,
                            customFontName = imported.displayName,
                        ),
                    )
                    AppToastManager.show(fontCustomImportedToast)
                } else {
                    AppToastManager.show(fontCustomFailedToast)
                }
            }
        }
    }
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
                    title = stringResource(R.string.floating_lyrics_follow_theme_color),
                    subtitle = stringResource(R.string.floating_lyrics_follow_theme_color_desc),
                    systemName = "paintpalette",
                    trailing = {
                        GlasmioSwitch(
                            checked = floatingLyrics.followThemeColor,
                            onCheckedChange = { follow ->
                                onSaveFloatingLyrics(floatingLyrics.copy(followThemeColor = follow))
                            },
                        )
                    },
                )
                if (!floatingLyrics.followThemeColor) {
                    val sanitizedArgb = FloatingLyricsSettings.sanitizeOpaqueArgb(floatingLyrics.customColorArgb)
                    val (curHue, curSat, curLight) = remember(sanitizedArgb) {
                        argbToHsl(sanitizedArgb)
                    }
                    FloatingLyricsCustomColorRow(
                        selectedArgb = sanitizedArgb,
                        onSelectArgb = { argb ->
                            onSaveFloatingLyrics(
                                floatingLyrics.copy(
                                    followThemeColor = false,
                                    customColorArgb = argb,
                                ).sanitized(),
                            )
                        },
                    )
                    GlasmioSettingsSliderRow(
                        title = stringResource(R.string.floating_lyrics_custom_hue),
                        description = stringResource(R.string.floating_lyrics_custom_hue_desc),
                        value = curHue,
                        valueRange = 0f..360f,
                        valueLabel = { "%.0f°".format(it) },
                        onValueChange = { newHue ->
                            // 若当前为纯白/低饱和，拖动色相时自动赋予通透高饱和与明度，所见即所得
                            val nextSat = max(curSat, 0.84f)
                            val nextLight = curLight.coerceIn(0.48f, 0.76f)
                            val nextArgb = hslToOpaqueArgb(newHue, nextSat, nextLight)
                            onSaveFloatingLyrics(
                                floatingLyrics.copy(
                                    followThemeColor = false,
                                    customColorArgb = nextArgb,
                                ).sanitized(),
                            )
                        },
                    )
                    GlasmioSettingsSliderRow(
                        title = stringResource(R.string.floating_lyrics_custom_brightness),
                        description = stringResource(R.string.floating_lyrics_custom_brightness_desc),
                        value = curLight,
                        valueRange = 0.35f..1.0f,
                        valueLabel = { "%.0f%%".format(it * 100f) },
                        onValueChange = { newLight ->
                            val nextSat = if (newLight >= 0.99f) 0f else max(curSat, 0.78f)
                            val nextArgb = hslToOpaqueArgb(curHue, nextSat, newLight)
                            onSaveFloatingLyrics(
                                floatingLyrics.copy(
                                    followThemeColor = false,
                                    customColorArgb = nextArgb,
                                ).sanitized(),
                            )
                        },
                    )
                }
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
            val hasCustomFont = settings.customFontPath.isNotBlank()
            val customOptionLabel = if (hasCustomFont) {
                settings.customFontName.ifBlank { stringResource(R.string.lyrics_font_preset_custom) }
            } else {
                stringResource(R.string.lyrics_font_preset_custom)
            }
            val fontOptions = buildList {
                add(LyricFontPreset.APPLE to fontAppleLabel)
                add(LyricFontPreset.SYSTEM to fontSystemLabel)
                if (hasCustomFont) {
                    add(LyricFontPreset.CUSTOM to customOptionLabel)
                }
            }
            val currentFontLabel = when (settings.fontPreset) {
                LyricFontPreset.APPLE -> fontAppleLabel
                LyricFontPreset.SYSTEM -> fontSystemLabel
                LyricFontPreset.CUSTOM -> if (hasCustomFont) customOptionLabel else fontAppleLabel
            }
            SettingsChoiceRow(
                title = stringResource(R.string.lyrics_font_preset_title),
                description = stringResource(R.string.lyrics_font_preset_desc),
                valueLabel = currentFontLabel,
                options = fontOptions,
                current = if (settings.fontPreset == LyricFontPreset.CUSTOM && !hasCustomFont) {
                    LyricFontPreset.APPLE
                } else {
                    settings.fontPreset
                },
                sfSymbol = "textformat",
                onSelect = { preset -> onSave(settings.copy(fontPreset = preset)) },
            )
            GlasmioListRow(
                title = stringResource(R.string.lyrics_font_import_title),
                subtitle = if (hasCustomFont) {
                    stringResource(R.string.lyrics_font_import_current_desc, customOptionLabel)
                } else {
                    stringResource(R.string.lyrics_font_import_desc)
                },
                systemName = "folder.badge.plus",
                titleColor = colors.accent,
                showDisclosure = false,
                onClick = {
                    fontImportLauncher.launch(
                        arrayOf(
                            "font/ttf",
                            "font/otf",
                            "font/collection",
                            "application/x-font-ttf",
                            "application/x-font-opentype",
                            "application/octet-stream",
                            "*/*",
                        ),
                    )
                },
            )
            if (hasCustomFont) {
                GlasmioListRow(
                    title = stringResource(R.string.lyrics_font_clear_custom),
                    systemName = "trash",
                    titleColor = colors.destructive,
                    showDisclosure = false,
                    onClick = {
                        coroutineScope.launch {
                            LyricTypography.clearCustomFonts(context)
                            onSave(
                                settings.copy(
                                    fontPreset = LyricFontPreset.APPLE,
                                    customFontPath = "",
                                    customFontName = "",
                                ),
                            )
                            AppToastManager.show(fontCustomClearedToast)
                        }
                    },
                )
            }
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
                subtitle = stringResource(R.string.lyrics_show_phonetic_desc),
                systemName = "character.phonetic",
                trailing = {
                    GlasmioSwitch(
                        checked = settings.showPhonetic,
                        onCheckedChange = { onSave(settings.copy(showPhonetic = it)) },
                    )
                },
            )
            if (settings.showPhonetic) {
                val autoLabel = stringResource(R.string.lyrics_phonetic_position_auto)
                val belowLabel = stringResource(R.string.lyrics_phonetic_position_below)
                val aboveLabel = stringResource(R.string.lyrics_phonetic_position_above)
                val currentLabel = when (settings.phoneticPosition) {
                    LyricPhoneticPosition.AUTO -> autoLabel
                    LyricPhoneticPosition.BELOW_LINE -> belowLabel
                    LyricPhoneticPosition.ABOVE_SYLLABLE -> aboveLabel
                }
                SettingsChoiceRow(
                    title = stringResource(R.string.lyrics_phonetic_position_title),
                    description = stringResource(R.string.lyrics_phonetic_position_desc),
                    valueLabel = currentLabel,
                    options = listOf(
                        LyricPhoneticPosition.AUTO to autoLabel,
                        LyricPhoneticPosition.BELOW_LINE to belowLabel,
                        LyricPhoneticPosition.ABOVE_SYLLABLE to aboveLabel,
                    ),
                    current = settings.phoneticPosition,
                    sfSymbol = "text.alignleft",
                    onSelect = { onSave(settings.copy(phoneticPosition = it)) },
                )
            }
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
    val previewDisplayFont = rememberResolvedLyricFontFamily(
        preset = settings.fontPreset,
        customFontPath = settings.customFontPath,
        isDisplay = true,
    )
    val previewBodyFont = rememberResolvedLyricFontFamily(
        preset = settings.fontPreset,
        customFontPath = settings.customFontPath,
        isDisplay = false,
    )
    val previewMainTracking = LyricTypography.mainLetterSpacing(settings.fontPreset)
    val previewSubTracking = LyricTypography.secondaryLetterSpacing(settings.fontPreset)
    val previewFeatures = LyricTypography.fontFeatureSettings(settings.fontPreset)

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
                    fontFamily = previewDisplayFont,
                    fontSize = inactivePreviewSp.sp,
                    fontWeight = settings.inactiveFontWeight,
                    lineHeight = settings.lineHeightEm.em,
                    letterSpacing = previewMainTracking,
                    fontFeatureSettings = previewFeatures,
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

            // 当前焦点行 + 可选注音（AUTO 随译文自动切顶标/行下，或按用户显式选择）+ 可选译文
            val previewPhoneticAbove = settings.showPhonetic && (
                settings.phoneticPosition == LyricPhoneticPosition.ABOVE_SYLLABLE ||
                    (settings.phoneticPosition == LyricPhoneticPosition.AUTO && settings.showTranslation)
                )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (previewPhoneticAbove) {
                    Text(
                        text = stringResource(R.string.lyrics_preview_line_phonetic),
                        style = TextStyle(
                            fontFamily = previewBodyFont,
                            fontSize = (activePreviewSp * 0.44f).coerceIn(10f, 13f).sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.02.em,
                            fontFeatureSettings = previewFeatures,
                        ),
                        color = Color.White.copy(alpha = 0.62f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = stringResource(R.string.lyrics_preview_line_active),
                    style = TextStyle(
                        fontFamily = previewDisplayFont,
                        fontSize = activePreviewSp.sp,
                        fontWeight = settings.activeFontWeight,
                        lineHeight = settings.lineHeightEm.em,
                        letterSpacing = previewMainTracking,
                        fontFeatureSettings = previewFeatures,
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
                            fontFamily = previewBodyFont,
                            fontSize = transPreviewSp.sp,
                            fontWeight = settings.translationFontWeight,
                            lineHeight = 1.20.em,
                            letterSpacing = previewSubTracking,
                            fontFeatureSettings = previewFeatures,
                        ),
                        color = Color.White.copy(alpha = 0.48f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (settings.showPhonetic && !previewPhoneticAbove) {
                    Text(
                        text = stringResource(R.string.lyrics_preview_line_phonetic),
                        style = TextStyle(
                            fontFamily = previewBodyFont,
                            fontSize = (transPreviewSp * 0.94f).coerceIn(10f, 18f).sp,
                            fontWeight = settings.translationFontWeight,
                            lineHeight = 1.20.em,
                            letterSpacing = previewSubTracking,
                            fontFeatureSettings = previewFeatures,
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
                    fontFamily = previewDisplayFont,
                    fontSize = inactivePreviewSp.sp,
                    fontWeight = settings.inactiveFontWeight,
                    lineHeight = settings.lineHeightEm.em,
                    letterSpacing = previewMainTracking,
                    fontFeatureSettings = previewFeatures,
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
private fun FloatingLyricsCustomColorRow(
    selectedArgb: Long,
    onSelectArgb: (Long) -> Unit,
) {
    val colors = LocalGlassColors.current
    val hexText = remember(selectedArgb) {
        "#%06X".format(selectedArgb and 0x00FFFFFFL)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glasmioGroupedListSeparator(colors.separator, visible = true, horizontalInset = 16.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.floating_lyrics_custom_color_title),
                    style = IosTypography.body,
                    color = colors.content,
                )
                Text(
                    text = stringResource(R.string.floating_lyrics_custom_color_desc),
                    style = IosTypography.caption1,
                    color = colors.secondaryContent,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(Capsule())
                    .background(colors.content.copy(alpha = 0.08f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(Color(selectedArgb))
                        .border(0.75.dp, colors.content.copy(alpha = 0.28f), CircleShape),
                )
                Text(
                    text = hexText,
                    style = IosTypography.caption1,
                    fontWeight = FontWeight.Medium,
                    color = colors.secondaryContent,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FloatingLyricsSettings.COLOR_PRESETS.forEach { presetArgb ->
                val isSelected = selectedArgb == presetArgb
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .then(
                            if (isSelected) {
                                Modifier.border(2.dp, colors.accent, CircleShape)
                            } else {
                                Modifier.border(0.8.dp, colors.content.copy(alpha = 0.18f), CircleShape)
                            },
                        )
                        .padding(if (isSelected) 3.5.dp else 1.dp)
                        .clip(CircleShape)
                        .background(Color(presetArgb))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = { onSelectArgb(presetArgb) },
                        ),
                )
            }
        }
    }
}

private fun argbToHsl(argb: Long): Triple<Float, Float, Float> {
    val c = Color(argb)
    val r = c.red.coerceIn(0f, 1f)
    val g = c.green.coerceIn(0f, 1f)
    val b = c.blue.coerceIn(0f, 1f)
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val delta = maxC - minC
    val l = (maxC + minC) / 2f
    val s = if (delta < 1e-4f) 0f else delta / (1f - abs(2f * l - 1f))
    val h = when {
        delta < 1e-4f -> 0f
        maxC == r -> 60f * (((g - b) / delta) % 6f)
        maxC == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    return Triple(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
}

private fun hslToOpaqueArgb(h: Float, s: Float, l: Float): Long {
    val hue = ((h % 360f) + 360f) % 360f
    val sat = s.coerceIn(0f, 1f)
    val light = l.coerceIn(0f, 1f)
    val c = (1f - abs(2f * light - 1f)) * sat
    val x = c * (1f - abs(((hue / 60f) % 2f) - 1f))
    val m = light - c / 2f
    val (r1, g1, b1) = when {
        hue < 60f -> Triple(c, x, 0f)
        hue < 120f -> Triple(x, c, 0f)
        hue < 180f -> Triple(0f, c, x)
        hue < 240f -> Triple(0f, x, c)
        hue < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val color = Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = 1f,
    )
    return FloatingLyricsSettings.sanitizeOpaqueArgb(color.toArgb().toLong() and 0xFFFFFFFFL)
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
