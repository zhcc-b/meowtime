package com.example.mytime.weather

import android.content.Context
import com.example.mytime.R
import com.example.mytime.ui.ClockState
import com.example.mytime.ui.DiagnosticLogger
import java.time.Instant
import java.util.Locale
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull

internal class WeatherRepository(private val appContext: Context) {
    val provider = LocationProvider(appContext)
    private val locale = Locale.getDefault()
    val hasLocation get() = deviceLatitude != null && deviceLongitude != null
    private var deviceLatitude: Double? = null
    private var deviceLongitude: Double? = null

    private fun restoreWeatherLocation(state: MutableStateFlow<ClockState>) {
        if (deviceLatitude != null) return
        val prefs = appContext.getSharedPreferences("weather_location", Context.MODE_PRIVATE)
        if (!LocationRecoveryPolicy.isCacheFresh(prefs.getLong("savedAt", 0L), System.currentTimeMillis())) return
        val lat = java.lang.Double.longBitsToDouble(prefs.getLong("latitude", java.lang.Double.doubleToLongBits(Double.NaN)))
        val lon = java.lang.Double.longBitsToDouble(prefs.getLong("longitude", java.lang.Double.doubleToLongBits(Double.NaN)))
        if (!LocationRecoveryPolicy.validCoordinates(lat, lon)) return
        deviceLatitude = lat
        deviceLongitude = lon
        val city = prefs.getString("city", null)?.removeSuffix("（大致位置）")?.removeSuffix(" (approx.)")
        state.update { it.copy(location = city ?: appContext.getString(R.string.location_cached)) }
        val now = Instant.now()
        if (LocationRecoveryPolicy.isCacheFresh(prefs.getLong("forecastAt", 0L), now.toEpochMilli())) {
            prefs.getString("forecast", null)?.let { snapshot ->
                runCatching { WeatherClient.parse(JSONObject(snapshot), now) }.getOrNull()?.let { cached ->
                    state.update { it.withWeather(cached, offline = true) }
                }
            }
        }
        DiagnosticLogger.log("LOCATION", "restored recent successful location")
    }

    suspend fun refresh(hasLocationPermission: Boolean, state: MutableStateFlow<ClockState>, onResolved: () -> Unit) {
        restoreWeatherLocation(state)
        val hadLocation = deviceLatitude != null
        DiagnosticLogger.log("LOCATION", "refresh requested; permission=$hasLocationPermission; cached=$hadLocation")
        state.update { it.copy(isLocationRefreshing = true,
            location = if (hadLocation) it.location else appContext.getString(R.string.location_loading)) }
        try {
            // Cached coordinates keep weather usable while a fresh fix is attempted.
            if (hadLocation && (state.value.weatherRefreshFailed || state.value.temperatureCelsius == null)) fetchAndApplyWeather(state)
            var location = try {
                withTimeoutOrNull(20_000L) {
                    if (hasLocationPermission) provider.fetchDeviceLocation() else null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                DiagnosticLogger.log("LOCATION", "request failed", error)
                null
            }
            currentCoroutineContext().ensureActive()
            val networkCity = if (location == null) provider.fetchNetworkCity() else null
            currentCoroutineContext().ensureActive()
            if (networkCity != null) location = networkCity.first
            if (location != null) {
                val previousCity = state.value.location.takeIf { hadLocation }
                deviceLatitude = location.latitude
                deviceLongitude = location.longitude
                // Weather needs coordinates, not a working Android geocoder.
                state.update { it.copy(location = appContext.getString(R.string.location_resolved)) }
                fetchAndApplyWeather(state)
                currentCoroutineContext().ensureActive()
                val city = networkCity?.second ?: withTimeoutOrNull(6_000L) { provider.reverseGeocodeCity(location) }
                currentCoroutineContext().ensureActive()
                val label = city?.uppercase(locale) ?: previousCity ?: appContext.getString(R.string.location_resolved)
                state.update { it.copy(location = label) }
                appContext.getSharedPreferences("weather_location", Context.MODE_PRIVATE).edit()
                    .putLong("latitude", java.lang.Double.doubleToLongBits(location.latitude))
                    .putLong("longitude", java.lang.Double.doubleToLongBits(location.longitude))
                    .putLong("savedAt", System.currentTimeMillis()).putString("city", label).apply()
                DiagnosticLogger.log("LOCATION", "resolved; provider=${location.provider}; cityAvailable=${city != null}")
            } else {
                // A failed refresh must never erase the last working coordinates/weather.
                if (!hadLocation) state.update { it.copy(location = appContext.getString(R.string.location_unavailable)) }
                DiagnosticLogger.log("LOCATION", "no fix; retaining previous weather; automatic retry enabled")
            }
            if (hasLocation) onResolved()
        } finally {
            // Only this active attempt owns the loading indicator.
            if (currentCoroutineContext().isActive) state.update { it.copy(isLocationRefreshing = false) }
        }
    }

    suspend fun fetchAndApplyWeather(state: MutableStateFlow<ClockState>) {
        val latitude = deviceLatitude ?: return
        val longitude = deviceLongitude ?: return
        val download = WeatherClient.fetchWeatherFromApi(latitude, longitude)
        currentCoroutineContext().ensureActive()
        if (download == null) {
            state.update { it.copy(weatherRefreshFailed = true) }
            DiagnosticLogger.log("WEATHER", "request failed; will retry automatically")
            return
        }
        val weather = download.weather
        appContext.getSharedPreferences("weather_location", Context.MODE_PRIVATE).edit()
            .putString("forecast", download.snapshot).putLong("forecastAt", System.currentTimeMillis()).apply()
        state.update { it.withWeather(weather, offline = false) }
        DiagnosticLogger.log(
            "WEATHER",
            "updated; effect=${weather.particleWeather}, temp=${weather.temperatureCelsius}, apparent=${weather.apparentTemperatureCelsius}"
        )
    }

    private fun ClockState.withWeather(weather: WeatherClient.LiveWeather, offline: Boolean) = copy(
        weatherRefreshFailed = offline,
        realWeather = weather.particleWeather,
        weatherScene = weather.scene,
        temperatureCelsius = weather.temperatureCelsius,
        apparentTemperatureCelsius = weather.apparentTemperatureCelsius,
        hourlyForecast = weather.hourlyForecast
    )
}

internal object LocationRecoveryPolicy {
    fun retryDelayMillis(attempt: Int): Long = when (attempt) {
        0 -> 30_000L
        1 -> 60_000L
        2 -> 120_000L
        else -> 300_000L
    }
    fun validCoordinates(latitude: Double, longitude: Double): Boolean =
        latitude.isFinite() && longitude.isFinite() && latitude in -90.0..90.0 && longitude in -180.0..180.0
    fun isCacheFresh(savedAt: Long, now: Long): Boolean = savedAt > 0 && now - savedAt in 0..86_400_000L
}
