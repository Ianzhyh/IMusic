package com.ianmusica.android.ui.lyrics

import androidx.compose.animation.core.AnimationConstants
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.runtime.SnapshotMutationPolicy
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * 逐行级联波浪位移动画引擎（移植自 Apple Music / 开源参考逐行物理弹簧模型）：
 * - 行切换按行序错峰 50ms 启动弹簧，形成自然流水波浪感（回退翻行 25ms 更利落）；
 * - 逐字歌词自动按句间空隙（200..750ms）自适应调整弹簧响应周期，并通过 [timedWordFollowCue]
 *   在上一句尾音即将结束时提前启动滚屏，新句开唱即稳稳落定阅读锚点；
 * - 强制保持相邻行垂直顺序单调不重叠，支持 UIKit 0.998 阻尼惯性手势浏览 [LyricFlingBehavior]。
 */
private const val SCROLL_DECELERATION_RATE = 0.998
private const val COMPOSE_DECAY_COEFFICIENT = 4.2
private const val LYRIC_ROW_STAGGER_STEP_MS = 50L
private const val TIMED_WORD_SPRING_MIN_GAP_MS = 200L
private const val TIMED_WORD_SPRING_MAX_GAP_MS = 750L
private const val TIMED_WORD_SETTLING_STEP_MS = 50
private const val PREVIOUS_VOCAL_END_WINDOW_MS = 500

private val LyricRowSpring = spring<Float>(
    dampingRatio = 0.9f,
    stiffness = 100f,
    visibilityThreshold = 0.5f,
)

private val LyricSelectionSpring = spring<Float>(
    dampingRatio = 1.0963225f,
    stiffness = 130f,
    visibilityThreshold = 0.5f,
)

private val LyricOffsetEquality = object : SnapshotMutationPolicy<IntArray> {
    override fun equivalent(a: IntArray, b: IntArray): Boolean = a.contentEquals(b)
}

private val TimedWordSettlingSamplesMillis = doubleArrayOf(
    681.413913, 721.367707, 762.325135, 804.305471, 847.334472, 891.442966,
    936.666021, 983.042437, 1030.614465, 1079.427670, 1129.530888, 1180.976265,
)

internal class LyricRowStagger(
    private val sourceLayout: LazyListLayoutInfo,
    private val indices: List<Int>,
    private val keepAlivePx: Int,
    val travelPx: Int,
    val spring: SpringSpec<Float>,
    val movingBackward: Boolean,
) {
    fun canApply(layout: LazyListLayoutInfo): Boolean = layout !== sourceLayout

    fun delays(layout: LazyListLayoutInfo, lineCount: Int): Map<Int, Long> {
        val destinationRows = lyricRowsInRange(
            layout = layout,
            lineCount = lineCount,
            top = layout.viewportStartOffset + keepAlivePx,
            bottom = layout.viewportEndOffset - keepAlivePx,
        )
        val union = (indices + destinationRows).distinct().sorted()
        val order = if (movingBackward) union.asReversed() else union
        val step = if (movingBackward) LYRIC_ROW_STAGGER_STEP_MS / 2 else LYRIC_ROW_STAGGER_STEP_MS
        return buildMap {
            order.forEachIndexed { rank, index ->
                put(index, (rank - 1).coerceAtLeast(0) * step)
            }
        }
    }
}

internal fun timedWordRowSpring(gapMillis: Long): SpringSpec<Float> {
    val fraction = clampedTimedWordGap(gapMillis).toFloat() /
        (TIMED_WORD_SPRING_MAX_GAP_MS - TIMED_WORD_SPRING_MIN_GAP_MS)
    val responseSeconds = 0.48f + 0.27f * fraction
    val frequency = (2 * PI / responseSeconds).toFloat()
    return spring(
        dampingRatio = 0.78f + 0.12f * (1f - fraction),
        stiffness = frequency * frequency,
        visibilityThreshold = 0.5f,
    )
}

