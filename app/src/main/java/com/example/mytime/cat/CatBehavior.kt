package com.example.mytime.cat

import android.graphics.PointF
import android.graphics.RectF
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.ThemePreset
import com.google.android.filament.gltfio.Animator
import com.google.android.filament.gltfio.FilamentAsset
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.random.Random

/** Short, silent actions played between walks. The flop plays back in reverse to stand up. */
internal enum class CatActivity(val track: String) {
    SIT("sit"), EAT("eat"), CALL("call"), JUMP("jump"),
    POUNCE("attack"), STARTLE("hit"), FLOP("death")
}

private val playful = CatActivity.entries
private val serene = listOf(CatActivity.SIT, CatActivity.EAT, CatActivity.CALL)
private val quiet = listOf(CatActivity.SIT, CatActivity.EAT)

internal fun CatPersonality.activities() = when (this) {
    CatPersonality.ENERGETIC -> playful
    CatPersonality.CALM -> serene
    CatPersonality.FOCUSED, CatPersonality.NOCTURNAL -> quiet
}

internal fun CatPersonality.playChance() = when (this) {
    CatPersonality.ENERGETIC -> 0.85f
    CatPersonality.CALM -> 0.45f
    else -> 0.20f
}

internal fun CatPersonality.shouldRun(distanceFraction: Float) =
    this == CatPersonality.ENERGETIC && distanceFraction > 0.32f

// Personality driven by theme preset — controls idle/groom/doze probabilities and mid-walk pause chance.
internal enum class CatPersonality { CALM, ENERGETIC, NOCTURNAL, FOCUSED }

internal enum class CatState { IDLE, DOZING, GROOMING, STRETCHING, WALKING, PAUSED_WALK, REACTING, PLAYING }

internal data class CatBehaviorProfile(
    val walkDelayMinMs: Long,
    val walkDelayMaxMs: Long,
    val idleMinSec: Float,
    val idleMaxSec: Float,
    val walkSpeedPxPerSec: Float,
    val reactMoveSpeedPxPerSec: Float,
    val reactDurationSec: Float,
    val walkBobAmp: Float,
    val idleHeadTurnAmpDeg: Float,
    val reactHeadTurnAmpDeg: Float
)

internal data class ClipSet(
    val idle: Int,
    val walking: Int,
    val run: Int,
    val activities: Map<CatActivity, Int>,
    val react: Int,
    val look: Int,
    val sleep: Int,
    val blink: Int
)

internal data class CatActor(
    val name: String,
    val asset: FilamentAsset,
    val expression: CatExpression = CatExpression(asset),
    val animator: Animator,
    val clips: ClipSet,
    val tint: FloatArray,
    val carrierEntity: Int,
    val anchorEntity: Int,
    val transformTargets: IntArray,
    val modelCenterX: Float,
    val modelCenterY: Float,
    val modelCenterZ: Float,
    val modelHalfY: Float,
    val modelScale: Float,
    val modelYawOffsetDeg: Float,
    var state: CatState = CatState.IDLE,
    var activity: CatActivity = CatActivity.SIT,
    var activityIndex: Int = 0,
    var walkAfterPlay: Boolean = false,
    var running: Boolean = false,
    var previousState: CatState = CatState.IDLE,
    var stateElapsedSec: Float = 0f,
    var animTimeSec: Float = 0f,
    var positionPx: PointF = PointF(),
    var targetPx: PointF = PointF(),
    var laneYPx: Float = 0f,
    var yawDeg: Float = 0f,
    var idleDurationSec: Float = 0f,
    var idleTargetDurationSec: Float = 10f,
    var blinkCooldownSec: Float = Random.nextDouble(3.0, 6.0).toFloat(),
    var blinkElapsedSec: Float = 0f,
    var blinkDurationSec: Float = 0f,
    var pendingWalk: Boolean = false,
    var pendingReact: Boolean = false,
    var pendingLookAtClock: Boolean = false,
    var reactingLookAtClock: Boolean = false,
    // Doze / groom / stretch state
    var dozingDurationSec: Float = 0f,
    var dozingTargetSec: Float = 0f,
    var groomingDurationSec: Float = 0f,
    var groomingTargetSec: Float = 0f,
    var stretchingDurationSec: Float = 0f,
    var stretchingTargetSec: Float = 0f,
    var groomCooldownSec: Float = Random.nextFloat() * 30f + 20f,
    // Mid-walk pause
    var pausedWalkRemainSec: Float = 0f,
    // Walk motion — all walk params computed once at walk start so motion is deterministic
    var walkStartPx: PointF = PointF(),      // world position when this walk began
    var walkT: Float = 0f,                   // normalized walk progress [0, 1] — drives position
    var walkTotalTimeSec: Float = 0f,        // total walk duration = dist / speed
    var walkDirYaw: Float = 0f,              // facing angle (deg) pre-computed from start→target
    var pauseAtT: Float = -1f,              // walkT threshold at which to pause (−1 = no pause)
    var pauseDurationSec: Float = 0f         // how long to stay paused
) {
    val transform = FloatArray(16)
}

