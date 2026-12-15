package app.kres.shared.model

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DayLockTest {
    private val today = LocalDate(2026, 12, 15)

    @Test
    fun onlyTodayIsEditable() {
        assertTrue(DayLock.isEditable(today, today))
        assertFalse(DayLock.isEditable(LocalDate(2026, 12, 14), today))
        assertFalse(DayLock.isEditable(LocalDate(2026, 12, 16), today))
    }

    @Test
    fun pastDaysAreLockedFutureDaysAreNot() {
        assertTrue(DayLock.isLocked(LocalDate(2026, 12, 14), today))
        assertFalse(DayLock.isLocked(today, today))
        assertFalse(DayLock.isLocked(LocalDate(2026, 12, 16), today))
    }
}
