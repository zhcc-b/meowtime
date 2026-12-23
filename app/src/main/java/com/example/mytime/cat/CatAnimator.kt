package com.example.mytime.cat

import android.graphics.RectF
import android.opengl.Matrix
import android.os.SystemClock
import android.view.MotionEvent
import com.example.mytime.ui.ParticleWeather
import com.google.android.filament.Engine
import com.google.android.filament.TransformManager
import com.google.android.filament.gltfio.FilamentAsset
import kotlin.math.PI
import kotlin.math.cos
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

internal object CatAnimator {
    fun applyTransform(cat: CatActor, eng: Engine, orthoHalfHeight: Float, rules: CatBehavior) {
        val tm = eng.transformManager
        val behavior = rules.behaviorProfile()
        val weather = rules.weather

        // Ground the cat by model feet instead of pivot so it always stays near screen bottom.
        val minModelY = cat.modelCenterY - cat.modelHalfY
        val groundMargin = orthoHalfHeight * 0.04f
        val y = (-orthoHalfHeight + groundMargin) - (cat.modelScale * minModelY)

        val transform = FloatArray(16)
        Matrix.setIdentityM(transform, 0)
        val walkBob = if (cat.state == CatState.WALKING) {
            // Step frequency scales with walk speed so the body bob matches foot cadence
            val stepFreqRad = (behavior.walkSpeedPxPerSec / 50f) * 2f * PI.toFloat()  // ~2 steps/s at 100px/s
            behavior.walkBobAmp * sin(cat.animTimeSec * stepFreqRad)
        } else 0f
        // Breathing: idle=subtle, doze=slow deep, grooming=slightly elevated
        val breathe = when (cat.state) {
            CatState.IDLE     -> 1f + (0.012f * sin(cat.animTimeSec * 1.6f))
            CatState.DOZING   -> 1f + (0.025f * sin(cat.animTimeSec * 0.55f))
            CatState.GROOMING -> 1f + (0.008f * sin(cat.animTimeSec * 2.4f))
            else              -> 1f
        }
        // Weather micro-shiver: rain/drizzle = gentle, blizzard/hail = strong
        val shiver = when {
            (cat.state == CatState.IDLE || cat.state == CatState.DOZING) &&
                (weather == ParticleWeather.RAIN || weather == ParticleWeather.DRIZZLE) ->
                0.004f * sin(cat.animTimeSec * 9f)
            (cat.state == CatState.IDLE || cat.state == CatState.DOZING) &&
                (weather == ParticleWeather.BLIZZARD || weather == ParticleWeather.HAIL) ->
                0.007f * sin(cat.animTimeSec * 13f)
            else -> 0f
        }
        // Head sway: idle=gentle, doze=very slow droop, paused_walk=curious look-around
        val idleHeadTurn = when (cat.state) {
            CatState.IDLE   -> behavior.idleHeadTurnAmpDeg * sin(cat.animTimeSec * 0.8f)
            CatState.DOZING -> behavior.idleHeadTurnAmpDeg * 0.3f * sin(cat.animTimeSec * 0.35f)
            else            -> 0f
        }
        val reactHeadTurn = when (cat.state) {
            CatState.REACTING    -> behavior.reactHeadTurnAmpDeg * sin(cat.stateElapsedSec * 5f)
            CatState.PAUSED_WALK -> behavior.idleHeadTurnAmpDeg * 1.5f * sin(cat.animTimeSec * 1.2f)
            else                 -> 0f
        }
        Matrix.translateM(transform, 0, 0f, y + walkBob + shiver, 0f)
        Matrix.rotateM(transform, 0, cat.yawDeg + cat.modelYawOffsetDeg + idleHeadTurn + reactHeadTurn, 0f, 1f, 0f)
        Matrix.scaleM(transform, 0, cat.modelScale, cat.modelScale * breathe, cat.modelScale)
        // Keep the source model's local pivot unchanged; vertical placement is controlled by world y offset.

        val carrierInst = tm.getInstance(cat.carrierEntity)
        if (carrierInst != 0) {
            tm.setTransform(carrierInst, transform)
        }
    }

    fun applyAnimation(
        cat: CatActor, engine: Engine, attention: CatAttention, forbiddenRect: RectF, widthPx: Int, heightPx: Int
    ) {
        val animator = cat.animator
        if (animator.animationCount <= 0) return
        // Headbutt and blink only key the spine/head and eyelids respectively.
        // Apply a complete pose first so unkeyed limbs never freeze mid-stride.
        val clip = when (cat.state) {
            CatState.DOZING -> cat.clips.sleep
            CatState.PLAYING -> cat.clips.activities.getValue(cat.activity)
            CatState.WALKING -> if (cat.running) cat.clips.run else cat.clips.walking
            CatState.PAUSED_WALK -> cat.clips.look
            CatState.REACTING -> if (cat.reactingLookAtClock) cat.clips.look else cat.clips.react
            CatState.GROOMING, CatState.STRETCHING -> cat.clips.react
            CatState.IDLE -> cat.clips.idle
        }
        val duration = animator.getAnimationDuration(clip).coerceAtLeast(0.1f)
        val time = when (cat.state) {
            CatState.PLAYING -> when (cat.activity) {
                CatActivity.FLOP -> duration - kotlin.math.abs(duration - cat.stateElapsedSec)
                CatActivity.SIT -> cat.stateElapsedSec % duration
                else -> cat.stateElapsedSec.coerceAtMost(duration)
            }
            CatState.REACTING -> easeInOut((cat.stateElapsedSec / duration).coerceIn(0f, 1f)) * duration
            CatState.STRETCHING -> (cat.stretchingDurationSec / cat.stretchingTargetSec.coerceAtLeast(0.1f))
                .coerceIn(0f, 1f) * duration
            else -> cat.animTimeSec % duration
        }
        if (clip == cat.clips.react) {
            animator.applyAnimation(cat.clips.idle, cat.animTimeSec % animator.getAnimationDuration(cat.clips.idle))
        }
        animator.applyAnimation(clip, time)
        if (cat.state == CatState.IDLE && cat.blinkDurationSec > 0f) {
            val progress = (cat.blinkElapsedSec / cat.blinkDurationSec).coerceIn(0f, 1f)
            animator.applyAnimation(cat.clips.blink, progress * animator.getAnimationDuration(cat.clips.blink))
        }
        engine.transformManager.let {
            cat.expression.apply(it, cat, attention, forbiddenRect, widthPx, heightPx)
        }
        animator.updateBoneMatrices()
    }

    private fun easeInOut(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return (0.5 - 0.5 * cos(x * PI)).toFloat()
    }

}
