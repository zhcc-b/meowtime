package com.example.mytime

import com.example.mytime.ui.ClockState
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.ThemePreset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualWeatherTest {
    @Test fun everyManualWeatherKeepsItsFullBackdropInNightTheme() {
        ParticleWeather.entries.forEach { weather ->
            val state = ClockState(activeThemePreset = ThemePreset.NIGHT,
                isParticleWeatherAuto = false, particleWeather = weather)
            assertFalse("Manual $weather must keep its complete effect", state.useNightWeatherBackdrop)
        }
    }

    @Test fun returningToAutoRestoresTheQuietNightBackdrop() {
        val manual = ClockState(activeThemePreset = ThemePreset.NIGHT,
            isParticleWeatherAuto = false, particleWeather = ParticleWeather.SUNNY)
        assertTrue(manual.copy(isParticleWeatherAuto = true).useNightWeatherBackdrop)
        assertFalse(manual.copy(isParticleWeatherAuto = true,
            activeThemePreset = ThemePreset.SERENE).useNightWeatherBackdrop)
    }
}
