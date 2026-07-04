package com.ianmusica.android.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.ianmusica.android.theme.Corners
import com.ianmusica.android.theme.Elevation
import com.ianmusica.android.theme.GlassTokens
import com.ianmusica.android.theme.LocalMelodixExtendedColors
import com.ianmusica.android.theme.Spacing
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

/**
 * Liquid Glass Modifier 扩展(Regular 变体)。
 *
 * 渲染策略由 [GlassRenderConfig] 决定:
 * - reduceTransparency:降级为 surface 实色背景(alpha 0.92),无 blur/lens,Elevation.e1 阴影
 * - Fallback(API<31 / lowRam / 内存<2GB):半透明 glassBg + 边框 + Elevation.e4 阴影,无 backdrop
 * - Medium(API31+ lowRam 或 2-3GB):drawBackdrop + vibrancy + blur(blurRadiusMedium),无 lens
 * - Full(API31+ 非 lowRam ≥3GB):drawBackdrop + vibrancy + blur(blurRadiusFull) + lens(仅 API 33+)
 *
 * 5 层厚度线索(仅 Full/Medium 档):border + highlight band + inner stroke + micro-noise + shadow。
 * increasedContrast 时边框宽度 ×2,玻璃层 alpha+0.3。
 */
@Composable
fun Modifier.liquidGlass(
    backdrop: Backdrop,
    config: GlassRenderConfig,
    cornerRadius: Dp = Corners.xl
): Modifier {
    val colors = LocalMelodixExtendedColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val density = LocalDensity.current

    val borderWidth = if (config.increasedContrast) Elevation.e1 * 2 else Elevation.e1
    val glassAlpha = (GlassTokens.regularAlpha + if (config.increasedContrast) 0.3f else 0f).coerceAtMost(1f)

    return when {
        config.reduceTransparency -> {
            this
                .shadow(elevation = Elevation.e1, shape = shape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), shape)
                .border(borderWidth, MaterialTheme.colorScheme.outline, shape)
        }
        config.tier == GlassQualityTier.Fallback -> {
            this
                .shadow(elevation = Elevation.e4, shape = shape)
                .background(colors.glassBg.copy(alpha = glassAlpha), shape)
                .border(borderWidth, colors.glassBorder, shape)
        }
        config.tier == GlassQualityTier.Medium -> {
            this
                .shadow(elevation = Elevation.e4, shape = shape)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        if (config.isDarkTheme) vibrancy()
                        blur(with(density) { GlassTokens.blurRadiusMedium.toPx() })
                    },
                    onDrawSurface = {
                        drawRegularThicknessLayers(borderWidth, colors.glassBg.copy(alpha = glassAlpha), cornerRadius.toPx())
                    }
                )
        }
        else -> { // Full
            this
                .shadow(elevation = Elevation.e4, shape = shape)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        if (config.isDarkTheme) vibrancy()
                        blur(with(density) { GlassTokens.blurRadiusFull.toPx() })
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            lens(
                                with(density) { Spacing.lg.toPx() },
                                with(density) { Spacing.xxl.toPx() }
                            )
                        }
                    },
                    onDrawSurface = {
                        drawRegularThicknessLayers(borderWidth, colors.glassBg.copy(alpha = glassAlpha), cornerRadius.toPx())
                    }
                )
        }
    }
}

/**
 * Liquid Glass Modifier 扩展(Clear 变体)。
 *
 * 与 [liquidGlass] 决策逻辑相同,但 Clear 变体:
 * - blur 始终用 [GlassTokens.blurRadiusMedium](16dp)
 * - 无 lens 折射(Clear 变体特性)
 * - 5 层精简:border + highlight + shadow(无 inner stroke / micro-noise)
 * - onDrawSurface 用 glassBg.copy(alpha = clearAlpha)
 * - shadow 用 Elevation.e3
 */
