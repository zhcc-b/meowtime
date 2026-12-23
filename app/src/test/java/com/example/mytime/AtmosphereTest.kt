package com.example.mytime

import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.theme.noiseTexel
import com.example.mytime.ui.theme.skyConditions
import com.example.mytime.ui.theme.skyElevation
import com.example.mytime.weather.SolarDay
import com.example.mytime.weather.WeatherScene
import java.time.Instant
import java.time.ZoneId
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

    private val rise = Instant.parse("2026-12-23T12:48:00Z")
    private val set = Instant.parse("2026-12-23T21:44:00Z")
    private val live = WeatherScene(53, 0.8f, 0f, 14.4f, 90f, 1f, 11.2f, true,
        listOf(SolarDay(rise.epochSecond, set.epochSecond)), ZoneId.of("America/Toronto"))

    @Test fun skyUsesForecastInstantsAcrossTimeZones() {
        assertEquals(0f, skyElevation(0f, false, false, live, rise), 0.0001f)
        assertEquals(0f, skyElevation(0f, false, false, live, set), 0.0001f)
        assertTrue(skyElevation(0f, false, false, live, set.minusSeconds(900)) > 0f)
        assertTrue(skyElevation(0f, false, false, live, set.plusSeconds(900)) < 0f)
        assertTrue(skyElevation(0f, false, true, live, set.plusSeconds(900)) > 0f)
    }

    @Test fun measuredRainAndWindReplacePresets() {
        val drizzle = ParticleWeather.DRIZZLE.skyConditions(live)
        val storm = ParticleWeather.RAIN.skyConditions(live.copy(code = 95, rainMmHour = 30f, windFromDegrees = 270f))
        assertTrue(drizzle.rain in 0.1f..0.2f)
        assertEquals(1f, storm.rain, 0f)
        assertEquals(1f, storm.thunder, 0f)
        assertEquals(-drizzle.direction, storm.direction, 0.001f)
        assertEquals(0f, ParticleWeather.RAIN.skyConditions(live.copy(rainMmHour = 0f)).rain, 0f)
        assertTrue(ParticleWeather.HAIL.skyConditions(live).snow > 0f)
    }
}
