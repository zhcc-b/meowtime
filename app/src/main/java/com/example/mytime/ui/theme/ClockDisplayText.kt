package com.example.mytime.ui.theme

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import com.example.mytime.R
import com.example.mytime.ui.ClockMode
import com.example.mytime.ui.ClockState
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.PomodoroPhase

internal data class TimerDisplay(val hour: String, val minute: String, val second: String, val amPm: String = "")

@Composable
internal fun ClockMode.label(): String {
    return when (this) {
        ClockMode.CLOCK -> stringResource(id = R.string.mode_clock)
        ClockMode.POMODORO -> stringResource(id = R.string.mode_pomodoro)
        ClockMode.COUNTDOWN -> stringResource(id = R.string.mode_countdown)
        ClockMode.STOPWATCH -> stringResource(id = R.string.mode_stopwatch)
    }
}



internal fun ClockState.timerDisplay(): TimerDisplay {
    return when (clockMode) {
        ClockMode.CLOCK -> TimerDisplay(hour, minute, second, amPm)
        ClockMode.POMODORO -> secondsToDisplay(pomodoroRemainingSeconds)
        ClockMode.COUNTDOWN -> secondsToDisplay(countdownRemainingSeconds)
        ClockMode.STOPWATCH -> secondsToDisplay(stopwatchElapsedSeconds)
    }
}

@Composable
internal fun ClockState.modeHeadline(): String {
    return when (clockMode) {
        ClockMode.CLOCK -> activeThemePreset.label()
        ClockMode.POMODORO -> if (pomodoroPhase == PomodoroPhase.FOCUS) "Focus session" else "Break session"
        ClockMode.COUNTDOWN -> "Countdown target ${countdownDurationMinutes} min"
        ClockMode.STOPWATCH -> "Track live focus time"
    }
}

internal fun ClockState.defaultCompanionMessage(): String {
    return when (clockMode) {
        ClockMode.CLOCK -> "Cat is keeping the time calm."
        ClockMode.POMODORO -> if (pomodoroPhase == PomodoroPhase.FOCUS) "Cat is watching your focus sprint." else "Cat says stretch a little."
        ClockMode.COUNTDOWN -> "Countdown is running with cat supervision."
        ClockMode.STOPWATCH -> "Cat is tracking your streak."
    }
}

internal fun ClockState.modeProgressFraction(): Float {
    return when (clockMode) {
        ClockMode.POMODORO -> {
            val total = if (pomodoroPhase == PomodoroPhase.FOCUS) pomodoroFocusMinutes * 60 else pomodoroBreakMinutes * 60
            1f - (pomodoroRemainingSeconds / total.coerceAtLeast(1).toFloat())
        }
        ClockMode.COUNTDOWN -> 1f - (countdownRemainingSeconds / (countdownDurationMinutes * 60).coerceAtLeast(1).toFloat())
        ClockMode.STOPWATCH -> ((stopwatchElapsedSeconds % 3600) / 3600f)
        ClockMode.CLOCK -> 0f
    }.coerceIn(0f, 1f)
}

internal fun ClockState.secondsUntilDailyAlarm(): Int {
    val nowSeconds = currentHour24 * 3600 + (minute.toIntOrNull() ?: 0) * 60 + (second.toIntOrNull() ?: 0)
    val alarmSeconds = dailyAlarmHour * 3600 + dailyAlarmMinute * 60
    val remaining = (alarmSeconds - nowSeconds).floorMod(24 * 60 * 60)
    return if (remaining == 0 && !isDailyAlarmRinging) 24 * 60 * 60 else remaining
}

internal fun ClockState.dailyAlarmProgressFraction(): Float {
    if (dailyAlarmSnoozeRemainingSeconds > 0) {
        val snoozeTotalSeconds = 10f * 60f
        return 1f - (dailyAlarmSnoozeRemainingSeconds / snoozeTotalSeconds)
    }
    val remaining = secondsUntilDailyAlarm()
    return 1f - (remaining / (24f * 60f * 60f))
}

@Composable
private fun ParticleWeather.portraitSummary(): String {
    return when (this) {
        ParticleWeather.SNOW -> stringResource(id = R.string.weather_heavy_snow)
        ParticleWeather.BLIZZARD -> stringResource(id = R.string.weather_blizzard)
        ParticleWeather.RAIN -> stringResource(id = R.string.weather_night_rain)
        ParticleWeather.DRIZZLE -> stringResource(id = R.string.weather_soft_drizzle)
        ParticleWeather.CLOUDY -> stringResource(id = R.string.weather_multi_cloudy)
        ParticleWeather.FOG -> stringResource(id = R.string.weather_dense_fog)
        ParticleWeather.HAIL -> stringResource(id = R.string.weather_hail)
        ParticleWeather.WIND -> stringResource(id = R.string.weather_wind)
        ParticleWeather.SUNNY -> stringResource(id = R.string.weather_clear_night)
    }
}

private fun ParticleWeather.portraitTemperature(): String {
    val temp = when (this) {
        ParticleWeather.SUNNY -> 1
        ParticleWeather.CLOUDY -> -1
        ParticleWeather.FOG -> -3
        ParticleWeather.RAIN -> 2
        ParticleWeather.SNOW -> -2
        ParticleWeather.BLIZZARD -> -8
        ParticleWeather.HAIL -> -4
        ParticleWeather.WIND -> -5
        ParticleWeather.DRIZZLE -> 0
    }
    return "${temp}°C"
}

internal fun formatCountdownLabel(totalSeconds: Int): String {
    val minutes = (totalSeconds / 60).coerceAtLeast(0)
    val seconds = (totalSeconds % 60).coerceAtLeast(0)
    return "%02d:%02d".format(minutes, seconds)
}

private fun secondsToDisplay(totalSeconds: Int): TimerDisplay {
    val hours = (totalSeconds / 3600).coerceAtLeast(0)
    val minutes = ((totalSeconds % 3600) / 60).coerceAtLeast(0)
    val seconds = (totalSeconds % 60).coerceAtLeast(0)
    return TimerDisplay(
        hour = hours.toString().padStart(2, '0'),
        minute = minutes.toString().padStart(2, '0'),
        second = seconds.toString().padStart(2, '0')
    )
}

internal fun formatDurationWords(totalSeconds: Int): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m"
        else -> "${totalSeconds}s"
    }
}
