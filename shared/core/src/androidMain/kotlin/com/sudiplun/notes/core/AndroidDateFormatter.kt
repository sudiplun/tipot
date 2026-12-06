package com.sudiplun.notes.core

import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

actual fun formatFullDate(year: Int, month: Int, day: Int): String {
    val calendar = Calendar.getInstance().apply {
        set(year, month - 1, day)
    }
    return DateFormat.getDateInstance(DateFormat.LONG).format(calendar.time)
}

actual fun formatDateTime(epochMillis: Long, timeFormat: String): String {
    val pattern = if (is24HourFormat(timeFormat)) "MMM d, yyyy HH:mm" else "MMM d, yyyy h:mm a"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(epochMillis))
}

actual fun formatTime(epochMillis: Long, timeFormat: String): String {
    val pattern = if (is24HourFormat(timeFormat)) "HH:mm" else "hh:mm a"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(epochMillis))
}

actual fun formatGroupDateTitle(): String =
    SimpleDateFormat("MMM dd, EEEE", Locale.getDefault()).format(Date())
