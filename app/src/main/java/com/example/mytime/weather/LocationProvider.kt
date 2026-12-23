package com.example.mytime.weather

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import com.example.mytime.ui.DiagnosticLogger
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

internal class LocationProvider(private val appContext: Context) {
    private val fusedLocationClient by lazy { LocationServices.getFusedLocationProviderClient(appContext) }
    private val locale = Locale.getDefault()
    fun isNetworkLocationFallbackAllowed(): Boolean =
        appContext.getSharedPreferences("weather_location", Context.MODE_PRIVATE)
            .getBoolean("allowNetworkLocation", false)

    fun allowNetworkLocationFallback() {
        appContext.getSharedPreferences("weather_location", Context.MODE_PRIVATE)
            .edit().putBoolean("allowNetworkLocation", true).apply()
    }

    fun fetchNetworkCity(): Pair<Location, String>? {
        if (!appContext.getSharedPreferences("weather_location", Context.MODE_PRIVATE)
                .getBoolean("allowNetworkLocation", false)) return null
        val connection = URL("https://ipapi.co/json/").openConnection() as HttpURLConnection
        return try {
            connection.setRequestProperty("User-Agent", "MeowClock/1.1")
            connection.setRequestProperty("Accept", "application/json")
            connection.connectTimeout = 6_000
            connection.readTimeout = 6_000
            val status = connection.responseCode
            if (status !in 200..299) {
                DiagnosticLogger.log("LOCATION", "IP city service HTTP $status")
                return null
            }
            val response = connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            val latitude = response.optDouble("latitude", Double.NaN)
            val longitude = response.optDouble("longitude", Double.NaN)
            if (response.optBoolean("error") || !LocationRecoveryPolicy.validCoordinates(latitude, longitude)) return null
            val city = response.optString("city").ifBlank { response.optString("region") }
            if (city.isBlank()) return null
            val location = Location("ip").apply {
                this.latitude = latitude
                this.longitude = longitude
                accuracy = 25_000f
                time = System.currentTimeMillis()
            }
            DiagnosticLogger.log("LOCATION", "city-level IP fallback succeeded")
            location to city.uppercase(locale)
        } catch (error: Exception) {
            DiagnosticLogger.log("LOCATION", "city-level IP fallback failed", error)
            null
        } finally {
            connection.disconnect()
        }
    }

    fun hasDeviceLocationPermission(): Boolean =
        appContext.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
            appContext.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun fetchDeviceLocation(): Location? {
        val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = manager.getProviders(true).filter { it != LocationManager.PASSIVE_PROVIDER }
        DiagnosticLogger.log("LOCATION", "enabled providers=${providers.joinToString()}; geocoder=${Geocoder.isPresent()}")
        val cached = providers.mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.filter { location ->
            val age = SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
            age in 0..java.util.concurrent.TimeUnit.HOURS.toNanos(6)
        }.minByOrNull { it.accuracy }
        if (cached != null) return cached
        // Try all available Android providers, not just the single provider picked by Criteria.
        val systemFix = withTimeoutOrNull(10_000L) { requestFreshLocation(manager) }
        if (systemFix != null) return systemFix
        DiagnosticLogger.log("LOCATION", "system providers produced no fix; trying Google balanced location")
        return try {
            requestGoogleFusedLocation()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            DiagnosticLogger.log("LOCATION", "Google location unavailable", error)
            null
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestGoogleFusedLocation(): Location? {
        return withTimeoutOrNull(GOOGLE_LOCATION_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                val cancellationToken = CancellationTokenSource()
                continuation.invokeOnCancellation { cancellationToken.cancel() }
                fusedLocationClient
                    .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cancellationToken.token)
                    .addOnSuccessListener { location ->
                        if (continuation.isActive) continuation.resume(location)
                    }
                    .addOnFailureListener {
                        if (continuation.isActive) continuation.resume(null)
                    }
                    .addOnCanceledListener {
                        if (continuation.isActive) continuation.resume(null)
                    }
            }
        }
    }

    @SuppressLint("MissingPermission", "Deprecated")
    private suspend fun requestFreshLocation(locationManager: LocationManager): Location? =
        suspendCancellableCoroutine { continuation ->
            val providers = locationManager.getProviders(true).filter { it != LocationManager.PASSIVE_PROVIDER }
            if (providers.isEmpty()) {
                DiagnosticLogger.log("LOCATION", "no active system location providers")
                continuation.resume(null)
                return@suspendCancellableCoroutine
            }
            val listener = object : android.location.LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (continuation.isActive) {
                        locationManager.removeUpdates(this)
                        continuation.resume(location)
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
                override fun onProviderEnabled(provider: String) = Unit
                override fun onProviderDisabled(provider: String) = Unit
            }
            continuation.invokeOnCancellation { runCatching { locationManager.removeUpdates(listener) } }
            // Register on the same looper as callbacks to avoid leaving a late listener behind.
            android.os.Handler(Looper.getMainLooper()).post {
                if (!continuation.isActive) return@post
                var registered = 0
                for (provider in providers) {
                    try {
                        locationManager.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper())
                        registered++
                    } catch (error: Exception) {
                        DiagnosticLogger.log("LOCATION", "provider registration failed: $provider", error)
                    }
                }
                if (!continuation.isActive) locationManager.removeUpdates(listener)
                else if (registered == 0) continuation.resume(null)
            }
        }

    suspend fun reverseGeocodeCity(location: Location): String? =
        suspendCancellableCoroutine { continuation ->
            // A legacy Geocoder Binder call may never return. Use one bounded worker,
            // with no queue, so repeated refreshes cannot leak threads or queued requests.
            val geocoder = Geocoder(appContext, locale)
            val latitude = location.latitude
            val longitude = location.longitude
            try {
                geocodeExecutor.execute {
                    val city = try {
                        @Suppress("DEPRECATION")
                        val addresses = geocoder.getFromLocation(
                            latitude, longitude, 1
                        )
                        addresses?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
                    } catch (error: Exception) {
                        DiagnosticLogger.log("LOCATION", "city lookup failed", error)
                        null
                    }
                    if (continuation.isActive) continuation.resume(city)
                }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                DiagnosticLogger.log("LOCATION", "city lookup busy; skipped")
                continuation.resume(null)
            }
        }

    private companion object {
        val geocodeExecutor = java.util.concurrent.ThreadPoolExecutor(
            0, 1, 30L, java.util.concurrent.TimeUnit.SECONDS,
            java.util.concurrent.SynchronousQueue<Runnable>(),
            java.util.concurrent.ThreadFactory { task -> Thread(task, "MeowCityLookup").apply { isDaemon = true } }
        )
        const val GOOGLE_LOCATION_TIMEOUT_MS = 8_000L
    }
}
