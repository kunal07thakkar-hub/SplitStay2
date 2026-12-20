package com.splitstay.app.util

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val storedDateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
private val displayDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MM-yyyy")

/**
 * Formats stored ISO dates for display without changing the value persisted in Firestore.
 * Unknown or empty values are returned unchanged.
 */
fun displayDate(value: String): String {
    if (value.isBlank()) return value
    return try {
        LocalDate.parse(value, storedDateFormatter).format(displayDateFormatter)
    } catch (_: DateTimeParseException) {
        value
    }
}

/** Formats timestamps with the same day-month-year order used by date fields. */
fun displayDateTime(value: Date): String =
    SimpleDateFormat("dd-MM-yyyy, hh:mm a", Locale.getDefault()).format(value)
