package com.example.mytime.ui

import androidx.compose.ui.geometry.Offset
import com.example.mytime.weather.WeatherScene

data class HourlyForecast(
    val time: String,
    val weather: ParticleWeather,
    val temperatureCelsius: Double
)

/**
 * 封装时钟所需的所有状态
 */
data class ClockState(
    val hour: String = "00",
    val minute: String = "00",
    val second: String = "00",
    val currentHour24: Int = 0,
    val amPm: String = "",
    val date: String = "--",
    val dayOfWeek: String = "--",
    val batteryLevel: String = "--",
    val isCharging: Boolean = false,
    val location: String = "--",
    val isLocationRefreshing: Boolean = false,
    val weatherRefreshFailed: Boolean = false,
    val backgroundRes: Int? = null,
    
    // 设置项
    val isSoundButtonVisible: Boolean = true,
    val isSettingsVisible: Boolean = false,
    
    // 酷炫效果开关
    val isParallaxEnabled: Boolean = true,
    val isParticleWeatherAuto: Boolean = true,
    val particleWeather: ParticleWeather = ParticleWeather.SNOW,
    val isCatSystemEnabled: Boolean = true,
    val is24HourFormat: Boolean = true,
    
    // 字体设置
    val selectedFont: ClockFont = AvailableClockFonts[0],
    val allFonts: List<ClockFont> = AvailableClockFonts,

    // 模式与专注
    val clockMode: ClockMode = ClockMode.CLOCK,
    val timerUpdatedAtElapsedMs: Long? = null,
    val timerRunning: Boolean = false,
    val pomodoroPhase: PomodoroPhase = PomodoroPhase.FOCUS,
    val pomodoroFocusMinutes: Int = 25,
    val pomodoroBreakMinutes: Int = 5,
    val pomodoroRemainingSeconds: Int = 25 * 60,
    val countdownDurationMinutes: Int = 10,
    val countdownRemainingSeconds: Int = 10 * 60,
    val stopwatchElapsedSeconds: Int = 0,
    val focusedSecondsToday: Int = 0,
    val completedPomodoros: Int = 0,
    val completedBreaks: Int = 0,

    // 提醒与陪伴
    val dailyAlarmEnabled: Boolean = false,
    val dailyAlarmHour: Int = 8,
    val dailyAlarmMinute: Int = 0,
    val isDailyAlarmRinging: Boolean = false,
    val isTimerAlertRinging: Boolean = false,
    val dailyAlarmSnoozeRemainingSeconds: Int = 0,
    val companionMessage: String = "",

    // 主题与环境
    val selectedThemePreset: ThemePreset = ThemePreset.AUTO,
    val activeThemePreset: ThemePreset = ThemePreset.SERENE,
    val realWeather: ParticleWeather? = null,
    val temperatureCelsius: Double? = null,
    val apparentTemperatureCelsius: Double? = null,
    val weatherScene: WeatherScene? = null,
    val hourlyForecast: List<HourlyForecast> = emptyList(),
    val whiteNoiseEnabled: Boolean = false,
    val sleepSoundMode: SleepSoundMode = SleepSoundMode.RAIN,
    val sleepSoundRemainingSeconds: Int = 0,
    val edgeLightMode: EdgeLightMode? = null,

    // 视差位移 (由陀螺仪控制)
    val parallaxOffset: Offset = Offset.Zero,
    
    // 防烧屏位移 (由时间循环控制，定期微动)
    val burnInOffset: Offset = Offset.Zero
) {
    // Keep the cat's windy-day profile independent of the sky and precipitation.
    val catWeather: ParticleWeather
        get() {
            val scene = weatherScene ?: return particleWeather
            if (!isParticleWeatherAuto || ((scene.windKmh ?: 0f) < 25f && (scene.gustKmh ?: 0f) < 40f)) {
                return particleWeather
            }
            return when (particleWeather) {
                ParticleWeather.SUNNY, ParticleWeather.CLOUDY, ParticleWeather.FOG -> ParticleWeather.WIND
                else -> particleWeather
            }
        }

    // The quiet night scene is an automatic presentation choice, never a manual override.
    val useNightWeatherBackdrop: Boolean
        get() = isParticleWeatherAuto && activeThemePreset == ThemePreset.NIGHT
}
