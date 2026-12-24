package com.example.mytime.ui.theme

import android.graphics.RectF
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.motionEventSpy
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mytime.R
import com.example.mytime.cat.CatAttention
import com.example.mytime.cat.FilamentCatOverlay
import com.example.mytime.ui.ClockFont
import com.example.mytime.ui.ClockMode
import com.example.mytime.ui.ClockState
import com.example.mytime.ui.ParticleWeather
import com.example.mytime.ui.SleepSoundMode
import com.example.mytime.ui.ThemePreset
import com.example.mytime.ui.UiFontFamily
import com.example.mytime.ui.effectiveEdgeLightMode
import kotlin.math.roundToInt

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun FlipClockScreen(
    state: ClockState,
    onPlayAudio: () -> Unit,
    onOpenSettings: () -> Unit,
    onCloseSettings: () -> Unit,
    onRetryLocation: () -> Unit,
    onSelectFont: (ClockFont) -> Unit,
    onToggleParallax: (Boolean) -> Unit,
    onToggleParticleWeatherAuto: (Boolean) -> Unit,
    onSelectParticleWeather: (ParticleWeather) -> Unit,
    onToggleCats: (Boolean) -> Unit,
    onToggle24HourFormat: (Boolean) -> Unit,
    onSetClockMode: (ClockMode) -> Unit,
    onToggleModeRunning: () -> Unit,
    onResetMode: () -> Unit,
    onSetPomodoroFocus: (Int) -> Unit,
    onSetPomodoroBreak: (Int) -> Unit,
    onSetCountdown: (Int) -> Unit,
    onToggleDailyAlarm: (Boolean) -> Unit,
    onSetDailyAlarmHour: (Int) -> Unit,
    onSetDailyAlarmMinute: (Int) -> Unit,
    onSnoozeDailyAlarm: () -> Unit,
    onDismissDailyAlarm: () -> Unit,
    onRepeatCountdownTimer: () -> Unit,
    onDismissTimerAlert: () -> Unit,
    onSetThemePreset: (ThemePreset) -> Unit,
    onSelectSleepSound: (SleepSoundMode) -> Unit,
    onToggleWhiteNoise: (Boolean) -> Unit,
) {
    var timeRect by remember { mutableStateOf(RectF()) }
    var overlayInfo by remember { mutableStateOf<OverlayInfo?>(null) }
    var shouldScrollToAlarmSettings by remember { mutableStateOf(false) }
    val settingsDim = if (state.isSettingsVisible) 0.34f else 1f
    val safeParallax = state.parallaxOffset.sanitize()
    val themePresetTitle = stringResource(id = R.string.settings_theme_preset)
    val autoPresetInfo = stringResource(id = R.string.theme_info_auto)
    val focusPresetInfo = stringResource(id = R.string.theme_info_focus)
    val playfulPresetInfo = stringResource(id = R.string.theme_info_playful)
    val serenePresetInfo = stringResource(id = R.string.theme_info_serene)
    val nightPresetInfo = stringResource(id = R.string.theme_info_night)
    // Night-specific artwork and dimmed effects are a property of the Night theme,
    // not of the current clock hour. AUTO selects this theme at night by itself.
    val isNightTheme = state.activeThemePreset == ThemePreset.NIGHT

    val glassWeather = rememberGlassWeather(state)
    val attention = remember { CatAttention() }
    val observeCat = if (state.isCatSystemEnabled && !state.isSettingsVisible) {
        Modifier.motionEventSpy(attention::observe)
    } else Modifier
    GlassScene(night = isNightTheme, modifier = observeCat) {
        // 1. 背景层
        val backgroundModifier = Modifier
            .fillMaxSize()
            .graphicsLayer(
                scaleX = 1.25f,
                scaleY = 1.25f,
                rotationX = (-safeParallax.y * 0.05f).coerceIn(-5f, 5f),
                rotationY = (safeParallax.x * 0.05f).coerceIn(-5f, 5f)
            )
            .offset {
                IntOffset(
                    (-safeParallax.x * 0.3f).roundToInt(),
                    (-safeParallax.y * 0.3f).roundToInt()
                )
            }
            .alpha(if (state.isSettingsVisible) 0.24f else if (isNightTheme) 0.9f else 0.6f)

        state.backgroundRes?.let { resId ->
            Image(
                painter = painterResource(id = resId),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = backgroundModifier,
                colorFilter = ColorFilter.tint(
                    Color.Black.copy(alpha = if (isNightTheme) 0.18f else 0.5f),
                    BlendMode.Multiply
                )
            )
        }

        Box(
            modifier = Modifier.alpha(
                if (state.isSettingsVisible) 0.22f else if (state.useNightWeatherBackdrop) 0.55f else 1f
            )
        ) {
            SeamlessParticleLayer(
                state.particleWeather, state.useNightWeatherBackdrop,
                state.currentHour24 + (state.minute.toIntOrNull() ?: 0) / 60f,
                !state.isParticleWeatherAuto, state.weatherScene, glassWeather
            )
        }

        FilamentCatOverlay(
            attention = attention,
            enabled = state.isCatSystemEnabled,
            weather = state.particleWeather,
            theme = state.activeThemePreset,
            forbiddenRect = timeRect,
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (state.isSettingsVisible) 0.18f else 1f)
        )

        // Keep the clock inside the smaller of the screen inset and the gap to adjacent controls.
        val mainDisplayTransform = Modifier.graphicsLayer {
            val room = minOf(UiMetrics.ScreenInset, UiMetrics.Gap).toPx()
            rotationX = (-safeParallax.y * 0.35f).coerceIn(-8f, 8f)
            rotationY = (safeParallax.x * 0.35f).coerceIn(-8f, 8f)
            cameraDistance = maxOf(15f * density, size.maxDimension * 12f)
            translationX = clockShift(safeParallax.x, state.burnInOffset.x, room)
            translationY = clockShift(safeParallax.y, state.burnInOffset.y, room)
        }

        CompositionLocalProvider(LocalGlassWeather provides glassWeather) {
            ClockContent(
                state = state,
                onPlayAudio = onPlayAudio,
                onToggleSettings = onOpenSettings,
                onOpenAlarmSettings = { shouldScrollToAlarmSettings = true; onOpenSettings() },
                onSetClockMode = onSetClockMode,
                onToggleModeRunning = onToggleModeRunning,
                onResetMode = onResetMode,
                onSetPomodoroFocus = onSetPomodoroFocus,
                onSetPomodoroBreak = onSetPomodoroBreak,
                onSetCountdown = onSetCountdown,
                mainDisplayModifier = mainDisplayTransform,
                onTimeBoundsChanged = { timeRect = it },
                modifier = Modifier.alpha(settingsDim)
            )
        }

        if (!state.isSettingsVisible) GlassWeatherOverlay(glassWeather)

        SettingsMenu(
            visible = state.isSettingsVisible,
            state = state,
            shouldScrollToAlarmSettings = shouldScrollToAlarmSettings,
            onAlarmSettingsScrollHandled = { shouldScrollToAlarmSettings = false },
            onClose = onCloseSettings,
            onRetryLocation = onRetryLocation,
            onSelectFont = onSelectFont,
            onToggleParallax = onToggleParallax,
            onToggleParticleWeatherAuto = onToggleParticleWeatherAuto,
            onSelectParticleWeather = onSelectParticleWeather,
            onToggleCats = onToggleCats,
            onToggle24HourFormat = onToggle24HourFormat,
            onToggleDailyAlarm = onToggleDailyAlarm,
            onSetDailyAlarmHour = onSetDailyAlarmHour,
            onSetDailyAlarmMinute = onSetDailyAlarmMinute,
            onSetThemePreset = { preset ->
                onSetThemePreset(preset)
                overlayInfo = OverlayInfo(
                    title = themePresetTitle,
                    body = when (preset) {
                        ThemePreset.AUTO -> autoPresetInfo
                        ThemePreset.FOCUS -> focusPresetInfo
                        ThemePreset.PLAYFUL -> playfulPresetInfo
                        ThemePreset.SERENE -> serenePresetInfo
                        ThemePreset.NIGHT -> nightPresetInfo
                    }
                )
            },
            onSelectSleepSound = onSelectSleepSound,
            onToggleWhiteNoise = onToggleWhiteNoise
        )

        EdgeLightOverlay(
            mode = state.effectiveEdgeLightMode(),
            modifier = Modifier.fillMaxSize()
        )

        overlayInfo?.let { info ->
            ExplanationOverlay(
                info = info,
                onDismiss = { overlayInfo = null }
            )
        }

        if (state.isDailyAlarmRinging) {
            DailyAlarmDialog(
                state = state,
                onSnooze = onSnoozeDailyAlarm,
                onDismiss = onDismissDailyAlarm
            )
        }

        if (state.isTimerAlertRinging) {
            TimerAlertDialog(
                state = state,
                onRepeat = onRepeatCountdownTimer,
                onDismiss = onDismissTimerAlert
            )
        }
    }
}