internal class CatBehavior(private val attention: CatAttention) {
    private val lock = Any()
    // Keep the idle scene cheap on older phones; active cat actions render at ~23fps.
    val targetFrameIntervalNs = AtomicLong(100_000_000L)

    private var widthPx = 1
    private var heightPx = 1
    var forbiddenRect = RectF()
        private set
    private var catsEnabled = true
    private var personality = CatPersonality.CALM
    var weather: ParticleWeather = ParticleWeather.SNOW
        private set

    val cats = mutableListOf<CatActor>()

    private val profiles = ParticleWeather.values().associateWith(::createProfile)

    fun behaviorProfile(): CatBehaviorProfile = profiles.getValue(weather)

    private fun createProfile(weather: ParticleWeather): CatBehaviorProfile {
        return when (weather) {
            ParticleWeather.SUNNY -> CatBehaviorProfile(
                walkDelayMinMs = 6_000L,
                walkDelayMaxMs = 22_000L,
                idleMinSec = 6f,
                idleMaxSec = 20f,
                walkSpeedPxPerSec = 110f,
                reactMoveSpeedPxPerSec = 42f,
                reactDurationSec = 1.2f,
                walkBobAmp = 0.028f,
                idleHeadTurnAmpDeg = 3f,
                reactHeadTurnAmpDeg = 4f
            )
            ParticleWeather.CLOUDY -> CatBehaviorProfile(
                walkDelayMinMs = 7_000L,
                walkDelayMaxMs = 24_000L,
                idleMinSec = 8f,
                idleMaxSec = 22f,
                walkSpeedPxPerSec = 95f,
                reactMoveSpeedPxPerSec = 38f,
                reactDurationSec = 1.3f,
                walkBobAmp = 0.024f,
                idleHeadTurnAmpDeg = 2.5f,
                reactHeadTurnAmpDeg = 3.5f
            )
            ParticleWeather.FOG -> CatBehaviorProfile(
                walkDelayMinMs = 9_000L,
                walkDelayMaxMs = 30_000L,
                idleMinSec = 10f,
                idleMaxSec = 28f,
                walkSpeedPxPerSec = 85f,
                reactMoveSpeedPxPerSec = 34f,
                reactDurationSec = 1.4f,
                walkBobAmp = 0.020f,
                idleHeadTurnAmpDeg = 2f,
                reactHeadTurnAmpDeg = 3f
            )
            ParticleWeather.RAIN -> CatBehaviorProfile(
                walkDelayMinMs = 5_000L,
                walkDelayMaxMs = 18_000L,
                idleMinSec = 5f,
                idleMaxSec = 16f,
                walkSpeedPxPerSec = 120f,
                reactMoveSpeedPxPerSec = 46f,
                reactDurationSec = 1.15f,
                walkBobAmp = 0.032f,
                idleHeadTurnAmpDeg = 2f,
                reactHeadTurnAmpDeg = 4f
            )
            ParticleWeather.DRIZZLE -> CatBehaviorProfile(
                walkDelayMinMs = 7_000L,
                walkDelayMaxMs = 24_000L,
                idleMinSec = 7f,
                idleMaxSec = 22f,
                walkSpeedPxPerSec = 100f,
                reactMoveSpeedPxPerSec = 40f,
                reactDurationSec = 1.25f,
                walkBobAmp = 0.025f,
                idleHeadTurnAmpDeg = 2.5f,
                reactHeadTurnAmpDeg = 3.5f
            )
            ParticleWeather.SNOW -> CatBehaviorProfile(
                walkDelayMinMs = 10_000L,
                walkDelayMaxMs = 40_000L,
                idleMinSec = 12f,
                idleMaxSec = 36f,
                walkSpeedPxPerSec = 75f,
                reactMoveSpeedPxPerSec = 30f,
                reactDurationSec = 1.5f,
                walkBobAmp = 0.018f,
                idleHeadTurnAmpDeg = 2f,
                reactHeadTurnAmpDeg = 3f
            )
            ParticleWeather.BLIZZARD -> CatBehaviorProfile(
                walkDelayMinMs = 14_000L,
                walkDelayMaxMs = 50_000L,
                idleMinSec = 16f,
                idleMaxSec = 50f,
                walkSpeedPxPerSec = 60f,
                reactMoveSpeedPxPerSec = 24f,
                reactDurationSec = 1.6f,
                walkBobAmp = 0.014f,
                idleHeadTurnAmpDeg = 1.5f,
                reactHeadTurnAmpDeg = 2.5f
            )
            ParticleWeather.HAIL -> CatBehaviorProfile(
                walkDelayMinMs = 4_000L,
                walkDelayMaxMs = 14_000L,
                idleMinSec = 4f,
                idleMaxSec = 14f,
                walkSpeedPxPerSec = 135f,
                reactMoveSpeedPxPerSec = 50f,
                reactDurationSec = 1.1f,
                walkBobAmp = 0.035f,
                idleHeadTurnAmpDeg = 2f,
                reactHeadTurnAmpDeg = 5f
            )
            ParticleWeather.WIND -> CatBehaviorProfile(
                walkDelayMinMs = 5_000L,
                walkDelayMaxMs = 16_000L,
                idleMinSec = 4f,
                idleMaxSec = 14f,
                walkSpeedPxPerSec = 125f,
                reactMoveSpeedPxPerSec = 48f,
                reactDurationSec = 1.1f,
                walkBobAmp = 0.030f,
                idleHeadTurnAmpDeg = 3f,
                reactHeadTurnAmpDeg = 5f
            )
        }
    }

