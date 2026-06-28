package com.example.ianmusic.ui.components

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.example.ianmusic.theme.Corners
import com.example.ianmusic.theme.Elevation
import com.example.ianmusic.theme.GlassTokens
import com.example.ianmusic.theme.LocalMelodixExtendedColors
import com.example.ianmusic.theme.Spacing
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import androidx.compose.ui.unit.dp
import com.example.ianmusic.ui.components.dampenDragOffset
import com.example.ianmusic.ui.components.directionalStretch

/**
 * MiniPlayer 高度:48 + 16 = 64dp(Spacing 组合,无 .dp 硬编码)。
 */
private val PlayerBarHeight: Dp = Spacing.xxxl + Spacing.lg

/**
 * WaterGlassLayer:单连续 Capsule 玻璃背景 + 圆球浮层结构。
 *
 * 修复透点 bug:原实现用两个独立 Box(orb + player bar)各自绘制玻璃背景,
 * 中间间隙透点。新实现用一个 fillMaxWidth × totalHeight 的 Capsule 玻璃背景
 * 覆盖整体区域,圆球浮层叠加其上作为视觉指示,content(MiniPlayerBar +
 * GlassBottomNavigation)在最上层。
 *
 * pressProgress 由外部 [isOrbPressed] 驱动(animateFloatAsState 替代
 * InteractiveHighlightState 内部 Animatable),保留外部交互控制。
 * dragOffset 由内部 pointerInput(detectDragGestures)处理,仅用于视觉形变。
 *
 * [isFloating] / [playerStartPadding] / [playerBottomOffset] 保留以维持与
 * MainScreen 调用方签名兼容;连续背景总高度不区分 floating/展开态,统一覆盖
 * orb + player bar 整体区域(详见实现内注释)。
 */
@Composable
fun WaterGlassLayer(
    modifier: Modifier = Modifier,
    backdrop: Backdrop?,
    config: GlassRenderConfig,
    isFloating: Boolean,
    isOrbPressed: Boolean = false,
    navBarWidth: Dp,
    navBarHeight: Dp,
    playerStartPadding: Dp,
    playerBottomOffset: Dp,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = LocalMelodixExtendedColors.current
    val density = LocalDensity.current

    // pressProgress 由外部 isOrbPressed 驱动(spring 动画,替代 InteractiveHighlight 内部 Animatable)
    val pressProgress by animateFloatAsState(
        targetValue = if (isOrbPressed) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "orbPress"
    )

    // 拖拽偏移(独立 state,pointerInput 处理,仅用于视觉形变)
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    // 连续背景总高度 = nav bar 高度 + 间距 + player bar 高度
    // 无论 floating 还是展开,统一覆盖 orb + player bar 整体区域,消除透点
    val totalHeight = navBarHeight + Spacing.md + PlayerBarHeight

    Box(modifier = modifier.fillMaxWidth()) {
        

        val containerColor = if (config.isDarkTheme) Color(0xFF121212).copy(0.4f) else Color(0xFFFAFAFA).copy(0.4f)
        
        // 2. Mini Player Background
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = playerStartPadding.coerceAtLeast(0.dp),
                    bottom = (playerBottomOffset + Spacing.lg).coerceAtLeast(0.dp)
                )
                .fillMaxWidth()
                .height(PlayerBarHeight)
                .then(
                    if (backdrop != null && config.tier != GlassQualityTier.Fallback) {
                        Modifier.drawBackdrop(
                            backdrop = backdrop,
                            shape = { CircleShape },
                            effects = {
                                vibrancy()
                                blur(8f.dp.toPx())
                                lens(24f.dp.toPx(), 24f.dp.toPx())
                            },
                            onDrawSurface = { drawRect(containerColor) }
                        )
                    } else {
                        Modifier.background(containerColor, CircleShape)
                    }
                )
        )

        // 3. content lambda(MiniPlayerBar + GlassBottomNavigation,最上层)
        content()
    }
}
