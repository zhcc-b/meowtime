package com.example.mytime.ui

import androidx.compose.runtime.withFrameNanos

// One time grid for Choreographer and Compose. Late frames skip missed slots.
internal class AnimationCadence {
    private var lastSlot = Long.MIN_VALUE

    fun shouldDraw(frameNs: Long): Boolean {
        val slot = frameNs / 33_333_333L
        if (slot <= lastSlot) return false
        lastSlot = slot
        return true
    }
}

internal suspend fun animateAt30Fps(draw: (elapsedMs: Long) -> Unit) {
    val cadence = AnimationCadence()
    val start = withFrameNanos { it }
    while (true) {
        withFrameNanos { now ->
            if (cadence.shouldDraw(now)) draw((now - start) / 1_000_000L)
        }
    }
}
