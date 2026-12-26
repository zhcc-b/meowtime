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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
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

    // Render directly at the selected sky resolution. The window compositor scales this
    // layer alongside the clock, avoiding a second GL pass and full-screen EGL buffers.
    val resolution = when {
        // Combined shaders have a higher per-pixel cost. Keep the foreground at native size.
        conditions.snow > 0f && conditions.rain > 0f -> 672f
        conditions.rain > 0f && conditions.fog > 0.65f -> 832f
        conditions.snow > 0f -> 800f
        conditions.rain > 0f -> 960f
        else -> 480f
    }
    AndroidView(
        modifier = Modifier.fillMaxSize().layout { measurable, bounds ->
            val width = bounds.maxWidth
            val height = bounds.maxHeight
            val scale = minOf(1f, resolution / maxOf(width, height))
            val child = measurable.measure(Constraints.fixed(
                (width * scale).roundToInt().coerceAtLeast(1),
                (height * scale).roundToInt().coerceAtLeast(1)
            ))
            layout(width, height) {
                child.placeWithLayer(0, 0) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = width.toFloat() / child.width
                    scaleY = height.toFloat() / child.height
                }
            }
        },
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
