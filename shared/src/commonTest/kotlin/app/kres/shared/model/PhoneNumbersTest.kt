package app.kres.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhoneNumbersTest {
    private val tr = PhoneNumbers.byIso("TR")!!
    private val de = PhoneNumbers.byIso("DE")!!

    @Test
    fun formats_per_country_and_generic() {
        assertEquals("532 111 22 33", PhoneNumbers.format(tr, "5321112233"))
        assertEquals("532 11", PhoneNumbers.format(tr, "53211"))
        assertEquals("151 2345 6789", PhoneNumbers.format(de, "15123456789"))
        assertEquals("612 345 678", PhoneNumbers.format(PhoneNumbers.byIso("AL")!!, "612345678"))
        assertEquals("", PhoneNumbers.format(tr, ""))
    }

    @Test
    fun validates_length_and_mobile_start_and_drops_trunk_zero() {
        assertTrue(PhoneNumbers.isValid(tr, "0532 111 22 33"))
        assertFalse(PhoneNumbers.isValid(tr, "0212 111 22 33"), "Türkiye'de yalnızca cep numarası")
        assertFalse(PhoneNumbers.isValid(tr, "532 111"))
        assertTrue(PhoneNumbers.isValid(de, "0151 2345 6789"))
        assertEquals("+90 532 111 22 33", PhoneNumbers.international(tr, "05321112233"))
        assertNull(PhoneNumbers.international(de, "12"))
    }

    @Test
    fun parses_stored_numbers_and_defaults_from_time_zone() {
        assertEquals(tr to "5321112233", PhoneNumbers.parse("+905321112233"))
        assertEquals(de to "15123456789", PhoneNumbers.parse("+49 151 2345 6789"))
        val kz = PhoneNumbers.byIso("KZ")!!
        assertEquals("KZ", PhoneNumbers.parse("+77011234567", fallback = kz).first.iso)
        assertEquals("DE", PhoneNumbers.countryForTimeZone("Europe/Berlin").iso)
        assertEquals("TR", PhoneNumbers.countryForTimeZone("Mars/Base").iso)
        assertEquals("TR", PhoneNumbers.countryForTimeZone(null).iso)
    }

    @Test
    fun flags_from_country_and_language() {
        assertEquals("🇹🇷", PhoneNumbers.flagOf("TR"))
        assertEquals(PhoneNumbers.flagOf("GB"), languageFlag("en"))
        assertEquals(PhoneNumbers.flagOf("US"), languageFlag("en-US"))
        assertEquals("", languageFlag("xx"))
    }
}