@Composable
fun Modifier.liquidGlassClear(
    backdrop: Backdrop,
    config: GlassRenderConfig,
    cornerRadius: Dp = Corners.lg
): Modifier {
    val colors = LocalMelodixExtendedColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val density = LocalDensity.current

    val borderWidth = if (config.increasedContrast) Elevation.e1 * 2 else Elevation.e1
    val glassAlpha = (GlassTokens.clearAlpha + if (config.increasedContrast) 0.3f else 0f).coerceAtMost(1f)

    return when {
        config.reduceTransparency -> {
            this
                .shadow(elevation = Elevation.e1, shape = shape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), shape)
                .border(borderWidth, MaterialTheme.colorScheme.outline, shape)
        }
        config.tier == GlassQualityTier.Fallback -> {
            this
                .shadow(elevation = Elevation.e3, shape = shape)
                .background(colors.glassBg.copy(alpha = glassAlpha), shape)
                .border(borderWidth, colors.glassBorder, shape)
        }
        config.tier == GlassQualityTier.Medium -> {
            this
                .shadow(elevation = Elevation.e3, shape = shape)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        if (config.isDarkTheme) vibrancy()
                        blur(with(density) { GlassTokens.blurRadiusMedium.toPx() })
                    },
                    onDrawSurface = {
                        drawClearThicknessLayers(borderWidth, colors.glassBg.copy(alpha = glassAlpha), cornerRadius.toPx())
                    }
                )
        }
        else -> { // Full
            this
                .shadow(elevation = Elevation.e3, shape = shape)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        if (config.isDarkTheme) vibrancy()
                        blur(with(density) { GlassTokens.blurRadiusMedium.toPx() })
                    },
                    onDrawSurface = {
                        drawClearThicknessLayers(borderWidth, colors.glassBg.copy(alpha = glassAlpha), cornerRadius.toPx())
                    }
                )
        }
    }
}

/**
 * Liquid Glass Modifier 扩展(Heavy 变体,用于 BottomSheet/Modal 浮层)。
 *
 * 与 [liquidGlass] 决策逻辑相同,但 Heavy 变体:
 * - blur 用 [GlassTokens.blurRadiusFull](24dp,强模糊)
 * - lens + depthEffect=true(仅 Full + API 33+)
 * - onDrawSurface 用 glassBgHeavy(更高不透明度)
 */
@Composable
fun Modifier.liquidGlassHeavy(
    backdrop: Backdrop,
    config: GlassRenderConfig,
    cornerRadius: Dp = Corners.lg
): Modifier {
    val colors = LocalMelodixExtendedColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val density = LocalDensity.current

    val borderWidth = if (config.increasedContrast) Elevation.e1 * 2 else Elevation.e1

    return when {
        config.reduceTransparency -> {
            this
                .shadow(elevation = Elevation.e1, shape = shape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), shape)
                .border(borderWidth, MaterialTheme.colorScheme.outline, shape)
        }
        config.tier == GlassQualityTier.Fallback -> {
            this
                .shadow(elevation = Elevation.e4, shape = shape)
                .background(colors.glassBgHeavy, shape)
                .border(borderWidth, colors.glassBorderHeavy, shape)
        }
        config.tier == GlassQualityTier.Medium -> {
            this
                .shadow(elevation = Elevation.e4, shape = shape)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        if (config.isDarkTheme) vibrancy()
                        blur(with(density) { GlassTokens.blurRadiusFull.toPx() })
                    },
                    onDrawSurface = {
                        drawRegularThicknessLayers(borderWidth, colors.glassBgHeavy, cornerRadius.toPx())
                    }
                )
        }
        else -> { // Full
            this
                .shadow(elevation = Elevation.e4, shape = shape)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        if (config.isDarkTheme) vibrancy()
                        blur(with(density) { GlassTokens.blurRadiusFull.toPx() })
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            lens(
                                with(density) { Spacing.xl.toPx() },
                                with(density) { Spacing.xxxl.toPx() },
                                depthEffect = true
                            )
                        }
                    },
                    onDrawSurface = {
                        drawRegularThicknessLayers(borderWidth, colors.glassBgHeavy, cornerRadius.toPx())
                    }
                )
        }
    }
}

