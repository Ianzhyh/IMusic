package com.ianmusica.android.ui.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.lerp
import io.github.neoruaa.glasmio.glass.render.Backdrop
import com.ianmusica.android.ui.components.utils.InteractiveHighlight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Shape
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

@Composable
fun LiquidButton(
    onClick: () -> Unit,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    isInteractive: Boolean = true,
    /**
     * 真正的禁用态：不再触发 onClick，按压动效与边缘光一并关掉，内容整体降透明度。
     * 以前没有这个参数，调用方只能拿 [isInteractive] 当"禁用"用 —— 那样按钮照样能点、
     * 外观也看不出不可用（LibraryDialogs 就不得不在 onClick 里再判一次）。
     */
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
    surfaceColor: Color = Color.Unspecified,
    shape: Shape = CircleShape,
    edgeLight: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val animationScope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }

    val interactiveHighlight = remember(animationScope) {
        InteractiveHighlight(
            animationScope = animationScope,
            interactionSource = interactionSource
        )
    }

    Row(
        modifier
            .glassSurface(
                backdrop = backdrop,
                shape = shape,
                role = GlassRole.Control,
                pressProgress = { interactiveHighlight.pressProgress },
                pressPosition = { interactiveHighlight.pressPosition },
                tint = surfaceColor.takeIf { it.isSpecified },
                edgeLight = edgeLight,
                layerBlock = if (isInteractive && enabled) {
                            {
                                val width = size.width
                                val height = size.height
                                if (width > 0f && height > 0f) {
                                    val progress = interactiveHighlight.pressProgress
                                    val scale = lerp(1f, 1f + 4f.dp.toPx() / height, progress)
    
                                    val maxOffset = size.minDimension
                                    val initialDerivative = 0.05f
                                    val offset = interactiveHighlight.offset
                                    translationX = maxOffset * tanh(initialDerivative * offset.x / maxOffset)
                                    translationY = maxOffset * tanh(initialDerivative * offset.y / maxOffset)
    
                                    val maxDragScale = 4f.dp.toPx() / height
                                    val offsetAngle = atan2(offset.y, offset.x)
                                    val maxDim = size.maxDimension
                                    scaleX =
                                        scale +
                                                maxDragScale * abs(cos(offsetAngle) * offset.x / maxDim) *
                                                (width / height).fastCoerceAtMost(1f)
                                    scaleY =
                                        scale +
                                                maxDragScale * abs(sin(offsetAngle) * offset.y / maxDim) *
                                                (height / width).fastCoerceAtMost(1f)
                                }
                            }
                        } else null,
                onDrawSurfaceExtra = if (tint.isSpecified) {
                    {
                        drawRect(tint, blendMode = BlendMode.Hue)
                        drawRect(tint.copy(alpha = 0.75f))
                    }
                } else null
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = if (isInteractive && enabled) null else LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .then(if (isInteractive && enabled) interactiveHighlight.gestureModifier else Modifier)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .height(48f.dp)
            .padding(horizontal = 16f.dp),
        horizontalArrangement = Arrangement.spacedBy(8f.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
fun LiquidIconButton(
    onClick: () -> Unit,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    isInteractive: Boolean = true,
    /** 真正的禁用态，见 [LiquidButton]。 */
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
    surfaceColor: Color = Color.Unspecified,
    shape: Shape = CircleShape,
    size: Dp = 40.dp,
    edgeLight: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val animationScope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val interactiveHighlight = remember(animationScope) {
        InteractiveHighlight(
            animationScope = animationScope,
            interactionSource = interactionSource
        )
    }

    Box(
        modifier
            .glassSurface(
                backdrop = backdrop,
                shape = shape,
                role = GlassRole.Control,
                pressProgress = { interactiveHighlight.pressProgress },
                pressPosition = { interactiveHighlight.pressPosition },
                tint = surfaceColor.takeIf { it.isSpecified },
                edgeLight = edgeLight,
                layerBlock = if (isInteractive && enabled) {
                            {
                                val w = this.size.width
                                val h = this.size.height
                                if (w > 0f && h > 0f) {
                                    val progress = interactiveHighlight.pressProgress
                                    val scale = lerp(1f, 1f + 4f.dp.toPx() / h, progress)
                                    val maxOffset = this.size.minDimension
                                    val initialDerivative = 0.05f
                                    val offset = interactiveHighlight.offset
                                    translationX = maxOffset * tanh(initialDerivative * offset.x / maxOffset)
                                    translationY = maxOffset * tanh(initialDerivative * offset.y / maxOffset)
                                    val maxDragScale = 4f.dp.toPx() / h
                                    val offsetAngle = atan2(offset.y, offset.x)
                                    val maxDim = this.size.maxDimension
                                    scaleX = scale + maxDragScale * abs(cos(offsetAngle) * offset.x / maxDim) * (w / h).fastCoerceAtMost(1f)
                                    scaleY = scale + maxDragScale * abs(sin(offsetAngle) * offset.y / maxDim) * (h / w).fastCoerceAtMost(1f)
                                }
                            }
                        } else null,
                onDrawSurfaceExtra = if (tint.isSpecified) {
                    {
                        drawRect(tint, blendMode = BlendMode.Hue)
                        drawRect(tint.copy(alpha = 0.75f))
                    }
                } else null
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = if (isInteractive && enabled) null else LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .then(if (isInteractive && enabled) interactiveHighlight.gestureModifier else Modifier)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .size(size),
        contentAlignment = Alignment.Center,
        content = content
    )
}
