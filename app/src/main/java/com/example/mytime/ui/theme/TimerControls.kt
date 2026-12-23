package com.example.mytime.ui.theme

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mytime.R
import com.example.mytime.ui.ClockMode
import com.example.mytime.ui.ClockState
import com.example.mytime.ui.PomodoroPhase
import com.example.mytime.ui.UiFontFamily
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun RunningControlOrb(
    state: ClockState,
    modifier: Modifier = Modifier,
    onExpand: () -> Unit
) {
    val pulse = rememberInfiniteTransition(label = "controlPulse").animateFloat(
        initialValue = 0.94f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "controlPulseValue"
    )
    val halo = rememberInfiniteTransition(label = "controlHalo").animateFloat(
        initialValue = 0.72f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1700, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "controlHaloValue"
    )
    val label = when (state.clockMode) {
        ClockMode.POMODORO -> if (state.pomodoroPhase == PomodoroPhase.FOCUS) "Focus" else "Break"
        ClockMode.COUNTDOWN -> "Timer"
        ClockMode.STOPWATCH -> "Run"
        ClockMode.CLOCK -> ""
    }
    val progress = state.modeProgressFraction()

    Box(
        modifier = modifier
            .size(84.dp)
            .graphicsLayer(
                scaleX = pulse.value,
                scaleY = pulse.value
            )
            .clickable(onClick = onExpand),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val stroke = 5.dp.toPx()
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension / 2f - stroke
            val outerRadius = baseRadius * halo.value
            val innerRingRadius = baseRadius * 0.74f

            drawCircle(
                brush = Brush.radialGradient(
                    listOf(
                        Color(0xFFBFE3FF).copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = outerRadius * 1.1f
                ),
                radius = outerRadius * 1.1f,
                center = center
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.06f),
                radius = outerRadius,
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )
            drawCircle(
                color = Color(0xFFA8D6FF).copy(alpha = 0.14f),
                radius = outerRadius * 0.88f,
                center = center,
                style = Stroke(width = 2.2.dp.toPx())
            )
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(
                        Color.White.copy(alpha = 0.18f),
                        Color(0xFF1C2A39).copy(alpha = 0.86f)
                    ),
                    center = center,
                    radius = baseRadius
                ),
                radius = baseRadius,
                center = center
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.14f),
                radius = baseRadius,
                center = center,
                style = Stroke(width = stroke)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.10f),
                radius = innerRingRadius,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
            drawArc(
                color = Color.White.copy(alpha = 0.18f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(center.x - innerRingRadius, center.y - innerRingRadius),
                size = Size(innerRingRadius * 2f, innerRingRadius * 2f),
                style = Stroke(width = 1.4.dp.toPx())
            )
            drawArc(
                brush = Brush.sweepGradient(
                    listOf(
                        Color(0xFFDDF0FF),
                        Color(0xFFA5D1FF),
                        Color(0xFFDDF0FF)
                    )
                ),
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0.06f, 1f),
                useCenter = false,
                topLeft = Offset(center.x - baseRadius, center.y - baseRadius),
                size = Size(baseRadius * 2f, baseRadius * 2f),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            val dotAngle = Math.toRadians((360f * progress - 90f).toDouble())
            val dotCenter = Offset(
                x = center.x + kotlin.math.cos(dotAngle).toFloat() * baseRadius,
                y = center.y + kotlin.math.sin(dotAngle).toFloat() * baseRadius
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.92f),
                radius = 4.dp.toPx(),
                center = dotCenter
            )
            drawCircle(
                color = Color(0xFFB9E1FF).copy(alpha = 0.46f),
                radius = 8.dp.toPx(),
                center = dotCenter
            )
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(
                        Color(0xFFEAF7FF).copy(alpha = 0.95f),
                        Color(0xFFA7D8FF).copy(alpha = 0.55f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = baseRadius * 0.28f
                ),
                radius = baseRadius * 0.28f,
                center = center
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                color = LiquidGlassText.copy(alpha = 0.82f),
                fontFamily = UiFontFamily,
                fontSize = 11.sp
            )
            Text(
                text = when (state.clockMode) {
                    ClockMode.POMODORO -> formatCountdownLabel(state.pomodoroRemainingSeconds)
                    ClockMode.COUNTDOWN -> formatCountdownLabel(state.countdownRemainingSeconds)
                    ClockMode.STOPWATCH -> formatCountdownLabel(state.stopwatchElapsedSeconds)
                    ClockMode.CLOCK -> ""
                },
                color = LiquidGlassText,
                fontFamily = UiFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
internal fun ModeControlPanel(
    state: ClockState,
    onToggleModeRunning: () -> Unit,
    onResetMode: () -> Unit,
    onSetPomodoroFocus: (Int) -> Unit,
    onSetPomodoroBreak: (Int) -> Unit,
    onSetCountdown: (Int) -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    SettingsCardSurface(
        shape = RoundedCornerShape(24.dp),
        padding = PaddingValues(
            horizontal = if (compact) 14.dp else 16.dp,
            vertical = if (compact) 12.dp else 14.dp
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
        ) {
            Text(
                text = state.modeHeadline(),
                color = LiquidGlassText.copy(alpha = 0.92f),
                fontFamily = UiFontFamily,
                fontSize = if (compact) 14.sp else 15.sp
            )
            if (state.clockMode != ClockMode.CLOCK) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SettingsChip(selected = state.timerRunning, onClick = onToggleModeRunning, modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(id = if (state.timerRunning) R.string.mode_pause else R.string.mode_start),
                            color = LiquidGlassText,
                            fontFamily = UiFontFamily,
                            fontSize = if (compact) 12.sp else 13.sp
                        )
                    }
                    SettingsChip(selected = false, onClick = onResetMode, modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(id = R.string.mode_reset),
                            color = LiquidGlassText,
                            fontFamily = UiFontFamily,
                            fontSize = if (compact) 12.sp else 13.sp
                        )
                    }
                }
            }
            when (state.clockMode) {
                ClockMode.POMODORO -> {
                    if (compact) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            TimerWheelSettingRow(
                                label = stringResource(id = R.string.mode_focus_duration),
                                value = state.pomodoroFocusMinutes,
                                values = (5..90).toList(),
                                onSelected = onSetPomodoroFocus,
                                compact = true,
                                modifier = Modifier.weight(1f)
                            )
                            TimerWheelSettingRow(
                                label = stringResource(id = R.string.mode_break_duration),
                                value = state.pomodoroBreakMinutes,
                                values = (1..30).toList(),
                                onSelected = onSetPomodoroBreak,
                                compact = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        TimerWheelSettingRow(
                            label = stringResource(id = R.string.mode_focus_duration),
                            value = state.pomodoroFocusMinutes,
                            values = (5..90).toList(),
                            onSelected = onSetPomodoroFocus
                        )
                        TimerWheelSettingRow(
                            label = stringResource(id = R.string.mode_break_duration),
                            value = state.pomodoroBreakMinutes,
                            values = (1..30).toList(),
                            onSelected = onSetPomodoroBreak
                        )
                    }
                }
                ClockMode.COUNTDOWN -> {
                    TimerWheelSettingRow(
                        label = stringResource(id = R.string.mode_countdown_duration),
                        value = state.countdownDurationMinutes,
                        values = (1..180).toList(),
                        onSelected = onSetCountdown,
                        compact = compact
                    )
                }
                ClockMode.STOPWATCH -> {
                    Text(
                        text = stringResource(id = R.string.mode_stopwatch_stats, formatDurationWords(state.stopwatchElapsedSeconds)),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        color = LiquidGlassText.copy(alpha = 0.72f),
                        fontFamily = UiFontFamily,
                        fontSize = if (compact) 11.sp else 12.sp
                    )
                }
                ClockMode.CLOCK -> {
                    Text(
                        text = stringResource(id = R.string.mode_clock_hint),
                        color = LiquidGlassText.copy(alpha = 0.72f),
                        fontFamily = UiFontFamily,
                        fontSize = if (compact) 11.sp else 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun TimerWheelSettingRow(
    label: String,
    value: Int,
    values: List<Int>,
    onSelected: (Int) -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
    ) {
        Text(
            text = label,
            color = LiquidGlassText.copy(alpha = 0.66f),
            fontFamily = UiFontFamily,
            fontSize = if (compact) 10.sp else 11.sp,
            maxLines = 1
        )
        Row(
            modifier = Modifier.height(if (compact) 92.dp else 128.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TimeWheelColumn(
                values = values,
                selected = value,
                labelFormatter = { it.toString().padStart(2, '0') },
                onSelected = onSelected,
                compact = compact
            )
        }
    }
}

@Composable
internal fun CompanionStatusCard(
    state: ClockState,
    quietLayout: Boolean,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    SettingsCardSurface(
        shape = RoundedCornerShape(UiMetrics.CardRadius),
        padding = PaddingValues(
            horizontal = if (compact) 14.dp else 16.dp,
            vertical = if (compact) 10.dp else 12.dp
        ),
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(UiMetrics.SmallGap)) {
            Text(
                text = state.companionMessage.ifBlank { state.defaultCompanionMessage() },
                color = LiquidGlassText.copy(alpha = 0.9f),
                fontFamily = UiFontFamily,
                fontSize = if (compact) 12.sp else 13.sp
            )
            if (!quietLayout) {
                Text(
                    text = stringResource(
                        id = R.string.focus_stats,
                        formatDurationWords(state.focusedSecondsToday),
                        state.completedPomodoros,
                        state.completedBreaks
                    ),
                    color = LiquidGlassText.copy(alpha = 0.62f),
                    fontFamily = UiFontFamily,
                    fontSize = if (compact) 10.sp else 11.sp
                )
            }
        }
    }
}
