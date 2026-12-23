package com.example.mytime

import com.example.mytime.ui.ParticleWeather
import com.example.mytime.weather.WeatherClient
import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherClientTest {
    @Test fun windOverridesClearSkiesButKeepsPrecipitation() = with(WeatherClient) {
        assertEquals(ParticleWeather.SUNNY, wmoCodeToParticleWeather(0).withWindOverride(24.9, 39.9))
        assertEquals(ParticleWeather.WIND, wmoCodeToParticleWeather(3).withWindOverride(25.0, null))
        assertEquals(ParticleWeather.WIND, wmoCodeToParticleWeather(48).withWindOverride(null, 40.0))
        assertEquals(ParticleWeather.RAIN, wmoCodeToParticleWeather(65).withWindOverride(80.0, null))
        assertEquals(ParticleWeather.CLOUDY, wmoCodeToParticleWeather(-1))
    }
}
