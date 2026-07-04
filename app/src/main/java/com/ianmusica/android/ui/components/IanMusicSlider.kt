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
    activeColor: Color = IanMusicTheme.extendedColors.accent,
    inactiveColor: Color = IanMusicTheme.extendedColors.surfaceVariant,
    thumbColor: Color = Color.White,
    onValueChangeFinished: (() -> Unit)? = null
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableStateOf(0f) }

    val displayProgress = if (isDragging) dragProgress else value.coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(thumbRadius * 2 + 12.dp) // Moderate touch target to prevent overlapping clicks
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
            },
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
                    x = maxWidth * displayProgress - thumbRadius,
                    y = 0.dp
                )
                .size(thumbRadius * 2)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}
