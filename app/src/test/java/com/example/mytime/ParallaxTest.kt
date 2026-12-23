package com.example.mytime

import com.example.mytime.system.shortestRoll
import com.example.mytime.ui.theme.clockShift
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ParallaxTest {
    @Test fun crossingTheRollBoundaryMovesTwoDegrees() {
        val angle = Math.toRadians(179.0).toFloat()
        val step = Math.toRadians(2.0).toFloat()
        assertEquals(step, shortestRoll(-angle, angle), 0.00001f)
        assertEquals(-step, shortestRoll(angle, -angle), 0.00001f)
    }

    @Test fun combinedShiftStaysInsideGap() {
        for (tilt in -300..300) {
            for (burn in -10..10) {
                assertTrue(abs(clockShift(tilt.toFloat(), burn.toFloat(), 12f)) < 12f)
            }
        }
        assertEquals(9f, clockShift(5f, 3f, 36f), 0.0001f)
    }
}