    fun nextWalkDelayMs(): Long {
        synchronized(lock) {
            val profile = behaviorProfile()
            return Random.nextLong(profile.walkDelayMinMs, profile.walkDelayMaxMs + 1)
        }
    }

    fun setWeather(weather: ParticleWeather) {
        synchronized(lock) {
            if (this.weather == weather) return
            this.weather = weather
            cats.forEach { cat ->
                if (cat.state == CatState.IDLE) {
                    cat.idleTargetDurationSec = randomIdleTargetSec()
                }
            }
        }
    }

    fun setTheme(theme: ThemePreset) {
        synchronized(lock) {
            personality = when (theme) {
                ThemePreset.PLAYFUL -> CatPersonality.ENERGETIC
                ThemePreset.SERENE  -> CatPersonality.CALM
                ThemePreset.NIGHT   -> CatPersonality.NOCTURNAL
                ThemePreset.FOCUS   -> CatPersonality.FOCUSED
                ThemePreset.AUTO    -> CatPersonality.CALM
            }
        }
    }

    fun randomIdleTargetSec(): Float {
        val profile = behaviorProfile()
        return profile.idleMinSec + Random.nextFloat() * (profile.idleMaxSec - profile.idleMinSec)
    }

    fun setForbiddenRect(rect: RectF) {
        synchronized(lock) { forbiddenRect = RectF(rect) }
    }

    fun setCatsEnabled(enabled: Boolean) {
        synchronized(lock) { catsEnabled = enabled }
    }

    fun requestWalk(catIndex: Int) {
        synchronized(lock) {
            cats.getOrNull(catIndex)?.pendingWalk = true
        }
    }

    fun triggerRandomReaction() {
        synchronized(lock) {
            if (cats.isEmpty()) return
            cats[Random.nextInt(cats.size)].pendingReact = true
        }
    }

