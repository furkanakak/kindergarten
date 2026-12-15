package app.kres.shared.model

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LessonPlanRulesTest {
    @Test
    fun weekStartsOnMonday() {
        val monday = LocalDate(2026, 12, 21)
        for (offset in 0..6) {
            val day = LocalDate(2026, 12, 21 + offset)
            assertEquals(monday, LessonPlanRules.weekStart(day), "$day")
        }
        // Yıl ve ay sınırında da pazartesiye döner.
        assertEquals(LocalDate(2025, 12, 29), LessonPlanRules.weekStart(LocalDate(2026, 1, 3)))
        assertEquals(LocalDate(2026, 12, 27), LessonPlanRules.weekEnd(monday))
    }

    @Test
    fun schoolDaysAreMondayToFriday() {
        val days = LessonPlanRules.days(LocalDate(2026, 12, 21))
        assertEquals((21..25).map { LocalDate(2026, 12, it) }, days)
        assertTrue(days.all(LessonPlanRules::isSchoolDay))
        assertFalse(LessonPlanRules.isSchoolDay(LocalDate(2026, 12, 26)))
        assertFalse(LessonPlanRules.isSchoolDay(LocalDate(2026, 12, 27)))
    }

    @Test
    fun timesAreHourMinute() {
        listOf("00:00", "09:30", "23:59").forEach { assertTrue(LessonPlanRules.isTime(it), it) }
        listOf("9:30", "24:00", "12:60", "12.30", "", "12:30:00").forEach { assertFalse(LessonPlanRules.isTime(it), it) }
    }
}
