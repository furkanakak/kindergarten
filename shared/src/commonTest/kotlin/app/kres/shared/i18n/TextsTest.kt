package app.kres.shared.i18n

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextsTest {

    @AfterTest
    fun reset() = Texts.use(Texts.DEFAULT_LOCALE)

    private val key = TextKey("test.selam", "Merhaba {0}, {1} yeni mesaj")

    @Test
    fun format_fills_placeholders_and_keeps_missing_ones() {
        assertEquals("Merhaba Ayşe, 3 yeni mesaj", key("Ayşe", 3))
        assertEquals("Merhaba Ayşe, {1} yeni mesaj", key("Ayşe"))
        assertEquals("Merhaba {0}, {1} yeni mesaj", key())
    }

    @Test
    fun placeholders_count_distinct_indexes() {
        assertEquals(2, key.placeholderCount)
        assertEquals(1, Texts.placeholders("{0} ve {0}"))
        assertEquals(0, Texts.placeholders("düz metin"))
    }

    @Test
    fun remote_override_wins_over_embedded_and_default() {
        Texts.use("tr", mapOf("test.selam" to "Selam {0}"))
        assertEquals("Selam Can", key("Can"))
        assertEquals("tr", Texts.locale)
    }

    @Test
    fun embedded_english_is_used_and_missing_keys_fall_back_to_turkish() {
        Texts.use("en")
        assertEquals("Sign in", AppText.authGirisYap())
        assertEquals(key.default, Texts.resolve(key))
    }

    @Test
    fun regional_locale_falls_back_to_base_language() {
        Texts.use("en-GB")
        assertEquals("Sign in", AppText.authGirisYap())
        assertEquals("en-GB", Texts.locale)
        assertTrue(EmbeddedTexts.forLocale("de").isEmpty())
    }

    @Test
    fun embedded_locales_start_with_turkish() {
        assertEquals("tr", EmbeddedTexts.locales.first())
        assertTrue("en" in EmbeddedTexts.locales)
    }

    @Test
    fun app_text_ids_are_unique_and_well_formed() {
        val ids = AppText.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "Yinelenen metin anahtarı")
        val pattern = Regex("^[a-z0-9_]+\\.[a-z0-9_.]+$")
        ids.forEach { assertTrue(pattern.matches(it), it) }
        AppText.all.forEach { assertTrue(it.default.isNotBlank(), it.id) }
    }

    @Test
    fun english_pack_only_contains_known_keys_with_matching_placeholders() {
        val known = AppText.all.associateBy { it.id }
        EmbeddedTexts.forLocale("en").forEach { (id, value) ->
            val k = known[id]
            assertTrue(k != null, "Bilinmeyen anahtar: $id")
            assertEquals(k.placeholderCount, Texts.placeholders(value), id)
        }
    }

    @Test
    fun language_code_validation_and_base() {
        assertTrue(LanguageCode.isValid("tr"))
        assertTrue(LanguageCode.isValid("pt-BR"))
        assertFalse(LanguageCode.isValid("TR"))
        assertFalse(LanguageCode.isValid("pt-br"))
        assertFalse(LanguageCode.isValid("eng"))
        assertEquals("pt", LanguageCode.base("pt-BR"))
        assertEquals("tr", LanguageCode.base("tr"))
    }

    @Test
    fun text_key_prints_its_id() {
        assertEquals("test.selam", key.toString())
    }
}
