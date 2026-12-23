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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.animateAt30Fps
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.CancellationException

@Composable
internal fun SeamlessParticleLayer(
    weather: ParticleWeather, nightMode: Boolean, hour: Float, manual: Boolean
) {
    val conditions = remember(weather) { weather.skyConditions() }
    val elevation = remember(hour, nightMode, manual) { skyElevation(hour, nightMode, manual) }
    val particles = remember(weather) { List(weather.particleCount) { WeatherParticle(weather) } }
    var texture by remember { mutableStateOf<TextureView?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sky by rememberUpdatedState(conditions)
    val night by rememberUpdatedState(nightMode)
    val currentParticles by rememberUpdatedState(particles)
    val currentWeather by rememberUpdatedState(weather)
    val altitude by rememberUpdatedState(elevation)

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            TextureView(context).apply {
                isOpaque = false
                importantForAccessibility = TextureView.IMPORTANT_FOR_ACCESSIBILITY_NO
                texture = this
            }
        }
    )
    LaunchedEffect(texture, lifecycle) {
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
                    renderer?.draw(view.width, view.height, millis / 1000f, sky, altitude, night) { size, sink ->
                        emitWeatherParticles(size, currentWeather, millis / 1000f, currentParticles, sink)
                    }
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

private data class WeatherParticle(
    val startX: Float,
    val startY: Float,
    val speed: Float,
    val size: Float,
    val alpha: Float,
    val length: Float,
    val swayAmplitude: Float,
    val swayFrequency: Float,
    val phase: Float
)

private fun WeatherParticle(weather: ParticleWeather): WeatherParticle {
    return when (weather) {
        ParticleWeather.SUNNY -> WeatherParticle(
            startX = Random.nextFloat(),
            startY = Random.nextFloat(),
            speed = 0.015f + Random.nextFloat() * 0.025f,
            size = 0.8f + Random.nextFloat() * 1.6f,
            alpha = 0.04f + Random.nextFloat() * 0.08f,
            length = 0f,
            swayAmplitude = 0.01f + Random.nextFloat() * 0.02f,
            swayFrequency = 0.6f + Random.nextFloat() * 1.1f,
            phase = Random.nextFloat() * 6.28f
        )
        ParticleWeather.CLOUDY -> WeatherParticle(
            startX = Random.nextFloat(),
            startY = Random.nextFloat(),
            speed = 0.02f + Random.nextFloat() * 0.03f,
            size = 0.8f + Random.nextFloat() * 1.2f,
            alpha = 0.03f + Random.nextFloat() * 0.07f,
            length = 10f + Random.nextFloat() * 8f,
            swayAmplitude = 0.008f + Random.nextFloat() * 0.014f,
            swayFrequency = 0.6f + Random.nextFloat() * 1.0f,
            phase = Random.nextFloat() * 6.28f
        )
        ParticleWeather.FOG -> WeatherParticle(
            startX = Random.nextFloat(),
            startY = 0.45f + Random.nextFloat() * 0.45f,
            speed = 0.01f + Random.nextFloat() * 0.02f,
            size = 1.2f + Random.nextFloat() * 2.0f,
            alpha = 0.03f + Random.nextFloat() * 0.06f,
            length = 16f + Random.nextFloat() * 18f,
            swayAmplitude = 0.01f + Random.nextFloat() * 0.018f,
            swayFrequency = 0.5f + Random.nextFloat() * 0.8f,
            phase = Random.nextFloat() * 6.28f
        )
        ParticleWeather.RAIN -> WeatherParticle(
            startX = Random.nextFloat(),
            startY = Random.nextFloat(),
            // Vertical travel is normalized against the full pixel height.  Keep the
            // per-frame travel modest at 30fps so rain remains continuous on 2K screens.
            speed = 0.20f + Random.nextFloat() * 0.18f,
            size = 1.8f + Random.nextFloat() * 2.1f,
            alpha = 0.15f + Random.nextFloat() * 0.35f,
            length = 20f + Random.nextFloat() * 18f,
            swayAmplitude = 0.005f + Random.nextFloat() * 0.015f,
            swayFrequency = 1f + Random.nextFloat() * 1.2f,
            phase = Random.nextFloat() * 6.28f
        )
        ParticleWeather.DRIZZLE -> WeatherParticle(
            startX = Random.nextFloat(),
            startY = Random.nextFloat(),
            speed = 0.14f + Random.nextFloat() * 0.14f,
            size = 1.2f + Random.nextFloat() * 1.4f,
            alpha = 0.1f + Random.nextFloat() * 0.2f,
            length = 14f + Random.nextFloat() * 12f,
            swayAmplitude = 0.01f + Random.nextFloat() * 0.02f,
            swayFrequency = 1.2f + Random.nextFloat(),
            phase = Random.nextFloat() * 6.28f
        )
        ParticleWeather.SNOW -> WeatherParticle(
            startX = Random.nextFloat(),
            startY = Random.nextFloat(),
            speed = 0.012f + Random.nextFloat() * 0.028f,
            size = 2.4f + Random.nextFloat() * 4.4f,
            alpha = 0.18f + Random.nextFloat() * 0.45f,
            length = 0f,
            swayAmplitude = 0.016f + Random.nextFloat() * 0.038f,
            swayFrequency = 0.7f + Random.nextFloat() * 1.4f,
            phase = Random.nextFloat() * 6.28f
        )
        ParticleWeather.BLIZZARD -> WeatherParticle(
            startX = Random.nextFloat(),
            startY = Random.nextFloat(),
            speed = 0.05f + Random.nextFloat() * 0.07f,
            size = 2.0f + Random.nextFloat() * 3.6f,
            alpha = 0.16f + Random.nextFloat() * 0.32f,
            length = 0f,
            swayAmplitude = 0.05f + Random.nextFloat() * 0.06f,
            swayFrequency = 2.2f + Random.nextFloat() * 1.4f,
            phase = Random.nextFloat() * 6.28f
        )
        ParticleWeather.HAIL -> WeatherParticle(
            startX = Random.nextFloat(),
            startY = Random.nextFloat(),
            speed = 0.20f + Random.nextFloat() * 0.16f,
            size = 2.4f + Random.nextFloat() * 3.8f,
            alpha = 0.2f + Random.nextFloat() * 0.5f,
            length = 0f,
            swayAmplitude = 0.002f + Random.nextFloat() * 0.008f,
            swayFrequency = 0.5f + Random.nextFloat(),
            phase = Random.nextFloat() * 6.28f
        )
        ParticleWeather.WIND -> WeatherParticle(
            startX = Random.nextFloat(),
            startY = Random.nextFloat(),
            speed = 0.16f + Random.nextFloat() * 0.35f,
            size = 0.7f + Random.nextFloat() * 1.4f,
            alpha = 0.1f + Random.nextFloat() * 0.28f,
            length = 12f + Random.nextFloat() * 20f,
            swayAmplitude = 0.006f + Random.nextFloat() * 0.02f,
            swayFrequency = 0.8f + Random.nextFloat() * 1.3f,
            phase = Random.nextFloat() * 6.28f
        )
    }
}

private val ParticleWeather.particleCount: Int
    get() = when (this) {
        ParticleWeather.SUNNY -> 18
        ParticleWeather.CLOUDY -> 24
        ParticleWeather.FOG -> 30
        ParticleWeather.RAIN -> 88
        ParticleWeather.DRIZZLE -> 72
        ParticleWeather.SNOW -> 60
        ParticleWeather.BLIZZARD -> 88
        ParticleWeather.HAIL -> 76
        ParticleWeather.WIND -> 90
    }

private val ParticleWeather.accent: Color
    get() = when (this) {
        ParticleWeather.SUNNY -> Color(0xFFFFF7DA)
        ParticleWeather.CLOUDY -> Color(0xFFF0F6FF)
        ParticleWeather.FOG -> Color(0xFFF5F8FA)
        ParticleWeather.RAIN -> Color(0xFFC7E1FF)
        ParticleWeather.DRIZZLE -> Color(0xFFD7E8FF)
        ParticleWeather.SNOW -> Color(0xFFF8FBFF)
        ParticleWeather.BLIZZARD -> Color(0xFFF6FBFF)
        ParticleWeather.HAIL -> Color(0xFFE9F6FF)
        ParticleWeather.WIND -> Color(0xFFF7F7F2)
    }

private fun emitWeatherParticles(
    size: Size,
    weather: ParticleWeather,
    seconds: Float,
    particles: List<WeatherParticle>,
    sink: (Offset, Offset, Float, Color) -> Unit
) {
    fun drawCircle(color: Color, radius: Float, center: Offset) = sink(center, center, radius, color)
    fun drawLine(color: Color, start: Offset, end: Offset, strokeWidth: Float) =
        sink(start, end, strokeWidth / 2f, color)
    val color = weather.accent
    particles.forEach { p ->
        when (weather) {
            ParticleWeather.SUNNY -> {
                val y = (p.startY + seconds * p.speed).wrap(1f) * size.height
                val x = (p.startX * size.width + sin(seconds * p.swayFrequency + p.phase) * p.swayAmplitude * size.width).wrap(size.width)
                drawCircle(
                    color = color.copy(alpha = p.alpha),
                    radius = p.size,
                    center = Offset(x, y)
                )
            }

            ParticleWeather.CLOUDY, ParticleWeather.FOG -> {
                val xProgress = (p.startX + seconds * p.speed).wrap(1f)
                val x = xProgress * size.width
                val y = p.startY * size.height + sin(seconds * p.swayFrequency + p.phase) * p.swayAmplitude * size.height
                drawLine(
                    color = color.copy(alpha = p.alpha),
                    start = Offset(x, y),
                    end = Offset(x + p.length, y + p.length * 0.04f),
                    strokeWidth = p.size
                )
            }

            ParticleWeather.WIND -> {
                val xProgress = (p.startX + seconds * p.speed).wrap(1f)
                val y = p.startY * size.height + sin(seconds * p.swayFrequency + p.phase) * p.swayAmplitude * size.height
                val x = xProgress * size.width
                val edgeAlpha = when {
                    xProgress < 0.08f -> xProgress / 0.08f
                    xProgress > 0.92f -> (1f - xProgress) / 0.08f
                    else -> 1f
                }
                drawLine(
                    color = color.copy(alpha = p.alpha * edgeAlpha),
                    start = Offset(x, y),
                    end = Offset(x + p.length * 1.8f, y + p.length * 0.1f),
                    strokeWidth = p.size
                )
            }

            ParticleWeather.RAIN, ParticleWeather.DRIZZLE -> {
                val yProgress = (p.startY + (seconds * p.speed)).wrap(1f)
                val sway = sin(seconds * p.swayFrequency + p.phase) * p.swayAmplitude * size.width
                val xBase = (p.startX * size.width + sway).wrap(size.width)
                val y = yProgress * size.height
                val edgeAlpha = when {
                    yProgress < 0.08f -> yProgress / 0.08f
                    yProgress > 0.92f -> (1f - yProgress) / 0.08f
                    else -> 1f
                }
                drawLine(
                    color = color.copy(alpha = p.alpha * edgeAlpha),
                    start = Offset(xBase, y),
                    end = Offset(xBase - p.length * 0.35f, y + p.length),
                    strokeWidth = p.size
                )
            }

            ParticleWeather.SNOW, ParticleWeather.BLIZZARD -> {
                val yProgress = (p.startY + (seconds * p.speed)).wrap(1f)
                val sway = sin(seconds * p.swayFrequency + p.phase) * p.swayAmplitude * size.width
                val x = (p.startX * size.width + sway).wrap(size.width)
                val y = yProgress * size.height
                val edgeAlpha = when {
                    yProgress < 0.1f -> yProgress / 0.1f
                    yProgress > 0.9f -> (1f - yProgress) / 0.1f
                    else -> 1f
                }
                emitSnowflake(
                    sink = sink,
                    center = Offset(x, y),
                    radius = p.size,
                    color = color.copy(alpha = p.alpha * edgeAlpha),
                    stroke = (p.size * 0.28f).coerceAtLeast(0.8f)
                )
            }

            ParticleWeather.HAIL -> {
                val yProgress = (p.startY + (seconds * p.speed)).wrap(1f)
                val x = p.startX * size.width
                val y = yProgress * size.height
                val edgeAlpha = when {
                    yProgress < 0.08f -> yProgress / 0.08f
                    yProgress > 0.92f -> (1f - yProgress) / 0.08f
                    else -> 1f
                }
                drawCircle(
                    color = color.copy(alpha = p.alpha * edgeAlpha),
                    radius = p.size,
                    center = Offset(x, y)
                )
                drawCircle(
                    color = Color.White.copy(alpha = p.alpha * 0.2f * edgeAlpha),
                    radius = p.size * 0.5f,
                    center = Offset(x, y)
                )
            }
        }
    }
}

private fun Float.wrap(max: Float): Float {
    if (max <= 0f) return this
    var v = this % max
    if (v < 0f) v += max
    return v
}

private fun emitSnowflake(
    sink: (Offset, Offset, Float, Color) -> Unit,
    center: Offset,
    radius: Float,
    color: Color,
    stroke: Float
) {
    fun drawLine(color: Color, start: Offset, end: Offset, strokeWidth: Float) =
        sink(start, end, strokeWidth / 2f, color)
    val r = radius.coerceAtLeast(1.2f)
    val arm = r * 1.25f
    val branch = arm * 0.32f

    // 3 axes = 6-point snowflake
    repeat(3) { i ->
        val angle = i * (Math.PI / 3.0)
        val dx = cos(angle).toFloat()
        val dy = sin(angle).toFloat()
        val start = Offset(center.x - dx * arm, center.y - dy * arm)
        val end = Offset(center.x + dx * arm, center.y + dy * arm)
        drawLine(color = color, start = start, end = end, strokeWidth = stroke)

        val px = center.x + dx * arm * 0.58f
        val py = center.y + dy * arm * 0.58f
        val nx = -dy
        val ny = dx
        drawLine(
            color = color,
            start = Offset(px, py),
            end = Offset(px + nx * branch, py + ny * branch),
            strokeWidth = stroke * 0.85f
        )
        drawLine(
            color = color,
            start = Offset(px, py),
            end = Offset(px - nx * branch, py - ny * branch),
            strokeWidth = stroke * 0.85f
        )
    }
}
