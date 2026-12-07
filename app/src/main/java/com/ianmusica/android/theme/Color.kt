package com.ianmusica.android.theme

import androidx.compose.ui.graphics.Color

object MelodixColors {
    // Brand Colors
    val Primary = Color(0xFF6366F1)       // Indigo
    val PrimaryLight = Color(0xFF818CF8)
    val Accent = Color(0xFFEC4899)        // Pink
    val Success = Color(0xFF10B981)
    val Danger = Color(0xFFEF4444)
    val Favorite = Color(0xFFEF4444)

    // Dark Mode Backgrounds
    val Background = Color(0xFF050505)
    val BgElevated = Color(0xFF0A0A0B)
    val BgCard = Color(0xFF161A26)
    val BgAlt = Color(0xFF0F0F14)

    // Light Mode Backgrounds
    val LightBackground = Color(0xFFF8FAFC)
    val LightBgElevated = Color(0xFFFFFFFF)
    val LightBgCard = Color.White.copy(alpha = 0.65f)

    // Dark Mode Text
    val TextPrimary = Color.White.copy(alpha = 0.95f)
    val TextSecondary = Color.White.copy(alpha = 0.65f)
    val TextTertiary = Color.White.copy(alpha = 0.45f)

    // Light Mode Text
    val LightTextPrimary = Color(0xFF0F172A).copy(alpha = 0.95f)
    val LightTextSecondary = Color(0xFF0F172A).copy(alpha = 0.65f)
    val LightTextTertiary = Color(0xFF0F172A).copy(alpha = 0.45f)

    // Dark Mode Borders
    val Border = Color.White.copy(alpha = 0.04f)
    val Separator = Color(0xFF38383A)
    val BorderImage = Color.Gray.copy(alpha = 0.2f)

    // Light Mode Borders
    val LightBorder = Color(0xFF0F172A).copy(alpha = 0.08f)
    val LightSeparator = Color(0xFFC6C6C8)
    val LightBorderImage = Color.Gray.copy(alpha = 0.15f)

    // Glass Materials (Dark)
    val GlassBg = Color(0xFF0F1223).copy(alpha = 0.2f)
    val GlassBgHeavy = Color(0xFF0F1223).copy(alpha = 0.4f)
    val GlassBorder = Color.White.copy(alpha = 0.08f)
    val GlassBorderHeavy = Color.White.copy(alpha = 0.12f)

    // Glass Materials (Light)
    val LightGlassBg = Color.White.copy(alpha = 0.55f)
    val LightGlassBgHeavy = Color.White.copy(alpha = 0.6f)
    val LightGlassBorder = Color.Black.copy(alpha = 0.05f)
    val LightGlassBorderHeavy = Color.Black.copy(alpha = 0.08f)

    // Surface Interactions (Dark)
    val SurfaceHover = Color.White.copy(alpha = 0.06f)
    val SurfaceActive = Color.White.copy(alpha = 0.1f)
    val Hover = Color.White.copy(alpha = 0.03f)

    // Surface Interactions (Light)
    val LightSurfaceHover = Color(0xFF0F172A).copy(alpha = 0.06f)
    val LightSurfaceActive = Color(0xFF0F172A).copy(alpha = 0.1f)
    val LightHover = Color(0xFF0F172A).copy(alpha = 0.04f)

    // Semantic Icon Tokens (桌面端 HIG §4.4 --color-icon / -active / -disabled)
    val Icon = Color.White.copy(alpha = 0.7f)
    val IconActive = Color.White.copy(alpha = 0.9f)
    val IconDisabled = Color.White.copy(alpha = 0.3f)
    /**
     * 玻璃浮层（弹窗 / 浮岛 / 迷你播放器 / Toast）的容器底色。
     *
     * 之前这段 `if (浅色) #FAFAFA@60% else #121212@40%` 在 10 个文件里各写了一遍，
     * 而且 alpha 还有 0.4/0.6 两种写法 —— 同一屏上出现两个浮层时底色深浅不一致，
     * 这就是「割裂感」的来源。统一到这里，只此一处。
     *
     * 说明：桌面端 `--glass-bg` 是 `rgba(15,18,35,0.05)`（5%），因为它依赖
     * `backdrop-filter: blur(80px)` 提供分离度；移动端模糊半径更小且常叠在
     * 滚动内容之上，5% 会糊成一片，因此这里用更高的不透明度保证可读性。
     */
    val GlassContainer = Color(0xFF121212).copy(alpha = 0.4f)
    val LightGlassContainer = Color(0xFFFAFAFA).copy(alpha = 0.6f)

    val LightIcon = Color(0xFF0F172A).copy(alpha = 0.7f)
    val LightIconActive = Color(0xFF0F172A).copy(alpha = 0.9f)
    val LightIconDisabled = Color(0xFF0F172A).copy(alpha = 0.3f)

    // Dark Mode Surface (legacy compat)
    val Surface = Color(0xFF1C1C1E)
    val SurfaceSecondary = Color(0xFF2C2C2E)
    val SurfaceTertiary = Color(0xFF3A3A3C)

    // Light Mode Surface (legacy compat)
    val LightSurface = Color(0xFFF2F2F7)
    val LightSurfaceSecondary = Color(0xFFE5E5EA)
    val LightSurfaceTertiary = Color(0xFFD1D1D6)
}

// 保留旧名称作为 typealias 以避免大面积 import 改动
typealias AppleMusicColors = MelodixColors