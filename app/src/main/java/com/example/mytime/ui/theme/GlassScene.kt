package com.example.mytime.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

internal val GlassAccent = Color(0xFFB6DCD0)
// Cache the fine glass texture as one small GPU tile instead of issuing one primitive per grain.
private val GlassGrain: ImageBitmap by lazy {
    val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x0EFFFFFF }
    val random = Random(41)
    repeat(17) { canvas.drawCircle(random.nextFloat() * 128, random.nextFloat() * 128, 0.65f, paint) }
    bitmap.asImageBitmap()
}

private data class GlassBackdrop(val clear: ImageBitmap, val frosted: ImageBitmap, val viewport: IntSize)
internal val LocalDockBackdrop = staticCompositionLocalOf<io.github.itshedimisawi.vitro.GlassBackdrop> {
    error("Dock requires GlassScene")
}
private val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/** Two small immutable images, recreated only when the viewport or night palette changes. */
@Composable
internal fun GlassScene(night: Boolean, content: @Composable BoxScope.() -> Unit) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewport = with(density) { IntSize(maxWidth.roundToPx(), maxHeight.roundToPx()) }
        val backdrop = remember(viewport, night) { createBackdrop(viewport, night) }
        val dockSource = io.github.itshedimisawi.vitro.rememberGlassBackdrop()
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalDockBackdrop provides dockSource) {
            content()
        }
    }
}

/** Sample the cached, blurred scene at the panel's screen position. Never capture UI frames. */
@Composable
internal fun Modifier.frostedGlass(
    shape: Shape,
    whiteAlpha: Float = 0.12f,
    shadeAlpha: Float = 0.14f,
    selected: Boolean = false
): Modifier {
    val backdrop = LocalGlassBackdrop.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    return this
        .onGloballyPositioned { coordinates ->
            val next = coordinates.positionInRoot()
            if (origin != next) origin = next
        }
        .clip(shape)
        .drawWithCache {
            val grainBrush = ShaderBrush(ImageShader(GlassGrain, TileMode.Repeated, TileMode.Repeated))
            val wash = Brush.linearGradient(listOf(
                Color.White.copy(alpha = whiteAlpha),
                Color(0xFFCFDFDD).copy(alpha = whiteAlpha * 0.60f),
                Color.White.copy(alpha = whiteAlpha * 0.34f)
            ))
            onDrawBehind {
                backdrop?.let {
                    translate(-origin.x, -origin.y) {
                        drawImage(it.frosted, dstSize = it.viewport, alpha = 0.22f, filterQuality = FilterQuality.Medium)
                    }
                }
                drawRect(Color(0xFF0B1822).copy(alpha = shadeAlpha))
                drawRect(wash)
                if (selected) drawRect(GlassAccent.copy(alpha = 0.16f))
                drawRect(grainBrush)
            }
        }
        .border(1.dp, Brush.linearGradient(listOf(
            Color.White.copy(alpha = if (selected) 0.53f else 0.32f),
            GlassAccent.copy(alpha = 0.14f),
            Color.White.copy(alpha = 0.09f)
        )), shape)
}

private fun createBackdrop(viewport: IntSize, night: Boolean): GlassBackdrop {
    val longest = max(viewport.width, viewport.height).coerceAtLeast(1)
    val width = (viewport.width * 640f / longest).roundToInt().coerceAtLeast(1)
    val height = (viewport.height * 640f / longest).roundToInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(if (night) 0xFF080F19.toInt() else 0xFF101D29.toInt())
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun glow(x: Float, y: Float, radius: Float, color: Int) {
        val alpha = if (night) 0.42f else 0.76f
        val tinted = (color and 0x00FFFFFF) or ((255 * alpha).toInt() shl 24)
        paint.shader = RadialGradient(width * x, height * y, longestScene(width, height) * radius,
            intArrayOf(tinted, color and 0x00FFFFFF), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
    // Broad, quiet light fields leave the middle of the scene available for the time.
    glow(0.06f, 0.12f, 0.48f, 0xFF527D80.toInt())
    glow(0.92f, 0.08f, 0.34f, 0xFF768F8D.toInt())
    glow(0.79f, 1.08f, 0.43f, 0xFF8C775C.toInt())
    glow(0.30f, 0.94f, 0.30f, 0xFF274854.toInt())
    paint.shader = null
    // Soft translucent discs provide the depth cues seen through the frosted panels.
    paint.color = if (night) 0x183F716F else 0x385E9390
    canvas.drawCircle(width * 0.03f, height * 0.15f, minOf(width, height) * 0.39f, paint)
    paint.color = if (night) 0x147D7867 else 0x308F8972
    canvas.drawCircle(width * 0.95f, height * 0.90f, minOf(width, height) * 0.30f, paint)
    val small = Bitmap.createScaledBitmap(bitmap, max(1, width / 4), max(1, height / 4), true)
    val frosted = blurSmallBitmap(small)
    if (small !== bitmap) small.recycle()
    return GlassBackdrop(bitmap.asImageBitmap(), frosted.asImageBitmap(), viewport)
}

private fun longestScene(width: Int, height: Int) = max(width, height).toFloat()

/** Three separable box passes approximate a Gaussian blur on at most 160 x 160 pixels. */
private fun blurSmallBitmap(bitmap: Bitmap): Bitmap {
    val width = bitmap.width
    val height = bitmap.height
    var source = IntArray(width * height)
    var target = IntArray(source.size)
    bitmap.getPixels(source, 0, width, 0, 0, width, height)
    val radius = 3
    val count = radius * 2 + 1
    repeat(3) {
        for (horizontal in listOf(true, false)) {
            for (y in 0 until height) for (x in 0 until width) {
                var red = 0; var green = 0; var blue = 0
                for (offset in -radius..radius) {
                    val sx = if (horizontal) (x + offset).coerceIn(0, width - 1) else x
                    val sy = if (horizontal) y else (y + offset).coerceIn(0, height - 1)
                    val pixel = source[sy * width + sx]
                    red += pixel shr 16 and 255; green += pixel shr 8 and 255; blue += pixel and 255
                }
                target[y * width + x] = (0xFF shl 24) or ((red / count) shl 16) or ((green / count) shl 8) or (blue / count)
            }
            val swap = source; source = target; target = swap
        }
    }
    return Bitmap.createBitmap(source, width, height, Bitmap.Config.ARGB_8888)
}
