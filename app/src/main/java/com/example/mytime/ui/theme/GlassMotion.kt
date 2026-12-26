package com.example.mytime.ui.theme

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/** Card-local coordinates in dp. Instances and their fixed storage live only as long as the card. */
internal class GlassMotion(val clock: Boolean, val compact: Boolean, seed: Int = Random.nextInt()) {
    class Bead {
        var x = 0f
        var y = 0f
        var radius = 0f
        var velocity = 0f
        var age = 0f
        var visibility = 1f
        val opacity get() = visibility * visibility * (3f - 2f * visibility)
    }

    class Flight {
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
        var life = 0f
        var incoming = false
        var snow = false
    }

    private val random = Random(seed)
    val beads = Array(if (compact) 5 else if (clock) 14 else 6) { Bead() }
    val flights = Array(if (compact) 9 else 24) { Flight() }
    val bank = FloatArray(if (compact) 9 else 23)
    // Small fixed variations keep the settled ridge uneven without flickering on every frame.
    private val capacity = FloatArray(bank.size) { depthLimit * (0.52f + random.nextFloat() * 0.48f) }
    var width = 0f
    var height = 0f
    var corner = 0f
    var lean = 0f
        private set
    private var untilHit = 0f
    private var cursor = 0
    private var wet = false
    private var wind = 0f
    private var flutter = 0f
    private val small get() = compact || !clock
    val depthLimit get() = if (compact) 2.6f else 5.6f

    fun deposit(x: Float, y: Float, radius: Float) {
        val bead = beads.firstOrNull { it.radius == 0f } ?: return
        bead.x = x
        bead.y = y
        bead.radius = radius
        bead.velocity = 0f
        bead.age = 0f
        bead.visibility = 1f
    }

    private fun launch(x: Float, y: Float, snow: Boolean, incoming: Boolean) {
        val f = flights[cursor]
        cursor = (cursor + 1) % flights.size
        f.x = x
        f.y = y
        f.incoming = incoming
        f.snow = snow
        f.life = if (incoming) 1f else if (snow) 0.75f else 0.28f
        f.vx = wind * (if (incoming && !snow) 100f else 34f)
        if (!incoming) f.vx += (random.nextFloat() - 0.5f) * 82f
        f.vy = when {
            incoming && snow -> 23f + random.nextFloat() * 13f
            incoming -> 150f + random.nextFloat() * 40f
            snow -> -10f - random.nextFloat() * 34f
            else -> -33f - random.nextFloat() * 47f
        }
        if (incoming) f.x += f.vx * y / f.vy
    }

    private fun edgeX(index: Int) = corner + (width - 2f * corner) * index / bank.lastIndex

    fun flip() {
        for (b in beads) if (b.radius > 0f) {
            b.velocity += (0.45f + random.nextFloat() * 0.65f) * height * 2.5f
            b.age = 2f
        }
        for (i in bank.indices) {
            val depth = bank[i]
            if (depth > 0.32f && random.nextFloat() < 0.55f) {
                launch(edgeX(i), -depth, true, false)
                bank[i] *= 0.25f + random.nextFloat() * 0.36f
            }
        }
    }

    private fun impact(x: Float, snow: Boolean) {
        if (snow) {
            val at = ((x - corner) / (width - 2f * corner).coerceAtLeast(1f) * bank.lastIndex).toInt()
            for (i in (at - 1).coerceAtLeast(0)..(at + 1).coerceAtMost(bank.lastIndex)) {
                bank[i] = (bank[i] + if (i == at) 0.62f else 0.29f).coerceAtMost(capacity[i])
            }
        } else {
            repeat(if (small) 2 else 4) { launch(x, 0f, false, false) }
            deposit(x, 1.8f, (1.05f + random.nextFloat() * 1.32f) * if (small) 0.76f else 1f)
        }
    }

    // Approximate the remaining distance to the lower rim, including its rounded ends.
    private fun drain(b: Bead, dt: Float) {
        val side = minOf(b.x, width - b.x)
        val bottom = height - b.y
        val gap = when {
            side < corner && bottom < corner -> {
                val dx = corner - side
                val dy = corner - bottom
                corner - sqrt(dx * dx + dy * dy)
            }
            else -> minOf(bottom, side)
        } - b.radius
        val dx = lean * (b.velocity + 2f) * dt
        val dy = b.velocity * dt
        val travel = abs(dx) + dy
        // Even a flip that would cross the whole rim in one frame gets a timed fade.
        if (b.visibility < 1f || gap <= travel + (b.velocity * 0.24f).coerceIn(1.5f, 9f)) {
            val fraction = (dt / (0.24f * b.visibility)).coerceAtMost(1f)
            val scale = (gap * fraction / travel.coerceAtLeast(0.001f)).coerceIn(0f, 1f)
            b.x += dx * scale
            b.y += dy * scale
            b.visibility = (b.visibility - dt / 0.24f).coerceAtLeast(0f)
            if (b.visibility == 0f) b.radius = 0f
        } else {
            b.x += dx
            b.y += dy
        }
    }

