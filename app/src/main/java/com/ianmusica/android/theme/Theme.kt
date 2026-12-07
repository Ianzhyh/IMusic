package com.ianmusica.android.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.ianmusica.android.theme.color.ColorExtractionUtils
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.GlassColors
import io.github.neoruaa.glasmio.core.GlassDimensions
import io.github.neoruaa.glasmio.core.GlasmioShapes
import io.github.neoruaa.glasmio.core.GlasmioSpacing
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.LocalGlassContentColor
import io.github.neoruaa.glasmio.core.LocalGroupedListIconColor
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.core.glasmioTypography
import io.github.neoruaa.glasmio.icons.GlasmioIconProvider

data class MelodixExtendedColors(
    val surfaceSecondary: Color,
    val surfaceTertiary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val separator: Color,
    val accent: Color,
    /**
     * 静态品牌主色。**不要用它做激活态/进度条/选中色** ——
     * 那些地方请用 `IanMusicTheme.primary`（封面驱动的动态主色）。
     */
    val primary: Color,
    /** 静态主色浅色变体。动态版本请用 `IanMusicTheme.primaryLight`。 */
    val primaryLight: Color,
    val glassBg: Color,
    val glassBgHeavy: Color,
    val glassBorder: Color,
    val glassBorderHeavy: Color,
    val surfaceHover: Color,
    val surfaceActive: Color,
    val bgCard: Color,
    val bgElevated: Color,
    val surfaceVariant: Color,
    val borderImage: Color,
    val icon: Color,
    val iconActive: Color,
    val iconDisabled: Color
)

val LocalMelodixExtendedColors = staticCompositionLocalOf {
    darkExtendedColors()
}

// 保留旧名称 typealias
typealias AppleMusicExtendedColors = MelodixExtendedColors
val LocalAppleMusicExtendedColors = LocalMelodixExtendedColors

/**
 * 动态主色（可随封面变化）。
 */
val LocalMelodixPrimary = compositionLocalOf { MelodixColors.Primary }

/**
 * 主色浅色变体（向白色插值 20%）。
 */
internal fun primaryLightOf(primary: Color): Color = lerp(primary, Color.White, 0.2f)

private fun darkExtendedColors(accent: Color = MelodixColors.Primary): MelodixExtendedColors =
    MelodixExtendedColors(
        surfaceSecondary = Color(0xFF1C1C1E),
        surfaceTertiary = Color(0xFF2C2C2E),
        textPrimary = Color.White,
        textSecondary = Color(0xB2EBEBF5),
        textTertiary = Color(0x66EBEBF5),
        separator = Color(0x2BFFFFFF),
        accent = accent,
        primary = MelodixColors.Primary,
        primaryLight = MelodixColors.PrimaryLight,
        glassBg = Color(0xFF1C1C1E).copy(alpha = 0.65f),
        glassBgHeavy = Color(0xFF1C1C1E).copy(alpha = 0.82f),
        glassBorder = Color.White.copy(alpha = 0.12f),
        glassBorderHeavy = Color.White.copy(alpha = 0.18f),
        surfaceHover = Color.White.copy(alpha = 0.08f),
        surfaceActive = Color.White.copy(alpha = 0.14f),
        bgCard = Color(0xFF1C1C1E),
        bgElevated = Color(0xFF1C1C1E),
        surfaceVariant = Color(0xFF2C2C2E),
        borderImage = Color(0xFF8E8E93).copy(alpha = 0.30f),
        icon = Color.White.copy(alpha = 0.78f),
        iconActive = Color.White,
        iconDisabled = Color.White.copy(alpha = 0.32f),
    )

