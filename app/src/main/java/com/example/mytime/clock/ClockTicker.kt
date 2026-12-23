package com.example.mytime.clock

import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import com.example.mytime.R
import com.example.mytime.settings.advanceThemeTick
import com.example.mytime.ui.AvailableClockFonts
import com.example.mytime.ui.ClockState
import com.example.mytime.ui.ClockStateReducers
import com.example.mytime.ui.EdgeLightMode
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.SystemAlarmScheduler
import com.example.mytime.ui.ThemePreset
import com.example.mytime.ui.resolveActive
import com.example.mytime.ui.updateAndGetEffect
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive

internal class ClockTicker(private val appContext: Context) {
    private val labels = ClockLabels()
    private val digits = Array(60) { it.toString().padStart(2, '0') }
    private val random = Random.Default

    suspend fun run(stateFlow: MutableStateFlow<ClockState>, onEffects: (ClockTickerSideEffects) -> Unit) {
        val alarmPrefs = SystemAlarmScheduler.preferences(appContext)
        var lastMinute = -1
        val weatherTicker = AutoWeatherTickerState(stateFlow.value.particleWeather).apply {
            rememberAutoWeather(activeWeather)
        }

        while (currentCoroutineContext().isActive) {
            val now = ZonedDateTime.now()
            val currentState = stateFlow.value
            val timeTick = buildTimeTick(now, currentState)
            val resolvedPreset = currentState.selectedThemePreset.resolveActive(timeTick.hour24)
            val activeWeather = weatherTicker.advanceWeatherTick(
                requestedWeather = currentState.particleWeather,
                isAuto = currentState.isParticleWeatherAuto,
                resolvedPreset = resolvedPreset,
                timeTick = timeTick,
                realWeather = currentState.realWeather
            )

            val elapsedNow = SystemClock.elapsedRealtime()
            val snoozeRemaining = ((alarmPrefs.getLong("snoozeAt", 0) - System.currentTimeMillis() + 999L) / 1000L).coerceAtLeast(0L).toInt()
            val nextOffset = if (timeTick.minute != lastMinute) {
                Offset(random.nextFloat() * 20f - 10f, random.nextFloat() * 20f - 10f)
            } else null
            val nextFont = if (currentState.activeThemePreset != resolvedPreset) {
                AvailableClockFonts.random()
            } else currentState.selectedFont
            val sideEffects = stateFlow.updateAndGetEffect { state ->
                var effects = ClockTickerSideEffects()
                var workingState = advanceThemeTick(state, resolvedPreset, nextFont)

                val modeTick = advanceModeTick(workingState, elapsedNow)
                workingState = modeTick.state
                effects = effects.withModeTick(modeTick)

                val burnInOffset = nextOffset ?: workingState.burnInOffset

                workingState.copy(
                    hour = timeTick.displayHour,
                    minute = digits[timeTick.minute],
                    second = digits[timeTick.second],
                    currentHour24 = timeTick.hour24,
                    amPm = timeTick.amPm,
                    date = timeTick.date,
                    dayOfWeek = timeTick.dayOfWeek,
                    // The wallpaper belongs to the active theme. AUTO resolves to NIGHT
                    // during night hours, while manually chosen themes remain unchanged.
                    backgroundRes = if (workingState.activeThemePreset == ThemePreset.NIGHT) {
                        R.drawable.night_sky
                    } else {
                        R.drawable.jiguang
                    },
                    particleWeather = if (workingState.isParticleWeatherAuto) activeWeather else workingState.particleWeather,
                    burnInOffset = burnInOffset,
                    dailyAlarmSnoozeRemainingSeconds = snoozeRemaining,
                    companionMessage = modeTick.message ?: workingState.companionMessage
                ) to effects
            }

            onEffects(sideEffects)
            if (timeTick.minute != lastMinute) {
                lastMinute = timeTick.minute
            }
            delay(1000)
        }
    }

