package com.splitstay.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayDateTest {
    @Test
    fun formatsIsoDateAsDayMonthYear() {
        assertEquals("21-12-2026", displayDate("2026-12-21"))
    }

    @Test
    fun leavesBlankAndUnrecognizedValuesUnchanged() {
        assertEquals("", displayDate(""))
        assertEquals("Not recorded", displayDate("Not recorded"))
    }

    @Test
    fun keepsStoredDateInputUnmodified() {
        val storedDate = "2026-01-05"
        displayDate(storedDate)
        assertEquals("2026-01-05", storedDate)
    }
}
