package app.kres.app.ui.common

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FormatTest {
    @Test
    fun moneyIsFormattedInTurkishStyle() {
        assertEquals("₺12.500,00", Format.money(1_250_000))
        assertEquals("₺0,05", Format.money(5))
        assertEquals("₺1.234.567,89", Format.money(123_456_789))
    }

    @Test
    fun moneyInputIsParsedToKurus() {
        assertEquals(1_250_000, Format.parseMoney("12.500,00"))
        assertEquals(1_250_000, Format.parseMoney("12500"))
        assertEquals(1_250_050, Format.parseMoney("₺12.500,5"))
        assertNull(Format.parseMoney("12,345"))
        assertNull(Format.parseMoney("abc"))
    }

    @Test
    fun dateInputRoundTrips() {
        val date = LocalDate(2026, 12, 4)
        assertEquals("04.12.2026", Format.dateInput(date))
        assertEquals(date, Format.parseDate("04.12.2026"))
        assertNull(Format.parseDate("31.02.2026"))
        assertNull(Format.parseDate("2026-12-04"))
    }

    @Test
    fun timeValidation() {
        assertTrue(Format.isValidTime("09:30"))
        assertFalse(Format.isValidTime("9:30"))
        assertFalse(Format.isValidTime("24:00"))
    }

    @Test
    fun napDuration() {
        assertEquals("Uyumadı", Format.napMinutes(0))
        assertEquals("45 dk", Format.napMinutes(45))
        assertEquals("1 saat 30 dk", Format.napMinutes(90))
    }

    @Test
    fun turkishDayAndMonthNames() {
        assertEquals("14 Aralık Pazartesi", Format.dayWithName(LocalDate(2026, 12, 14)))
    }
}
