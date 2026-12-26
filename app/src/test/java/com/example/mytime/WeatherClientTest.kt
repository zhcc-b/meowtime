package com.example.mytime

import com.example.mytime.ui.ParticleWeather
import com.example.mytime.weather.WeatherClient
import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherClientTest {
    @Test fun skyAndPrecipitationCodesRemainDistinct() = with(WeatherClient) {
        assertEquals(ParticleWeather.SUNNY, wmoCodeToParticleWeather(0))
        assertEquals(ParticleWeather.CLOUDY, wmoCodeToParticleWeather(3))
        assertEquals(ParticleWeather.FOG, wmoCodeToParticleWeather(48))
        assertEquals(ParticleWeather.RAIN, wmoCodeToParticleWeather(65))
        assertEquals(ParticleWeather.CLOUDY, wmoCodeToParticleWeather(-1))
    }
}