    fun triggerLookAtTimeBoth() {
        synchronized(lock) { cats.forEach { it.pendingLookAtClock = true } }
    }

    inline fun updateCats(dt: Float, pose: (CatActor) -> Unit) {
        if (!catsEnabled) {
            targetFrameIntervalNs.set(100_000_000L)
            return
        }
        val behavior = behaviorProfile()

        cats.forEach { cat ->
            // ── Handle pending external triggers ──────────────────────────
            if (cat.pendingLookAtClock) {
                cat.pendingLookAtClock = false
                if (cat.state == CatState.DOZING) {
                    startStretching(cat)          // Wake a dozing cat before it looks at the clock
                } else {
                    cat.previousState = cat.state
                    cat.state = CatState.REACTING
                    cat.stateElapsedSec = 0f
                    cat.reactingLookAtClock = true
                    cat.targetPx = PointF(forbiddenRect.centerX(), cat.laneYPx)
                }
            } else if (cat.pendingReact) {
                cat.pendingReact = false
                // Dozing / grooming cats are less responsive to minute-tick reactions
                val ignoreChance = when (cat.state) {
                    CatState.DOZING                             -> 0.75f
                    CatState.GROOMING                           -> 0.50f
                    CatState.WALKING, CatState.PAUSED_WALK      -> 0.30f
                    else                                        -> 0f
                }
                if (Random.nextFloat() >= ignoreChance) {
                    cat.previousState = cat.state
                    cat.state = CatState.REACTING
                    cat.stateElapsedSec = 0f
                    cat.reactingLookAtClock = false
                }
            } else if (cat.pendingWalk) {
                cat.pendingWalk = false
                when (cat.state) {
                    CatState.DOZING                              -> startStretching(cat)  // Must stretch before walking
                    CatState.GROOMING, CatState.STRETCHING,
                    CatState.WALKING, CatState.PAUSED_WALK, CatState.PLAYING -> Unit                 // Ignore; already active
                    CatState.IDLE -> playOrWalk(cat)
                    CatState.REACTING -> Unit
                }
            }

            cat.stateElapsedSec += dt
            cat.animTimeSec += dt

            when (cat.state) {
                CatState.PLAYING -> {
                    val clip = cat.clips.activities.getValue(cat.activity)
                    val length = cat.animator.getAnimationDuration(clip)
                    val cycles = if (cat.activity == CatActivity.FLOP || cat.activity == CatActivity.SIT) 2 else 1
                    if (cat.stateElapsedSec >= length * cycles) startWalking(cat)
                }
                CatState.IDLE        -> updateIdleState(cat, dt, behavior)
                CatState.DOZING      -> updateDozingState(cat, dt)
                CatState.GROOMING    -> updateGroomingState(cat, dt)
                CatState.STRETCHING  -> updateStretchingState(cat, dt)
                CatState.WALKING     -> updateWalkingState(cat, dt, behavior)
                CatState.PAUSED_WALK -> updatePausedWalkState(cat, dt)
                CatState.REACTING    -> updateReactingState(cat, dt, behavior)
            }

            if (cat.state != CatState.WALKING && cat.state != CatState.PAUSED_WALK) {
                cat.positionPx.set(cat.positionPx.x, cat.laneYPx)
            }

            pose(cat)
        }

        // Adaptive framerate: ~23fps active, ~6fps light idle, 4fps deep idle/doze.
        val anyActive = attention.active || cats.any {
            it.state == CatState.WALKING || it.state == CatState.REACTING ||
                it.state == CatState.PLAYING || (it.state == CatState.IDLE && it.blinkDurationSec > 0f)
        }
        val allDeepIdle = cats.isNotEmpty() && cats.all {
            (it.state == CatState.IDLE && it.idleDurationSec > 8f) ||
            it.state == CatState.DOZING ||
            (it.state == CatState.GROOMING && it.groomingDurationSec > 2f)
        }
        targetFrameIntervalNs.set(
            when {
                anyActive   -> 43_500_000L
                allDeepIdle -> 250_000_000L
                else        -> 166_666_666L
            }
        )
    }

    // ── Per-state update functions ─────────────────────────────────────────────

