package com.example.mytime

import com.example.mytime.clock.ClockTicker.ClockTickerSideEffects
import com.example.mytime.clock.TimerEngine
import com.example.mytime.ui.ClockMode
import com.example.mytime.ui.ClockState
import com.example.mytime.ui.PomodoroPhase
import org.junit.Assert.assertEquals
import org.junit.Test

class TimerControlsTest {
    @Test fun changingDurationsPreservesRunningTimers() {
        val running = ClockState(timerRunning = true, countdownRemainingSeconds = 42, pomodoroRemainingSeconds = 17)
        assertEquals(42, TimerEngine.withCountdownMinutes(running, 2).countdownRemainingSeconds)
        assertEquals(17, TimerEngine.withFocusMinutes(running, 15).pomodoroRemainingSeconds)
        val paused = running.copy(timerRunning = false, pomodoroPhase = PomodoroPhase.BREAK)
        assertEquals(17, TimerEngine.withFocusMinutes(paused, 15).pomodoroRemainingSeconds)
        assertEquals(180, TimerEngine.withBreakMinutes(paused, 3).pomodoroRemainingSeconds)
    }

    @Test fun selectingPomodoroResetsFocusOnly() {
        val initial = ClockState(timerRunning = true, pomodoroPhase = PomodoroPhase.BREAK, pomodoroFocusMinutes = 20)
        assertEquals(
            initial.copy(clockMode = ClockMode.POMODORO, timerRunning = false, pomodoroPhase = PomodoroPhase.FOCUS,
                pomodoroRemainingSeconds = 1200, companionMessage = "ready"),
            TimerEngine.selectMode(initial, ClockMode.POMODORO, "ready")
        )
    }

    @Test fun countdownUsesAlarmInsteadOfReminder() {
        val tick = TimerEngine.ModeTickResult(ClockState(), TimerEngine.ModeMessage.COUNTDOWN_DONE, triggerSound = true)
        assertEquals(ClockTickerSideEffects(shouldStartTimerAlert = true), ClockTickerSideEffects.from(tick))
        val focus = tick.copy(message = TimerEngine.ModeMessage.FOCUS_DONE)
        assertEquals(ClockTickerSideEffects(shouldPlayReminder = true), ClockTickerSideEffects.from(focus))
    }
}
