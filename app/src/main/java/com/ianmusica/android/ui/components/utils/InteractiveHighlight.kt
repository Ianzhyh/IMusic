package com.ianmusica.android.ui.components.utils

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.util.fastCoerceIn

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max

class InteractiveHighlight(
    val animationScope: CoroutineScope,
    val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset },
    interactionSource: MutableInteractionSource? = null
) {

    private val pressProgressAnimationSpec =
        spring(0.5f, 300f, 0.001f)
    private val positionAnimationSpec =
        spring(0.5f, 300f, Offset.VisibilityThreshold)

    private val pressProgressAnimation =
        Animatable(0f, 0.001f)
    private val positionAnimation =
        Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)

    // 轻点驱动的按压动画（与拖动驱动相互独立，最终取两者最大值）
    private val tapPressProgressAnimation =
        Animatable(0f, 0.001f)

    // 实时按压位置（元素本地坐标）：轻点在 Press 时记录，拖动时逐帧跟随手指。
    // 松开后保留最后一次位置，保证柔光淡出期间不跳变。
    private val pressPositionState = mutableStateOf<Offset?>(null)

    private var startPosition = Offset.Zero

    /** 轻点或拖动驱动的最新生效按压进度，取两者最大值。 */
    val pressProgress: Float
        get() = max(pressProgressAnimation.value, tapPressProgressAnimation.value)
    val offset: Offset get() = positionAnimation.value - startPosition

    /** 实时触点位置（按下/拖动跟随手指）；从未按压过则为 null。 */
    val pressPosition: Offset?
        get() = pressPositionState.value

    init {
        // InteractiveHighlight 是普通类（非 @Composable），无法直接调用 collectIsPressedAsState，
        // 这里直接收集 interactions，语义与其一致：Press 置起、Release/Cancel 落下。
        val source = interactionSource
        if (source != null) {
            animationScope.launch {
                source.interactions.collect { interaction ->
                    when (interaction) {
                        is PressInteraction.Press -> {
                            pressPositionState.value = interaction.pressPosition
                            launch {
                                tapPressProgressAnimation.animateTo(1f, pressProgressAnimationSpec)
                            }
                        }

                        is PressInteraction.Release -> {
                            launch {
                                tapPressProgressAnimation.animateTo(0f, pressProgressAnimationSpec)
                            }
                        }

                        is PressInteraction.Cancel -> {
                            launch {
                                tapPressProgressAnimation.animateTo(0f, pressProgressAnimationSpec)
                            }
                        }
                    }
                }
            }
        }
    }

    val gestureModifier: Modifier =
        Modifier.pointerInput(animationScope) {
            detectDragGestures(
                onDragStart = { offset ->
                    startPosition = offset
                    pressPositionState.value = offset
                    animationScope.launch {
                        launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
                        launch { positionAnimation.snapTo(startPosition) }
                    }
                },
                onDragEnd = {
                    animationScope.launch {
                        launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                        launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                    }
                },
                onDragCancel = {
                    animationScope.launch {
                        launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                        launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                    }
                }
            ) { change, _ ->
                // 拖动跟随：位置实时更新（柔光跟着手指走），形变仍读 offset
                pressPositionState.value = change.position
                animationScope.launch { positionAnimation.snapTo(change.position) }
            }
        }
}
