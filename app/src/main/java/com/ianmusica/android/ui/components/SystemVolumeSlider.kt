package com.ianmusica.android.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.icons.SfIcon

/**
 * Apple Music 风格应用内独立音量展开轨：
 * 直接调节内置播放器的音频增益（0%–100%，不修改 Android 系统媒体音量），
 * 按住拖动时从 7dp 弹簧展开至 11dp，所有动画读取收敛于绘制阶段实现 120fps 零重组。
 */
@Composable
fun AppVolumeSlider(
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onVolumeChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnChange by rememberUpdatedState(onVolumeChange)
    val latestOnFinished by rememberUpdatedState(onVolumeChangeFinished)
    val currentVolumeState = rememberUpdatedState(volume.coerceIn(0f, 1f))
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var pointerPressed by remember { mutableStateOf(false) }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptics = LocalHapticFeedback.current

    val pressed = pointerPressed || dragFraction != null
    val thicknessState = animateDpAsState(
        targetValue = if (pressed) 11.dp else 7.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 240f),
        label = "AppVolumeRailThickness",
    )
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 1.03f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 240f),
        label = "AppVolumeRailScale",
    )
    val railAlphaState = animateFloatAsState(
        targetValue = if (pressed) 0.92f else 0.64f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 240f),
        label = "AppVolumeRailAlpha",
    )
    val outlinePath = remember { Path() }

    Box(
        modifier = modifier
            .height(24.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    pointerPressed = true
                    try {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                        } while (event.changes.any { it.pressed })
                    } finally {
                        pointerPressed = false
                    }
                }
            }
            .pointerInput(isRtl) {
                detectTapGestures { offset ->
                    val f = computeRailFraction(offset.x, size.width.toFloat(), isRtl)
                    latestOnChange(f)
                    latestOnFinished(f)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
            .pointerInput(isRtl) {
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        val f = computeRailFraction(start.x, size.width.toFloat(), isRtl)
                        dragFraction = f
                        latestOnChange(f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val f = computeRailFraction(change.position.x, size.width.toFloat(), isRtl)
                        dragFraction = f
                        latestOnChange(f)
                    },
                    onDragEnd = {
                        val finalFraction = dragFraction
                        dragFraction = null
                        if (finalFraction != null) {
                            latestOnFinished(finalFraction)
                        }
                    },
                    onDragCancel = {
                        val finalFraction = dragFraction
                        dragFraction = null
                        if (finalFraction != null) {
                            latestOnFinished(finalFraction)
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .graphicsLayer {
                    val s = scaleState.value
                    scaleX = s
                    scaleY = s
                    alpha = railAlphaState.value.coerceIn(0f, 1f)
                },
        ) {
            if (size.width <= 1f || size.height <= 1f) return@Canvas
            val displayedFraction = (dragFraction ?: currentVolumeState.value).coerceIn(0f, 1f)
            val trackHeight = thicknessState.value.toPx().coerceIn(1f, size.height.coerceAtLeast(1f))
            val top = (size.height - trackHeight) / 2f
            val radius = trackHeight / 2f
            val activeWidth = size.width * displayedFraction
            val activeLeft = if (isRtl) size.width - activeWidth else 0f
            outlinePath.rewind()
            outlinePath.addRoundRect(
                RoundRect(
                    Rect(0f, top, size.width, top + trackHeight),
                    CornerRadius(radius),
                ),
            )
            clipPath(outlinePath) {
                drawRect(
                    color = Color.White.copy(alpha = 0.34f),
                    topLeft = Offset(0f, top),
                    size = Size(size.width, trackHeight),
                )
                if (activeWidth > 0f) {
                    drawRect(
                        color = Color.White,
                        topLeft = Offset(activeLeft, top),
                        size = Size(activeWidth, trackHeight),
                    )
                }
            }
        }
    }
}

/**
 * 播放器应用内音量整行（左静音切换图标 + 液态展开音量轨 + 右最大音量/步进图标）。
 * 左侧点击可在静音与上次非零音量之间快速切换；右侧点击步进 +10% 至满电平。
 */
@Composable
fun PlayerVolumeRow(
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onVolumeChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clamped = volume.coerceIn(0f, 1f)
    val isMuted = clamped <= 0.005f
    var lastNonZeroVolume by remember { mutableFloatStateOf(if (clamped > 0.05f) clamped else 0.7f) }
    if (clamped > 0.05f) {
        lastNonZeroVolume = clamped
    }
    val haptics = LocalHapticFeedback.current

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .clickable(
                    interactionSource = null,
                    indication = null,
                    role = Role.Button,
                ) {
                    val next = if (isMuted) lastNonZeroVolume.coerceIn(0.1f, 1f) else 0f
                    onVolumeChange(next)
                    onVolumeChangeFinished(next)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                },
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                systemName = if (isMuted) "speaker.slash.fill" else "speaker.fill",
                contentDescription = null,
                tint = Color.White.copy(alpha = if (isMuted) 0.82f else 0.56f),
                size = 15.dp,
            )
        }
        Spacer(Modifier.width(8.dp))
        AppVolumeSlider(
            volume = clamped,
            onVolumeChange = onVolumeChange,
            onVolumeChangeFinished = onVolumeChangeFinished,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .clickable(
                    interactionSource = null,
                    indication = null,
                    role = Role.Button,
                ) {
                    val next = (clamped + 0.10f).coerceAtMost(1f)
                    onVolumeChange(next)
                    onVolumeChangeFinished(next)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                },
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                systemName = "speaker.wave.3.fill",
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.56f),
                size = 17.dp,
            )
        }
    }
}
