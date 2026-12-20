package com.settle.focus

import com.settle.focus.ui.components.formatDurationTimer
import org.junit.Assert.assertEquals
import org.junit.Test

class FocusTimerMathTest {

    @Test
    fun formatDurationTimer_formatsMinutesAndSeconds() {
        assertEquals("00:00", formatDurationTimer(0L))
        assertEquals("00:01", formatDurationTimer(1_000L))
        assertEquals("01:00", formatDurationTimer(60_000L))
        assertEquals("45:00", formatDurationTimer(45 * 60_000L))
        assertEquals("1:00:00", formatDurationTimer(60 * 60_000L))
        assertEquals("1:30:05", formatDurationTimer((90 * 60 + 5) * 1_000L))
    }
}
