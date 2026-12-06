package com.sudiplun.notes.core

expect fun formatFullDate(year: Int, month: Int, day: Int): String

expect fun formatDateTime(epochMillis: Long, timeFormat: String): String

expect fun formatTime(epochMillis: Long, timeFormat: String): String

expect fun formatGroupDateTitle(): String

internal fun is24HourFormat(timeFormat: String): Boolean =
    timeFormat == "H24" || timeFormat == "24"
