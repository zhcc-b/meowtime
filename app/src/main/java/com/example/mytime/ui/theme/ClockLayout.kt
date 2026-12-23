package com.example.mytime.ui.theme

import android.content.res.Configuration
import android.graphics.RectF
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mytime.R
import com.example.mytime.ui.ClockMode
import com.example.mytime.ui.ClockState
import com.example.mytime.ui.PomodoroPhase
import com.example.mytime.ui.UiFontFamily
import com.example.mytime.ui.profile

@Composable
internal fun ClockContent(
    state: ClockState,
    onPlayAudio: () -> Unit,
    onToggleSettings: () -> Unit,
    onOpenAlarmSettings: () -> Unit,
    onSetClockMode: (ClockMode) -> Unit,
    onToggleModeRunning: () -> Unit,
    onResetMode: () -> Unit,
    onSetPomodoroFocus: (Int) -> Unit,
    onSetPomodoroBreak: (Int) -> Unit,
    onSetCountdown: (Int) -> Unit,
    mainDisplayModifier: Modifier = Modifier,
    onTimeBoundsChanged: (RectF) -> Unit,
    modifier: Modifier = Modifier
) {
    val configuration = LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isCompactPortrait = !isLandscape && screenWidth < 430
    val baseFontSize = ((screenWidth / 8).coerceAtLeast(32) * 1.48f) * state.selectedFont.sizeMultiplier
    val quietLayout = state.activeThemePreset.profile().quietLayout || state.currentHour24 >= 23 || state.currentHour24 < 7

    val alpha by animateFloatAsState(
        targetValue = 0.96f * state.activeThemePreset.profile().dimStrength,
        animationSpec = tween(1000),
        label = "burnInAlpha"
    )

    Box(
        modifier = Modifier
            .then(modifier)
            .fillMaxSize()
            .alpha(alpha)
            .padding(horizontal = UiMetrics.ScreenInset, vertical = UiMetrics.ScreenInset)
    ) {
        if (isLandscape) {
            val displayModifier = Modifier
                .then(mainDisplayModifier)
                .reportBounds(onTimeBoundsChanged)

            LandscapeClockContent(
                state = state,
                baseFontSize = baseFontSize,
                displayModifier = displayModifier,
                onToggleSettings = onToggleSettings,
                onOpenAlarmSettings = onOpenAlarmSettings,
                onSetClockMode = onSetClockMode,
                onToggleModeRunning = onToggleModeRunning,
                onResetMode = onResetMode,
                onSetPomodoroFocus = onSetPomodoroFocus,
                onSetPomodoroBreak = onSetPomodoroBreak,
                onSetCountdown = onSetCountdown,
                onPlayAudio = onPlayAudio
            )
            return@Box
        }

        val displayModifier = Modifier
            .then(mainDisplayModifier)
            .reportBounds(onTimeBoundsChanged)

        PortraitClockContent(
            state = state,
            baseFontSize = baseFontSize,
            quietLayout = quietLayout,
            isCompactPortrait = isCompactPortrait,
            displayModifier = displayModifier,
            onPlayAudio = onPlayAudio,
            onToggleSettings = onToggleSettings,
            onOpenAlarmSettings = onOpenAlarmSettings,
            onSetClockMode = onSetClockMode,
            onToggleModeRunning = onToggleModeRunning,
            onResetMode = onResetMode,
            onSetPomodoroFocus = onSetPomodoroFocus,
            onSetPomodoroBreak = onSetPomodoroBreak,
            onSetCountdown = onSetCountdown
        )
    }
}

@Composable
private fun ModeSwitcherRow(
    state: ClockState,
    onSetClockMode: (ClockMode) -> Unit,
    modifier: Modifier = Modifier
) {
    GlassModeDock(state.clockMode, onSetClockMode, modifier.fillMaxWidth())
}

