package app.kres.server

import app.kres.shared.i18n.AppText
import app.kres.shared.i18n.EmbeddedTexts
import app.kres.shared.i18n.Texts
import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * Uzaktan metin yönetimi: sürümlü dil paketleri, yalnızca değişenlerin inmesi, yer tutucu denetimi,
 * dil ekleme / kapatma ve yetkiler. Testler kendi dillerini açar (demo verisi paylaşılır).
 */
class TextsTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.int(key: String) = jsonObject.getValue(key).jsonPrimitive.int

    /** Her test kendi dilini açar ("xx-AB" gibi; çakışırsa başka bir kod dener). */
    private suspend fun ApiClient.newLanguage(platform: String): String {
        repeat(20) {
            val code = "xx-" + (1..2).map { ('A'..'Z').random() }.joinToString("")
            val response = send("POST", "/api/platform/languages", platform, """{"code":"$code","name":"Deneme $code"}""")
            if (response.status.value == 200) return code
            assertEquals(409, response.status.value, response.toString())
        }
        fail("Boş dil kodu bulunamadı")
    }

    @Test
    fun `gomulu paketler eksiksiz ve yer tutuculari dogru`() {
        val en = EmbeddedTexts.forLocale("en")
        AppText.all.forEach { key ->
            val value = assertNotNull(en[key.id], "${key.id} için İngilizce yok")
            assertEquals(Texts.placeholders(key.default), Texts.placeholders(value), key.id)
        }
        assertEquals(AppText.all.size, AppText.all.map { it.id }.toSet().size, "anahtar kimlikleri benzersiz olmalı")
        assertEquals("Hello Elif", Texts.format("Hello {0}", arrayOf("Elif")))
    }

    @Test
    fun `platform metni degistirir, istemci yalnizca degisenleri alir`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val code = newLanguage(platform)

        // Giriş yapmadan okunur
        val languages = json(get("/api/texts/languages", "")).jsonArray
        assertTrue(languages.any { it.str("code") == "tr" } && languages.any { it.str("code") == code })
        val empty = json(get("/api/texts/$code", "")).jsonObject
        assertEquals(0, empty.int("version"))
        assertTrue(empty.getValue("entries").jsonObject.isEmpty())

        // Yayın 1
        val save = AppText.commonKaydet.id
        val greeting = AppText.staffSistemdenCikarildi.id // "{0} sistemden çıkarıldı"
        val v1 = send("PUT", "/api/platform/texts/$code", platform, """{"changes":{"$save":"Speichern","$greeting":"{0} entfernt"}}""")
        assertEquals(200, v1.status.value, v1.toString())
        assertEquals(1, json(v1).int("version"))

        val full = json(get("/api/texts/$code", "")).jsonObject
        assertEquals(true, full.getValue("full").jsonPrimitive.boolean)
        assertEquals("Speichern", full.getValue("entries").str(save))

        // Yayın 2: biri değişti, biri gömülüye döndü
        assertEquals(200, send("PUT", "/api/platform/texts/$code", platform, """{"changes":{"$save":"Sichern","$greeting":null}}""").status.value)
        val delta = json(get("/api/texts/$code?since=1", "")).jsonObject
        assertEquals(2, delta.int("version"))
        assertEquals(false, delta.getValue("full").jsonPrimitive.boolean)
        assertEquals("Sichern", delta.getValue("entries").str(save))
        assertEquals(listOf(greeting), delta.getValue("removed").jsonArray.map { it.jsonPrimitive.content })
        assertTrue(json(get("/api/texts/$code?since=2", "")).jsonObject.getValue("entries").jsonObject.isEmpty())

        // Düzenleyici satırları: kaynak, gömülü, değer
        val rows = json(get("/api/platform/texts/$code", platform)).jsonArray
        assertEquals(AppText.all.size, rows.size)
        assertEquals("Sichern", rows.first { it.str("key") == save }.str("value"))
        val enRows = json(get("/api/platform/texts/en", platform)).jsonArray
        assertEquals("Save", enRows.first { it.str("key") == save }.str("embedded"))

        // Platform kaydı
        assertTrue("texts.publish" in json(get("/api/platform/audit", platform)).toString())
    }

    @Test
    fun `gecersiz metin degisiklikleri reddedilir`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val code = newLanguage(platform)
        val withArg = AppText.staffSistemdenCikarildi.id
        assertEquals(400, send("PUT", "/api/platform/texts/$code", platform, """{"changes":{"$withArg":"entfernt"}}""").status.value)
        assertEquals(400, send("PUT", "/api/platform/texts/$code", platform, """{"changes":{"$withArg":"{0} {1}"}}""").status.value)
        assertEquals(400, send("PUT", "/api/platform/texts/$code", platform, """{"changes":{"olmayan.anahtar":"x"}}""").status.value)
        assertEquals(400, send("PUT", "/api/platform/texts/$code", platform, """{"changes":{"${AppText.commonKaydet.id}":"  "}}""").status.value)
        assertEquals(400, send("PUT", "/api/platform/texts/$code", platform, """{"changes":{}}""").status.value)
        assertEquals(404, send("PUT", "/api/platform/texts/zz-ZZ", platform, """{"changes":{"${AppText.commonKaydet.id}":"x"}}""").status.value)
        assertEquals(400, send("POST", "/api/platform/languages", platform, """{"code":"Deutsch","name":"Deutsch"}""").status.value)
        assertEquals(409, send("POST", "/api/platform/languages", platform, """{"code":"en","name":"English"}""").status.value)
    }

    @Test
    fun `kapatilan dil inmez, turkce kapatilamaz`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val code = newLanguage(platform)
        assertEquals(200, send("PUT", "/api/platform/languages/$code", platform, """{"name":"Kapalı","enabled":false}""").status.value)
        assertEquals(404, get("/api/texts/$code", "").status.value)
        assertTrue(json(get("/api/texts/languages", "")).jsonArray.none { it.str("code") == code })
        assertTrue(json(get("/api/platform/languages", platform)).jsonArray.any { it.str("code") == code })
        assertEquals(400, send("PUT", "/api/platform/languages/tr", platform, """{"name":"Türkçe","enabled":false}""").status.value)
    }

    @Test
    fun `metinleri yalnizca platform yonetici ve destek degistirir`() = TestServer.run {
        val finance = platformLogin("finans@kres.test")
        val support = platformLogin("destek@kres.test")
        val key = AppText.commonKaydet.id
        assertEquals(403, send("PUT", "/api/platform/texts/en", finance, """{"changes":{"$key":"Save"}}""").status.value)
        assertEquals(403, get("/api/platform/texts/en", finance).status.value)
        assertEquals(200, get("/api/platform/texts/en", support).status.value)
        assertEquals(403, send("POST", "/api/platform/languages", support, """{"code":"de","name":"Deutsch"}""").status.value)
        val teacher = login("elif@papatya.test")
        assertEquals(401, send("PUT", "/api/platform/texts/en", teacher, """{"changes":{"$key":"Save"}}""").status.value)
    }
}
