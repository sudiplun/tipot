package com.sudiplun.notes.core.model

import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

data class DateSection(val date: LocalDate, val notes: List<Item>)

object DateSections {
    fun sections(
        items: List<Item>,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): List<DateSection> {
        val groups = linkedMapOf<LocalDate, MutableList<Item>>()
        for (item in items) {
            val date = Instant.fromEpochMilliseconds(item.at)
                .toLocalDateTime(timeZone)
                .date
            groups.getOrPut(date) { mutableListOf() }.add(item)
        }
        return groups.map { DateSection(it.key, it.value) }
    }

    fun rowIndex(sections: List<DateSection>, date: LocalDate): Int {
        var index = 0
        var last = 0
        for (section in sections) {
            last = index
            if (section.date <= date) return index
            index += 1 + section.notes.size
        }
        return last
    }
}