private fun clampedTimedWordGap(gapMillis: Long): Int =
    (gapMillis.coerceIn(TIMED_WORD_SPRING_MIN_GAP_MS, TIMED_WORD_SPRING_MAX_GAP_MS) -
        TIMED_WORD_SPRING_MIN_GAP_MS).toInt()

internal fun timedWordFollowCue(lines: List<ISyncedLine>, fromIndex: Int): Int? {
    val from = lines.getOrNull(fromIndex) as? KaraokeLine.MainKaraokeLine ?: return null
    val next = lines.getOrNull(fromIndex + 1) as? KaraokeLine.MainKaraokeLine ?: return null
    if (from.start >= from.end || next.start >= next.end || next.start <= from.start) return null
    val overlaps = next.start < from.end
    val oppositeSides = (from.alignment == KaraokeAlignment.End) != (next.alignment == KaraokeAlignment.End)
    if (overlaps && oppositeSides) return null
    if (!from.accompanimentLines.isNullOrEmpty() || !next.accompanimentLines.isNullOrEmpty() ||
        from.syllables.none { it.content.isNotBlank() && it.start < it.end } ||
        next.syllables.none { it.content.isNotBlank() && it.start < it.end }
    ) return null

    val gap = clampedTimedWordGap(next.start.toLong() - from.end)
    val sample = gap / TIMED_WORD_SETTLING_STEP_MS
    val settlingStart = TimedWordSettlingSamplesMillis[sample]
    val settlingEnd = TimedWordSettlingSamplesMillis.getOrElse(sample + 1) { settlingStart }
    val fraction = (gap % TIMED_WORD_SETTLING_STEP_MS).toDouble() / TIMED_WORD_SETTLING_STEP_MS
    val settlingDuration = settlingStart + (settlingEnd - settlingStart) * fraction
    val springGate = ceil(next.start - settlingDuration).toInt()
    val predecessorGate = (from.end.toLong() - PREVIOUS_VOCAL_END_WINDOW_MS + 1).coerceAtLeast(0).toInt()
    return maxOf(springGate, predecessorGate).takeIf { it < minOf(from.end, next.start) }
}

internal fun timedWordViewportTarget(
    focusedIndex: Int,
    positionedIndex: Int,
    cueMillis: Int?,
    previousPosition: Int,
    position: Int,
    positionedByCue: Boolean = false,
): Int {
    if (position < previousPosition) return focusedIndex
    val isAhead = positionedByCue && focusedIndex < positionedIndex
    if (cueMillis != null && position > previousPosition && position >= cueMillis &&
        (isAhead || focusedIndex == positionedIndex)
    ) {
        return positionedIndex + 1
    }
    return if (isAhead) positionedIndex else focusedIndex
}

internal fun lyricRowStagger(
    layout: LazyListLayoutInfo,
    keepAlivePx: Int,
    targetIndex: Int,
    anchorPx: Int,
    lineCount: Int,
    isLineSelection: Boolean = false,
    timedWordGapMillis: Long? = null,
): LyricRowStagger {
    val start = layout.viewportStartOffset + keepAlivePx
    val end = layout.viewportEndOffset - keepAlivePx
    val target = layout.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    val delta = if (target == null) 0 else target.offset - (start + anchorPx)
    val top = minOf(start, start + delta)
    val bottom = maxOf(end, end + delta)
    val indices = lyricRowsInRange(layout, lineCount, top, bottom)
    val movingBackward = if (target == null) targetIndex < (indices.firstOrNull() ?: targetIndex) else delta < 0
    val animation = when {
        isLineSelection -> LyricSelectionSpring
        timedWordGapMillis != null -> timedWordRowSpring(timedWordGapMillis)
        else -> LyricRowSpring
    }
    return LyricRowStagger(layout, indices, keepAlivePx, delta, animation, movingBackward)
}

private fun lyricRowsInRange(layout: LazyListLayoutInfo, lineCount: Int, top: Int, bottom: Int): List<Int> =
    layout.visibleItemsInfo.mapNotNull { item ->
        item.index.takeIf {
            it < lineCount && item.size > 0 && item.offset + item.size > top && item.offset < bottom
        }
    }

