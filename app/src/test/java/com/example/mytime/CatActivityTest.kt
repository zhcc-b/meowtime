package com.example.mytime

import com.example.mytime.ui.ThemePreset
import com.example.mytime.ui.resolveActive
import com.example.mytime.ui.theme.CatActivity
import com.example.mytime.ui.theme.CatPersonality
import com.example.mytime.ui.theme.activities
import com.example.mytime.ui.theme.shouldRun
import org.junit.Assert.*
import org.junit.Test

class CatActivityTest {
    @Test fun autoSwitchesAtTheExistingBoundaries() {
        val hours = listOf(6, 7, 11, 12, 18, 19, 22, 23)
        assertEquals(listOf("NIGHT", "FOCUS", "FOCUS", "PLAYFUL", "PLAYFUL", "SERENE", "SERENE", "NIGHT"),
            hours.map { ThemePreset.AUTO.resolveActive(it).name })
        assertEquals(ThemePreset.PLAYFUL, ThemePreset.PLAYFUL.resolveActive(23))
    }

    @Test fun onlyPlayfulRunsAndOffersAllActions() {
        for (personality in CatPersonality.entries) {
            val playful = personality == CatPersonality.ENERGETIC
            assertEquals(playful, personality.shouldRun(.5f))
            assertFalse(personality.shouldRun(.1f))
            assertEquals(playful, CatActivity.JUMP in personality.activities())
            assertTrue(CatActivity.SIT in personality.activities())
        }
        assertEquals(CatActivity.entries, CatPersonality.ENERGETIC.activities())
    }
}
