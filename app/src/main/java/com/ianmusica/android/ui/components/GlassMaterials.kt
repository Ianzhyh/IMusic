package com.ianmusica.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ianmusica.android.theme.Corners
import com.ianmusica.android.theme.Elevation
import com.ianmusica.android.theme.LocalMelodixExtendedColors

/**
 * 玻璃拟态材质，对齐桌面端 Melodix HIG 第 6 章。
 *
 * 色值统一由 LocalMelodixExtendedColors 提供，深浅色由 Theme 层自动切换。
 * 三档差异通过背景色透明度、边框、阴影来体现。
 */

// ── Heavy Glass ──────────────────────────────────────────────────────────────
// 用途：模态、BottomSheet、下拉菜单
// 桌面端规范：background rgba(15,18,35,0.4) | blur 80px | saturate 1.8 | border rgba(255,255,255,0.12) | shadow 0 20px 60px rgba(0,0,0,0.3)

/**
 * Heavy Glass — 用于 ModalBottomSheet 等跨窗口场景。
 * 使用较高透明度背景色模拟玻璃效果。
 */
@Composable
fun Modifier.heavyGlass(
    cornerRadius: Dp = Corners.lg,
): Modifier {
    val colors = LocalMelodixExtendedColors.current
    // 为了保证没有模糊效果时的可读性，强制提高背景不透明度 (0.85)
    val fallbackBgColor = colors.glassBgHeavy.copy(alpha = 0.85f)
    return this
        .shadow(
            elevation = Elevation.e12,
            shape = RoundedCornerShape(cornerRadius),
        )
        .background(fallbackBgColor, RoundedCornerShape(cornerRadius))
        .border(Elevation.e1, colors.glassBorderHeavy, RoundedCornerShape(cornerRadius))
}

// ── Thin Glass ───────────────────────────────────────────────────────────────
// 用途：列表项 hover/pressed 态、卡片
// 桌面端规范：background rgba(255,255,255,0.03) | blur 8px | border transparent

/**
 * Thin Glass — 纯半透明背景色叠加。
 */
@Composable
fun Modifier.thinGlass(
    cornerRadius: Dp = Corners.md,
): Modifier {
    val colors = LocalMelodixExtendedColors.current
    return this
        .background(colors.surfaceHover, RoundedCornerShape(cornerRadius))
}
