package com.example.mytime

import com.example.mytime.ui.AnimationCadence
import org.junit.Assert.*
import org.junit.Test

class AnimationCadenceTest {
    @Test fun thirtySlotsPerSecondOnCommonDisplays() {
        for (hz in listOf(60, 90, 120)) {
            val cadence = AnimationCadence()
            assertEquals(300, (0 until hz * 10).count { cadence.shouldDraw(it * 1_000_000_000L / hz) })
        }
    }

    @Test fun stalledRendererSkipsMissedSlotsAndRejoinsOthers() {
        val first = AnimationCadence()
        val second = AnimationCadence()
        assertTrue(first.shouldDraw(0))
        assertTrue(first.shouldDraw(501_000_000))
        assertTrue(second.shouldDraw(501_000_000))
        assertFalse(first.shouldDraw(517_000_000))
        assertFalse(second.shouldDraw(517_000_000))
        assertTrue(first.shouldDraw(534_000_000))
    }
}