    private fun updateIdleState(cat: CatActor, dt: Float, behavior: CatBehaviorProfile) {
        cat.idleDurationSec += dt
        cat.groomCooldownSec -= dt
        updateBlink(cat, dt)
        if (cat.idleDurationSec >= cat.idleTargetDurationSec) {
            val groomChance = when (personality) {
                CatPersonality.CALM      -> 0.38f
                CatPersonality.FOCUSED   -> 0.28f
                CatPersonality.NOCTURNAL -> 0.22f
                CatPersonality.ENERGETIC -> 0.10f
            }
            val dozeChance = when (personality) {
                CatPersonality.NOCTURNAL -> 0.28f
                CatPersonality.CALM      -> 0.18f
                CatPersonality.FOCUSED   -> 0.10f
                CatPersonality.ENERGETIC -> 0.04f
            }
            val roll = Random.nextFloat()
            when {
                cat.groomCooldownSec <= 0f && roll < groomChance          -> startGrooming(cat)
                roll < groomChance + dozeChance                           -> startDozing(cat)
                else                                                      -> cat.pendingWalk = true
            }
        }
    }

    private fun updateDozingState(cat: CatActor, dt: Float) {
        cat.dozingDurationSec += dt
        updateBlink(cat, dt)
        if (cat.dozingDurationSec >= cat.dozingTargetSec) {
            startStretching(cat)
        }
    }

    private fun updateGroomingState(cat: CatActor, dt: Float) {
        cat.groomingDurationSec += dt
        if (cat.groomingDurationSec >= cat.groomingTargetSec) {
            transitionToIdle(cat)
        }
    }

    private fun updateStretchingState(cat: CatActor, dt: Float) {
        cat.stretchingDurationSec += dt
        if (cat.stretchingDurationSec >= cat.stretchingTargetSec) {
            transitionToIdle(cat)
            cat.walkAfterPlay = true
            cat.pendingWalk = true   // A good stretch always leads to a walk
        }
    }

    private fun updateWalkingState(cat: CatActor, dt: Float, behavior: CatBehaviorProfile) {
        cat.idleDurationSec = 0f
        if (cat.walkTotalTimeSec <= 0f) { transitionToIdle(cat); return }

        // Advance normalized progress.  walkT ∈ [0,1] drives position via smoothstep,
        // which guarantees the cat ALWAYS arrives at exactly t=1 with zero velocity.
        cat.walkT = (cat.walkT + dt / cat.walkTotalTimeSec).coerceIn(0f, 1f)

        // Check the pre-decided mid-walk pause (triggers exactly once, pauseAtT consumed on use)
        if (cat.pauseAtT in 0f..1f && cat.walkT >= cat.pauseAtT) {
            cat.pausedWalkRemainSec = cat.pauseDurationSec
            cat.pauseAtT = -1f  // consume so this never fires again for this walk
            cat.state = CatState.PAUSED_WALK
            cat.stateElapsedSec = 0f
            // walkT is intentionally NOT reset — position stays exactly where we stopped
            return
        }

        // Smoothstep lerp: 3t²-2t³ gives ease-in/ease-out and exact arrival at t=1
        val eased = smoothstep(cat.walkT)
        cat.positionPx.set(
            cat.walkStartPx.x + (cat.targetPx.x - cat.walkStartPx.x) * eased,
            cat.laneYPx
        )

        // Rotate toward the pre-computed walk direction (no per-frame atan2, no instability)
        cat.yawDeg = rotateToward(cat.yawDeg, cat.walkDirYaw, 220f * dt)

        if (cat.walkT >= 1f) transitionToIdle(cat)
    }

    private fun updatePausedWalkState(cat: CatActor, dt: Float) {
        cat.pausedWalkRemainSec -= dt
        if (cat.pausedWalkRemainSec <= 0f) {
            // Resume: walkT is preserved exactly where we stopped — no jerk, no restart
            cat.state = CatState.WALKING
        }
    }

