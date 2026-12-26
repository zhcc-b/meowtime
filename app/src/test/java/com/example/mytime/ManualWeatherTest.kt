package com.example.mytime

import com.example.mytime.ui.ClockState
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.ThemePreset
import org.junit.Assert.assertEquals
import com.example.mytime.ui.theme.sunPosition
import org.junit.Assert.assertTrue
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test

class ManualWeatherTest {
    @Test fun themeDoesNotChangeTheSky() {
        ParticleWeather.entries.forEach { weather ->
            val state = ClockState(isParticleWeatherAuto = false, particleWeather = weather)
            assertTrue(state.sunPosition().elevation > 0f)
            assertEquals(state.copy(activeThemePreset = ThemePreset.NIGHT).sunPosition(),
                state.copy(activeThemePreset = ThemePreset.FOCUS).sunPosition())
        }
    }

    @Test fun manualSunCanBePreviewedWithoutLocation() {
        val manual = ClockState(activeThemePreset = ThemePreset.NIGHT,
            isParticleWeatherAuto = false, particleWeather = ParticleWeather.SUNNY)
        assertTrue(manual.sunPosition().elevation > 0f)
        val auto = manual.copy(isParticleWeatherAuto = true)
        val zone = ZoneId.systemDefault()
        val date = LocalDate.of(2026, 12, 23)
        assertTrue(auto.sunPosition(date.atTime(12, 0).atZone(zone).toInstant()).elevation > 0f)
        assertTrue(auto.sunPosition(date.atTime(23, 0).atZone(zone).toInstant()).elevation < 0f)
    }
}