internal class LyricFlingBehavior(velocityThreshold: Float) : FlingBehavior {
    private val decay = exponentialDecay<Float>(
        frictionMultiplier = (-1_000 * ln(SCROLL_DECELERATION_RATE) / COMPOSE_DECAY_COEFFICIENT).toFloat(),
        absVelocityThreshold = velocityThreshold,
    )

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        var lastPosition = 0f
        var remainingVelocity = 0f
        AnimationState(initialValue = 0f, initialVelocity = initialVelocity).animateDecay(decay) {
            val delta = value - lastPosition
            lastPosition = value
            if (abs(delta - scrollBy(delta)) > 0.5f) {
                remainingVelocity = velocity
                cancelAnimation()
            }
        }
        return remainingVelocity
    }
}

internal class LyricRowsMotion(private val scope: CoroutineScope) {
    private var lastLayout: LazyListLayoutInfo? = null
    private var lastStagger: LyricRowStagger? = null
    private var lastBrowsing = false
    private val rows = mutableMapOf<Int, LyricRowMotion>()
    private var orderedRows by mutableStateOf(emptyList<LyricRowMotion>())
    private var movingBackward by mutableStateOf(false)
    private val offsets by derivedStateOf(LyricOffsetEquality) {
        val ordered = orderedRows
        val backward = movingBackward
        var limit = if (backward) Int.MAX_VALUE else Int.MIN_VALUE
        IntArray(ordered.size).apply {
            for (slot in if (backward) indices.reversed() else indices) {
                val wanted = ordered[slot].offset.roundToInt()
                limit = if (backward) minOf(limit, wanted) else maxOf(limit, wanted)
                this[slot] = limit
            }
        }
    }

    fun offset(
        index: Int,
        layout: LazyListLayoutInfo,
        lineCount: Int,
        browsing: Boolean,
        stagger: LyricRowStagger?,
    ): Int {
        val previousLayout = lastLayout
        if (layout !== previousLayout || browsing != lastBrowsing) {
            val appliedStagger = stagger?.takeIf { it === lastStagger || it.canApply(layout) }
            val newStagger = appliedStagger?.takeIf { it !== lastStagger && previousLayout != null && !browsing }
            val delays = newStagger?.delays(layout, lineCount).orEmpty()
            val travel = newStagger?.travelPx ?: 0
            val reversing = newStagger != null && newStagger.movingBackward != movingBackward
            val leadingRow = if (movingBackward) orderedRows.lastOrNull() else orderedRows.firstOrNull()
            val leadingRowLeft = leadingRow != null && layout.visibleItemsInfo.none {
                it.index == leadingRow.index && it.size > 0
            }
            val previousOffsets = if (reversing || leadingRowLeft) offsets else null
            val isReflow = appliedStagger === lastStagger && layout.visibleItemsInfo.any { item ->
                rows[item.index]?.measuredHeight?.let { it != item.size } == true
            }
            val next = buildList {
                for (item in layout.visibleItemsInfo) {
                    if (item.index >= lineCount || item.size == 0) continue
                    val y = item.offset.toFloat()
                    val delay = delays[item.index]
                    val row = rows.getOrPut(item.index) {
                        LyricRowMotion(item.index, if (delay != null) y + travel else y)
                    }
                    row.measuredHeight = item.size
                    row.update(
                        y = y,
                        isBrowsing = browsing,
                        isReflow = isReflow,
                        spring = appliedStagger?.spring ?: LyricRowSpring,
                        scope = scope,
                        isNewStagger = newStagger != null,
                        delayMillis = delay ?: 0L,
                        reversing = reversing,
                        previousOffset = previousOffsets?.getOrNull(row.slot),
                    )
                    row.slot = size
                    add(row)
                }
            }
            val retained = next.mapTo(mutableSetOf()) { it.index }
            rows.entries.removeAll { (rowIndex, row) ->
                (rowIndex !in retained).also { if (it) row.cancel() }
            }
            orderedRows = next
            if (appliedStagger != null) movingBackward = appliedStagger.movingBackward
            lastLayout = layout
            lastStagger = appliedStagger
            lastBrowsing = browsing
        }
        return rows[index]?.let { offsets[it.slot] } ?: 0
    }
}