    private fun updateReactingState(cat: CatActor, dt: Float, behavior: CatBehaviorProfile) {
        cat.idleDurationSec = 0f
        if (cat.reactingLookAtClock) {
            val dx = cat.targetPx.x - cat.positionPx.x
            val dy = cat.targetPx.y - cat.positionPx.y
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (dist > 14f) {
                val step = min(behavior.reactMoveSpeedPxPerSec * dt, dist)
                cat.positionPx.set(cat.positionPx.x + dx / dist * step, cat.laneYPx)
            }
            val targetYaw = Math.toDegrees(atan2(-dy, dx).toDouble()).toFloat()
            cat.yawDeg = rotateToward(cat.yawDeg, targetYaw, 180f * dt)
        }
        if (cat.stateElapsedSec > behavior.reactDurationSec) {
            if (cat.previousState == CatState.WALKING || cat.previousState == CatState.PAUSED_WALK) {
                startWalking(cat)
            } else {
                transitionToIdle(cat)
            }
            cat.reactingLookAtClock = false
        }
    }

    private fun updateBlink(cat: CatActor, dt: Float) {
        cat.blinkCooldownSec -= dt
        if (cat.blinkDurationSec > 0f) {
            cat.blinkElapsedSec += dt
            if (cat.blinkElapsedSec >= cat.blinkDurationSec) {
                cat.blinkDurationSec = 0f
                cat.blinkElapsedSec = 0f
                cat.blinkCooldownSec = Random.nextDouble(3.0, 6.0).toFloat()
            }
        } else if (cat.blinkCooldownSec <= 0f) {
            cat.blinkDurationSec = Random.nextDouble(0.10, 0.16).toFloat()
            cat.blinkElapsedSec = 0f
        }
    }

    private fun generateWalkTarget(timeRect: RectF, current: PointF, laneY: Float): PointF {
        if (heightPx > widthPx) {
            val x = Random.nextFloat() * (widthPx * 0.82f - widthPx * 0.30f) + widthPx * 0.30f
            val y = laneY.coerceIn(heightPx * 0.88f, heightPx * 0.96f)
            return PointF(x, y)
        }
        // Leave the audio button and weather card clear at either end of the lane.
        val targetXRange = (widthPx * 0.19f)..(widthPx * 0.73f)
        val fixedY = laneY.coerceIn(heightPx * 0.94f, heightPx * 0.99f)

        if (timeRect.width() <= 0f || timeRect.height() <= 0f) {
            return PointF(
                Random.nextFloat() * (targetXRange.endInclusive - targetXRange.start) + targetXRange.start,
                fixedY
            )
        }
        val cx = timeRect.centerX()
        val cy = timeRect.centerY()
        val rejectRadius = timeRect.width() * 0.75f
        repeat(10) {
            val p = PointF(
                Random.nextFloat() * (targetXRange.endInclusive - targetXRange.start) + targetXRange.start,
                fixedY
            )
            val dist = hypot((p.x - cx).toDouble(), (p.y - cy).toDouble()).toFloat()
            if (dist >= rejectRadius) return p
        }
        return PointF(
            Random.nextFloat() * (targetXRange.endInclusive - targetXRange.start) + targetXRange.start,
            fixedY
        )
    }

    private fun transitionToIdle(cat: CatActor) {
        cat.state = CatState.IDLE
        cat.stateElapsedSec = 0f
        cat.idleDurationSec = 0f
        cat.idleTargetDurationSec = randomIdleTargetSec()
    }

    private fun startDozing(cat: CatActor) {
        cat.state = CatState.DOZING
        cat.stateElapsedSec = 0f
        cat.dozingDurationSec = 0f
        cat.dozingTargetSec = when (personality) {
            CatPersonality.NOCTURNAL -> 60f + Random.nextFloat() * 120f
            CatPersonality.CALM      -> 40f + Random.nextFloat() *  80f
            CatPersonality.FOCUSED   -> 25f + Random.nextFloat() *  50f
            CatPersonality.ENERGETIC -> 15f + Random.nextFloat() *  25f
        }
    }

    private fun startGrooming(cat: CatActor) {
        cat.state = CatState.GROOMING
        cat.stateElapsedSec = 0f
        cat.groomingDurationSec = 0f
        cat.groomingTargetSec = 4f + Random.nextFloat() * 8f    // 4–12 second groom
        cat.groomCooldownSec  = 30f + Random.nextFloat() * 50f  // cooldown until next groom
    }

