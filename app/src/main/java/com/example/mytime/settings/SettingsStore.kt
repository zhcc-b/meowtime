package com.example.mytime.settings

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.mytime.ui.AvailableClockFonts
import com.example.mytime.ui.ClockMode
import com.example.mytime.ui.ClockState
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.SleepSoundMode
import com.example.mytime.ui.ThemePreset

private val Context.dataStore by preferencesDataStore(name = "clock_settings")

internal object PreferenceKeys {
    val parallax = booleanPreferencesKey("parallax")
    val cats = booleanPreferencesKey("cats")
    val is24Hour = booleanPreferencesKey("is_24_hour")
    val selectedFont = stringPreferencesKey("selected_font")
    val particleWeatherMode = stringPreferencesKey("particle_weather_mode")
    val clockMode = stringPreferencesKey("clock_mode")
    val pomodoroFocusMinutes = intPreferencesKey("pomodoro_focus_minutes")
    val pomodoroBreakMinutes = intPreferencesKey("pomodoro_break_minutes")
    val countdownDurationMinutes = intPreferencesKey("countdown_duration_minutes")
    val dailyAlarmEnabled = booleanPreferencesKey("daily_alarm_enabled")
    val dailyAlarmHour = intPreferencesKey("daily_alarm_hour")
    val dailyAlarmMinute = intPreferencesKey("daily_alarm_minute")
    val themePreset = stringPreferencesKey("theme_preset")
    val sleepSoundMode = stringPreferencesKey("sleep_sound_mode")
    val whiteNoise = booleanPreferencesKey("white_noise")
}

internal class SettingsStore(context: Context) {
    private val store = context.dataStore
    val data = store.data

    suspend fun edit(block: MutablePreferences.() -> Unit) {
        store.edit { it.block() }
    }

    fun restore(state: ClockState, preferences: Preferences, canScheduleAlarms: Boolean): ClockState {
        val selectedFontName = preferences[PreferenceKeys.selectedFont]
        val selectedFont = AvailableClockFonts.find { it.name == selectedFontName } ?: state.selectedFont
        val weatherMode = preferences[PreferenceKeys.particleWeatherMode] ?: "AUTO"
        val manualWeather = runCatching { ParticleWeather.valueOf(weatherMode) }.getOrNull()
        val mode = runCatching { ClockMode.valueOf(preferences[PreferenceKeys.clockMode] ?: ClockMode.CLOCK.name) }
            .getOrDefault(ClockMode.CLOCK)
        val preset = runCatching { ThemePreset.valueOf(preferences[PreferenceKeys.themePreset] ?: ThemePreset.AUTO.name) }
            .getOrDefault(ThemePreset.AUTO)
        val persistedPomodoroFocus = preferences[PreferenceKeys.pomodoroFocusMinutes] ?: state.pomodoroFocusMinutes
        val persistedPomodoroBreak = preferences[PreferenceKeys.pomodoroBreakMinutes] ?: state.pomodoroBreakMinutes
        val persistedCountdown = preferences[PreferenceKeys.countdownDurationMinutes] ?: state.countdownDurationMinutes
        val sleepMode = runCatching { SleepSoundMode.valueOf(preferences[PreferenceKeys.sleepSoundMode] ?: SleepSoundMode.RAIN.name) }
            .getOrDefault(SleepSoundMode.RAIN)
        return state.copy(
            isParallaxEnabled = preferences[PreferenceKeys.parallax] ?: state.isParallaxEnabled,
            isParticleWeatherAuto = manualWeather == null,
            particleWeather = manualWeather ?: state.particleWeather,
            isCatSystemEnabled = preferences[PreferenceKeys.cats] ?: state.isCatSystemEnabled,
            is24HourFormat = preferences[PreferenceKeys.is24Hour] ?: state.is24HourFormat,
            selectedFont = selectedFont,
            clockMode = mode,
            pomodoroFocusMinutes = persistedPomodoroFocus,
            pomodoroBreakMinutes = persistedPomodoroBreak,
            pomodoroRemainingSeconds = if (!state.timerRunning && state.clockMode == ClockMode.POMODORO && persistedPomodoroFocus != state.pomodoroFocusMinutes) {
                persistedPomodoroFocus * 60
            } else {
                state.pomodoroRemainingSeconds
            },
            countdownDurationMinutes = persistedCountdown,
            countdownRemainingSeconds = if (!state.timerRunning && state.clockMode == ClockMode.COUNTDOWN && persistedCountdown != state.countdownDurationMinutes) {
                persistedCountdown * 60
            } else {
                state.countdownRemainingSeconds
            },
            dailyAlarmEnabled = (preferences[PreferenceKeys.dailyAlarmEnabled] ?: state.dailyAlarmEnabled) && canScheduleAlarms,
            dailyAlarmHour = preferences[PreferenceKeys.dailyAlarmHour] ?: state.dailyAlarmHour,
            dailyAlarmMinute = preferences[PreferenceKeys.dailyAlarmMinute] ?: state.dailyAlarmMinute,
            selectedThemePreset = preset,
            sleepSoundMode = sleepMode,
            whiteNoiseEnabled = preferences[PreferenceKeys.whiteNoise] ?: state.whiteNoiseEnabled
        )
    }
}