internal data class OverlayInfo(
    val title: String,
    val body: String
)

@Composable
private fun ExplanationOverlay(
    info: OverlayInfo,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xCC07111A))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        SettingsPanelSurface(
            modifier = Modifier
                .padding(horizontal = 26.dp)
                .fillMaxWidth(0.82f)
                .clickable(onClick = onDismiss),
            shape = RoundedCornerShape(30.dp),
            padding = PaddingValues(horizontal = 22.dp, vertical = 20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = info.title,
                    color = LiquidGlassText,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = UiFontFamily
                )
                Text(
                    text = info.body,
                    color = LiquidGlassText.copy(alpha = 0.78f),
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    fontFamily = UiFontFamily
                )
                Text(
                    text = stringResource(id = R.string.tap_anywhere_to_close),
                    color = LiquidGlassText.copy(alpha = 0.48f),
                    fontSize = 12.sp,
                    fontFamily = UiFontFamily
                )
            }
        }
    }
}





@Composable
internal fun AudioButton(onClick: () -> Unit, modifier: Modifier) {
    LiquidGlassSurface(
        modifier = modifier
            .size(58.dp)
            .clickable(onClick = onClick),
        shape = CircleShape,
        padding = PaddingValues(0.dp),
        highlightAlpha = 0.22f
    ) {
        Image(
            painter = painterResource(id = R.drawable.cat_icon),
            contentDescription = stringResource(id = R.string.cd_play_sound),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(38.dp)
                .align(Alignment.Center)
                .clip(RoundedCornerShape(11.dp))
        )
    }
}

private fun Offset.sanitize(): Offset = Offset(
    x = x.takeIf { it.isFinite() } ?: 0f,
    y = y.takeIf { it.isFinite() } ?: 0f
)

internal fun Modifier.reportBounds(onBoundsChanged: (RectF) -> Unit): Modifier {
    return onGloballyPositioned { coordinates ->
        val rect = coordinates.boundsInRoot()
        onBoundsChanged(RectF(rect.left, rect.top, rect.right, rect.bottom))
    }
}

internal fun Int.floorMod(mod: Int): Int = ((this % mod) + mod) % mod

internal fun clockShift(tilt: Float, burnIn: Float, room: Float): Float {
    val limit = room * 0.65f
    return (tilt * 1.2f + burnIn).coerceIn(-limit, limit)
}