    private fun startStretching(cat: CatActor) {
        cat.state = CatState.STRETCHING
        cat.stateElapsedSec = 0f
        cat.stretchingDurationSec = 0f
        cat.stretchingTargetSec = 1.5f + Random.nextFloat() * 1.5f  // 1.5–3s stretch
        cat.dozingDurationSec = 0f
    }

    private fun playOrWalk(cat: CatActor) {
        val pool = personality.activities()
        if (cat.walkAfterPlay || Random.nextFloat() >= personality.playChance()) {
            cat.walkAfterPlay = false
            return startWalking(cat)
        }
        val next = pool[cat.activityIndex % pool.size]
        // Keep airborne poses away from the outer edges.
        if (next == CatActivity.JUMP && cat.positionPx.x !in widthPx * 0.18f..widthPx * 0.83f) {
            return startWalking(cat)
        }
        cat.activityIndex++
        cat.activity = next
        cat.state = CatState.PLAYING
        cat.stateElapsedSec = 0f
        cat.walkAfterPlay = personality != CatPersonality.ENERGETIC
    }

    private fun startWalking(cat: CatActor) {
        val target = generateWalkTarget(forbiddenRect, cat.positionPx, cat.laneYPx)
        val dx = target.x - cat.positionPx.x
        val dy = target.y - cat.positionPx.y
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
        cat.running = personality.shouldRun(dist / widthPx)
        val speed = behaviorProfile().walkSpeedPxPerSec.coerceAtLeast(1f) * if (cat.running) 2.2f else 1f

        cat.previousState = cat.state
        cat.state = CatState.WALKING
        cat.stateElapsedSec = 0f
        cat.idleDurationSec = 0f
        // Capture all walk parameters upfront — motion is computed deterministically from these
        cat.walkStartPx = PointF(cat.positionPx.x, cat.positionPx.y)
        cat.targetPx = target
        cat.walkT = 0f
        cat.walkTotalTimeSec = dist / speed
        // Pre-compute facing angle from the full start→target vector (avoids atan2 instability at destination)
        cat.walkDirYaw = Math.toDegrees(atan2(-dy, dx).toDouble()).toFloat()
        // Decide NOW whether to pause mid-walk (one roll, not per-frame polling)
        val pauseChance = when (personality) {
            CatPersonality.CALM      -> 0.55f
            CatPersonality.NOCTURNAL -> 0.48f
            CatPersonality.FOCUSED   -> 0.18f
            CatPersonality.ENERGETIC -> 0.08f
        }
        if (Random.nextFloat() < pauseChance) {
            cat.pauseAtT = 0.35f + Random.nextFloat() * 0.30f  // pause at 35–65% through walk
            cat.pauseDurationSec = 1.2f + Random.nextFloat() * 2.8f
        } else {
            cat.pauseAtT = -1f
            cat.pauseDurationSec = 0f
        }
    }

    // Standard cubic smoothstep: guarantees f(0)=0, f(1)=1, f'(0)=f'(1)=0
    private fun smoothstep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }


    private fun rotateToward(currentDeg: Float, targetDeg: Float, maxStepDeg: Float): Float {
        val delta = (((targetDeg - currentDeg) + 540f) % 360f) - 180f
        val step = delta.coerceIn(-maxStepDeg, maxStepDeg)
        return currentDeg + step
    }

    fun initialPoint(index: Int): PointF {
        val baseY = if (heightPx > widthPx) heightPx * 0.955f else heightPx * 0.992f
        val x = if (heightPx > widthPx) {
            widthPx * 0.5f
        } else if (index == 0) {
            widthPx * 0.20f
        } else {
            widthPx * 0.78f
        }
        return PointF(x, baseY)
    }

    fun resize(width: Int, height: Int) {
        widthPx = width
        heightPx = height
        cats.forEachIndexed { index, cat ->
            if (cat.positionPx.x <= 2f && cat.positionPx.y <= 2f) {
                val start = initialPoint(index)
                cat.positionPx.set(start.x, start.y)
                cat.targetPx = PointF(start.x, start.y)
            }
        }
    }

}
