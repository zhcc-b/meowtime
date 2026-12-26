package com.example.mytime

import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.core.view.allViews
import com.example.mytime.weather.WeatherClient
import java.time.Instant
import java.time.ZoneOffset
import com.example.mytime.weather.SolarDay
import org.json.JSONObject
import android.graphics.Bitmap
import android.graphics.RectF
import android.os.ParcelFileDescriptor.AutoCloseInputStream
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mytime.cat.CatAttention
import com.example.mytime.cat.FilamentCatOverlay
import com.example.mytime.ui.ClockState
import com.example.mytime.ui.EdgeLightMode
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.theme.ClockContent
import com.example.mytime.ui.theme.EdgeLightOverlay
import com.example.mytime.ui.theme.GlassScene
import com.example.mytime.ui.theme.GlassWeather
import com.example.mytime.ui.theme.GlassWeatherOverlay
import com.example.mytime.ui.theme.LocalGlassWeather
import com.example.mytime.ui.theme.SeamlessParticleLayer
import com.example.mytime.ui.theme.rememberGlassWeather
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exercises actual flip faces without changing the user's DataStore weather or theme. */
class GlassWeatherTest {
    // Count unique weather buffers consumed by TextureView, independent of cat and UI redraws.
    private class WeatherCounter : TextureView.SurfaceTextureListener {
        private var first = 0L
        private var last = 0L
        private var count = 0
        val fps get() = (count - 1) * 1e9 / (last - first)
        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
            val time = surface.timestamp
            if (time <= last) return
            if (count++ == 0) first = time
            last = time
        }
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) = Unit
        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture) = true
    }

    @Test fun weatherContactFollowsClock() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = instrumentation.uiAutomation
        val layered = InstrumentationRegistry.getArguments().getString("measureLayers") == "true"
        val benchmark = layered || InstrumentationRegistry.getArguments().getString("measureGlass") == "true"
        fun shell(command: String) = AutoCloseInputStream(device.executeShellCommand(command))
            .bufferedReader().use { it.readText() }
        shell("am start -W -n com.example.mytime/.MainActivity")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val state = mutableStateOf(ClockState(hour = "10", minute = "26", currentHour24 = 10,
                temperatureCelsius = 9.0, location = "Toronto", date = "Dec 23", dayOfWeek = "Wed",
                particleWeather = ParticleWeather.RAIN, isParticleWeatherAuto = false))
            val enabled = mutableStateOf(layered || !benchmark)
            lateinit var owner: GlassWeather
            lateinit var window: android.view.Window
            scenario.onActivity { activity ->
                window = activity.window
                activity.setContent {
                    val clock = state.value
                    owner = rememberGlassWeather(clock)
                    val glass = if (enabled.value) owner else null
                    val rect = remember { mutableStateOf(RectF()) }
                    GlassScene(false) {
                        SeamlessParticleLayer(clock, glass)
                        FilamentCatOverlay(remember { CatAttention() }, true, clock.catWeather,
                            clock.activeThemePreset, rect.value, Modifier.fillMaxSize())
                        CompositionLocalProvider(LocalGlassWeather provides glass) {
                            ClockContent(clock, {}, {}, {}, {}, {}, {}, {}, {}, {}, onTimeBoundsChanged = { rect.value = it })
                        }
                        if (glass != null) GlassWeatherOverlay(glass)
                        EdgeLightOverlay(EdgeLightMode.AMBIENT_PLAYFUL, Modifier.fillMaxSize())
                    }
                }
            }
            fun capture(name: String) {
                if (!benchmark) return
                val image = device.takeScreenshot()
                instrumentation.targetContext.cacheDir.resolve("glass-$name.png").outputStream().use {
                    image.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                image.recycle()
            }
            fun measure(name: String) {
                if (!benchmark) return
                val surface = shell("dumpsys SurfaceFlinger --list").lineSequence().last {
                    it.startsWith("com.example.mytime/com.example.mytime.MainActivity#")
                }.trim()
                shell("dumpsys SurfaceFlinger --latency-clear $surface")
                val times = sortedSetOf<Long>()
                val spaces = Regex("\\s+")
                val counter = WeatherCounter()
                lateinit var sky: TextureView
                instrumentation.runOnMainSync {
                    sky = window.decorView.allViews.filterIsInstance<TextureView>().single { it.isOpaque }
                    check(sky.surfaceTextureListener == null)
                    sky.surfaceTextureListener = counter
                }
                repeat(16) { second ->
                    instrumentation.runOnMainSync { state.value = state.value.copy(second = (second + 10).toString()) }
                    SystemClock.sleep(1000)
                    if (second % 2 == 1) {
                        shell("dumpsys SurfaceFlinger --latency $surface").lineSequence().forEach {
                            val ts = it.trim().split(spaces).getOrNull(1)?.toLongOrNull()
                            if (ts != null && ts > 0 && ts < Long.MAX_VALUE) times.add(ts)
                        }
                    }
                }
                instrumentation.runOnMainSync { sky.surfaceTextureListener = null }
                check(times.size > 2) { "No presentation times for $surface" }
                run {
                    val ms = times.zipWithNext { a, b -> (b - a) / 1e6 }.sorted()
                    android.util.Log.i("GlassPerf", "$name: fps=" + ms.size * 1e9 / (times.last() - times.first()) +
                        " p95=" + ms[ms.size * 95 / 100] + " long=" + ms.count { it > 40 } +
                        " weatherFps=" + counter.fps)
                }
            }
            SystemClock.sleep(1800)
            if (layered) {
                fun sample(name: String, code: Int, cover: Int, visibility: Int, rain: Double, snow: Double) {
                    val current = JSONObject().put("weather_code", code).put("cloud_cover", cover)
                        .put("wind_speed_10m", 32).put("wind_gusts_10m", 54).put("wind_direction_10m", 90)
                        .put("visibility", visibility).put("is_day", 1).put("interval", 3600)
                        .put("rain", rain).put("snowfall", snow)
                    val now = Instant.now()
                    val data = WeatherClient.parse(JSONObject().put("current", current), now)
                    // Keep the simulated forecast local time around noon regardless of device time.
                    val zone = ZoneOffset.ofHours(12 - now.atZone(ZoneOffset.UTC).hour)
                    val day = SolarDay(now.epochSecond - 21600, now.epochSecond + 21600)
                    instrumentation.runOnMainSync {
                        state.value = state.value.copy(isParticleWeatherAuto = true, weatherScene = data.scene.copy(days = listOf(day), zone = zone),
                            particleWeather = data.particleWeather, temperatureCelsius = if (snow > 0) -1.0 else 12.0)
                    }
                    SystemClock.sleep(3500)
                    measure(name)
                    capture(name)
                    instrumentation.runOnMainSync {
                        val digits = owner.layers.filter { it.motion.clock }
                        assertTrue(data.particleWeather == WeatherClient.wmoCodeToParticleWeather(code))
                        if (code == 0) assertTrue(digits.any { it.light })
                        if (rain > 0) assertTrue(digits.any { it.motion.beads.any { b -> b.radius > 0f } })
                        if (snow > 0) assertTrue(digits.any { it.motion.bank.sum() > 0f })
                    }
                }
                sample("wind", 0, 8, 24000, 0.0, 0.0)
                sample("fogRain", 45, 85, 650, 4.0, 0.0)
                sample("sleet", 73, 95, 3200, 1.2, 2.1)
                return@use
            }
            measure("rain-off")
            instrumentation.runOnMainSync { enabled.value = true }
            SystemClock.sleep(1500)
            measure("rain-on")
            capture("rain")
            instrumentation.runOnMainSync {
                val digits = owner.layers.filter { it.motion.clock }
                assertTrue(digits.size >= 2 && digits.any { it.motion.beads.any { bead -> bead.radius > 0f } })
                state.value = state.value.copy(particleWeather = ParticleWeather.SNOW, temperatureCelsius = -3.0)
            }
            SystemClock.sleep(4500)
            capture("snow")
            instrumentation.runOnMainSync {
                assertTrue(owner.layers.any { it.motion.bank.sum() > 1f })
                state.value = state.value.copy(minute = "27")
            }
            var shed = false
            repeat(15) {
                SystemClock.sleep(80)
                instrumentation.runOnMainSync {
                    if (owner.layers.any { it.motion.flights.any { f -> f.snow && !f.incoming && f.life > 0f } }) shed = true
                }
            }
            assertTrue("Minute change should shed snow", shed)
            measure("snow-on")
            if (benchmark) {
                instrumentation.runOnMainSync { enabled.value = false }
                SystemClock.sleep(1000)
                measure("snow-off")
                instrumentation.runOnMainSync { enabled.value = true }
                SystemClock.sleep(3000)
            }
            instrumentation.runOnMainSync {
                state.value = state.value.copy(particleWeather = ParticleWeather.SUNNY, temperatureCelsius = 21.0)
            }
            SystemClock.sleep(5400)
            capture("sun")
            var before = 0f
            instrumentation.runOnMainSync {
                val layer = owner.layers.first { it.motion.clock }
                assertTrue(layer.light && layer.motion.bank.sum() == 0f)
                before = layer.lightX + layer.lightY
                state.value = state.value.copy(parallaxOffset = Offset(22f, 0f))
            }
            SystemClock.sleep(550)
            instrumentation.runOnMainSync {
                val layer = owner.layers.first { it.motion.clock }
                assertTrue(kotlin.math.abs(layer.lightX + layer.lightY - before) > 0.1f)
            }
        }
    }
}
