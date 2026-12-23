package com.example.mytime.ui.theme

import android.util.Log
import android.view.TextureView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.animateAt30Fps
import com.example.mytime.weather.WeatherScene
import kotlinx.coroutines.CancellationException

@Composable
internal fun SeamlessParticleLayer(
    weather: ParticleWeather, nightMode: Boolean, hour: Float, manual: Boolean, live: WeatherScene? = null,
    glass: GlassWeather? = null
) {
    val conditions = remember(weather, live, manual) { weather.skyConditions(if (manual) null else live) }
    val position = remember(hour, nightMode, manual, live) {
        sunPosition(hour, nightMode, manual, live)
    }
    var texture by remember { mutableStateOf<TextureView?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sky by rememberUpdatedState(conditions)
    val sun by rememberUpdatedState(position)

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            TextureView(context).apply {
                isOpaque = true
                importantForAccessibility = TextureView.IMPORTANT_FOR_ACCESSIBILITY_NO
                texture = this
            }
        }
    )
    LaunchedEffect(texture, lifecycle, glass) {
        val view = texture ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var renderer: GlWeatherRenderer? = null
            try {
                val source = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    view.context.assets.open("atmosphere/sky.frag").bufferedReader().use { it.readText() }
                }
                animateAt30Fps { millis ->
                    val target = view.surfaceTexture
                    if (target == null || !view.isShown || !view.isAttachedToWindow) {
                        renderer?.close()
                        renderer = null
                        return@animateAt30Fps
                    }
                    if (renderer?.target !== target) {
                        renderer?.close()
                        renderer = GlWeatherRenderer(target, source)
                    }
                    renderer?.draw(view.width, view.height, millis / 1000f, sky, sun)
                    glass?.frame(millis, sky, sun.elevation, sun.x)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("MeowWeatherSurface", "Atmosphere rendering stopped", failure)
            } finally {
                renderer?.close()
            }
        }
    }
}