    private data class TimeTick(
        val displayHour: String,
        val minute: Int,
        val second: Int,
        val hour24: Int,
        val amPm: String,
        val date: String,
        val dayOfWeek: String,
        val epochSecond: Long,
        val isNightQuietHours: Boolean
    )

    private data class AutoWeatherTickerState(
        var activeWeather: ParticleWeather,
        var nextChangeEpochSec: Long = 0L,
        val recentAutoWeathers: ArrayDeque<ParticleWeather> = ArrayDeque()
    )

    data class ClockTickerSideEffects(
        val shouldPlayReminder: Boolean = false,
        val shouldStartTimerAlert: Boolean = false,
        val edgeLightMode: EdgeLightMode? = null,
        val edgeLightDurationMs: Long? = null
    ) {
        fun withModeTick(modeTick: ModeTickResult): ClockTickerSideEffects {
            return copy(
                shouldPlayReminder = shouldPlayReminder || (modeTick.triggerSound && !modeTick.shouldStartTimerAlert),
                shouldStartTimerAlert = shouldStartTimerAlert || modeTick.shouldStartTimerAlert,
                edgeLightMode = modeTick.edgeLightMode ?: edgeLightMode,
                edgeLightDurationMs = modeTick.edgeLightDurationMs ?: edgeLightDurationMs
            )
        }

    }

    private fun buildTimeTick(now: ZonedDateTime, state: ClockState): TimeTick {
        labels.update(now)
        val hour24 = now.hour
        val displayHour = if (state.is24HourFormat) {
            digits[hour24]
        } else {
            val h12 = if (hour24 % 12 == 0) 12 else hour24 % 12
            digits[h12]
        }
        return TimeTick(
            displayHour = displayHour,
            minute = now.minute,
            second = now.second,
            hour24 = hour24,
            amPm = if (state.is24HourFormat) "" else labels.amPm,
            date = labels.date,
            dayOfWeek = labels.dayOfWeek,
            epochSecond = now.toEpochSecond(),
            isNightQuietHours = hour24 >= 23 || hour24 < 7
        )
    }

    private fun AutoWeatherTickerState.rememberAutoWeather(weather: ParticleWeather) {
        recentAutoWeathers.addLast(weather)
        while (recentAutoWeathers.size > 3) {
            recentAutoWeathers.removeFirst()
        }
    }

    private fun AutoWeatherTickerState.advanceWeatherTick(
        requestedWeather: ParticleWeather,
        isAuto: Boolean,
        resolvedPreset: ThemePreset,
        timeTick: TimeTick,
        realWeather: ParticleWeather? = null
    ): ParticleWeather {
        if (!isAuto) {
            activeWeather = requestedWeather
            nextChangeEpochSec = timeTick.epochSecond + WEATHER_ROTATION_INTERVAL_SEC
            return activeWeather
        }

        if (realWeather != null) {
            // A dedicated night backdrop handles the time-of-day mood, so retain the
            // actual weather effect instead of substituting it with wind or fog.
            activeWeather = realWeather
            return activeWeather
        }

        if (activeWeather != requestedWeather) {
            activeWeather = requestedWeather
        }
        val weatherCandidates = ClockStateReducers.weatherCandidatesForPreset(
            preset = resolvedPreset,
            hour24 = timeTick.hour24,
            allowBrightWeather = !timeTick.isNightQuietHours
        )
        if (timeTick.isNightQuietHours && ClockStateReducers.isBrightWeather(activeWeather)) {
            activeWeather = pickRandomWeather(
                excluding = activeWeather,
                candidates = weatherCandidates,
                preferCalm = true,
                recent = recentAutoWeathers
            )
            rememberAutoWeather(activeWeather)
            nextChangeEpochSec = timeTick.epochSecond + WEATHER_ROTATION_INTERVAL_SEC
        }
        if (nextChangeEpochSec == 0L || timeTick.epochSecond >= nextChangeEpochSec) {
            activeWeather = pickRandomWeather(
                excluding = activeWeather,
                candidates = weatherCandidates,
                preferCalm = timeTick.isNightQuietHours,
                recent = recentAutoWeathers
            )
            rememberAutoWeather(activeWeather)
            nextChangeEpochSec = timeTick.epochSecond + WEATHER_ROTATION_INTERVAL_SEC
        }
        return activeWeather
    }

