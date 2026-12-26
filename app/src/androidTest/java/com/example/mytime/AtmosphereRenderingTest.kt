package com.example.mytime

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.ClockState
import com.example.mytime.ui.upcoming
import com.example.mytime.ui.theme.SeamlessParticleLayer
import com.example.mytime.weather.WeatherClient
import java.time.Instant
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AtmosphereRenderingTest {
    @Test fun mixedPrecipitationAndLocalMidnight() {
        val json = JSONObject("""{
            "timezone":"America/Toronto",
            "current":{"weather_code":71,"interval":900,"rain":0.25,"showers":0.25,
                "snowfall":0.7,"precipitation":1.5,"visibility":4500,"cloud_cover":90},
            "daily":{"sunrise":[1798030127],"sunset":[1798062284]},
            "hourly":{"time":[1798088400,1798092000,1798095600],"temperature_2m":[0,-2,-3],"weather_code":[71,71,71]}
        }""")
        val forecast = WeatherClient.parse(json, Instant.ofEpochSecond(1798088350))
        assertEquals(listOf("00:00", "01:00"), forecast.hourlyForecast.take(2).map { it.time })
        assertEquals(listOf("01:00", "02:00"), forecast.hourlyForecast.upcoming(1798088400).map { it.time })
        val restored = WeatherClient.parse(json, Instant.ofEpochSecond(1798088400))
        assertEquals(forecast.hourlyForecast.upcoming(1798088400), restored.hourlyForecast)
        assertEquals(1798062284L, forecast.scene.days.single().sunset)
        assertEquals(2f, forecast.scene.rainMmHour)
        assertEquals(4f, forecast.scene.snowWaterMmHour)
        assertEquals(4.5f, forecast.scene.visibilityKm)
        assertEquals(0.9f, forecast.scene.cloudFraction)
    }

    @Test fun weatherSwitchesKeepProducingFrames() {
        val device = InstrumentationRegistry.getInstrumentation().uiAutomation
        device.executeShellCommand("am start -W -n com.example.mytime/.MainActivity")
            .use { ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val weather = mutableStateOf(ParticleWeather.SUNNY)
            val night = mutableStateOf(false)
            scenario.onActivity { activity ->
                activity.setContent {
                    SeamlessParticleLayer(ClockState(particleWeather = weather.value, isParticleWeatherAuto = night.value))
                }
            }
            fun sample(): IntArray? {
                var pixels: IntArray? = null
                scenario.onActivity { activity ->
                    val view = texture(activity.window.decorView)
                    val bitmap = view?.getBitmap(96, 54) ?: return@onActivity
                    val data = IntArray(bitmap.width * bitmap.height)
                    bitmap.getPixels(data, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                    bitmap.recycle()
                    if (data.all { it ushr 24 == 255 } && data.any { it != data[0] }) pixels = data
                }
                return pixels
            }
            for ((index, type) in (ParticleWeather.values().toList() + ParticleWeather.SUNNY).withIndex()) {
                scenario.onActivity {
                    night.value = index == ParticleWeather.values().size
                    weather.value = type
                }
                SystemClock.sleep(450)
                if (InstrumentationRegistry.getArguments().getString("captureWeather") == "true") {
                    var frame: Bitmap? = null
                    scenario.onActivity { frame = texture(it.window.decorView)?.bitmap }
                    val image = checkNotNull(frame)
                    val context = InstrumentationRegistry.getInstrumentation().targetContext
                    context.cacheDir.resolve("sky-$index.png").outputStream().use {
                        image.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                    image.recycle()
                }
                val first = sample()
                SystemClock.sleep(400)
                val second = sample()
                assertTrue("No animated sky for $type", first != null && second != null && !first.contentEquals(second))
            }
        }
    }

    private fun texture(view: View): TextureView? {
        if (view is TextureView) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            texture(view.getChildAt(i))?.let { return it }
        }
        return null
    }
}
