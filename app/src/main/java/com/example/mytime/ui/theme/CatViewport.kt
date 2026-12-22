package com.example.mytime.ui.theme

import kotlin.math.ceil

internal data class CatViewport(val width: Int, val height: Int)

// The bobcat extends ~1.4 model units from its pivot and stands 1.87 units tall.
// Allow room for animated limbs, turning and bobbing, plus the 2% ground margin.
// Keep the buffer size constant while walking to avoid reallocating the swap chain.
internal fun catViewport(width: Int, height: Int): CatViewport {
    val scale = if (height > width) 0.82 else 0.5
    val pixelsPerModelUnit = width * scale / 6.4
    return CatViewport(
        ceil(3.8 * pixelsPerModelUnit).toInt().coerceIn(1, width.coerceAtLeast(1)),
        ceil(2.8 * pixelsPerModelUnit + height * 0.02).toInt().coerceIn(1, height.coerceAtLeast(1))
    )
}