@Composable
private fun PortraitClockContent(
    state: ClockState,
    baseFontSize: Float,
    quietLayout: Boolean,
    isCompactPortrait: Boolean,
    displayModifier: Modifier,
    onPlayAudio: () -> Unit,
    onToggleSettings: () -> Unit,
    onOpenAlarmSettings: () -> Unit,
    onSetClockMode: (ClockMode) -> Unit,
    onToggleModeRunning: () -> Unit,
    onResetMode: () -> Unit,
    onSetPomodoroFocus: (Int) -> Unit,
    onSetPomodoroBreak: (Int) -> Unit,
    onSetCountdown: (Int) -> Unit
) {
    var controlsCollapsed by remember(state.clockMode) { mutableStateOf(false) }
    val portraitMainSize = baseFontSize * if (isCompactPortrait) 0.98f else 1.06f
    LaunchedEffect(state.clockMode, state.timerRunning) {
        controlsCollapsed = state.clockMode != ClockMode.CLOCK && state.timerRunning
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(UiMetrics.Gap)
        ) {
            PortraitHeader(state.weatherHeader(), state.batteryLevel, state.isCharging, onToggleSettings)

            ModeSwitcherRow(
                state = state,
                onSetClockMode = onSetClockMode,
                modifier = Modifier.fillMaxWidth()
            )


            MainTimeDisplay(
                state = state,
                baseSize = portraitMainSize,
                modifier = displayModifier,
                showSeconds = false
            )


            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(UiMetrics.Gap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PortraitSecondsCard(
                    state = state,
                    minuteReferenceSize = portraitMainSize,
                    modifier = Modifier.weight(0.34f).fillMaxHeight()
                )
                ThemePresetPill(
                    label = stringResource(id = R.string.current_preset_label, state.activeThemePreset.label()),
                    modifier = Modifier.weight(0.66f).fillMaxHeight()
                )
            }

            if (state.clockMode == ClockMode.CLOCK && state.hourlyForecast.isNotEmpty()) {
                HourlyForecastCard(
                    hourlyForecast = state.hourlyForecast,
                    fullWidth = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (state.clockMode != ClockMode.CLOCK) {
                Spacer(modifier = Modifier.height(10.dp))
                if (controlsCollapsed) {
                    RunningControlOrb(
                        state = state,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        onExpand = { controlsCollapsed = false }
                    )
                } else {
                    ModeControlPanel(
                        state = state,
                        onToggleModeRunning = onToggleModeRunning,
                        onResetMode = onResetMode,
                        onSetPomodoroFocus = onSetPomodoroFocus,
                        onSetPomodoroBreak = onSetPomodoroBreak,
                        onSetCountdown = onSetCountdown,
                        compact = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            CompanionStatusCard(
                state = state,
                quietLayout = quietLayout,
                compact = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(UiMetrics.SmallGap))
        }
        // Reserve a separate footer for audio; the cat keeps the centre of the screen.
        Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.BottomStart) {
            if (state.isSoundButtonVisible) AudioButton(onPlayAudio, Modifier)
            if (state.dailyAlarmEnabled) DailyAlarmHint(state, onOpenAlarmSettings, Modifier.align(Alignment.BottomEnd))
        }
    }
}

@Composable
private fun PomodoroInfoCard(state: ClockState, modifier: Modifier = Modifier) {
    val nextPomodoroLabel = stringResource(id = R.string.next_pomodoro_in, state.pomodoroFocusMinutes)
    val currentRemaining = when (state.clockMode) {
        ClockMode.POMODORO -> formatCountdownLabel(state.pomodoroRemainingSeconds)
        ClockMode.COUNTDOWN -> formatCountdownLabel(state.countdownRemainingSeconds)
        else -> formatCountdownLabel(state.pomodoroFocusMinutes * 60)
    }
    val progress = when (state.clockMode) {
        ClockMode.POMODORO -> {
            val total = if (state.pomodoroPhase == PomodoroPhase.FOCUS) {
                state.pomodoroFocusMinutes * 60
            } else {
                state.pomodoroBreakMinutes * 60
            }
            1f - (state.pomodoroRemainingSeconds / total.coerceAtLeast(1).toFloat())
        }
        ClockMode.COUNTDOWN -> 1f - (state.countdownRemainingSeconds / (state.countdownDurationMinutes * 60).coerceAtLeast(1).toFloat())
        ClockMode.STOPWATCH -> (state.stopwatchElapsedSeconds % 3600) / 3600f
        ClockMode.CLOCK -> 0.38f
    }.coerceIn(0f, 1f)

    SettingsCardSurface(
        shape = RoundedCornerShape(28.dp),
        padding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ThemePresetPill(label = nextPomodoroLabel)
            Text(
                text = stringResource(id = R.string.current_remaining, currentRemaining),
                color = LiquidGlassText.copy(alpha = 0.9f),
                fontSize = 16.sp,
                fontFamily = UiFontFamily
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.10f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progress)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xFFD6EAFF).copy(alpha = 0.88f),
                                    Color(0xFF8CB9E8).copy(alpha = 0.72f)
                                )
                            )
                        )
                )
            }
            Text(
                text = state.modeHeadline(),
                color = LiquidGlassText.copy(alpha = 0.62f),
                fontSize = 13.sp,
                fontFamily = UiFontFamily
            )
        }
    }
}

