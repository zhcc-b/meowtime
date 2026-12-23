package com.example.mytime.ui

internal object ClockStateReducers {
    fun snoozeDailyAlarmState(
        state: ClockState,
        snoozeSeconds: Int,
        message: String = state.companionMessage
    ): ClockState {
        return state.copy(
            isDailyAlarmRinging = false,
            dailyAlarmSnoozeRemainingSeconds = snoozeSeconds,
            companionMessage = message
        )
    }

    fun dismissDailyAlarmState(
        state: ClockState,
        message: String = state.companionMessage
    ): ClockState {
        return state.copy(
            isDailyAlarmRinging = false,
            dailyAlarmSnoozeRemainingSeconds = 0,
            companionMessage = message
        )
    }

    fun effectiveEdgeLightMode(state: ClockState): EdgeLightMode? {
        state.edgeLightMode?.let { return it }
        return when (state.activeThemePreset) {
            ThemePreset.FOCUS -> EdgeLightMode.AMBIENT_FOCUS
            ThemePreset.PLAYFUL -> EdgeLightMode.AMBIENT_PLAYFUL
            ThemePreset.SERENE -> EdgeLightMode.AMBIENT_SERENE
            ThemePreset.NIGHT -> EdgeLightMode.AMBIENT_NIGHT
            else -> null
        }
    }

    fun weatherCandidatesForPreset(
        preset: ThemePreset,
        hour24: Int,
        allowBrightWeather: Boolean
    ): List<ParticleWeather> {
        val base = when (preset) {
            ThemePreset.FOCUS -> listOf(
                ParticleWeather.WIND,
                ParticleWeather.CLOUDY,
                ParticleWeather.FOG,
                ParticleWeather.DRIZZLE,
                ParticleWeather.RAIN,
                ParticleWeather.HAIL
            )
            ThemePreset.PLAYFUL -> listOf(
                ParticleWeather.SUNNY,
                ParticleWeather.CLOUDY,
                ParticleWeather.WIND,
                ParticleWeather.DRIZZLE,
                ParticleWeather.RAIN,
                ParticleWeather.HAIL
            )
            ThemePreset.SERENE -> listOf(
                ParticleWeather.CLOUDY,
                ParticleWeather.FOG,
                ParticleWeather.DRIZZLE,
                ParticleWeather.RAIN,
                ParticleWeather.SNOW,
                ParticleWeather.WIND
            )
            ThemePreset.NIGHT -> listOf(
                ParticleWeather.RAIN,
                ParticleWeather.DRIZZLE,
                ParticleWeather.HAIL
            )
            ThemePreset.AUTO -> weatherCandidatesForPreset(
                preset = ThemePreset.AUTO.resolveActive(hour24),
                hour24 = hour24,
                allowBrightWeather = allowBrightWeather
            )
        }
        return if (allowBrightWeather) base else base.filter(::isNightSafeWeather)
    }

    fun isBrightWeather(weather: ParticleWeather): Boolean {
        return weather == ParticleWeather.SUNNY || weather == ParticleWeather.CLOUDY
    }

    fun isNightSafeWeather(weather: ParticleWeather): Boolean {
        return when (weather) {
            ParticleWeather.SUNNY, ParticleWeather.CLOUDY, ParticleWeather.HAIL, ParticleWeather.BLIZZARD -> false
            ParticleWeather.FOG, ParticleWeather.DRIZZLE, ParticleWeather.RAIN, ParticleWeather.SNOW, ParticleWeather.WIND -> true
        }
    }

    fun weatherWeight(weather: ParticleWeather, preferCalm: Boolean): Int {
        if (!preferCalm) {
            return when (weather) {
                ParticleWeather.DRIZZLE -> 4
                ParticleWeather.FOG -> 3
                ParticleWeather.CLOUDY, ParticleWeather.RAIN, ParticleWeather.WIND, ParticleWeather.SNOW -> 2
                ParticleWeather.SUNNY, ParticleWeather.HAIL, ParticleWeather.BLIZZARD -> 1
            }
        }
        return when (weather) {
            ParticleWeather.DRIZZLE, ParticleWeather.FOG -> 5
            ParticleWeather.RAIN, ParticleWeather.SNOW -> 3
            ParticleWeather.WIND -> 2
            ParticleWeather.CLOUDY -> 1
            ParticleWeather.SUNNY, ParticleWeather.HAIL, ParticleWeather.BLIZZARD -> 1
        }
    }

}

internal fun ClockState.effectiveEdgeLightMode(): EdgeLightMode? {
    return ClockStateReducers.effectiveEdgeLightMode(this)
}
