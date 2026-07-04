package com.ianmusica.android.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class MelodixExtendedColors(
    val surfaceSecondary: Color,
    val surfaceTertiary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val separator: Color,
    val accent: Color,
    val primary: Color,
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
    val borderImage: Color
)

val LocalMelodixExtendedColors = staticCompositionLocalOf {
    MelodixExtendedColors(
        surfaceSecondary = MelodixColors.SurfaceSecondary,
        surfaceTertiary = MelodixColors.SurfaceTertiary,
        textPrimary = MelodixColors.TextPrimary,
        textSecondary = MelodixColors.TextSecondary,
        textTertiary = MelodixColors.TextTertiary,
        separator = MelodixColors.Separator,
        accent = MelodixColors.Accent,
        primary = MelodixColors.Primary,
        primaryLight = MelodixColors.PrimaryLight,
        glassBg = MelodixColors.GlassBg,
        glassBgHeavy = MelodixColors.GlassBgHeavy,
        glassBorder = MelodixColors.GlassBorder,
        glassBorderHeavy = MelodixColors.GlassBorderHeavy,
        surfaceHover = MelodixColors.SurfaceHover,
        surfaceActive = MelodixColors.SurfaceActive,
        bgCard = MelodixColors.BgCard,
        bgElevated = MelodixColors.BgElevated,
        surfaceVariant = MelodixColors.SurfaceSecondary,
        borderImage = MelodixColors.BorderImage
    )
}

// 保留旧名称 typealias
typealias AppleMusicExtendedColors = MelodixExtendedColors
val LocalAppleMusicExtendedColors = LocalMelodixExtendedColors

private val DarkColorScheme = darkColorScheme(
    primary = MelodixColors.Primary,
    onPrimary = Color.White,
    secondary = MelodixColors.SurfaceSecondary,
    onSecondary = Color.White,
    tertiary = MelodixColors.SurfaceTertiary,
    background = MelodixColors.Background,
    onBackground = MelodixColors.TextPrimary,
    surface = MelodixColors.Surface,
    onSurface = MelodixColors.TextPrimary,
    surfaceVariant = MelodixColors.SurfaceSecondary,
    onSurfaceVariant = MelodixColors.TextSecondary,
    outline = MelodixColors.Separator,
    error = MelodixColors.Danger,
    onError = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = MelodixColors.Primary,
    onPrimary = Color.White,
    secondary = MelodixColors.LightSurfaceSecondary,
    onSecondary = MelodixColors.LightTextPrimary,
    tertiary = MelodixColors.LightSurfaceTertiary,
    background = MelodixColors.LightBackground,
    onBackground = MelodixColors.LightTextPrimary,
    surface = MelodixColors.LightSurface,
    onSurface = MelodixColors.LightTextPrimary,
    surfaceVariant = MelodixColors.LightSurfaceSecondary,
    onSurfaceVariant = MelodixColors.LightTextSecondary,
    outline = MelodixColors.LightSeparator,
    error = MelodixColors.Danger,
    onError = Color.White
)

@Composable
fun MelodixTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    val extendedColors = if (darkTheme) {
        MelodixExtendedColors(
            surfaceSecondary = MelodixColors.SurfaceSecondary,
            surfaceTertiary = MelodixColors.SurfaceTertiary,
            textPrimary = MelodixColors.TextPrimary,
            textSecondary = MelodixColors.TextSecondary,
            textTertiary = MelodixColors.TextTertiary,
            separator = MelodixColors.Separator,
            accent = MelodixColors.Accent,
            primary = MelodixColors.Primary,
            primaryLight = MelodixColors.PrimaryLight,
            glassBg = MelodixColors.GlassBg,
            glassBgHeavy = MelodixColors.GlassBgHeavy,
            glassBorder = MelodixColors.GlassBorder,
            glassBorderHeavy = MelodixColors.GlassBorderHeavy,
            surfaceHover = MelodixColors.SurfaceHover,
            surfaceActive = MelodixColors.SurfaceActive,
            bgCard = MelodixColors.BgCard,
            bgElevated = MelodixColors.BgElevated,
            surfaceVariant = MelodixColors.SurfaceSecondary,
            borderImage = MelodixColors.BorderImage
        )
    } else {
        MelodixExtendedColors(
            surfaceSecondary = MelodixColors.LightSurfaceSecondary,
            surfaceTertiary = MelodixColors.LightSurfaceSecondary,
            textPrimary = MelodixColors.LightTextPrimary,
            textSecondary = MelodixColors.LightTextSecondary,
            textTertiary = MelodixColors.LightTextTertiary,
            separator = MelodixColors.LightSeparator,
            accent = MelodixColors.Accent,
            primary = MelodixColors.Primary,
            primaryLight = MelodixColors.PrimaryLight,
            glassBg = MelodixColors.LightGlassBg,
            glassBgHeavy = MelodixColors.LightGlassBgHeavy,
            glassBorder = MelodixColors.LightGlassBorder,
            glassBorderHeavy = MelodixColors.LightGlassBorderHeavy,
            surfaceHover = MelodixColors.LightSurfaceHover,
            surfaceActive = MelodixColors.LightSurfaceActive,
            bgCard = MelodixColors.LightBgCard,
            bgElevated = MelodixColors.LightBgElevated,
            surfaceVariant = MelodixColors.LightSurfaceSecondary,
            borderImage = MelodixColors.LightBorderImage
        )
    }

    CompositionLocalProvider(LocalMelodixExtendedColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppleMusicMaterialTypography,
            content = content
        )
    }
}

// 保留 IanMusicTheme 作为 MelodixTheme 的兼容包装函数
// 注：不能用 typealias，因为下方还有同名 object IanMusicTheme（Kotlin 中函数与对象可同名，typealias 与 object 不行）
@Composable
fun IanMusicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) = MelodixTheme(darkTheme = darkTheme, content = content)

object IanMusicTheme {
    val extendedColors: MelodixExtendedColors
        @Composable get() = LocalMelodixExtendedColors.current
}

object MelodixThemeAccessor {
    val extendedColors: MelodixExtendedColors
        @Composable get() = LocalMelodixExtendedColors.current
}