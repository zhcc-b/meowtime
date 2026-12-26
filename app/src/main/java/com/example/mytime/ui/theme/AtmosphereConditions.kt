package com.example.mytime.ui.theme

import com.example.mytime.ui.ClockState
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.weather.WeatherScene
import java.time.Instant
import java.time.ZoneId
import kotlin.math.pow
import kotlin.math.sin

internal data class SkyConditions(
    val cover: Float, val gloom: Float, val wind: Float, val fog: Float,
    val rain: Float = 0f, val snow: Float = 0f, val strength: Float = 0f,
    val direction: Float = 1f, val hail: Boolean = false, val thunder: Float = 0f,
    val gustBoost: Float = 0f
) {
    val sunlight = ((0.9f - cover) / 0.8f).coerceIn(0f, 1f) * (1f - fog) * (1f - gloom)

    // Gust data describes peaks. Modulate between sustained and peak speed on the weather clock.
    fun windAt(seconds: Float): Float {
        if (gustBoost == 0f) return strength
        val wave = 0.5f + 0.5f * sin(seconds * 0.71f)
        return strength + gustBoost * wave * wave * wave
    }
}

private fun ParticleWeather.preset() = when (this) {
    ParticleWeather.SUNNY -> SkyConditions(0.10f, 0f, 0.56f, 0f)
    ParticleWeather.CLOUDY -> SkyConditions(0.54f, 0.10f, 0.85f, 0.05f)
    ParticleWeather.FOG -> SkyConditions(0.66f, 0.19f, 0.45f, 0.90f)
    ParticleWeather.RAIN -> SkyConditions(0.81f, 0.65f, 1.30f, 0.13f)
    ParticleWeather.SNOW -> SkyConditions(0.68f, 0.28f, 0.68f, 0.30f)
    ParticleWeather.HAIL -> SkyConditions(0.89f, 0.85f, 1.65f, 0.16f)
    ParticleWeather.WIND -> SkyConditions(0.43f, 0.13f, 2.60f, 0.04f)
    ParticleWeather.DRIZZLE -> SkyConditions(0.72f, 0.43f, 0.93f, 0.24f)
    ParticleWeather.BLIZZARD -> SkyConditions(0.94f, 0.57f, 2.30f, 0.71f)
}

// Atmosphere weather.ts curves use mm/h water equivalent, m/s and km.
internal fun ParticleWeather.skyConditions(live: WeatherScene? = null): SkyConditions {
    val base = preset()
    val hail = this == ParticleWeather.HAIL
    val rainRate = when (this) {
        ParticleWeather.DRIZZLE -> 1.5f
        ParticleWeather.RAIN -> 8f
        ParticleWeather.HAIL -> 12f
        else -> 0f
    }
    val snowRate = when (this) {
        ParticleWeather.SNOW -> 2f
        ParticleWeather.BLIZZARD -> 5f
        ParticleWeather.HAIL -> 1.4f
        else -> 0f
    }
    val rain = live?.rainMmHour ?: rainRate
    val snow = if (hail) snowRate else live?.snowWaterMmHour ?: snowRate
    val mps = live?.windKmh?.div(3.6f) ?: (base.wind * 5f)
    val strength = (mps / 33f).coerceIn(0f, 1f).pow(0.8f)
    val peak = live?.gustKmh?.let { (it / 118.8f).coerceIn(0f, 1f).pow(0.8f) } ?: strength
    val east = live?.windFromDegrees?.let { sin(Math.toRadians(it.toDouble())).toFloat() } ?: 1f
    val haze = live?.visibilityKm?.let { (1f - it / 20f).coerceIn(0f, 1f).pow(2.6f) }
    return base.copy(
        cover = live?.cloudFraction ?: base.cover,
        gustBoost = (peak - strength).coerceAtLeast(0f),
        fog = haze ?: base.fog,
        wind = if (live?.windKmh == null) base.wind else 0.25f + 3f * strength,
        rain = (rain / 30f).coerceIn(0f, 1f).pow(0.55f),
        snow = (snow / 5f).coerceIn(0f, 1f).pow(0.6f),
        strength = strength, direction = east, hail = hail,
        thunder = if (live?.code in listOf(95, 96, 99)) 1f else 0f
    )
}

internal data class SunPosition(val elevation: Float, val x: Float)

internal fun ClockState.sunPosition(now: Instant = Instant.now()): SunPosition {
    val scene = weatherScene
    val today = scene?.let { data ->
        val date = now.atZone(data.zone).toLocalDate()
        data.days.firstOrNull { Instant.ofEpochSecond(it.sunrise).atZone(data.zone).toLocalDate() == date }
    }
    val preview = !isParticleWeatherAuto
    val phase = if (today != null) {
        (now.epochSecond - today.sunrise).toDouble() / (today.sunset - today.sunrise)
    } else {
        // Missing solar data: approximate a local 06:00–18:00 day with the same twilight curve.
        val local = now.atZone(scene?.zone ?: ZoneId.systemDefault()).toLocalTime()
        (local.toSecondOfDay() - 6 * 3600) / 43200.0
    }
    val elevation = sin(Math.PI * phase.coerceIn(-0.5, 1.5)).toFloat()
    if (preview && elevation <= 0f) return SunPosition(0.77f, -0.24f)
    // Ease the transition between the horizon and the night sky without a lateral jump.
    val horizon = (phase.coerceIn(0.0, 1.0).toFloat() - 0.5f) * 0.78f
    val daylight = ((elevation + 0.14f) / 0.14f).coerceIn(0f, 1f)
    return SunPosition(elevation, -0.24f + (horizon + 0.24f) * daylight)
}
