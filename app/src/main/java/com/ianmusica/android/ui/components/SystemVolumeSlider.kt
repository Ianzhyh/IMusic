package com.ianmusica.android.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Apple Music 风格系统媒体音量展开轨：
 * 直接读写 [AudioManager.STREAM_MUSIC]，并通过广播同步物理音量键变化；
 * 按住拖动时从 7dp 弹簧展开至 11dp，与播放进度条视觉语言完全一致。
 */
@Composable
fun SystemVolumeSlider(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableIntStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var pointerPressed by remember { mutableStateOf(false) }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") {
                    volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                }
            }
        }
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        onDispose { context.unregisterReceiver(receiver) }
    }

    val pressed = pointerPressed || dragFraction != null
    val thickness by animateDpAsState(
        targetValue = if (pressed) 11.dp else 7.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 240f),
        label = "VolumeRailThickness",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 1.03f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 240f),
        label = "VolumeRailScale",
    )
    val railAlpha by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 0.64f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 240f),
        label = "VolumeRailAlpha",
    )

    val displayedFraction = (dragFraction ?: (volume.toFloat() / maxVolume)).coerceIn(0f, 1f)

    fun applyVolume(fraction: Float) {
        val target = (fraction.coerceIn(0f, 1f) * maxVolume).roundToInt().coerceIn(0, maxVolume)
        if (target != volume) {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            volume = target
        }
    }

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
                    applyVolume(f)
                }
            }
            .pointerInput(isRtl) {
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        val f = computeRailFraction(start.x, size.width.toFloat(), isRtl)
                        dragFraction = f
                        applyVolume(f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val f = computeRailFraction(change.position.x, size.width.toFloat(), isRtl)
                        dragFraction = f
                        applyVolume(f)
                    },
                    onDragEnd = { dragFraction = null },
                    onDragCancel = { dragFraction = null },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = railAlpha.coerceIn(0f, 1f)
                },
        ) {
            val trackHeight = thickness.toPx().coerceIn(1f, size.height)
            val top = (size.height - trackHeight) / 2f
            val radius = trackHeight / 2f
            val activeWidth = size.width * displayedFraction
            val activeLeft = if (isRtl) size.width - activeWidth else 0f
            val outline = Path().apply {
                addRoundRect(
                    RoundRect(
                        Rect(0f, top, size.width, top + trackHeight),
                        CornerRadius(radius),
                    ),
                )
            }
            clipPath(outline) {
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