    fun advance(dt: Float, sky: SkyConditions, temperature: Float, tiltX: Float, tiltY: Float, strength: Float = sky.strength): Boolean {
        if (width <= 0f || height <= 0f) return false
        val rain = sky.rain
        val snow = if (clock && !sky.hail) sky.snow else 0f
        wind = -sky.direction * strength
        lean += (tiltX - lean) * (dt * 8f).coerceAtMost(1f)
        if (!wet && rain > 0f) {
            repeat(if (small) 2 else 6) {
                deposit(corner + random.nextFloat() * (width - 2f * corner),
                    height * (0.08f + random.nextFloat() * 0.8f), 0.85f + random.nextFloat() * 1.45f)
            }
        }
        wet = rain > 0f
        val rate = (rain * 7f + snow * 10f) * (width / 195f).coerceIn(0.45f, 1.6f)
        if (rate > 0f) {
            untilHit -= dt * rate
            if (untilHit <= 0f) {
                val x = corner + random.nextFloat() * (width - 2f * corner)
                if (clock) launch(x, if (compact) -7f else -12f, random.nextFloat() * (rain + snow) < snow, true)
                else deposit(x, 2f, 0.9f + random.nextFloat())
                untilHit = 0.43f + random.nextFloat()
            }
        }
        var moving = false
        if (!clock && !wet && beads.none { it.radius > 0f }) return false
        for (f in flights) {
            if (f.life <= 0f) continue
            moving = true
            f.life -= dt
            f.x += f.vx * dt
            if (!f.incoming) f.vy += (if (f.snow) 154f else 485f) * dt
            f.y += f.vy * dt
            if (f.incoming && f.y >= 0f) {
                f.life = 0f
                val intensity = if (f.snow) snow else rain
                if (intensity > 0f) {
                    impact(f.x.coerceIn(corner, width - corner), f.snow)
                }
            }
        }
        if (clock) {
            // Fresh flakes can settle even while a warm surface melts the older layer.
            val melt = 0.018f + temperature.coerceAtLeast(0f) * 0.051f + rain * 0.9f
            flutter += dt * abs(wind) * 4f
            if (flutter >= 1f) {
                flutter -= 1f
                val i = random.nextInt(bank.size)
                if (bank[i] > 0.45f) {
                    launch(edgeX(i), -bank[i], true, false)
                    bank[i] *= 0.74f
                }
            }
            // Light snow should stay thinner than a blizzard even after hours of accumulation.
            val settled = 0.18f + 0.82f * sqrt(snow)
            for (i in bank.indices) {
                if (bank[i] > 0f || snow > 0f) {
                    moving = true
                    val gain = if (snow > 0f) {
                        val depth = bank[i] / capacity[i]
                        snow * (1.22f - depth / settled) * 1.15f - (depth - settled).coerceAtLeast(0f)
                    } else 0f
                    bank[i] = (bank[i] + (gain - melt - abs(wind) * 0.11f) * dt).coerceIn(0f, capacity[i])
                }
            }
        }
        for (i in beads.indices) {
            val b = beads[i]
            if (b.radius <= 0f) continue
            moving = true
            b.age += dt
            val speed = if (b.age < 0.7f) 0f else (1.1f + b.radius * b.radius * 1.38f) * (1f + 0.55f * tiltY)
            b.velocity += (speed - b.velocity) * (dt * 4.2f).coerceAtMost(1f)
            if (!wet) b.radius = (b.radius - dt * 0.52f).coerceAtLeast(0f)
            drain(b, dt)
            if (b.visibility < 1f || b.radius == 0f) continue
            for (j in 0 until i) {
                val other = beads[j]
                if (other.radius <= 0f || other.visibility < 1f) continue
                val dx = b.x - other.x
                val dy = b.y - other.y
                val reach = b.radius + other.radius
                if (dx * dx + dy * dy > reach * reach) continue
                val area = b.radius * b.radius + other.radius * other.radius
                val share = other.radius * other.radius / area
                b.x -= dx * share
                b.y -= dy * share
                b.radius = sqrt(area).coerceAtMost(if (small) 3f else 4.6f)
                b.velocity = maxOf(b.velocity, other.velocity) + 4f
                other.radius = 0f
            }
        }
        return moving
    }
}
