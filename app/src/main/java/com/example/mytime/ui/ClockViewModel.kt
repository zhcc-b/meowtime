package com.example.mytime.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.os.BatteryManager
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.compose.ui.geometry.Offset
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.mytime.R
import com.example.mytime.weather.LocationRecoveryPolicy
import com.example.mytime.weather.WeatherRepository
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val Context.dataStore by preferencesDataStore(name = "clock_settings")

private object PreferenceKeys {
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

class ClockViewModel(application: Application) : AndroidViewModel(application), SensorEventListener {

    private val _uiState = MutableStateFlow(ClockState())
    val uiState: StateFlow<ClockState> = _uiState.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private val whiteNoisePlayer = WhiteNoisePlayer()
    private var sleepPlaybackJob: Job? = null
    private var playingSleepMode: SleepSoundMode? = null
    private val appContext: Context
        get() = getApplication<Application>().applicationContext
    private val sensorManager = application.applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val weather = WeatherRepository(appContext)
    private val locale = Locale.getDefault()
    private val dateFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    private val amPmFormatter = DateTimeFormatter.ofPattern("a", locale)
    private val random = Random.Default

    private var basePitch: Float? = null
    private var baseRoll: Float? = null
    private var smoothParallax = Offset.Zero
    private var lastSensorUpdateTimeMs = 0L
    private var locationJob: Job? = null
    private var diagnosticsJob: Job? = null
    private var locationRetryJob: Job? = null
    private var locationRetryAttempt = 0
    private var weatherJob: Job? = null
    private var tickerJob: Job? = null
    private var edgeLightJob: Job? = null
    private var sleepSoundJob: Job? = null
    private var sleepSoundEndsAtElapsedMs: Long = 0L
    private var sensorRegistered = false
    private var isAppActive = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
                ?: BatteryManager.BATTERY_STATUS_UNKNOWN
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            _uiState.update { state ->
                state.copy(
                    batteryLevel = if (level >= 0 && scale > 0) "${(level * 100 / scale)}%" else state.batteryLevel,
                    isCharging = charging
                )
            }
        }
    }

    private val alertReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { refreshAlertState() }
    }

    private fun refreshAlertState() {
        val now = System.currentTimeMillis()
        val prefs = SystemAlarmScheduler.preferences(appContext)
        val daily = prefs.getLong(AlertPlaybackService.untilKey(AlertKind.DAILY), 0) > now
        val timer = prefs.getLong(AlertPlaybackService.untilKey(AlertKind.TIMER), 0) > now
        val snooze = ((prefs.getLong("snoozeAt", 0) - now + 999) / 1000).coerceAtLeast(0).toInt()
        _uiState.update { it.copy(isDailyAlarmRinging = daily, isTimerAlertRinging = timer, dailyAlarmSnoozeRemainingSeconds = snooze) }
        if (daily || timer) showEdgeLight(EdgeLightMode.TIMER_ALERT) else if (_uiState.value.edgeLightMode == EdgeLightMode.TIMER_ALERT) clearEdgeLight()
    }

    private fun configureSystemAlarm() {
        val state = _uiState.value
        SystemAlarmScheduler.configure(appContext, state.dailyAlarmEnabled, state.dailyAlarmHour, state.dailyAlarmMinute)
    }

    init {
        _uiState.update {
            it.copy(
                is24HourFormat = DateFormat.is24HourFormat(appContext),
                location = appContext.getString(R.string.location_loading)
            )
        }
        appContext.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        ContextCompat.registerReceiver(appContext, alertReceiver, IntentFilter(SystemAlarmScheduler.STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        refreshAlertState()
        observePersistedSettings()
    }

    private fun startDiagnostics() {
        if (diagnosticsJob?.isActive == true) return
        diagnosticsJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val state = _uiState.value
                DiagnosticLogger.snapshot("mode=${state.clockMode}, running=${state.timerRunning}, weather=${state.particleWeather}, theme=${state.activeThemePreset}, cats=${state.isCatSystemEnabled}, parallax=${state.isParallaxEnabled}")
                delay(60_000L)
            }
        }
    }

    private fun observePersistedSettings() {
        viewModelScope.launch {
            appContext.dataStore.data.collect { preferences ->
                val canScheduleAlarms = SystemAlarmScheduler.canSchedule(appContext)
                _uiState.update { state ->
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
                    state.copy(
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
                configureSystemAlarm()
                val soundState = _uiState.value
                if (soundState.whiteNoiseEnabled) {
                    if (sleepSoundEndsAtElapsedMs == 0L) {
                        sleepSoundEndsAtElapsedMs = SystemClock.elapsedRealtime() + SLEEP_SOUND_DURATION_MS
                    }
                    startSleepPlayback(soundState.sleepSoundMode)
                    startSleepSoundCountdown()
                } else {
                    stopSleepSound(clearPersistedState = false)
                }
            }
        }
    }

    private fun startClockTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = viewModelScope.launch {
            var lastMinute = -1
            val weatherTicker = AutoWeatherTickerState(_uiState.value.particleWeather).apply {
                rememberAutoWeather(activeWeather)
            }

            while (isActive) {
                val now = ZonedDateTime.now()
                val currentState = _uiState.value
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
                val snoozeRemaining = ((SystemAlarmScheduler.preferences(appContext).getLong("snoozeAt", 0) - System.currentTimeMillis() + 999L) / 1000L).coerceAtLeast(0L).toInt()
                val nextOffset = Offset(random.nextFloat() * 20f - 10f, random.nextFloat() * 20f - 10f)
                val nextFont = AvailableClockFonts.random()
                val sideEffects = _uiState.updateAndGetEffect { state ->
                    var effects = ClockTickerSideEffects()
                    var workingState = advanceThemeTick(state, resolvedPreset, nextFont)

                    val modeTick = advanceModeTick(workingState, elapsedNow)
                    workingState = modeTick.state
                    effects = effects.withModeTick(modeTick)

                    val burnInOffset = if (timeTick.minute != lastMinute) nextOffset else workingState.burnInOffset

                    workingState.copy(
                        hour = timeTick.displayHour,
                        minute = timeTick.minute.toString().padStart(2, '0'),
                        second = timeTick.second.toString().padStart(2, '0'),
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

                runTickerSideEffects(sideEffects)
                if (timeTick.minute != lastMinute) {
                    lastMinute = timeTick.minute
                }
                delay(1000)
            }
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

    private data class ClockTickerSideEffects(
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
        val hour24 = now.hour
        val displayHour = if (state.is24HourFormat) {
            hour24.toString().padStart(2, '0')
        } else {
            val h12 = if (hour24 % 12 == 0) 12 else hour24 % 12
            h12.toString().padStart(2, '0')
        }
        return TimeTick(
            displayHour = displayHour,
            minute = now.minute,
            second = now.second,
            hour24 = hour24,
            amPm = if (state.is24HourFormat) "" else now.format(amPmFormatter),
            date = now.format(dateFormatter),
            dayOfWeek = now.dayOfWeek.getDisplayName(TextStyle.FULL, locale),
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

    private fun advanceThemeTick(state: ClockState, resolvedPreset: ThemePreset, nextFont: ClockFont): ClockState {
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

    private fun advanceModeTick(state: ClockState, nowElapsedMs: Long): ModeTickResult {
        return modeTickResult(ClockStateReducers.advanceElapsedMode(state, nowElapsedMs))
    }

    private fun runTickerSideEffects(sideEffects: ClockTickerSideEffects) {
        if (sideEffects.shouldPlayReminder) {
            playAudio()
        }
        if (sideEffects.shouldStartTimerAlert) {
            startTimerAlert()
        }
        if (sideEffects.edgeLightMode != null) {
            showEdgeLight(sideEffects.edgeLightMode, sideEffects.edgeLightDurationMs)
        }
    }

    private fun stopClockTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun pickRandomWeather(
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

    private data class ModeTickResult(
        val state: ClockState,
        val message: String? = null,
        val triggerSound: Boolean = false,
        val shouldStartTimerAlert: Boolean = false,
        val edgeLightMode: EdgeLightMode? = null,
        val edgeLightDurationMs: Long? = null
    )

    private fun modeTickResult(result: ClockStateReducers.ModeTickResult): ModeTickResult {
        return ModeTickResult(
            state = result.state,
            message = result.message.toCompanionMessage(),
            triggerSound = result.triggerSound,
            shouldStartTimerAlert = result.message == ClockStateReducers.ModeMessage.COUNTDOWN_DONE,
            edgeLightMode = result.edgeLightMode,
            edgeLightDurationMs = result.edgeLightDurationMs
        )
    }

    private fun ClockStateReducers.ModeMessage?.toCompanionMessage(): String? {
        return when (this) {
            ClockStateReducers.ModeMessage.FOCUS_DONE -> appContext.getString(R.string.companion_focus_done)
            ClockStateReducers.ModeMessage.BREAK_DONE -> appContext.getString(R.string.companion_break_done)
            ClockStateReducers.ModeMessage.COUNTDOWN_DONE -> appContext.getString(R.string.companion_countdown_done)
            ClockStateReducers.ModeMessage.BREAK_NUDGE -> appContext.getString(R.string.companion_break_nudge)
            null -> null
        }
    }

    private fun applyThemePresetProfile(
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

    private fun startSleepPlayback(mode: SleepSoundMode) {
        if (sleepPlaybackJob?.isActive == true && playingSleepMode == mode) return
        val previous = sleepPlaybackJob
        previous?.cancel()
        playingSleepMode = mode
        sleepPlaybackJob = viewModelScope.launch {
            previous?.cancelAndJoin()
            try {
                whiteNoisePlayer.play(mode)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                DiagnosticLogger.log("AUDIO", "Sleep playback failed: ${error.message}")
                stopSleepSound(clearPersistedState = true)
            }
        }
    }

    private fun stopSleepPlayback() {
        sleepPlaybackJob?.cancel()
        playingSleepMode = null
    }

    private fun stopDailyAlarmSound() { AlertPlaybackService.stop(appContext, AlertKind.DAILY) }

    private fun startTimerAlert() {
        AlertPlaybackService.ring(appContext, AlertKind.TIMER)
        showEdgeLight(EdgeLightMode.TIMER_ALERT)
        _uiState.update { it.copy(isTimerAlertRinging = true, companionMessage = appContext.getString(R.string.timer_alert_now)) }
    }

    private fun stopTimerAlertSound() { AlertPlaybackService.stop(appContext, AlertKind.TIMER) }

    fun isNetworkLocationFallbackAllowed() = weather.provider.isNetworkLocationFallbackAllowed()

    fun allowNetworkLocationFallback() {
        weather.provider.allowNetworkLocationFallback()
        retryLocation()
    }

    fun retryLocation() {
        if (locationJob?.isActive == true) return
        locationRetryAttempt = 0
        fetchLocation(hasLocationPermission = weather.provider.hasDeviceLocationPermission())
    }

    fun fetchLocation(hasLocationPermission: Boolean) {
        locationJob?.cancel()
        locationJob = viewModelScope.launch(Dispatchers.IO) {
            weather.refresh(hasLocationPermission, _uiState) {
                if (isAppActive) startWeatherRefresh()
            }
        }
    }

    private fun startLocationRecovery() {
        if (locationRetryJob?.isActive == true) return
        locationRetryJob = viewModelScope.launch {
            while (isActive) {
                delay(LocationRecoveryPolicy.retryDelayMillis(locationRetryAttempt))
                if (locationJob?.isActive == true) continue
                if (!weather.hasLocation || _uiState.value.weatherRefreshFailed || _uiState.value.temperatureCelsius == null) {
                    locationRetryAttempt++
                    DiagnosticLogger.log("LOCATION", "automatic retry attempt=$locationRetryAttempt")
                    if (weather.hasLocation) {
                        locationJob = viewModelScope.launch(Dispatchers.IO) { weather.fetchAndApplyWeather(_uiState) }
                    } else {
                        fetchLocation(weather.provider.hasDeviceLocationPermission())
                    }
                }
            }
        }
    }

    private fun startWeatherRefresh() {
        weatherJob?.cancel()
        weatherJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(WEATHER_REFRESH_INTERVAL_MS)
                weather.fetchAndApplyWeather(_uiState)
            }
        }
    }

    private fun stopWeatherRefresh() {
        weatherJob?.cancel()
        weatherJob = null
    }

    fun playAudio() {
        if (mediaPlayer == null) {
            mediaPlayer = MediaPlayer.create(appContext, R.raw.audio_file)
            mediaPlayer?.setVolume(1f, 1f)
            runCatching {
                loudnessEnhancer?.release()
                loudnessEnhancer = LoudnessEnhancer(mediaPlayer!!.audioSessionId).apply {
                    setTargetGain(1200)
                    enabled = true
                }
            }
        }
        mediaPlayer?.apply {
            if (isPlaying) {
                seekTo(0)
            }
            setVolume(1f, 1f)
            start()
        }
    }

    fun openSettings() = _uiState.update { it.copy(isSettingsVisible = true) }
    fun closeSettings() = _uiState.update { it.copy(isSettingsVisible = false) }

    fun setFont(font: ClockFont) {
        _uiState.update { it.copy(selectedFont = font) }
        persistSetting { this[PreferenceKeys.selectedFont] = font.name }
    }

    fun setClockMode(mode: ClockMode) {
        _uiState.update { state ->
            when (mode) {
                ClockMode.CLOCK -> state.copy(clockMode = mode, timerRunning = false, companionMessage = appContext.getString(R.string.mode_clock))
                ClockMode.POMODORO -> state.copy(
                    clockMode = mode,
                    timerRunning = false,
                    pomodoroPhase = PomodoroPhase.FOCUS,
                    pomodoroRemainingSeconds = state.pomodoroFocusMinutes * 60,
                    companionMessage = appContext.getString(R.string.companion_focus_ready)
                )
                ClockMode.COUNTDOWN -> state.copy(
                    clockMode = mode,
                    timerRunning = false,
                    countdownRemainingSeconds = state.countdownDurationMinutes * 60,
                    companionMessage = appContext.getString(R.string.companion_countdown_ready)
                )
                ClockMode.STOPWATCH -> state.copy(
                    clockMode = mode,
                    timerRunning = false,
                    stopwatchElapsedSeconds = 0,
                    companionMessage = appContext.getString(R.string.companion_stopwatch_ready)
                )
            }
        }
        if (mode != ClockMode.STOPWATCH) {
            clearEdgeLight()
        }
        persistSetting { this[PreferenceKeys.clockMode] = mode.name }
    }

    fun toggleModeRunning() {
        val now = SystemClock.elapsedRealtime()
        val tick = _uiState.updateAndGetEffect { previous ->
            val result = advanceModeTick(previous, now)
            val state = result.state
            if (state.clockMode == ClockMode.CLOCK || (previous.timerRunning && !state.timerRunning)) {
                state
            } else {
                state.copy(
                    timerRunning = !state.timerRunning,
                    companionMessage = if (!state.timerRunning) {
                        appContext.getString(R.string.companion_timer_started)
                    } else {
                        appContext.getString(R.string.companion_timer_paused)
                    },
                    timerUpdatedAtElapsedMs = if (!state.timerRunning) now else null
                )
            } to result
        }
        runTickerSideEffects(ClockTickerSideEffects().withModeTick(tick))
        _uiState.value.let { updated ->
            when (updated.clockMode) {
                ClockMode.STOPWATCH -> if (updated.timerRunning) showEdgeLight(EdgeLightMode.STOPWATCH_ACTIVE) else clearEdgeLight()
                ClockMode.CLOCK -> Unit
                else -> if (!updated.timerRunning) clearEdgeLight()
            }
        }
    }

    fun resetActiveMode() {
        _uiState.update { state ->
            when (state.clockMode) {
                ClockMode.CLOCK -> state
                ClockMode.POMODORO -> state.copy(
                    timerRunning = false,
                    pomodoroPhase = PomodoroPhase.FOCUS,
                    pomodoroRemainingSeconds = state.pomodoroFocusMinutes * 60,
                    companionMessage = appContext.getString(R.string.companion_focus_ready)
                )
                ClockMode.COUNTDOWN -> state.copy(
                    timerRunning = false,
                    countdownRemainingSeconds = state.countdownDurationMinutes * 60,
                    companionMessage = appContext.getString(R.string.companion_countdown_ready)
                )
                ClockMode.STOPWATCH -> state.copy(
                    timerRunning = false,
                    stopwatchElapsedSeconds = 0,
                    companionMessage = appContext.getString(R.string.companion_stopwatch_ready)
                )
            }
        }
        clearEdgeLight()
    }

    fun setPomodoroFocusMinutes(minutes: Int) {
        val next = minutes.coerceIn(5, 90)
        if (_uiState.value.pomodoroFocusMinutes == next) return
        _uiState.update { state ->
            state.copy(
                pomodoroFocusMinutes = next,
                pomodoroRemainingSeconds = if (!state.timerRunning && state.pomodoroPhase == PomodoroPhase.FOCUS) {
                    next * 60
                } else {
                    state.pomodoroRemainingSeconds
                }
            )
        }
        persistSetting { this[PreferenceKeys.pomodoroFocusMinutes] = next }
    }

    fun setPomodoroBreakMinutes(minutes: Int) {
        val next = minutes.coerceIn(1, 30)
        if (_uiState.value.pomodoroBreakMinutes == next) return
        _uiState.update { state ->
            state.copy(
                pomodoroBreakMinutes = next,
                pomodoroRemainingSeconds = if (!state.timerRunning && state.pomodoroPhase == PomodoroPhase.BREAK) {
                    next * 60
                } else {
                    state.pomodoroRemainingSeconds
                }
            )
        }
        persistSetting { this[PreferenceKeys.pomodoroBreakMinutes] = next }
    }

    fun setCountdownDurationMinutes(minutes: Int) {
        val next = minutes.coerceIn(1, 180)
        if (_uiState.value.countdownDurationMinutes == next) return
        _uiState.update { state ->
            state.copy(
                countdownDurationMinutes = next,
                countdownRemainingSeconds = if (!state.timerRunning) next * 60 else state.countdownRemainingSeconds
            )
        }
        persistSetting { this[PreferenceKeys.countdownDurationMinutes] = next }
    }

    fun toggleParallax(enabled: Boolean) {
        if (!enabled) {
            basePitch = null
            baseRoll = null
            smoothParallax = Offset.Zero
        }
        _uiState.update { it.copy(isParallaxEnabled = enabled, parallaxOffset = if (enabled) it.parallaxOffset else Offset.Zero) }
        persistSetting { this[PreferenceKeys.parallax] = enabled }
    }

    fun setParticleWeatherAuto(auto: Boolean) {
        _uiState.update { state ->
            if (auto) {
                val hour24 = state.currentHour24
                val resolvedPreset = state.selectedThemePreset.resolveActive(hour24)
                val isNightQuietHours = hour24 >= 23 || hour24 < 7
                val weatherCandidates = ClockStateReducers.weatherCandidatesForPreset(
                    preset = resolvedPreset,
                    hour24 = hour24,
                    allowBrightWeather = !isNightQuietHours
                )
                state.copy(
                    isParticleWeatherAuto = true,
                    particleWeather = pickRandomWeather(
                        excluding = state.particleWeather,
                        candidates = weatherCandidates,
                        preferCalm = isNightQuietHours
                    )
                )
            } else {
                state.copy(isParticleWeatherAuto = false)
            }
        }
        persistSetting {
            this[PreferenceKeys.particleWeatherMode] = if (auto) "AUTO" else _uiState.value.particleWeather.name
        }
    }

    fun setParticleWeather(weather: ParticleWeather) {
        _uiState.update { it.copy(isParticleWeatherAuto = false, particleWeather = weather) }
        persistSetting {
            this[PreferenceKeys.particleWeatherMode] = weather.name
        }
    }

    fun toggleCats(enabled: Boolean) {
        _uiState.update { it.copy(isCatSystemEnabled = enabled) }
        persistSetting { this[PreferenceKeys.cats] = enabled }
    }

    fun toggle24HourFormat(enabled: Boolean) {
        _uiState.update { it.copy(is24HourFormat = enabled) }
        persistSetting { this[PreferenceKeys.is24Hour] = enabled }
    }

    fun toggleDailyAlarm(enabled: Boolean) {
        _uiState.update { it.copy(dailyAlarmEnabled = enabled) }
        if (!enabled) {
            dismissDailyAlarm()
        }
        configureSystemAlarm()
        persistSetting { this[PreferenceKeys.dailyAlarmEnabled] = enabled }
    }

    fun setDailyAlarmHour(hour: Int) {
        val normalizedHour = hour.floorMod(24)
        if (_uiState.value.dailyAlarmHour == normalizedHour) return
        _uiState.update { it.copy(dailyAlarmHour = normalizedHour) }
        configureSystemAlarm()
        persistSetting { this[PreferenceKeys.dailyAlarmHour] = normalizedHour }
    }

    fun setDailyAlarmMinute(minute: Int) {
        val normalizedMinute = minute.floorMod(60)
        if (_uiState.value.dailyAlarmMinute == normalizedMinute) return
        _uiState.update { it.copy(dailyAlarmMinute = normalizedMinute) }
        configureSystemAlarm()
        persistSetting { this[PreferenceKeys.dailyAlarmMinute] = normalizedMinute }
    }

    fun snoozeDailyAlarm() {
        if (!SystemAlarmScheduler.snooze(appContext)) return
        stopDailyAlarmSound()
        clearEdgeLight()
        _uiState.update {
            ClockStateReducers.snoozeDailyAlarmState(it, (SystemAlarmScheduler.SNOOZE_MS / 1000).toInt(), appContext.getString(R.string.alarm_snoozed_message))
        }
    }

    fun dismissDailyAlarm() {
        clearDailyAlarmSnooze()
        stopDailyAlarmSound()
        clearEdgeLight()
        _uiState.update {
            ClockStateReducers.dismissDailyAlarmState(
                state = it,
                message = appContext.getString(R.string.alarm_dismissed_message)
            )
        }
    }

    fun repeatCountdownTimer() {
        val now = SystemClock.elapsedRealtime()
        stopTimerAlertSound()
        clearEdgeLight()
        _uiState.update {
            it.copy(
                clockMode = ClockMode.COUNTDOWN,
                timerRunning = true,
                timerUpdatedAtElapsedMs = now,
                isTimerAlertRinging = false,
                countdownRemainingSeconds = it.countdownDurationMinutes * 60,
                companionMessage = appContext.getString(R.string.timer_repeat_message)
            )
        }
    }

    fun dismissTimerAlert() {
        stopTimerAlertSound()
        clearEdgeLight()
        _uiState.update {
            it.copy(
                isTimerAlertRinging = false,
                companionMessage = appContext.getString(R.string.timer_stopped_message)
            )
        }
    }

    private fun clearDailyAlarmSnooze() { SystemAlarmScheduler.cancel(appContext, true) }

    fun setThemePreset(preset: ThemePreset) {
        _uiState.update { state ->
            applyThemePresetProfile(
                state = state.copy(selectedThemePreset = preset, activeThemePreset = preset.resolveActive(state.currentHour24)),
                preset = preset.resolveActive(state.currentHour24)
            )
        }
        persistSetting { this[PreferenceKeys.themePreset] = preset.name }
    }

    private fun showEdgeLight(mode: EdgeLightMode, durationMs: Long? = null) {
        edgeLightJob?.cancel()
        _uiState.update { it.copy(edgeLightMode = mode) }
        if (durationMs != null) {
            edgeLightJob = viewModelScope.launch {
                delay(durationMs)
                _uiState.update { state -> state.withClearedEdgeLight() }
            }
        } else {
            edgeLightJob = null
        }
    }

    private fun clearEdgeLight() {
        edgeLightJob?.cancel()
        edgeLightJob = null
        _uiState.update { state -> state.withClearedEdgeLight() }
    }

    private fun ClockState.withClearedEdgeLight(): ClockState {
        return if (clockMode == ClockMode.STOPWATCH && timerRunning) {
            copy(edgeLightMode = EdgeLightMode.STOPWATCH_ACTIVE)
        } else {
            copy(edgeLightMode = null)
        }
    }

    fun toggleWhiteNoise(enabled: Boolean) {
        if (enabled) {
            sleepSoundEndsAtElapsedMs = SystemClock.elapsedRealtime() + SLEEP_SOUND_DURATION_MS
            _uiState.update {
                it.copy(
                    whiteNoiseEnabled = true,
                    sleepSoundRemainingSeconds = (SLEEP_SOUND_DURATION_MS / 1000L).toInt()
                )
            }
            startSleepPlayback(_uiState.value.sleepSoundMode)
            startSleepSoundCountdown()
        } else {
            stopSleepSound(clearPersistedState = true)
        }
        persistSetting { this[PreferenceKeys.whiteNoise] = enabled }
    }

    fun setSleepSoundMode(mode: SleepSoundMode) {
        _uiState.update { it.copy(sleepSoundMode = mode) }
        if (_uiState.value.whiteNoiseEnabled) {
            startSleepPlayback(mode)
        }
        persistSetting { this[PreferenceKeys.sleepSoundMode] = mode.name }
    }

    private fun startSleepSoundCountdown() {
        if (sleepSoundJob?.isActive == true) return
        sleepSoundJob = viewModelScope.launch {
            while (isActive && _uiState.value.whiteNoiseEnabled) {
                val remaining = ((sleepSoundEndsAtElapsedMs - SystemClock.elapsedRealtime()) / 1000L)
                    .toInt()
                    .coerceAtLeast(0)
                _uiState.update { it.copy(sleepSoundRemainingSeconds = remaining) }
                if (remaining <= 0) {
                    stopSleepSound(clearPersistedState = true)
                    persistSetting { this[PreferenceKeys.whiteNoise] = false }
                    break
                }
                delay(1_000L)
            }
        }
    }

    private fun stopSleepSound(clearPersistedState: Boolean) {
        sleepSoundJob?.cancel()
        sleepSoundJob = null
        sleepSoundEndsAtElapsedMs = 0L
        stopSleepPlayback()
        _uiState.update { it.copy(whiteNoiseEnabled = false, sleepSoundRemainingSeconds = 0) }
        if (clearPersistedState) {
            persistSetting { this[PreferenceKeys.whiteNoise] = false }
        }
    }

    fun setAppActive(active: Boolean) {
        if (isAppActive == active) return
        isAppActive = active
        if (active) {
            refreshAlertState()
            startClockTicker()
            startDiagnostics()
            startLocationRecovery()
            registerRotationSensorIfNeeded()
            if (weather.hasLocation) startWeatherRefresh()
        } else {
            stopClockTicker()
            locationRetryJob?.cancel()
            locationRetryJob = null
            diagnosticsJob?.cancel()
            diagnosticsJob = null
            unregisterRotationSensor()
            stopWeatherRefresh()
        }
    }

    private fun registerRotationSensorIfNeeded() {
        if (sensorRegistered) return
        rotationSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
            sensorRegistered = true
        }
    }

    private fun unregisterRotationSensor() {
        if (!sensorRegistered) return
        sensorManager.unregisterListener(this)
        sensorRegistered = false
        basePitch = null
        baseRoll = null
        smoothParallax = Offset.Zero
    }

    private fun persistSetting(block: MutablePreferences.() -> Unit) {
        viewModelScope.launch {
            appContext.dataStore.edit { preferences ->
                block(preferences)
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ROTATION_VECTOR || !_uiState.value.isParallaxEnabled) {
            return
        }

        val nowMs = SystemClock.elapsedRealtime()
        // Parallax does not need display-refresh-rate sensor updates.  Throttling this
        // prevents a continuous full-screen Compose redraw while the phone is resting.
        if (nowMs - lastSensorUpdateTimeMs < PARALLAX_UPDATE_INTERVAL_MS) {
            return
        }
        lastSensorUpdateTimeMs = nowMs

        val rotationMatrix = FloatArray(9)
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        val orientation = FloatArray(3)
        SensorManager.getOrientation(rotationMatrix, orientation)

        if (orientation.any { !it.isFinite() }) {
            return
        }

        val currentPitch = orientation[1]
        val currentRoll = orientation[2]
        if (!currentPitch.isFinite() || !currentRoll.isFinite()) {
            return
        }
        if (basePitch == null || baseRoll == null) {
            basePitch = currentPitch
            baseRoll = currentRoll
        }

        val targetOffset = Offset(
            x = (currentRoll - (baseRoll ?: currentRoll)) * 45f,
            y = (currentPitch - (basePitch ?: currentPitch)) * 45f
        ).sanitize()
        val smoothing = 0.18f
        smoothParallax = Offset(
            x = smoothParallax.x + (targetOffset.x - smoothParallax.x) * smoothing,
            y = smoothParallax.y + (targetOffset.y - smoothParallax.y) * smoothing
        ).sanitize()

        if (!smoothParallax.x.isFinite() || !smoothParallax.y.isFinite()) {
            smoothParallax = Offset.Zero
            return
        }

        val current = _uiState.value.parallaxOffset
        if (abs(smoothParallax.x - current.x) < 0.15f && abs(smoothParallax.y - current.y) < 0.15f) {
            return
        }
        _uiState.update { it.copy(parallaxOffset = smoothParallax.sanitize()) }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private companion object {
        const val PARALLAX_UPDATE_INTERVAL_MS = 100L
    }

    override fun onCleared() {
        edgeLightJob?.cancel()
        sleepSoundJob?.cancel()
        stopClockTicker()
        unregisterRotationSensor()
        runCatching { appContext.unregisterReceiver(batteryReceiver) }
        runCatching { appContext.unregisterReceiver(alertReceiver) }
        locationJob?.cancel()
        locationRetryJob?.cancel()
        diagnosticsJob?.cancel()
        stopWeatherRefresh()
        mediaPlayer?.release()
        loudnessEnhancer?.release()
        stopSleepPlayback()
        mediaPlayer = null
        loudnessEnhancer = null
        super.onCleared()
    }
}

private const val SLEEP_SOUND_DURATION_MS = 60L * 60L * 1000L
private const val WEATHER_ROTATION_INTERVAL_SEC = 8L * 60L * 60L
private const val WEATHER_REFRESH_INTERVAL_MS = 30L * 60L * 1000L
private const val TIMER_ALERT_EDGE_MS = 5_000L
private const val BREAK_NUDGE_INTERVAL_SEC = 30 * 60
private const val BREAK_NUDGE_EDGE_MS = 10_000L

private fun Offset.sanitize(): Offset = Offset(
    x = x.takeIf { it.isFinite() } ?: 0f,
    y = y.takeIf { it.isFinite() } ?: 0f
)

private fun Int.floorMod(mod: Int): Int = ((this % mod) + mod) % mod