private fun lightExtendedColors(accent: Color = MelodixColors.Primary): MelodixExtendedColors =
    MelodixExtendedColors(
        surfaceSecondary = Color(0xFFE5E5EA),
        surfaceTertiary = Color(0xFFD1D1D6),
        textPrimary = Color.Black,
        textSecondary = Color(0x993C3C43),
        textTertiary = Color(0x4D3C3C43),
        separator = Color(0x263C3C43),
        accent = accent,
        primary = MelodixColors.Primary,
        primaryLight = MelodixColors.PrimaryLight,
        glassBg = Color.White.copy(alpha = 0.72f),
        glassBgHeavy = Color.White.copy(alpha = 0.86f),
        glassBorder = Color.Black.copy(alpha = 0.06f),
        glassBorderHeavy = Color.Black.copy(alpha = 0.10f),
        surfaceHover = Color(0x14747480),
        surfaceActive = Color(0x24747480),
        bgCard = Color.White,
        bgElevated = Color.White,
        surfaceVariant = Color(0xFFE5E5EA),
        borderImage = Color(0xFF8E8E93).copy(alpha = 0.12f),
        icon = Color.Black.copy(alpha = 0.72f),
        iconActive = Color.Black,
        iconDisabled = Color.Black.copy(alpha = 0.30f),
    )

private fun melodixColorScheme(
    darkTheme: Boolean,
    accent: Color,
    onAccent: Color,
): ColorScheme =
    if (darkTheme) {
        darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accent.copy(alpha = 0.26f),
            secondary = Color(0xFF1C1C1E),
            onSecondary = Color.White,
            tertiary = Color(0xFF2C2C2E),
            background = Color.Black,
            onBackground = Color.White,
            surface = Color.Black,
            onSurface = Color.White,
            surfaceVariant = Color(0xFF1C1C1E),
            onSurfaceVariant = Color(0xB2EBEBF5),
            surfaceDim = Color.Black,
            surfaceBright = Color(0xFF2C2C2E),
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF1C1C1E),
            surfaceContainer = Color(0xFF1C1C1E),
            surfaceContainerHigh = Color(0xFF2C2C2E),
            surfaceContainerHighest = Color(0xFF3A3A3C),
            outline = Color(0xFF8E8E93),
            outlineVariant = Color(0x2BFFFFFF),
            error = Color(0xFFFF4245),
            onError = Color.White,
        )
    } else {
        val groupedBackground = Color(0xFFF2F2F7)
        lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = accent.copy(alpha = 0.16f),
            secondary = Color(0xFFE5E5EA),
            onSecondary = Color.Black,
            tertiary = Color(0xFFD1D1D6),
            background = groupedBackground,
            onBackground = Color.Black,
            surface = Color.White,
            onSurface = Color.Black,
            surfaceVariant = groupedBackground,
            onSurfaceVariant = Color(0x993C3C43),
            outline = Color(0xFF8E8E93),
            outlineVariant = Color(0xFFE6E6E6),
            error = Color(0xFFFF383C),
            onError = Color.White,
        )
    }

private val DefaultIanIconTint: @Composable () -> Color = {
    // GlassSurface（含 GlasmioButton(Prominent)）显式注入 LocalGlassContentColor，
    // 优先级必须高于外层 GlasmioGroupedList 的 LocalGroupedListIconColor，避免强调按钮内图标与底色同色隐身
    LocalGlassContentColor.current
        ?: LocalGroupedListIconColor.current
        ?: LocalGlassColors.current.content
}

/**
 * Melodix 主题 —— 对齐 MeiloX `MusicTheme` + Glasmio iOS 27 光学材质体系。
 *
 * - 深色模式：纯黑画布 `#000000` + `#1C1C1E` 分组浮卡；
 * - 浅色模式：iOS 分组灰 `#F2F2F7` + 纯白 `#FFFFFF` 分组浮卡；
 * - 玻璃表面与圆角完全交给 Glasmio 原生光学令牌（`defaultGlassColors` + `GlassDimensions()`），
 *   消除暗蓝重底与 Material 混搭带来的割裂感。
 */