@Composable
private fun PortraitSecondsCard(
    state: ClockState,
    minuteReferenceSize: Float,
    modifier: Modifier = Modifier
) {
    val display = remember(state) { state.timerDisplay() }
    SettingsCardSurface(
        shape = RoundedCornerShape(UiMetrics.CardRadius),
        padding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(id = R.string.seconds_label),
                color = LiquidGlassText.copy(alpha = 0.64f),
                fontSize = 11.sp,
                fontFamily = UiFontFamily
            )
            FlipDigit(
                value = display.second,
                font = state.selectedFont,
                fontSize = (minuteReferenceSize * 0.45f) * state.selectedFont.secondsScale,
                compact = true
            )
        }
    }
}

@Composable
private fun LandscapeClockContent(
    state: ClockState,
    baseFontSize: Float,
    displayModifier: Modifier,
    onToggleSettings: () -> Unit,
    onOpenAlarmSettings: () -> Unit,
    onSetClockMode: (ClockMode) -> Unit,
    onToggleModeRunning: () -> Unit,
    onResetMode: () -> Unit,
    onSetPomodoroFocus: (Int) -> Unit,
    onSetPomodoroBreak: (Int) -> Unit,
    onSetCountdown: (Int) -> Unit,
    onPlayAudio: () -> Unit
) {
    var controlsCollapsed by remember(state.clockMode) { mutableStateOf(false) }
    LaunchedEffect(state.clockMode, state.timerRunning) {
        controlsCollapsed = state.clockMode != ClockMode.CLOCK && state.timerRunning
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(state.clockMode) {
                var totalDrag = 0f
                detectHorizontalDragGestures(
                    onHorizontalDrag = { _, dragAmount ->
                        totalDrag += dragAmount
                    },
                    onDragCancel = { totalDrag = 0f },
                    onDragEnd = {
                        val modes = ClockMode.entries
                        val currentIndex = modes.indexOf(state.clockMode)
                        val nextMode = when {
                            totalDrag <= -72f && currentIndex < modes.lastIndex -> modes[currentIndex + 1]
                            totalDrag >= 72f && currentIndex > 0 -> modes[currentIndex - 1]
                            else -> null
                        }
                        if (nextMode != null) {
                            onSetClockMode(nextMode)
                        }
                        totalDrag = 0f
                    }
                )
            }
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(UiMetrics.Gap)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(UiMetrics.Gap), verticalAlignment = Alignment.Top) {
                LandscapeDateLocationBlock(state.weatherHeader(), Modifier.widthIn(max = 340.dp))
                Spacer(Modifier.weight(1f))
                ThemePresetPill(
                    stringResource(id = R.string.current_preset_compact, state.activeThemePreset.label()),
                    Modifier.heightIn(min = 58.dp),
                    shape = RoundedCornerShape(30.dp)
                )
                if (state.dailyAlarmEnabled) DailyAlarmHint(state, onOpenAlarmSettings)
                StatusControlCard(state.batteryLevel, state.isCharging, onToggleSettings, compact = true)
            }
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(UiMetrics.Gap)) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    MainTimeDisplay(state, baseFontSize * 1.30f, displayModifier.fillMaxWidth())
                }
                if (state.clockMode != ClockMode.CLOCK && !controlsCollapsed) {
                    Box(Modifier.width(260.dp).fillMaxHeight().clip(RoundedCornerShape(UiMetrics.CardRadius)).verticalScroll(rememberScrollState())) {
                        ModeControlPanel(state, onToggleModeRunning, onResetMode, onSetPomodoroFocus, onSetPomodoroBreak, onSetCountdown,
                            compact = true, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(UiMetrics.Gap), verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f)) {
                    if (state.isSoundButtonVisible) AudioButton(onPlayAudio, Modifier)
                }
                GlassModeDock(state.clockMode, onSetClockMode, Modifier.width(320.dp), compact = true)

                Box(Modifier.weight(1f), contentAlignment = Alignment.BottomEnd) {
                    if (state.clockMode == ClockMode.CLOCK && state.hourlyForecast.isNotEmpty()) {
                        HourlyForecastCard(state.hourlyForecast, modifier = Modifier.widthIn(max = 230.dp))
                    } else if (state.clockMode != ClockMode.CLOCK && controlsCollapsed) {
                        RunningControlOrb(state, onExpand = { controlsCollapsed = false })
                    }
                }
            }
        }
    }
}
