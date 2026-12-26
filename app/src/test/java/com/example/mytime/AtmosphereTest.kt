package com.example.mytime

import com.example.mytime.ui.ClockState
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.theme.noiseTexel
import com.example.mytime.ui.theme.skyConditions
import com.example.mytime.ui.theme.sunPosition
import com.example.mytime.weather.SolarDay
import com.example.mytime.weather.WeatherScene
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class AtmosphereTest {
    @Test fun manualDaylightAndAutomaticNight() {
        assertTrue(sunPosition(23f, false, true).elevation > 0f)
        assertTrue(sunPosition(23f, true, false).elevation < 0f)
        assertEquals(0f, sunPosition(18f, false, false).elevation, 0.0001f)
        assertTrue(sunPosition(12f, false, false).elevation > 0f)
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
        assertEquals(0f, sunPosition(0f, false, false, live, rise).elevation, 0.0001f)
        assertEquals(0f, sunPosition(0f, false, false, live, set).elevation, 0.0001f)
        assertTrue(sunPosition(0f, false, false, live, set.minusSeconds(900)).elevation > 0f)
        assertTrue(sunPosition(0f, false, false, live, set.plusSeconds(900)).elevation < 0f)
        assertTrue(sunPosition(0f, false, true, live, set.plusSeconds(900)).elevation > 0f)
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

    @Test fun gustsDoNotReplaceDaylightOrChangeManualChoices() {
        val clear = live.copy(code = 0, cloudFraction = 0.08f, visibilityKm = 30f, rainMmHour = 0f)
        val gusty = clear.copy(gustKmh = 65f)
        val sunny = ParticleWeather.SUNNY.skyConditions(gusty)
        assertEquals(ParticleWeather.SUNNY.skyConditions(clear).sunlight, sunny.sunlight, 0f)
        assertTrue(sunny.sunlight > 0.9f && sunny.windAt(2f) > sunny.windAt(6f))
        val cloudy = ParticleWeather.CLOUDY.skyConditions(gusty.copy(cloudFraction = 0.8f, code = 3))
        assertTrue(cloudy.sunlight < sunny.sunlight)
        assertEquals(sunny.windAt(2f), cloudy.windAt(2f), 0f)
        val state = ClockState(particleWeather = ParticleWeather.SUNNY, weatherScene = gusty)
        assertEquals(ParticleWeather.WIND, state.catWeather)
        assertEquals(ParticleWeather.SUNNY, state.copy(isParticleWeatherAuto = false).catWeather)
        assertEquals(ParticleWeather.SNOW, state.copy(particleWeather = ParticleWeather.SNOW).catWeather)
    }

    @Test fun lowVisibilityWindRainAndSnowCoexist() {
        val mix = ParticleWeather.SNOW.skyConditions(live.copy(code = 73, visibilityKm = 0.5f,
            snowWaterMmHour = 2f, windKmh = 45f, gustKmh = 60f))
        assertTrue(mix.rain > 0f && mix.snow > 0f && mix.fog > 0.8f && mix.strength > 0f)
        assertTrue(mix.sunlight < 0.01f)
    }
}