@Composable
fun MelodixTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeColor: Color = MelodixColors.Primary,
    glassAppearance: GlassAppearance = glasmioAppearance,
    content: @Composable () -> Unit,
) {
    val isDynamicCoverAccent = themeColor != MelodixColors.Primary
    val correctedTargetAccent = remember(themeColor, darkTheme, isDynamicCoverAccent) {
        if (isDynamicCoverAccent) ColorExtractionUtils.themeAccentColor(themeColor, darkTheme)
        else themeColor
    }
    val onAccent = remember(correctedTargetAccent, isDynamicCoverAccent) {
        if (isDynamicCoverAccent) ColorExtractionUtils.accentContentColor(correctedTargetAccent)
        else Color.White
    }

    val animatedPrimary by animateColorAsState(
        targetValue = correctedTargetAccent,
        animationSpec = tween(durationMillis = 600),
        label = "melodix-theme-color",
    )

    // MaterialTheme 的 colorScheme 走 staticCompositionLocal，只传目标色避免逐帧整棵子树重组
    val colorScheme = remember(darkTheme, correctedTargetAccent, onAccent) {
        melodixColorScheme(darkTheme, correctedTargetAccent, onAccent)
    }
    val glassColors = remember(darkTheme, correctedTargetAccent) {
        defaultGlassColors(isDark = darkTheme, accent = correctedTargetAccent)
    }
    val typography = remember { glasmioTypography() }
    val extendedColors = remember(darkTheme, correctedTargetAccent) {
        if (darkTheme) darkExtendedColors(correctedTargetAccent)
        else lightExtendedColors(correctedTargetAccent)
    }

    CompositionLocalProvider(
        LocalMelodixExtendedColors provides extendedColors,
        LocalMelodixPrimary provides animatedPrimary,
    ) {
        GlasmioTheme(
            isDark = darkTheme,
            colorScheme = colorScheme,
            typography = typography,
            colors = glassColors,
            appearance = glassAppearance,
            dimensions = glasmioDimensions,
            shapes = glasmioShapes,
            spacing = glasmioSpacing,
        ) {
            GlasmioIconProvider(defaultTint = DefaultIanIconTint) {
                CompositionLocalProvider(
                    LocalContentColor provides colorScheme.onBackground,
                    LocalTextStyle provides typography.bodyLarge,
                    content = content,
                )
            }
        }
    }
}

@Composable
fun IanMusicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeColor: Color = MelodixColors.Primary,
    glassAppearance: GlassAppearance = glasmioAppearance,
    content: @Composable () -> Unit,
) = MelodixTheme(
    darkTheme = darkTheme,
    themeColor = themeColor,
    glassAppearance = glassAppearance,
    content = content,
)

object IanMusicTheme {
    val extendedColors: MelodixExtendedColors
        @Composable get() = LocalMelodixExtendedColors.current

    /** 动态主色：激活态、进度条、选中项统一用它。 */
    val primary: Color
        @Composable get() = LocalMelodixPrimary.current

    /** 主色浅色变体。 */
    val primaryLight: Color
        @Composable get() = primaryLightOf(LocalMelodixPrimary.current)
}

object MelodixThemeAccessor {
    val extendedColors: MelodixExtendedColors
        @Composable get() = LocalMelodixExtendedColors.current

    val primary: Color
        @Composable get() = LocalMelodixPrimary.current

    val primaryLight: Color
        @Composable get() = primaryLightOf(LocalMelodixPrimary.current)
}

/** 当前实际生效的主题是否为浅色。 */
@Composable
fun isLightThemeNow(): Boolean =
    !LocalGlassColors.current.isDark

// ── Glasmio 令牌桥接 ─────────────────────────────────────────────────────────

/** 使用 Glasmio 原生光学色板，保证玻璃通透度、对比度与 iOS 27 一致。 */
fun glasmioGlassColors(dark: Boolean, accent: Color): GlassColors =
    defaultGlassColors(isDark = dark, accent = accent)

/** 玻璃材质行为：液态玻璃 + 折射开启。 */
val glasmioAppearance: GlassAppearance = GlassAppearance(
    liquidGlassEnabled = true,
    reduceTransparency = false,
)

/** 采用 Glasmio / MeiloX 标准 iOS 27 尺寸标尺（44dp 图标钮、58dp 导航栏、26/38dp 连续圆角）。 */
val glasmioDimensions: GlassDimensions = GlassDimensions()

/** 连续曲率形状标尺（对齐 MeiloX `AppShapes`）。 */
val glasmioShapes: GlasmioShapes = GlasmioShapes(
    extraSmall = ContinuousRoundedRectangle(4.dp),
    small = ContinuousRoundedRectangle(8.dp),
    medium = ContinuousRoundedRectangle(14.dp),
    large = ContinuousRoundedRectangle(26.dp),
    extraLarge = ContinuousRoundedRectangle(38.dp),
)

val glasmioSpacing: GlasmioSpacing = GlasmioSpacing(
    compact = Spacing.sm,
    regular = Spacing.lg,
    section = Spacing.xxl,
)
