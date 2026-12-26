package com.example.mytime.ui.theme

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.Surface
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import androidx.core.graphics.withMatrix
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import com.example.mytime.ui.ClockState
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

internal val LocalGlassWeather = staticCompositionLocalOf<GlassWeather?> { null }

// One screen owner. The existing weather frame callback drives only the mounted surfaces.
internal class GlassWeather {
    val layers = mutableListOf<GlassLayer>()
    var tiltX = 0f
    var tiltY = 0f
    var temperature = 0f
    private var last = -1L
    private var revision by mutableIntStateOf(0)

    fun paint(canvas: Canvas) {
        if (revision == 0) return
        for (i in layers.indices) layers[i].paint(canvas)
    }

    fun frame(time: Long, sky: SkyConditions, elevation: Float, sunX: Float) {
        val dt = if (last < 0) 0.033f else (time - last).coerceIn(0, 83) * 0.001f
        last = time
        val brightness = sky.sunlight * ((elevation + 0.02f) / 0.14f).coerceIn(0f, 1f)
        val light = brightness > 0.01f
        val strength = sky.windAt(time / 1000f)
        val glintX = if (light) 0.5f + sunX + tiltX * 0.31f +
            0.055f * sin((time % 24000) * (6.283185f / 24000f)) else 0f
        val glintY = (1f - elevation) * 0.52f + tiltY * 0.35f
        var dirty = false
        for (i in layers.indices) {
            val layer = layers[i]
            val moving = layer.motion.advance(dt, sky, temperature, tiltX, tiltY, strength)
            // Avoid re-recording every card for sub-pixel motion of a broad reflection.
            val changed = layer.light != light || (light && (
                abs(layer.lightX - glintX) > 0.0015f || abs(layer.lightY - glintY) > 0.0015f ||
                    layer.brightness != brightness
                ))
            if (moving || layer.wasMoving || changed) {
                layer.wasMoving = moving
                layer.visible = moving || light
                layer.light = light
                layer.brightness = brightness
                layer.lightX = glintX
                layer.lightY = glintY
                dirty = true
            }
        }
        if (dirty) revision++
    }
}

// Record all surface effects in one layer outside the clock's full-screen alpha group.
// No extra offscreen texture and no touch target.
@Composable
internal fun GlassWeatherOverlay(glass: GlassWeather) {
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        glass.paint(drawContext.canvas.nativeCanvas)
    }
}

@Composable
internal fun rememberGlassWeather(state: ClockState): GlassWeather {
    val owner = remember { GlassWeather() }
    val view = LocalView.current
    SideEffect {
        val x = (state.parallaxOffset.x / 28f).coerceIn(-1f, 1f)
        val y = (state.parallaxOffset.y / 28f).coerceIn(-1f, 1f)
        val rotation = view.display?.rotation
        owner.tiltX = when (rotation) {
            Surface.ROTATION_90 -> -y
            Surface.ROTATION_180 -> -x
            Surface.ROTATION_270 -> y
            else -> x
        }
        owner.tiltY = when (rotation) {
            Surface.ROTATION_90 -> x
            Surface.ROTATION_180 -> -y
            Surface.ROTATION_270 -> -x
            else -> y
        }
        owner.temperature = state.temperatureCelsius?.toFloat() ?: 0f
    }
    return owner
}

@Composable
internal fun rememberGlassLayer(clock: Boolean, compact: Boolean = false): GlassLayer? {
    val owner = LocalGlassWeather.current ?: return null
    val density = LocalDensity.current
    val layer = remember(owner, density, clock, compact) { GlassLayer(GlassMotion(clock, compact), density.density) }
    DisposableEffect(owner, layer) {
        owner.layers.add(layer)
        onDispose { owner.layers.remove(layer) }
    }
    return layer
}

@Composable
internal fun Modifier.cardWeather(shape: Shape): Modifier {
    val layer = rememberGlassLayer(false) ?: return this
    val density = LocalDensity.current
    return onSizeChanged { size ->
        val bounds = androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat())
        val outline = shape.createOutline(bounds, LayoutDirection.Ltr, density)
        layer.resize(bounds.width, bounds.height, (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f)
    }.onGloballyPositioned { layer.coordinates = it }
}

// Small, reusable specular sprite. No per-bead gradients or offscreen buffers per frame.
private val water by lazy {
    val bitmap = createBitmap(48, 48)
    val canvas = Canvas(bitmap)
    val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    brush.shader = LinearGradient(24f, 2f, 24f, 44f,
        intArrayOf(0x88203547.toInt(), 0x10102338, 0x38B3E9FF, 0xB6E9FAFF.toInt()),
        floatArrayOf(0f, 0.45f, 0.77f, 1f), Shader.TileMode.CLAMP)
    canvas.drawCircle(24f, 24f, 22f, brush)
    brush.shader = null
    brush.color = 0xF2FFFFFF.toInt()
    canvas.drawOval(11f, 8f, 22f, 15f, brush)
    brush.color = 0x95FFFFFF.toInt()
    canvas.drawCircle(27f, 10f, 2.2f, brush)
    bitmap
}

