package com.ianmusica.android.ui.lyrics

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.tanh

/**
 * 空间陀螺仪微视差滤波器（参考 `ColdP/AuraPlayer` `SpatialGyroMotion`）：
 * 将设备陀螺仪角速度积分为平滑有界的 `[-1f, 1f]` 空间视差坐标，并具备柔和自动回中，
 * 让平板/横屏全屏封面在任意握持姿态下呈现 Apple Spatial Scenes 般的立体纵深感。
 */
internal class SpatialGyroFilter(
    private val sensitivity: Float = 2.4f,
    private val recenterRatePerSec: Float = 1.25f,
    private val smoothRatePerSec: Float = 14f,
) {
    private var targetX = 0f
    private var targetY = 0f
    var x: Float = 0f
        private set
    var y: Float = 0f
        private set

    fun ingestAngularVelocity(
        wxRadPerSec: Float,
        wyRadPerSec: Float,
        dtSec: Float,
        displayRotation: Int = Surface.ROTATION_0,
    ) {
        val dt = dtSec.coerceIn(0f, 0.08f)
        if (dt <= 0f) return
        val (yawRate, pitchRate) = remapAxes(wxRadPerSec, wyRadPerSec, displayRotation)
        targetX = (targetX + yawRate * dt * sensitivity).coerceIn(-1.4f, 1.4f)
        targetY = (targetY + pitchRate * dt * sensitivity).coerceIn(-1.4f, 1.4f)
    }

    fun step(dtSec: Float): Pair<Float, Float> {
        val dt = dtSec.coerceIn(0f, 0.05f)
        if (dt <= 0f) return x to y
        val decay = exp(-dt * recenterRatePerSec)
        targetX *= decay
        targetY *= decay
        val desiredX = tanh(targetX.toDouble()).toFloat()
        val desiredY = tanh(targetY.toDouble()).toFloat()
        val blend = 1f - exp(-dt * smoothRatePerSec)
        x += (desiredX - x) * blend
        y += (desiredY - y) * blend
        if (abs(x) < 0.0005f && abs(targetX) < 0.0005f) x = 0f
        if (abs(y) < 0.0005f && abs(targetY) < 0.0005f) y = 0f
        return x to y
    }

    fun reset() {
        targetX = 0f
        targetY = 0f
        x = 0f
        y = 0f
    }

    companion object {
        internal fun remapAxes(wx: Float, wy: Float, displayRotation: Int): Pair<Float, Float> = when (displayRotation) {
            Surface.ROTATION_90 -> -wx to wy
            Surface.ROTATION_180 -> -wy to -wx
            Surface.ROTATION_270 -> wx to -wy
            else -> wy to wx
        }
    }
}

@Composable
internal fun rememberSpatialGyroTilt(enabled: Boolean): State<Offset> {
    val context = LocalContext.current
    val filter = remember { SpatialGyroFilter() }
    val tiltState = remember { mutableStateOf(Offset.Zero) }

    DisposableEffect(enabled, context) {
        if (!enabled) {
            filter.reset()
            onDispose {}
        } else {
            val sensorManager = context.getSystemService(SensorManager::class.java)
            val gyro = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
            var lastEventNs = 0L
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val rotation = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            context.display.rotation
                        } else {
                            Surface.ROTATION_0
                        }
                    }.getOrDefault(Surface.ROTATION_0)
                    val dtSec = if (lastEventNs == 0L) 0.016f
                    else ((event.timestamp - lastEventNs) / 1e9f).coerceIn(0.001f, 0.08f)
                    lastEventNs = event.timestamp
                    filter.ingestAngularVelocity(event.values[0], event.values[1], dtSec, rotation)
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            if (gyro != null) {
                sensorManager.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_GAME)
            }
            onDispose {
                if (gyro != null) sensorManager.unregisterListener(listener)
            }
        }
    }

    LaunchedEffect(enabled) {
        if (!enabled) {
            filter.reset()
            tiltState.value = Offset.Zero
            return@LaunchedEffect
        }
        var lastNs = withFrameNanos { it }
        while (true) {
            val nowNs = withFrameNanos { it }
            val dtSec = ((nowNs - lastNs) / 1e9f).coerceIn(0f, 0.05f)
            lastNs = nowNs
            val (sx, sy) = filter.step(dtSec)
            val cur = tiltState.value
            if (abs(sx - cur.x) > 0.0008f || abs(sy - cur.y) > 0.0008f) {
                tiltState.value = Offset(sx, sy)
            }
        }
    }

    return tiltState
}
