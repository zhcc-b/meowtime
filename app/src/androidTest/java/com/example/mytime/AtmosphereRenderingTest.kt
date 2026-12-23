package com.example.mytime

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
import com.example.mytime.ui.theme.SeamlessParticleLayer
import org.junit.Assert.assertTrue
import org.junit.Test

class AtmosphereRenderingTest {
    @Test fun weatherSwitchesKeepProducingFrames() {
        val device = InstrumentationRegistry.getInstrumentation().uiAutomation
        device.executeShellCommand("am start -W -n com.example.mytime/.MainActivity")
            .use { ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val weather = mutableStateOf(ParticleWeather.SUNNY)
            val night = mutableStateOf(false)
            scenario.onActivity { activity ->
                activity.setContent {
                    SeamlessParticleLayer(weather.value, night.value, if (night.value) 23f else 12f, !night.value)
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