internal class GlassLayer(val motion: GlassMotion, private val density: Float) {
    var coordinates: LayoutCoordinates? = null
    private val corners = FloatArray(8)
    private val projected = FloatArray(8)
    private val projection = Matrix()
    var wasMoving = false
    var visible = false
    var brightness = 0f
    var light = false
    var lightX = 0f
    var lightY = 0f
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rect = RectF()
    private val cap = Path()
    private val transform = Matrix()
    private val sparkle = RadialGradient(0f, 0f, 1f, intArrayOf(
        0xFFFFF7D9.toInt(), 0x99FFE6AA.toInt(), 0x00FFDB92
    ), floatArrayOf(0f, 0.36f, 1f), Shader.TileMode.CLAMP)

    fun resize(w: Float, h: Float, radius: Float) {
        corners[2] = w
        corners[4] = w
        corners[5] = h
        corners[7] = h
        motion.width = w / density
        motion.height = h / density
        motion.corner = min(radius / density, min(motion.width * 0.45f, motion.height * 0.45f))
    }

    fun paint(canvas: Canvas) {
        if (!visible) return
        val layout = coordinates ?: return
        if (!layout.isAttached) return
        val width = motion.width
        val height = motion.height
        val corner = motion.corner
        if (width <= 0f || height <= 0f) return
        // Reproject all four corners, including live perspective tilt and burn-in shifts.
        for (i in 0 until 8 step 2) {
            val point = layout.localToRoot(Offset(corners[i], corners[i + 1]))
            projected[i] = point.x
            projected[i + 1] = point.y
        }
        if (!projection.setPolyToPoly(corners, 0, projected, 0, 4)) return
        projection.preScale(density, density)
        canvas.withMatrix(projection) { drawSurface(this, width, height, corner) }
    }

    private fun drawSurface(canvas: Canvas, width: Float, height: Float, corner: Float) {
        if (light) {
            val radius = width * 0.51f
            transform.setScale(radius, radius)
            transform.postTranslate(width * lightX, height * lightY)
            sparkle.setLocalMatrix(transform)
            brush.shader = sparkle
            brush.style = Paint.Style.STROKE
            val inset = 0.85f
            rect.set(inset, inset, width - inset, height - inset)
            repeat(2) { pass ->
                brush.alpha = (brightness * if (pass == 0) 52 else 246).toInt()
                brush.strokeWidth = if (pass == 0) 4.4f else 1.35f
                canvas.drawRoundRect(rect, corner, corner, brush)
            }
            brush.shader = null
            brush.style = Paint.Style.FILL
        }
        val bank = motion.bank
        if (motion.clock && bank.any { it > 0.05f }) {
            cap.rewind()
            val span = width - 2f * corner
            cap.moveTo(corner - 4f, 0.55f)
            for (i in bank.indices) {
                val x = corner + span * i / bank.lastIndex
                val next = min(bank.lastIndex, i + 1)
                cap.quadTo(x, -bank[i], x + span * (next - i) / (2 * bank.lastIndex), -(bank[i] + bank[next]) * 0.5f)
            }
            cap.lineTo(width - corner + 4f, 0.55f)
            cap.close()
            brush.color = 0xC198CDE9.toInt()
            canvas.withTranslation(y = 0.9f) { drawPath(cap, brush) }
            brush.color = 0xF5F4FCFF.toInt()
            canvas.drawPath(cap, brush)
        }
        brush.strokeCap = Paint.Cap.ROUND
        for (f in motion.flights) {
            if (f.life <= 0f) continue
            brush.color = if (f.snow) 0xF5F6FCFF.toInt() else 0xB6E3F4FF.toInt()
            if (!f.incoming) brush.alpha = (brush.alpha * min(1f, f.life * 6f)).toInt()
            if (f.incoming && !f.snow) {
                brush.strokeWidth = 0.74f
                canvas.drawLine(f.x, f.y, f.x - f.vx * 0.024f, f.y - f.vy * 0.024f, brush)
            } else canvas.drawCircle(f.x, f.y, if (f.snow) 1.13f else 0.73f, brush)
        }
        for (b in motion.beads) {
            val r = b.radius
            if (r <= 0f) continue
            val dx = corner - min(b.x, width - b.x)
            val dy = corner - min(b.y, height - b.y)
            if (dx > 0f && dy > 0f && dx * dx + dy * dy > corner * corner) continue
            val opacity = b.opacity
            val tail = min(b.velocity * 0.14f, 9f) * opacity
            if (tail > 1f) {
                brush.color = 0x37D3F3FF
                brush.alpha = (55 * opacity).toInt()
                brush.strokeWidth = r * 0.76f
                canvas.drawLine(b.x - motion.lean * tail, maxOf(0f, b.y - tail), b.x, b.y, brush)
            }
            val ry = r + min(tail * 0.28f, r)
            rect.set(b.x - r, b.y - ry, b.x + r, b.y + ry)
            brush.alpha = ((if (motion.clock) 225 else 160) * opacity).toInt()
            canvas.drawBitmap(water, null, rect, brush)
        }
    }
}