    fun advanceModeTick(state: ClockState, nowElapsedMs: Long): ModeTickResult {
        return modeTickResult(TimerEngine.advanceElapsedMode(state, nowElapsedMs))
    }

    fun pickRandomWeather(
        excluding: ParticleWeather,
        candidates: List<ParticleWeather>,
        preferCalm: Boolean = false,
        recent: Collection<ParticleWeather> = emptyList()
    ): ParticleWeather {
        val allowed = candidates.ifEmpty { ParticleWeather.entries.toList() }
        val options = allowed.filter { it != excluding }.ifEmpty { allowed }
        if (options.isEmpty()) return excluding

        val weightedOptions = buildList {
            options.forEach { weather ->
                val baseWeight = ClockStateReducers.weatherWeight(weather, preferCalm = preferCalm)
                // Lower chance of repeating very recent weather types.
                val adjustedWeight = if (recent.contains(weather)) {
                    (baseWeight - 1).coerceAtLeast(1)
                } else {
                    baseWeight + 1
                }
                val weight = adjustedWeight.coerceAtLeast(1)
                repeat(weight) { add(weather) }
            }
        }
        return weightedOptions[random.nextInt(weightedOptions.size)]
    }

    data class ModeTickResult(
        val state: ClockState,
        val message: String? = null,
        val triggerSound: Boolean = false,
        val shouldStartTimerAlert: Boolean = false,
        val edgeLightMode: EdgeLightMode? = null,
        val edgeLightDurationMs: Long? = null
    )

    private fun modeTickResult(result: TimerEngine.ModeTickResult): ModeTickResult {
        return ModeTickResult(
            state = result.state,
            message = result.message.toCompanionMessage(),
            triggerSound = result.triggerSound,
            shouldStartTimerAlert = result.message == TimerEngine.ModeMessage.COUNTDOWN_DONE,
            edgeLightMode = result.edgeLightMode,
            edgeLightDurationMs = result.edgeLightDurationMs
        )
    }

    private fun TimerEngine.ModeMessage?.toCompanionMessage(): String? {
        return when (this) {
            TimerEngine.ModeMessage.FOCUS_DONE -> appContext.getString(R.string.companion_focus_done)
            TimerEngine.ModeMessage.BREAK_DONE -> appContext.getString(R.string.companion_break_done)
            TimerEngine.ModeMessage.COUNTDOWN_DONE -> appContext.getString(R.string.companion_countdown_done)
            TimerEngine.ModeMessage.BREAK_NUDGE -> appContext.getString(R.string.companion_break_nudge)
            null -> null
        }
    }

}

private const val WEATHER_ROTATION_INTERVAL_SEC = 8L * 60L * 60L

internal class ClockLabels {
    private var locale: Locale? = null
    private var day: LocalDate? = null
    private var hour = -1
    var date = ""
        private set
    var dayOfWeek = ""
        private set
    var amPm = ""
        private set

    fun update(now: ZonedDateTime, current: Locale = Locale.getDefault()) {
        val changedLocale = locale != current
        if (changedLocale || day != now.toLocalDate()) {
            date = now.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(current))
            dayOfWeek = now.dayOfWeek.getDisplayName(TextStyle.FULL, current)
            day = now.toLocalDate()
        }
        if (changedLocale || hour != now.hour) {
            amPm = now.format(DateTimeFormatter.ofPattern("a", current))
            hour = now.hour
        }
        locale = current
    }
}
