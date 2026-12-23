package com.example.mytime

import com.example.mytime.clock.ClockLabels
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class ClockLabelsTest {
    @Test fun refreshesAtNoonMidnightAndLocaleChange() {
        val labels = ClockLabels()
        val morning = ZonedDateTime.parse("2026-01-01T11:59:59Z")
        labels.update(morning, Locale.US)
        val date = labels.date
        assertEquals("AM", labels.amPm)
        labels.update(morning.plusSeconds(1), Locale.US)
        assertSame(date, labels.date)
        assertEquals("PM", labels.amPm)
        val midnight = morning.plusHours(12).plusSeconds(1)
        labels.update(midnight, Locale.US)
        assertNotEquals(date, labels.date)
        assertEquals("Friday", labels.dayOfWeek)
        labels.update(midnight, Locale.FRANCE)
        assertEquals("vendredi", labels.dayOfWeek)
    }
}
