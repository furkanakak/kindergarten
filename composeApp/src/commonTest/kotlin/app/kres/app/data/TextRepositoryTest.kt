package app.kres.app.data

import app.kres.app.data.network.ApiException
import app.kres.app.data.repository.TextRepository
import app.kres.app.data.repository.TextSource
import app.kres.app.data.storage.InMemoryCacheStore
import app.kres.shared.i18n.AppText
import app.kres.shared.i18n.LanguageDto
import app.kres.shared.i18n.TextPackDto
import app.kres.shared.i18n.Texts
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextRepositoryTest {

    private class FakeSource : TextSource {
        var languages = listOf(LanguageDto("tr", "Türkçe", 0), LanguageDto("en", "English", 0), LanguageDto("de", "Deutsch", 0))
        val packs = mutableMapOf<String, TextPackDto>()
        val calls = mutableListOf<Pair<String, Int>>()
        var offline = false
        override suspend fun languages(): List<LanguageDto> {
            if (offline) throw ApiException(0, ApiException.NETWORK, "çevrimdışı")
            return languages
        }
        override suspend fun pack(locale: String, since: Int): TextPackDto {
            calls += locale to since
            return packs.getValue(locale)
        }
    }

    @AfterTest
    fun reset() = Texts.use(Texts.DEFAULT_LOCALE)

    @Test
    fun deviceLanguageIsUsedWhenSupportedOtherwiseTurkish() {
        TextRepository(FakeSource(), InMemoryCacheStore(), deviceLanguage = { "en-GB" }).start()
        assertEquals("en", Texts.locale)
        assertEquals("Save", AppText.commonKaydet())

        TextRepository(FakeSource(), InMemoryCacheStore(), deviceLanguage = { "ja-JP" }).start()
        assertEquals("tr", Texts.locale)
        assertEquals("Kaydet", AppText.commonKaydet())
    }

    @Test
    fun remotePackOverridesEmbeddedAndOnlyChangesAreFetchedLater() = runTest {
        val source = FakeSource()
        val cache = InMemoryCacheStore()
        source.languages = source.languages.map { if (it.code == "de") it.copy(version = 1) else it }
        source.packs["de"] = TextPackDto("de", 1, full = true, entries = mapOf(AppText.commonKaydet.id to "Speichern"))
        val repo = TextRepository(source, cache, deviceLanguage = { "de" })
        repo.start()
        assertEquals("Kaydet", AppText.commonKaydet()) // Almanca gömülü değil: önce Türkçe
        assertTrue(repo.refresh())
        assertEquals("Speichern", AppText.commonKaydet())
        assertEquals("de" to 0, source.calls.last())

        // Aynı sürüm: yeniden indirilmez
        assertFalse(repo.refresh())
        assertEquals(1, source.calls.size)

        // Yeni sürüm: yalnızca değişenler; kaldırılan gömülüye döner
        source.languages = source.languages.map { if (it.code == "de") it.copy(version = 2) else it }
        source.packs["de"] = TextPackDto("de", 2, full = false, entries = mapOf(AppText.commonVazgec.id to "Abbrechen"), removed = listOf(AppText.commonKaydet.id))
        assertTrue(repo.refresh())
        assertEquals("de" to 1, source.calls.last())
        assertEquals("Abbrechen", AppText.commonVazgec())
        assertEquals("Kaydet", AppText.commonKaydet())

        // Uygulama yeniden açılır, sunucu yok: cihazdaki paket kullanılır
        source.offline = true
        TextRepository(source, cache, deviceLanguage = { "de" }).apply { start(); assertFalse(refresh()) }
        assertEquals("de", Texts.locale)
        assertEquals("Abbrechen", AppText.commonVazgec())
    }

    @Test
    fun userChoiceWinsOverDeviceLanguageAndFormatsArguments() = runTest {
        val source = FakeSource()
        source.packs["en"] = TextPackDto("en", 0, full = true, entries = emptyMap())
        val repo = TextRepository(source, InMemoryCacheStore(), deviceLanguage = { "tr" })
        repo.start()
        repo.choose("en")
        assertEquals("en", repo.locale)
        assertEquals("Elif has been removed from the system", AppText.staffSistemdenCikarildi("Elif"))
    }
}