/**
 * Regular/Heavy 变体的 5 层厚度线索(对应 REFERENCE.md 材质章节)。
 *
 * 1. 玻璃层底色(调用方传入已含 alpha 的色)
 * 2. border:1dp white alpha [GlassTokens.borderAlpha]
 * 3. highlight band:2dp white alpha [GlassTokens.highlightAlpha] 顶部高光带
 * 4. inner stroke:1dp black alpha [GlassTokens.innerStrokeAlpha] 内描边
 * 5. micro-noise:black alpha [GlassTokens.microNoiseAlpha] 全覆盖
 *
 * shadow(Elevation.e4)由调用方通过 Modifier.shadow 在 drawBackdrop 之前应用。
 */
private fun DrawScope.drawRegularThicknessLayers(
    borderWidth: Dp,
    glassColor: Color,
    cornerRadiusPx: Float
) {
    // 1. 玻璃层底色 (fill, clipping handles the corners)
    drawRect(glassColor)

    val borderWidthPx = borderWidth.toPx()
    val halfBorder = borderWidthPx / 2
    val borderRadius = androidx.compose.ui.geometry.CornerRadius((cornerRadiusPx - halfBorder).coerceAtLeast(0f))

    // 2. border:白色高光描边 (must use drawRoundRect to avoid polygon artifacts when stroked)
    drawRoundRect(
        color = Color.White.copy(alpha = GlassTokens.borderAlpha),
        topLeft = Offset(halfBorder, halfBorder),
        size = Size(size.width - borderWidthPx, size.height - borderWidthPx),
        cornerRadius = borderRadius,
        style = Stroke(width = borderWidthPx)
    )

    // 3. highlight band:顶部高光带(2dp) (fill, clipping handles corners)
    val highlightHeightPx = (Elevation.e1 * 2).toPx()
    drawRect(
        color = Color.White.copy(alpha = GlassTokens.highlightAlpha),
        topLeft = Offset(borderWidthPx, borderWidthPx),
        size = Size(size.width - borderWidthPx * 2, highlightHeightPx)
    )

    // 4. inner stroke:黑色内描边(1dp)
    val innerStrokePx = Elevation.e1.toPx()
    val innerOffset = borderWidthPx + innerStrokePx / 2
    val innerRadius = androidx.compose.ui.geometry.CornerRadius((cornerRadiusPx - innerOffset).coerceAtLeast(0f))
    drawRoundRect(
        color = Color.Black.copy(alpha = GlassTokens.innerStrokeAlpha),
        topLeft = Offset(innerOffset, innerOffset),
        size = Size(size.width - innerOffset * 2, size.height - innerOffset * 2),
        cornerRadius = innerRadius,
        style = Stroke(width = innerStrokePx)
    )

    // 5. micro-noise:极低 alpha 黑色覆盖
    drawRect(Color.Black.copy(alpha = GlassTokens.microNoiseAlpha))
}

private fun DrawScope.drawClearThicknessLayers(
    borderWidth: Dp,
    glassColor: Color,
    cornerRadiusPx: Float
) {
    // 1. 玻璃层底色
    drawRect(glassColor)

    val borderWidthPx = borderWidth.toPx()
    val halfBorder = borderWidthPx / 2
    val borderRadius = androidx.compose.ui.geometry.CornerRadius((cornerRadiusPx - halfBorder).coerceAtLeast(0f))

    // 2. border:白色高光描边
    drawRoundRect(
        color = Color.White.copy(alpha = GlassTokens.borderAlphaClear),
        topLeft = Offset(halfBorder, halfBorder),
        size = Size(size.width - borderWidthPx, size.height - borderWidthPx),
        cornerRadius = borderRadius,
        style = Stroke(width = borderWidthPx)
    )

    // 3. highlight:顶部高光带(1dp)
    val highlightHeightPx = Elevation.e1.toPx()
    drawRect(
        color = Color.White.copy(alpha = GlassTokens.highlightAlphaClear),
        topLeft = Offset(borderWidthPx, borderWidthPx),
        size = Size(size.width - borderWidthPx * 2, highlightHeightPx)
    )
}
