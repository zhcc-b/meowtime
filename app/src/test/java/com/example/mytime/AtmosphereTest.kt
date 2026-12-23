package com.example.mytime

import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.theme.noiseTexel
import com.example.mytime.ui.theme.skyConditions
import com.example.mytime.ui.theme.skyElevation
import org.junit.Assert.*
import org.junit.Test

class AtmosphereTest {
    @Test fun manualDaylightAndAutomaticNight() {
        assertTrue(skyElevation(23f, false, true) > 0f)
        assertTrue(skyElevation(23f, true, false) < 0f)
        assertEquals(0f, skyElevation(18f, false, false), 0.0001f)
        assertTrue(skyElevation(12f, false, false) > 0f)
    }

    @Test fun everyWeatherHasDistinctValidParameters() {
        val profiles = ParticleWeather.values().map { it.skyConditions() }
        assertEquals(profiles.size, profiles.distinct().size)
        profiles.forEach {
            assertTrue(it.cover in 0f..1f && it.gloom in 0f..1f && it.fog in 0f..1f && it.wind > 0f)
        }
    }

    @Test fun noiseLatticeHasFullDynamicRange() {
        val samples = (0..255).flatMap { x -> (0..255).map { y -> noiseTexel(x, y) } }
        assertEquals(256, samples.distinct().size)
    }
}
