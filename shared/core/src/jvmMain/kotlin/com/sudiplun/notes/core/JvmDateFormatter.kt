package com.sudiplun.notes.core

import java.text.DateFormat
import java.util.Calendar

actual fun formatFullDate(year: Int, month: Int, day: Int): String {
    val calendar = Calendar.getInstance().apply {
        set(year, month - 1, day)
    }
    return DateFormat.getDateInstance(DateFormat.LONG).format(calendar.time)
}
