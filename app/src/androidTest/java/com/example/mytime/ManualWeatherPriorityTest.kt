package com.example.mytime

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.mytime.ui.ClockViewModel
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.ThemePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManualWeatherPriorityTest {
    @Test fun manualSunnySurvivesThemeChangesAndClockTicks() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val application = instrumentation.targetContext.applicationContext as Application
        val store = ViewModelStore()
        lateinit var model: ClockViewModel
        instrumentation.runOnMainSync {
            model = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(application))[ClockViewModel::class.java]
        }
        try {
            Thread.sleep(500) // Wait for initial persisted settings before the user action.
            instrumentation.runOnMainSync {
                model.setThemePreset(ThemePreset.NIGHT)
                model.setParticleWeather(ParticleWeather.SUNNY)
                model.setAppActive(true)
            }
            for (preset in listOf(ThemePreset.SERENE, ThemePreset.NIGHT, ThemePreset.AUTO)) {
                instrumentation.runOnMainSync { model.setThemePreset(preset) }
                Thread.sleep(1200) // Cross a clock tick to detect automatic replacement.
                val state = model.uiState.value
                assertEquals(ParticleWeather.SUNNY, state.particleWeather)
                assertFalse(state.isParticleWeatherAuto)
                assertFalse(state.useNightWeatherBackdrop)
            }
        } finally {
            instrumentation.runOnMainSync { store.clear() }
        }
    }
}
