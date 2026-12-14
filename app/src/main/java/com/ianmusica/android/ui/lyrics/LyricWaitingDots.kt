package com.ianmusica.android.ui.lyrics

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

private const val DOT_COUNT = 3
private const val FIRST_DOT_DELAY_MS = 1_000f
private const val DOT_FADE_SPACING_MS = 100f
private const val EXIT_LEAD_MS = 1_800f
private const val EXIT_SCALE_UP_MS = 1_000f
private const val EXIT_FADE_MS = 300f
private const val EXIT_SCALE_DOWN_MS = 500f
private const val BREATH_DELAY_MS = 200f
private const val SLOT_SETTLING_MS = 892f
private const val SLOT_ANGULAR_FREQUENCY = 4.358898943540674 // sqrt(100 - 9^2)

private val DotDiameter = 12.dp
private val DotSpacing = 8.dp
private val WaitingDotSlotHeight = 40.dp
private val DotEaseOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)
private val DotEaseIn = CubicBezierEasing(0.42f, 0f, 1f, 1f)
private val DotExitPreparation = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

/**
 * 时间轴驱动的 Apple Music 间奏三点呼吸等待球：
 * - 完全基于当前播放毫秒无状态采样，拖动进度条/暂停零残影；
 * - 槽位展开与收起走精确阻尼弹簧高度（在 `layout` 阶段测量，零组合期重组）。
 */
@Composable
internal fun LyricWaitingDots(
    interval: IntRange,
    currentTime: () -> Int,
    alignment: KaraokeAlignment,
    centerOffset: Dp,
    horizontalInset: Dp = 4.dp,
    color: Color = Color.White,
    lineSpacing: Dp = 25.dp,
) {
    val timing = remember(interval) { WaitingDotsTiming(interval) }
    val expandedHeight = with(LocalDensity.current) { (WaitingDotSlotHeight + lineSpacing.coerceAtLeast(0.dp)).toPx() }
    val slotHeight = remember(timing, currentTime, expandedHeight) {
        derivedStateOf { (expandedHeight * timing.slotProgress(currentTime())).roundToInt() }
    }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
            .layout { measurable, constraints ->
                val height = constraints.constrainHeight(slotHeight.value)
                val dots = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(dots.width, dots.height) { dots.place(0, 0) }
            },
    ) {
        val elapsed = timing.elapsed(currentTime())
        if (elapsed < FIRST_DOT_DELAY_MS || size.height <= 0f) return@Canvas
        val exitOpacity = timing.exitOpacity(elapsed)
        if (exitOpacity <= 0f) return@Canvas
        val diameter = DotDiameter.toPx()
        val step = diameter + DotSpacing.toPx()
        val width = diameter + (DOT_COUNT - 1) * step
        val insetPx = horizontalInset.toPx()
        val left = if (alignment == KaraokeAlignment.End) size.width - insetPx - width else insetPx
        val centerY = size.height / 2f + centerOffset.toPx()
        val radius = timing.scale(elapsed) * diameter / 2f
        repeat(DOT_COUNT) { index ->
            val alpha = timing.entryOpacity(index, elapsed) * exitOpacity
            if (alpha > 0f) {
                drawCircle(
                    color = color,
                    radius = radius,
                    center = Offset(left + diameter / 2f + index * step, centerY),
                    alpha = alpha,
                )
            }
        }
    }
}

internal class WaitingDotsTiming(interval: IntRange) {
    private val start = interval.first
    private val duration = (interval.last.toLong() - start + 1).coerceAtLeast(0).toFloat()
    private val exitCue = duration - EXIT_LEAD_MS
    private val dotPeriod = ((exitCue - FIRST_DOT_DELAY_MS) / DOT_COUNT).coerceAtLeast(1f)
    private val fadeInDuration = (dotPeriod - DOT_FADE_SPACING_MS).coerceAtLeast(1f)
    private val breathStep = exitCue.coerceAtLeast(1f) /
        (2 * floor(exitCue / 4_000f).coerceAtLeast(1f))
    private val breathDuration = (breathStep - 2 * BREATH_DELAY_MS).coerceAtLeast(1f)

    fun elapsed(position: Int): Float = (position.toLong() - start).toFloat()

    fun slotProgress(position: Int): Float {
        val elapsed = elapsed(position)
        if (elapsed <= 0f || elapsed >= duration) return 0f
        val collapseElapsed = elapsed - (exitCue + EXIT_SCALE_UP_MS + EXIT_FADE_MS)
        return if (collapseElapsed > 0f) 1f - slotSpring(collapseElapsed) else slotSpring(elapsed)
    }

    private fun slotSpring(elapsed: Float): Float {
        if (elapsed >= SLOT_SETTLING_MS) return 1f
        val seconds = elapsed / 1_000.0
        val phase = SLOT_ANGULAR_FREQUENCY * seconds
        val remaining = exp(-9.0 * seconds) * (cos(phase) + 9.0 / SLOT_ANGULAR_FREQUENCY * sin(phase))
        return (1.0 - remaining).toFloat().coerceIn(0f, 1f)
    }

    fun entryOpacity(index: Int, elapsed: Float): Float =
        progress(elapsed - FIRST_DOT_DELAY_MS - index * dotPeriod, fadeInDuration)

    fun exitOpacity(elapsed: Float): Float =
        1f - DotEaseIn.transform(progress(elapsed - exitCue - EXIT_SCALE_UP_MS, EXIT_FADE_MS))

    fun scale(elapsed: Float): Float {
        val exitTime = elapsed - exitCue
        return when {
            exitTime <= 0f -> breathScale(elapsed)
            exitTime < EXIT_SCALE_UP_MS -> lerp(
                breathScale(exitCue),
                1.2f,
                DotExitPreparation.transform(progress(exitTime, EXIT_SCALE_UP_MS)),
            )
            else -> lerp(
                1.2f,
                0.2f,
                DotEaseIn.transform(progress(exitTime - EXIT_SCALE_UP_MS, EXIT_SCALE_DOWN_MS)),
            )
        }
    }

    private fun breathScale(elapsed: Float): Float {
        val firstBreath = FIRST_DOT_DELAY_MS + BREATH_DELAY_MS
        val secondBreath = breathStep + BREATH_DELAY_MS
        if (elapsed <= secondBreath) return firstBreathScale(elapsed - firstBreath)

        val phase = ((elapsed - BREATH_DELAY_MS) / breathStep).toInt()
        val target = if (phase % 2 == 0) 1.2f else 0.9f
        val start = when {
            phase == 1 -> firstBreathScale(secondBreath - firstBreath)
            phase % 2 == 0 -> 0.9f
            else -> 1.2f
        }
        val elapsedInPhase = elapsed - phase * breathStep - BREATH_DELAY_MS
        return lerp(start, target, DotEaseOut.transform(progress(elapsedInPhase, breathDuration)))
    }

    private fun firstBreathScale(elapsed: Float): Float =
        lerp(1f, 1.2f, DotEaseOut.transform(progress(elapsed, breathDuration)))

    private fun progress(elapsed: Float, duration: Float): Float = (elapsed / duration).coerceIn(0f, 1f)
}
