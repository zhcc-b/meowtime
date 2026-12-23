package com.example.mytime.weather

import com.example.mytime.ui.DiagnosticLogger
import com.example.mytime.ui.HourlyForecast
import com.example.mytime.ui.ParticleWeather
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import org.json.JSONObject

data class SolarDay(val sunrise: Long, val sunset: Long)

data class WeatherScene(
    val code: Int,
    val rainMmHour: Float?,
    val snowWaterMmHour: Float?,
    val windKmh: Float?,
    val windFromDegrees: Float?,
    val cloudFraction: Float?,
    val visibilityKm: Float?,
    val daylight: Boolean?,
    val days: List<SolarDay>,
    val zone: ZoneId
)

internal object WeatherClient {
    private const val WIND_EFFECT_SPEED_KMH = 25.0
    private const val WIND_EFFECT_GUST_KMH = 40.0
    data class LiveWeather(
        val particleWeather: ParticleWeather,
        val temperatureCelsius: Double?,
        val apparentTemperatureCelsius: Double?,
        val windSpeedKmh: Double?,
        val windGustKmh: Double?,
        val scene: WeatherScene,
        val hourlyForecast: List<HourlyForecast>
    )

    fun fetchWeatherFromApi(latitude: Double, longitude: Double): LiveWeather? {
        val connection = runCatching {
            URL(
                "https://api.open-meteo.com/v1/forecast?latitude=$latitude" +
                    "&longitude=$longitude&current=weather_code,temperature_2m,apparent_temperature" +
                    ",wind_speed_10m,wind_gusts_10m,wind_direction_10m,rain,showers,snowfall" +
                    ",precipitation,cloud_cover,visibility,is_day&daily=sunrise,sunset" +
                    "&hourly=temperature_2m,weather_code&forecast_days=2&timezone=auto&timeformat=unixtime" +
                    "&temperature_unit=celsius"
            ).openConnection() as HttpURLConnection
        }.getOrNull() ?: return null

        return try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.inputStream.bufferedReader().use { reader ->
                val response = JSONObject(reader.readText())
                parse(response, Instant.now())
            }
        } catch (error: Exception) {
            DiagnosticLogger.log("WEATHER", "API failed", error)
            null
        } finally {
            connection.disconnect()
        }
    }

    internal fun parse(response: JSONObject, now: Instant): LiveWeather {
        val current = response.getJSONObject("current")
        val windSpeedKmh = current.optDouble("wind_speed_10m", Double.NaN).takeIf { it.isFinite() }
        val windGustKmh = current.optDouble("wind_gusts_10m", Double.NaN).takeIf { it.isFinite() }
        val mappedWeather = wmoCodeToParticleWeather(current.getInt("weather_code"))
        val scene = parseScene(current, response)
        return LiveWeather(
            scene = scene,
            particleWeather = mappedWeather.withWindOverride(windSpeedKmh, windGustKmh),
            temperatureCelsius = current.optDouble("temperature_2m", Double.NaN).takeIf { it.isFinite() },
            apparentTemperatureCelsius = current.optDouble("apparent_temperature", Double.NaN)
                .takeIf { it.isFinite() },
            windSpeedKmh = windSpeedKmh,
            windGustKmh = windGustKmh,
            hourlyForecast = parseHourlyForecast(response, scene.zone, now)
        )
    }

    private fun JSONObject.readAmount(name: String): Float? =
        optDouble(name, Double.NaN).toFloat().takeIf { it.isFinite() && it >= 0f }

    private fun parseScene(current: JSONObject, response: JSONObject): WeatherScene {
        val zone = runCatching { ZoneId.of(response.optString("timezone")) }.getOrElse {
            ZoneOffset.ofTotalSeconds(response.optInt("utc_offset_seconds", 0).coerceIn(-64800, 64800))
        }
        val daily = response.optJSONObject("daily")
        val rises = daily?.optJSONArray("sunrise")
        val sets = daily?.optJSONArray("sunset")
        val days = (0 until (rises?.length() ?: 0)).mapNotNull { index ->
            val rise = rises?.optLong(index, 0) ?: 0
            val set = sets?.optLong(index, 0) ?: 0
            if (rise > 0 && set > rise) SolarDay(rise, set) else null
        }
        // Current precipitation is an accumulation over current.interval, not a rate.
        val perHour = 3600f / (current.optInt("interval", 900).takeIf { it > 0 } ?: 900)
        val rain = current.readAmount("rain")
        val showers = current.readAmount("showers")
        val liquid = if (rain != null || showers != null) (rain ?: 0f) + (showers ?: 0f) else null
        val snowCm = current.readAmount("snowfall")
        val snowWater = if (snowCm == null || snowCm <= 0f) snowCm else {
            val total = current.readAmount("precipitation")
            val residual = if (total != null && liquid != null) total - liquid else 0f
            residual.takeIf { it > 0f } ?: (snowCm * 10f / 7f)
        }
        return WeatherScene(
            code = current.getInt("weather_code"),
            rainMmHour = liquid?.times(perHour),
            snowWaterMmHour = snowWater?.times(perHour),
            windKmh = current.readAmount("wind_speed_10m"),
            windFromDegrees = current.readAmount("wind_direction_10m"),
            cloudFraction = current.readAmount("cloud_cover")?.coerceAtMost(100f)?.div(100f),
            visibilityKm = current.readAmount("visibility")?.div(1000f),
            daylight = when (current.optInt("is_day", -1)) { 1 -> true; 0 -> false; else -> null },
            days = days,
            zone = zone
        )
    }

    private fun parseHourlyForecast(response: JSONObject, zone: ZoneId, now: Instant): List<HourlyForecast> {
        val hourly = response.optJSONObject("hourly") ?: return emptyList()
        val times = hourly.optJSONArray("time") ?: return emptyList()
        val temperatures = hourly.optJSONArray("temperature_2m") ?: return emptyList()
        val codes = hourly.optJSONArray("weather_code") ?: return emptyList()
        val size = minOf(times.length(), temperatures.length(), codes.length())
        val next = (0 until size).firstOrNull { times.optLong(it) > now.epochSecond } ?: return emptyList()
        val format = DateTimeFormatter.ofPattern("HH:mm")
        return listOf(next, next + 4).filter { it < size }.mapNotNull { i ->
            val instant = times.optLong(i)
            val temp = temperatures.optDouble(i, Double.NaN)
            if (instant <= 0 || !temp.isFinite() || codes.isNull(i)) return@mapNotNull null
            HourlyForecast(format.format(Instant.ofEpochSecond(instant).atZone(zone)),
                wmoCodeToParticleWeather(codes.getInt(i)), temp)
        }
    }

    fun wmoCodeToParticleWeather(code: Int): ParticleWeather = when (code) {
        0, 1 -> ParticleWeather.SUNNY
        2, 3 -> ParticleWeather.CLOUDY
        45, 48 -> ParticleWeather.FOG
        51, 53, 61, 80 -> ParticleWeather.DRIZZLE
        55, 56, 57, 63, 65, 66, 67, 81, 82, 95 -> ParticleWeather.RAIN
        71, 73, 77, 85 -> ParticleWeather.SNOW
        75, 86 -> ParticleWeather.BLIZZARD
        96, 99 -> ParticleWeather.HAIL
        else -> ParticleWeather.CLOUDY
    }

    fun ParticleWeather.withWindOverride(windSpeedKmh: Double?, windGustKmh: Double?): ParticleWeather {
        val isWindy = (windSpeedKmh ?: 0.0) >= WIND_EFFECT_SPEED_KMH ||
            (windGustKmh ?: 0.0) >= WIND_EFFECT_GUST_KMH
        return if (isWindy && this in setOf(ParticleWeather.SUNNY, ParticleWeather.CLOUDY, ParticleWeather.FOG)) {
            ParticleWeather.WIND
        } else {
            this
        }
    }

}
