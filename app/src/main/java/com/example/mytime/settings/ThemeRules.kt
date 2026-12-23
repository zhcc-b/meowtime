package com.example.mytime.settings

import com.example.mytime.ui.AvailableClockFonts
import com.example.mytime.ui.ClockFont
import com.example.mytime.ui.ClockState
import com.example.mytime.ui.ThemePreset
import com.example.mytime.ui.profile

internal fun advanceThemeTick(state: ClockState, resolvedPreset: ThemePreset, nextFont: ClockFont): ClockState {
    if (state.activeThemePreset == resolvedPreset) return state
    // In AUTO mode the preset switches automatically on a schedule;
    // take the opportunity to also randomly pick a fresh font.
    val isAutoMode = state.selectedThemePreset == ThemePreset.AUTO
    return applyThemePresetProfile(
        state = state.copy(activeThemePreset = resolvedPreset),
        preset = resolvedPreset,
        randomizeFont = false
    ).let { if (isAutoMode) it.copy(selectedFont = nextFont) else it }
}

internal fun applyThemePresetProfile(
    state: ClockState,
    preset: ThemePreset,
    randomizeFont: Boolean = false
): ClockState {
    val profile = preset.profile()
    val presetFont = if (randomizeFont) {
        AvailableClockFonts.random()
    } else {
        AvailableClockFonts.find { it.name == profile.fontName } ?: state.selectedFont
    }
    return state.copy(
        selectedFont = presetFont,
        // Theme changes must retain an explicitly selected weather effect.
        particleWeather = state.particleWeather,
        isParticleWeatherAuto = state.isParticleWeatherAuto,
        isCatSystemEnabled = profile.catsEnabled,
        isSoundButtonVisible = profile.soundButtonVisible,
        activeThemePreset = preset
    )
}
