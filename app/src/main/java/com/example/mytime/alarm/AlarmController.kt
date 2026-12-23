package com.example.mytime.alarm

import android.content.Context
import com.example.mytime.R
import com.example.mytime.ui.AlertKind
import com.example.mytime.ui.AlertPlaybackService
import com.example.mytime.ui.ClockState
import com.example.mytime.ui.ClockStateReducers
import com.example.mytime.ui.EdgeLightMode
import com.example.mytime.ui.SystemAlarmScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal class AlarmController(
    private val appContext: Context,
    private val stateFlow: MutableStateFlow<ClockState>,
    private val showAlertLight: () -> Unit,
    private val clearEdgeLight: () -> Unit
) {
    fun refreshAlertState() {
        val now = System.currentTimeMillis()
        val prefs = SystemAlarmScheduler.preferences(appContext)
        val daily = prefs.getLong(AlertPlaybackService.untilKey(AlertKind.DAILY), 0) > now
        val timer = prefs.getLong(AlertPlaybackService.untilKey(AlertKind.TIMER), 0) > now
        val snooze = ((prefs.getLong("snoozeAt", 0) - now + 999) / 1000).coerceAtLeast(0).toInt()
        stateFlow.update { it.copy(isDailyAlarmRinging = daily, isTimerAlertRinging = timer, dailyAlarmSnoozeRemainingSeconds = snooze) }
        if (daily || timer) showAlertLight() else if (stateFlow.value.edgeLightMode == EdgeLightMode.TIMER_ALERT) clearEdgeLight()
    }

    fun configureSystemAlarm() {
        val state = stateFlow.value
        SystemAlarmScheduler.configure(appContext, state.dailyAlarmEnabled, state.dailyAlarmHour, state.dailyAlarmMinute)
    }

    private fun stopDailyAlarmSound() { AlertPlaybackService.stop(appContext, AlertKind.DAILY) }

    fun startTimerAlert() {
        AlertPlaybackService.ring(appContext, AlertKind.TIMER)
        showAlertLight()
        stateFlow.update { it.copy(isTimerAlertRinging = true, companionMessage = appContext.getString(R.string.timer_alert_now)) }
    }

    fun stopTimerAlertSound() { AlertPlaybackService.stop(appContext, AlertKind.TIMER) }

    fun snoozeDailyAlarm() {
        if (!SystemAlarmScheduler.snooze(appContext)) return
        stopDailyAlarmSound()
        clearEdgeLight()
        stateFlow.update {
            ClockStateReducers.snoozeDailyAlarmState(it, (SystemAlarmScheduler.SNOOZE_MS / 1000).toInt(), appContext.getString(R.string.alarm_snoozed_message))
        }
    }

    fun dismissDailyAlarm() {
        clearDailyAlarmSnooze()
        stopDailyAlarmSound()
        clearEdgeLight()
        stateFlow.update {
            ClockStateReducers.dismissDailyAlarmState(
                state = it,
                message = appContext.getString(R.string.alarm_dismissed_message)
            )
        }
    }

    private fun clearDailyAlarmSnooze() { SystemAlarmScheduler.cancel(appContext, true) }
}
