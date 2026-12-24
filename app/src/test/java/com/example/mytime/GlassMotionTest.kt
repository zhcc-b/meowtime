package com.example.mytime

import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.theme.GlassMotion
import com.example.mytime.ui.theme.skyConditions
import com.example.mytime.ui.theme.sunPosition
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.sqrt

class GlassMotionTest {
    private val dry = ParticleWeather.SUNNY.skyConditions()
    private val rain = ParticleWeather.RAIN.skyConditions()
    private val snow = ParticleWeather.SNOW.skyConditions()

    private fun card() = GlassMotion(clock = true, compact = false, seed = 16).apply {
        width = 240f
        height = 148f
        corner = 28f
    }

    @Test fun touchingBeadsCombineAndGainSpeed() {
        val glass = card()
        glass.deposit(50f, 10f, 2f)
        glass.deposit(51f, 11f, 2f)
        glass.advance(0f, dry, 0f, 0f, 0f)
        val combined = glass.beads.single { it.radius > 0f }
        assertEquals(sqrt(8f), combined.radius, 0.001f)
        assertEquals(50.5f, combined.x, 0.001f)
        assertTrue(combined.velocity > 0f)
    }

    @Test fun rainHitsTopSplashesAndDrains() {
        val glass = card()
        glass.advance(0.033f, rain, 8f, 0f, 0f)
        assertTrue(glass.flights.any { it.incoming && it.y < 0f })
        repeat(3) { glass.advance(0.033f, rain, 8f, 0f, 0f) }
        assertTrue(glass.flights.any { !it.incoming && it.life > 0f && it.vy < 0f })
        glass.flip()
        assertTrue(glass.beads.any { it.velocity > 100f })
        repeat(360) { glass.advance(0.033f, dry, 8f, 0f, 0f) }
        assertTrue(glass.beads.none { it.radius > 0f })
    }

    @Test fun dropsFadeOverSeveralFramesEvenDuringAFlip() {
        for (flip in listOf(false, true)) {
            val glass = card()
            glass.deposit(120f, 144f, 2f)
            val b = glass.beads.first()
            b.age = 1f
            if (flip) glass.flip()
            var fadingFrames = 0
            var previous = 1f
            repeat(30) {
                glass.advance(1f / 30, dry, 8f, 0f, 0f)
                if (b.opacity > 0f && b.opacity < 1f) fadingFrames++
                assertTrue(b.opacity <= previous)
                assertTrue(b.y <= glass.height)
                previous = b.opacity
            }
            assertTrue(fadingFrames >= 6)
            assertEquals(0f, b.opacity, 0f)
            assertEquals(0f, b.radius, 0f)
            glass.deposit(120f, 4f, 2f)
            assertEquals(1f, b.opacity, 0f)
        }
    }

    @Test fun tiltingReversesFlow() {
        fun endX(tilt: Float): Float {
            val glass = card()
            glass.deposit(120f, 10f, 2.4f)
            repeat(60) { glass.advance(1f / 30, dry, 0f, tilt, 0f) }
            return glass.beads[0].x
        }
        assertTrue(endX(-0.8f) < 119f)
        assertTrue(endX(0.8f) > 121f)
    }

    @Test fun snowDepthRespondsToRateHeatWindAndFlip() {
        val cold = card()
        val light = card()
        val warm = card()
        val windy = card()
        val flurry = snow.copy(snow = 0.15f)
        val gale = snow.copy(strength = 1f)
        repeat(240) {
            cold.advance(1f / 30, snow, -2f, 0f, 0f)
            light.advance(1f / 30, flurry, -2f, 0f, 0f)
            warm.advance(1f / 30, snow, 12f, 0f, 0f)
            windy.advance(1f / 30, gale, -2f, 0f, 0f)
        }
        val before = cold.bank.sum()
        assertTrue(before > light.bank.sum())
        assertTrue(before > warm.bank.sum())
        assertTrue(before > windy.bank.sum())
        cold.flip()
        assertTrue(cold.bank.sum() in 0.01f..(before - 1f))
        assertTrue(cold.flights.any { !it.incoming && it.snow && it.life > 0f })
        repeat(480) { cold.advance(1f / 30, dry, 14f, 0f, 0f) }
        assertEquals(0f, cold.bank.sum(), 0.001f)
    }

    @Test fun lightSnowDoesNotCatchUpToHeavySnowDuringExtendedUse() {
        val light = card()
        val heavy = card()
        val flurry = snow.copy(snow = 0.12f)
        val storm = snow.copy(snow = 1f)
        repeat(30 * 60 * 5) {
            light.advance(1f / 30, flurry, -4f, 0f, 0f)
            heavy.advance(1f / 30, storm, -4f, 0f, 0f)
        }
        assertTrue(light.bank.sum() > 0f)
        assertTrue(light.bank.sum() < heavy.bank.sum() * 0.75f)
    }

    @Test fun sunlightMovesFromLeftToRight() {
        val morning = sunPosition(8f, false, false)
        val afternoon = sunPosition(16f, false, false)
        assertTrue(morning.x < 0f && afternoon.x > 0f)
        assertEquals(morning.elevation, afternoon.elevation, 0.001f)
    }
}
