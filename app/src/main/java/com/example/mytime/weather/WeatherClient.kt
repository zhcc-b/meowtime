package com.example.mytime.weather

import com.example.mytime.ui.DiagnosticLogger
import com.example.mytime.ui.HourlyForecast
import com.example.mytime.ui.ParticleWeather
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import org.json.JSONObject

internal object WeatherClient {
    private const val WIND_EFFECT_SPEED_KMH = 25.0
    private const val WIND_EFFECT_GUST_KMH = 40.0
    data class LiveWeather(
        val particleWeather: ParticleWeather,
        val temperatureCelsius: Double?,
        val apparentTemperatureCelsius: Double?,
        val windSpeedKmh: Double?,
        val windGustKmh: Double?,
        val hourlyForecast: List<HourlyForecast>
    )

    fun fetchWeatherFromApi(latitude: Double, longitude: Double): LiveWeather? {
        val connection = runCatching {
            URL(
                "https://api.open-meteo.com/v1/forecast?latitude=$latitude" +
                    "&longitude=$longitude&current=weather_code,temperature_2m,apparent_temperature" +
                    ",wind_speed_10m,wind_gusts_10m" +
                    "&hourly=temperature_2m,weather_code&forecast_days=1&timezone=auto" +
                    "&temperature_unit=celsius"
            ).openConnection() as HttpURLConnection
        }.getOrNull() ?: return null

        return try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.inputStream.bufferedReader().use { reader ->
                val response = JSONObject(reader.readText())
                val current = response.getJSONObject("current")
                val windSpeedKmh = current.optDouble("wind_speed_10m", Double.NaN).takeIf { it.isFinite() }
                val windGustKmh = current.optDouble("wind_gusts_10m", Double.NaN).takeIf { it.isFinite() }
                val mappedWeather = wmoCodeToParticleWeather(current.getInt("weather_code"))
                LiveWeather(
                    particleWeather = mappedWeather.withWindOverride(windSpeedKmh, windGustKmh),
                    temperatureCelsius = current.optDouble("temperature_2m", Double.NaN).takeIf { it.isFinite() },
                    apparentTemperatureCelsius = current.optDouble("apparent_temperature", Double.NaN)
                        .takeIf { it.isFinite() },
                    windSpeedKmh = windSpeedKmh,
                    windGustKmh = windGustKmh,
                    hourlyForecast = parseHourlyForecast(response)
                )
            }
        } catch (error: Exception) {
            DiagnosticLogger.log("WEATHER", "API failed", error)
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun parseHourlyForecast(response: JSONObject): List<HourlyForecast> {
        val hourly = response.optJSONObject("hourly") ?: return emptyList()
        val times = hourly.optJSONArray("time") ?: return emptyList()
        val temperatures = hourly.optJSONArray("temperature_2m") ?: return emptyList()
        val codes = hourly.optJSONArray("weather_code") ?: return emptyList()
        val size = minOf(times.length(), temperatures.length(), codes.length())
        val nowKey = LocalDateTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0).toString()
        val firstUpcoming = (0 until size).firstOrNull { times.getString(it) >= nowKey } ?: return emptyList()
        return listOf(firstUpcoming, firstUpcoming + 4)
            .filter { it < size }
            .map { index ->
                HourlyForecast(
                    time = times.getString(index).substringAfter('T'),
                    weather = wmoCodeToParticleWeather(codes.getInt(index)),
                    temperatureCelsius = temperatures.getDouble(index)
                )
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
