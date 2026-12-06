package com.sudiplun.notes.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.TimeZone

class DateSectionsTest {
    private fun item(id: String, at: Long) = Item(id = id, text = id, at = at)

    @Test
    fun groupsNotesByLocalDateInNewestFirstOrder() {
        val sections =
            DateSections.sections(
                listOf(
                    item("late", 86_400_000L + 2_000L),
                    item("early", 86_400_000L),
                    item("previous", 0L),
                ),
                TimeZone.UTC,
            )

        assertEquals(2, sections.size)
        assertEquals(2, sections[0].notes.size)
        assertEquals(listOf("late", "early"), sections[0].notes.map { it.id })
        assertEquals(listOf("previous"), sections[1].notes.map { it.id })
    }

    @Test
    fun keepsNotesOnTheSameDayInOneSection() {
        val sections =
            DateSections.sections(listOf(item("one", 1_000L), item("two", 2_000L)), TimeZone.UTC)

        assertEquals(1, sections.size)
        assertEquals(listOf("one", "two"), sections[0].notes.map { it.id })
    }

    @Test
    fun rowIndexSkipsDateRowsAndJumpsToTheNearestOlderSection() {
        val newer = kotlinx.datetime.LocalDate(2024, 1, 2)
        val older = kotlinx.datetime.LocalDate(2024, 1, 1)
        val sections =
            listOf(
                DateSection(newer, listOf(item("new-1", 2L), item("new-2", 1L))),
                DateSection(older, listOf(item("old", 0L))),
            )

        assertEquals(0, DateSections.rowIndex(sections, newer))
        assertEquals(3, DateSections.rowIndex(sections, older))
        assertEquals(3, DateSections.rowIndex(sections, kotlinx.datetime.LocalDate(2023, 12, 31)))
        assertEquals(0, DateSections.rowIndex(sections, kotlinx.datetime.LocalDate(2024, 1, 3)))
    }

    @Test
    fun groupDateSettingDefaultsToOnAndReadsZeroAsOff() {
        assertTrue(GroupData.showDateTime(null))
        assertTrue(GroupData.showDateTime("{}"))
        assertTrue(GroupData.showDateTime("{\"date_time\":1}"))
        assertFalse(GroupData.showDateTime("{\"date_time\":0}"))
    }

    @Test
    fun groupNoteBorderSettingDefaultsToOnAndReadsZeroAsOff() {
        assertTrue(GroupData.noteBorder(null))
        assertTrue(GroupData.noteBorder("{}"))
        assertTrue(GroupData.noteBorder("{\"note_border\":1}"))
        assertFalse(GroupData.noteBorder("{\"note_border\":0}"))
    }

    @Test
    fun groupTaskModeDefaultsToOffAndWritesOne() {
        assertFalse(GroupData.taskMode(null))
        assertFalse(GroupData.taskMode("{}"))
        assertTrue(GroupData.taskMode("{\"task_mode\":1}"))

        val data = GroupData.setTaskMode("{\"date_time\":0}", true)

        assertTrue(GroupData.taskMode(data))
        assertFalse(GroupData.showDateTime(data))
    }

    @Test
    fun theGroupEditPageWritesBothSwitchesAndKeepsOtherSettings() {
        val data =
            GroupData.setSettings("{\"task_mode\":1}", showDateTime = false, noteBorder = false)

        assertFalse(GroupData.showDateTime(data))
        assertFalse(GroupData.noteBorder(data))
        assertTrue(data.contains("\"task_mode\":1"))
    }
}