private class LyricRowMotion(val index: Int, initialY: Float) {
    var slot = -1
    var measuredHeight = 0
    private var motion: Job? = null
    private var pendingRetarget: Job? = null
    private var pendingSpring = LyricRowSpring
    private var pendingDelayNanos = 0L
    private var pendingElapsedNanos = 0L
    private var motionVelocity = 0f
    private var motionFrameNanos = AnimationConstants.UnspecifiedTime
    private var lastY = initialY
    private var layoutShift = 0f
    private var animatedY by mutableFloatStateOf(initialY)
    private var requestedY by mutableFloatStateOf(initialY)

    val offset get() = animatedY - requestedY

    fun cancel() {
        pendingRetarget?.cancel()
        motion?.cancel()
    }

    fun update(
        y: Float,
        isBrowsing: Boolean,
        isReflow: Boolean,
        spring: SpringSpec<Float>,
        scope: CoroutineScope,
        isNewStagger: Boolean,
        delayMillis: Long,
        reversing: Boolean,
        previousOffset: Int?,
    ) {
        if (isBrowsing || isReflow) layoutShift += y - lastY
        lastY = y
        val target = y - layoutShift
        val constrained = previousOffset?.takeIf { abs(offset - it) > 0.5f }
        if (constrained != null) {
            motion?.cancel()
            animatedY = requestedY + constrained
            motionVelocity = 0f
        }
        val targetChanged = abs(requestedY - target) > 0.25f
        requestedY = target
        if (isBrowsing && pendingRetarget != null) {
            retarget(scope, LyricRowSpring, 0L)
        } else if (isNewStagger && (targetChanged || reversing || constrained != null)) {
            if (reversing) {
                pendingRetarget?.cancel()
                pendingRetarget = null
            }
            retarget(scope, spring, delayMillis)
        } else if ((targetChanged || constrained != null) && pendingRetarget == null) {
            startMotion(scope, spring)
        }
    }

    private fun retarget(scope: CoroutineScope, spring: SpringSpec<Float>, delayMillis: Long) {
        val scale = scope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        val delayNanos = (delayMillis * 1_000_000.0 * scale).toLong()
        if (delayNanos <= 0L) {
            pendingRetarget?.cancel()
            pendingRetarget = null
            startMotion(scope, spring)
            return
        }

        pendingSpring = spring
        if (pendingRetarget != null) {
            pendingDelayNanos = minOf(pendingDelayNanos, pendingElapsedNanos + delayNanos)
            return
        }
        pendingDelayNanos = delayNanos
        pendingElapsedNanos = 0L
        pendingRetarget = scope.launch {
            val start = withFrameNanos { it }
            while (pendingElapsedNanos < pendingDelayNanos) {
                pendingElapsedNanos = withFrameNanos { it } - start
            }
            pendingRetarget = null
            startMotion(scope, pendingSpring)
        }
    }

    private fun startMotion(scope: CoroutineScope, spring: SpringSpec<Float>) {
        val lastFrame = if (motion?.isActive == true) motionFrameNanos else AnimationConstants.UnspecifiedTime
        motion?.cancel()
        val initialVelocity = motionVelocity
        val target = requestedY
        if (animatedY == target && initialVelocity == 0f) return
        motion = scope.launch {
            val animation = AnimationState(animatedY, initialVelocity, lastFrameTimeNanos = lastFrame)
            animation.animateTo(target, spring, sequentialAnimation = lastFrame != AnimationConstants.UnspecifiedTime) {
                animatedY = value
                motionVelocity = velocity
                motionFrameNanos = lastFrameTimeNanos
            }
            motionVelocity = 0f
            motionFrameNanos = AnimationConstants.UnspecifiedTime
        }
    }
}
