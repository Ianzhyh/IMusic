package com.ianmusica.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ianmusica.android.theme.IanMusicTheme

@Composable
fun IanMusicSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trackHeight: Dp = 6.dp,
    thumbRadius: Dp = 6.dp,
    activeColor: Color = IanMusicTheme.primary,
    inactiveColor: Color = IanMusicTheme.extendedColors.surfaceVariant,
    thumbColor: Color = Color.White,
    onValueChangeFinished: (() -> Unit)? = null,
    /**
     * 触摸区域高度。null 表示沿用老公式（`thumbRadius * 2 + 12dp`，通常 24dp，偏小）。
     * 设置面板里的滑条建议传 48dp（Android 的最小触摸目标）；
     * 播放器那条细进度条依赖紧凑高度，保持默认即可。
     */
    touchHeight: Dp? = null
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableStateOf(0f) }

    val displayProgress = if (isDragging) dragProgress else value.coerceIn(0f, 1f)
    val resolvedHeight = touchHeight ?: (thumbRadius * 2 + 12.dp)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            // 视觉高度保持纤细，但触摸区域可以撑到 48dp：
            // 之前手势节点只有 24dp（thumbRadius*2+12dp），手指稍微偏一点就拖不动。
            .height(resolvedHeight)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragProgress = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onValueChange(dragProgress)
                    },
                    onDragEnd = {
                        isDragging = false
                        onValueChangeFinished?.invoke()
                    },
                    onDragCancel = {
                        isDragging = false
                        onValueChangeFinished?.invoke()
                    }
                ) { change, dragAmount ->
                    change.consume()
                    dragProgress = (dragProgress + dragAmount / size.width.toFloat()).coerceIn(0f, 1f)
                    onValueChange(dragProgress)
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onTap = { offset ->
                        val tapProgress = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onValueChange(tapProgress)
                        onValueChangeFinished?.invoke()
                    }
                )
            }
            // 读屏可用：告知这是一个滑条并报出当前 0..1 进度
            .progressSemantics(value.coerceIn(0f, 1f)),
        contentAlignment = Alignment.CenterStart
    ) {
        // 触摸区域可以更高，视觉上的轨道 / thumb 仍然居中画在原本的纤细高度里
        val trackWidth = maxWidth
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(resolvedHeight),
            contentAlignment = Alignment.CenterStart
        ) {
            // Inactive Track
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(trackHeight / 2))
                    .background(inactiveColor)
            )
            // Active Track
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction = displayProgress.coerceAtLeast(0.001f))
                    .height(trackHeight)
                    .clip(RoundedCornerShape(trackHeight / 2))
                    .background(activeColor)
            )
            // Thumb
            Box(
                modifier = Modifier
                    .offset(
                        x = trackWidth * displayProgress - thumbRadius,
                        y = 0.dp
                    )
                    .size(thumbRadius * 2)
                    .clip(CircleShape)
                    .background(thumbColor)
            )
        }
    }
}
