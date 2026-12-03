package com.sudiplun.notes.core.model

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** One day's notes, in the order the store returned them (newest first). */
data class DateSection(val date: LocalDate, val notes: List<Item>)

/**
 * Port of the date rows that Flutter builds in `PageItems._addItemsToDisplayList`:
 * notes are grouped by their local calendar day and a date row is rendered above
 * each group when the group has Date/Time enabled.
 */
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

    /**
     * Lazy-list row of the first section at or before [date]: one date row plus
     * every note above it. A date older than the list jumps to the last
     * section; a future date jumps to the first.
     */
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
