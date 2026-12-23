package com.example.mytime.system

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import com.example.mytime.ui.ClockState
import kotlin.math.abs
import kotlinx.coroutines.flow.StateFlow

internal class ParallaxSensor(
    context: Context,
    private val state: StateFlow<ClockState>,
    private val onOffset: (Offset) -> Unit
) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private var basePitch: Float? = null
    private var baseRoll: Float? = null
    private var smoothParallax = Offset.Zero
    private var lastSensorUpdateTimeMs = 0L
    private val rotationMatrix = FloatArray(9)
    private val orientation = FloatArray(3)
    private var sensorRegistered = false
    fun start() {
        if (sensorRegistered) return
        rotationSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
            sensorRegistered = true
        }
    }

    fun stop() {
        if (!sensorRegistered) return
        sensorManager.unregisterListener(this)
        sensorRegistered = false
        reset()
    }

    fun reset() {
        basePitch = null
        baseRoll = null
        smoothParallax = Offset.Zero
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ROTATION_VECTOR || !state.value.isParallaxEnabled) {
            return
        }

        val nowMs = SystemClock.elapsedRealtime()
        // Parallax does not need display-refresh-rate sensor updates.  Throttling this
        // prevents a continuous full-screen Compose redraw while the phone is resting.
        if (nowMs - lastSensorUpdateTimeMs < PARALLAX_UPDATE_INTERVAL_MS) {
            return
        }
        lastSensorUpdateTimeMs = nowMs

        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        SensorManager.getOrientation(rotationMatrix, orientation)

        if (orientation.any { !it.isFinite() }) {
            return
        }

        val currentPitch = orientation[1]
        val currentRoll = orientation[2]
        if (!currentPitch.isFinite() || !currentRoll.isFinite()) {
            return
        }
        if (basePitch == null || baseRoll == null) {
            basePitch = currentPitch
            baseRoll = currentRoll
        }

        val targetOffset = Offset(
            x = shortestRoll(currentRoll, baseRoll ?: currentRoll) * 45f,
            y = (currentPitch - (basePitch ?: currentPitch)) * 45f
        ).sanitize()
        val smoothing = 0.18f
        smoothParallax = Offset(
            x = smoothParallax.x + (targetOffset.x - smoothParallax.x) * smoothing,
            y = smoothParallax.y + (targetOffset.y - smoothParallax.y) * smoothing
        ).sanitize()

        if (!smoothParallax.x.isFinite() || !smoothParallax.y.isFinite()) {
            smoothParallax = Offset.Zero
            return
        }

        val current = state.value.parallaxOffset
        if (abs(smoothParallax.x - current.x) < 0.15f && abs(smoothParallax.y - current.y) < 0.15f) {
            return
        }
        onOffset(smoothParallax.sanitize())
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private companion object {
        const val PARALLAX_UPDATE_INTERVAL_MS = 100L
    }

}

private fun Offset.sanitize(): Offset = Offset(
    x = x.takeIf { it.isFinite() } ?: 0f,
    y = y.takeIf { it.isFinite() } ?: 0f
)

internal fun shortestRoll(current: Float, baseline: Float): Float {
    val delta = current - baseline
    val pi = Math.PI.toFloat()
    return when {
        delta > pi -> delta - 2f * pi
        delta < -pi -> delta + 2f * pi
        else -> delta
    }
}
