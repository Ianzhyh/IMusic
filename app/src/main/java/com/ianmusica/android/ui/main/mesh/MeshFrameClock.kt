package com.ianmusica.android.ui.main.mesh

import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.sin

internal const val DefaultMeshFlowSpeed = 0.25f
internal const val PrimaryArtworkOrbitBaseSeconds = 22.5
internal const val LowerArtworkOrbitBaseSeconds = 180.0
private const val CreaseCycleSeconds = 22.0
private const val ArtworkOrbitRate = 1.5

internal fun meshMotionSeconds(playingNanos: Long, flowSpeed: Float): Double =
    playingNanos / 1_000_000_000.0 * (flowSpeed / DefaultMeshFlowSpeed)

internal fun meshArtworkOrbitAngle(motionSeconds: Double, periodSeconds: Double): Float =
    (2.0 * PI * ((motionSeconds * ArtworkOrbitRate / periodSeconds) % 1.0)).toFloat()

internal fun meshCreasePhase(playingNanos: Long, flowSpeed: Float, phaseOffsetRadians: Float = 0f): Float {
    val cycles = meshMotionSeconds(playingNanos, flowSpeed) / CreaseCycleSeconds
    return (.5 + .5 * sin(2.0 * PI * (cycles % 1.0) + phaseOffsetRadians)).toFloat()
}

/** 固定截止期节拍的 Vsync 循环，避免在 120Hz 屏幕上浪费背景重绘能耗。 */
internal suspend fun runMeshFrames(
    intervalNanos: Long,
    needsAnimation: () -> Boolean,
    nanoTime: () -> Long = System::nanoTime,
    onFrame: (Long) -> Unit,
) {
    require(intervalNanos > 0L)
    var nextFrameNanos: Long? = null
    while (coroutineContext.isActive && needsAnimation()) {
        withFrameNanos { frameTime ->
            val now = nanoTime()
            var deadline = (nextFrameNanos ?: now) + intervalNanos
            if (now - deadline >= intervalNanos) {
                deadline += ((now - deadline) / intervalNanos + 1L) * intervalNanos
            }
            nextFrameNanos = deadline
            onFrame(frameTime)
        }
        if (!coroutineContext.isActive || !needsAnimation()) return
        val remainingNanos = checkNotNull(nextFrameNanos) - nanoTime()
        delay((remainingNanos / 1_000_000L).coerceAtLeast(0L))
    }
}
