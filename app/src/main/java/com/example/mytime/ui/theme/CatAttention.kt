package com.example.mytime.ui.theme

import android.graphics.RectF
import android.opengl.Matrix
import android.os.SystemClock
import android.view.MotionEvent
import com.google.android.filament.TransformManager
import com.google.android.filament.gltfio.FilamentAsset
import kotlin.math.sin

// Main-thread only. Observe touches without consuming clock gestures or retaining MotionEvents.
internal class CatAttention {
    private var x = 0f
    private var y = 0f
    private var last = -5000L
    val age get() = SystemClock.uptimeMillis() - last
    val active get() = age in 0..1700

    fun observe(event: MotionEvent) {
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
            last = -5000L
        } else {
            last = event.eventTime
            x = event.x
            y = event.y
        }
    }

    fun targetX(clock: RectF) = if (active) x else clock.centerX()
    fun targetY(clock: RectF) = if (active) y else clock.centerY()
}

internal class CatExpression(asset: FilamentAsset) {
    private val gaze = asset.getFirstEntityByName("Gaze")
    private val left = asset.getFirstEntityByName("Ear_L")
    private val right = asset.getFirstEntityByName("Ear_R")
    private val tail = asset.getFirstEntityByName("Tail_2")
    private val local = FloatArray(16)
    private var horizontal = 0f
    private var vertical = 0f

    // The full pose is sampled before every call. Add offsets to that pose, never to the previous frame.
    fun apply(tm: TransformManager, cat: CatActor, touch: CatAttention, clock: RectF, w: Int, h: Int) {
        val awake = cat.state != CatState.DOZING && cat.state != CatState.PLAYING
        val tracking = awake && (touch.active || cat.state == CatState.REACTING && cat.reactingLookAtClock)
        val dx = if (tracking) ((touch.targetX(clock) - cat.positionPx.x) / (w * .28f)).coerceIn(-1f, 1f) else 0f
        val dy = if (tracking) ((h * .88f - touch.targetY(clock)) / (h * .4f)).coerceIn(-1f, 1f) else 0f
        horizontal += (dx - horizontal) * .4f
        vertical += (dy - vertical) * .4f
        val eyes = tm.getInstance(gaze)
        if (eyes != 0) {
            // Head-local axes from the bind pose. The gaze joint only weights the painted eye regions.
            Matrix.setIdentityM(local, 0)
            if (awake && cat.blinkDurationSec <= 0f) {
                Matrix.translateM(local, 0, horizontal * .009f, vertical * .003f, -vertical * .0066f)
            }
            tm.setTransform(eyes, local)
        }
        if (!awake) return
        val t = cat.animTimeSec
        val flick = if (touch.active) sin(touch.age * .018f) * (1f - touch.age / 1700f) else 0f
        rotate(tm, left, 3f * sin(t * 2.4f) + flick * 16f + dx * 6f)
        rotate(tm, right, 3f * sin(t * 2.1f) - flick * 11f + dx * 6f)
        rotate(tm, tail, if (tracking) 18f * sin(t * 6f) else 7f * sin(t * 2f))
    }

    private fun rotate(tm: TransformManager, entity: Int, degrees: Float) {
        val instance = tm.getInstance(entity)
        if (instance == 0) return
        tm.getTransform(instance, local)
        Matrix.rotateM(local, 0, degrees, 0f, 0f, 1f)
        tm.setTransform(instance, local)
    }
}
