package com.ianmusica.android.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * 圆球按压交互工具的状态持有者。
 *
 * - [pressProgress] 0f→1f,供 drawBackdrop 的 lens / highlight / shadow / innerShadow lambda 读取
 * - [dragOffset] 拖拽偏移,用于 tanh 边缘阻尼计算
 * - [gestureModifier] 包含 detectDragGestures,处理 onDragStart/onDragEnd/onDragCancel/onDrag
 * - [press] / [release] 供 onClick 触发按压反馈
 */
class InteractiveHighlightState(
    val pressProgress: State<Float>,
    val dragOffset: State<Offset>,
    val gestureModifier: Modifier,
    val press: () -> Unit,
    val release: () -> Unit
)

/**
 * 创建并记住一个 [InteractiveHighlightState]。
 *
 * Spring 参数严格对齐 ios26-android-design skill 标准:
 * - dampingRatio = Spring.DampingRatioMediumBouncy (0.5)
 * - stiffness = Spring.StiffnessMediumLow (400)
 */
@Composable
fun rememberInteractiveHighlight(): InteractiveHighlightState {
    val pressProgressAnimatable = remember { Animatable(0f) }
    val dragOffsetState = remember { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()

    val gestureModifier = Modifier.pointerInput(Unit) {
        detectDragGestures(
            onDragStart = { offset ->
                dragOffsetState.value = Offset.Zero
                scope.launch {
                    pressProgressAnimatable.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
            },
            onDragEnd = {
                scope.launch {
                    pressProgressAnimatable.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
                dragOffsetState.value = Offset.Zero
            },
            onDragCancel = {
                scope.launch {
                    pressProgressAnimatable.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
                dragOffsetState.value = Offset.Zero
            },
            onDrag = { change, dragAmount ->
                change.consume()
                dragOffsetState.value = dragOffsetState.value + dragAmount
            }
        )
    }

    val press: () -> Unit = {
        scope.launch {
            pressProgressAnimatable.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    val release: () -> Unit = {
        scope.launch {
            pressProgressAnimatable.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    return InteractiveHighlightState(
        pressProgress = pressProgressAnimatable.asState(),
        dragOffset = dragOffsetState,
        gestureModifier = gestureModifier,
        press = press,
        release = release
    )
}

/**
 * 边缘阻尼:用 tanh 限制拖拽位移,避免圆球被拉出玻璃背景范围。
 *
 * @param offset 原始拖拽偏移
 * @param maxOffset 最大允许偏移(像素)
 * @return 阻尼后的偏移
 */
fun dampenDragOffset(offset: Float, maxOffset: Float): Float {
    if (maxOffset == 0f) return 0f
    return maxOffset * tanh(0.05f * offset / maxOffset)
}

/**
 * 定向拉伸:根据拖拽角度计算 X/Y 轴缩放,模拟水滴被拉扯的效果。
 *
 * @param dragOffset 拖拽偏移
 * @param stretchAmount 最大拉伸量(如 0.15f 表示 15%)
 * @return Pair(scaleXDelta, scaleYDelta) 叠加到 graphicsLayer scaleX/Y
 */
fun directionalStretch(dragOffset: Offset, stretchAmount: Float): Pair<Float, Float> {
    if (dragOffset == Offset.Zero) return 0f to 0f
    val angle = atan2(dragOffset.y, dragOffset.x)
    val magnitude = min(sqrt(dragOffset.x * dragOffset.x + dragOffset.y * dragOffset.y) / 100f, 1f)
    val scaleXDelta = stretchAmount * magnitude * cos(angle)
    val scaleYDelta = stretchAmount * magnitude * sin(angle)
    return scaleXDelta to scaleYDelta
}

/**
 * AGSL 径向高光着色器:在元素中心绘制径向渐变,中心白色 alpha 0.3 → 边缘透明。
 * 仅 API 33+ (Tiramisu) 可用,低版本返回 null。
 */
private const val RADIAL_HIGHLIGHT_SHADER = """
    uniform float2 uCenter;
    uniform float2 uSize;
    uniform float uAlpha;
    half4 main(float2 coord) {
        float2 delta = (coord - uCenter) / uSize;
        float dist = length(delta);
        half alpha = half(uAlpha * (1.0 - clamp(dist, 0.0, 1.0)));
        return half4(1.0, 1.0, 1.0, alpha);
    }
"""

/**
 * 创建并记住一个 [RuntimeShader] 用于径向高光。
 * - API 33+ 返回基于 [RADIAL_HIGHLIGHT_SHADER] 的 RuntimeShader
 * - 低版本返回 null,调用方需自行判空
 */
@Composable
fun rememberRadialHighlightShader(): RuntimeShader? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        remember { RuntimeShader(RADIAL_HIGHLIGHT_SHADER) }
    } else {
        null
    }
}
