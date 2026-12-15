package app.kres.server

import app.kres.server.core.Branding
import kotlinx.serialization.json.*
import java.util.Base64
import kotlin.test.*

/**
 * Kurum markası: Platform Yönetimi'nden ad, kısa ad ve logo; kurum kullanıcısının ve giriş ekranının markayı
 * sunucudan alması. Renk kuruma göre değişmez: API renk döndürmez, gönderilen renk alanlarını yok sayar. Demo kurumları değiştirilmez,
 * her test kendi kurumunu açar.
 */
class BrandingTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content

    private data class Org(val id: String, val admin: String)

    private suspend fun ApiClient.newOrganization(platform: String): Org {
        val email = "marka.${System.nanoTime()}@kurum.test"
        val created = json(send("POST", "/api/platform/organizations", platform, """{"name":"Marka Kreşi","adminName":"Marka Müdür","adminEmail":"$email","trialDays":0}""")).jsonObject
        val token = created.getValue("adminPasswordLink").str("link").substringAfterLast("/sifre/")
        assertEquals(200, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$token","password":"MarkaSifre1"}""").status.value)
        return Org(created.getValue("organization").str("id"), loginWith(email, "MarkaSifre1"))
    }

    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(64)

    private val colorKeys = setOf("primaryColor", "palette", "paletteId", "paletteAuto", "logoColor")

    private fun assertNoColors(branding: JsonElement) =
        assertTrue(branding.jsonObject.keys.none { it in colorKeys }, "renk alanı dönmemeli: $branding")

    @Test
    fun `logo turu ilk baytlardan anlasilir`() {
        assertEquals("image/png", Branding.sniff(png))
        assertEquals("image/jpeg", Branding.sniff(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0)))
        assertNull(Branding.sniff("<svg onload=alert(1)>".toByteArray()))
    }

    @Test
    fun `platform markayi degistirir, kurum ve giris ekrani yeni markayi hemen gorur`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val org = newOrganization(platform)
        val before = json(get("/api/me", org.admin)).jsonObject.getValue("organization").jsonObject.getValue("branding")
        assertNoColors(before)

        // Ad + kısa ad
        val slug = "marka-${System.nanoTime() % 100000}"
        val updated = send("PUT", "/api/platform/organizations/${org.id}/branding", platform, """{"displayName":"Gökkuşağı Kreşi","slug":"$slug"}""")
        assertEquals(200, updated.status.value, updated.toString())
        val dto = json(updated).jsonObject
        assertNoColors(dto)
        assertTrue(dto.str("version").toInt() > before.str("version").toInt())

        // Kurum kullanıcısı bir sonraki /me'de, giriş ekranı kısa adla aynı markayı alır.
        val me = json(get("/api/me", org.admin)).jsonObject.getValue("organization").jsonObject
        assertEquals("Gökkuşağı Kreşi", me.getValue("branding").str("displayName"))
        assertNoColors(me.getValue("branding"))
        val public = json(get("/api/brand/${slug.uppercase()}", "")).jsonObject
        assertEquals("Gökkuşağı Kreşi", public.str("displayName"))
        assertNoColors(public)
        assertNoColors(json(get("/api/organizations/${org.id}/branding", "")))
        assertEquals(404, get("/api/brand/olmayan-kurum", "").status.value)

        // Eski istemcinin gönderdiği renk alanları yok sayılır: hata vermez, kaydedilmez, geri dönmez.
        val legacy = """{"displayName":"Gökkuşağı Kreşi","paletteId":"gul","palette":{"primary":"#C2185B","onPrimary":"#FFFFFF","secondary":"#6A3D9A","onSecondary":"#FFFFFF","background":"#FCF6F8","surface":"#FFFFFF","onSurface":"#2A1720"}}"""
        val saved = send("PUT", "/api/platform/organizations/${org.id}/branding", platform, legacy)
        assertEquals(200, saved.status.value, saved.toString())
        val savedDto = json(saved).jsonObject
        assertNoColors(savedDto)
        assertFalse("#C2185B" in savedDto.toString())
        assertEquals(JsonNull, savedDto["slug"] ?: JsonNull)

        // Geçersiz istekler
        assertEquals(400, send("PUT", "/api/platform/organizations/${org.id}/branding", platform, """{"displayName":"X","slug":"Büyük Harf"}""").status.value)
        assertEquals(400, send("PUT", "/api/platform/organizations/${org.id}/branding", platform, """{"displayName":" "}""").status.value)
        assertEquals(409, send("PUT", "/api/platform/organizations/${org.id}/branding", platform, """{"displayName":"X","slug":"papatya"}""").status.value)

        // Platform değişiklik kaydı
        val audit = json(get("/api/platform/audit", platform)).toString()
        assertTrue("organization.branding" in audit)
    }

    @Test
    fun `logo yuklenir, svg ve buyuk dosya reddedilir, kaldirilabilir`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val org = newOrganization(platform)
        val b64 = Base64.getEncoder().encodeToString(png)
        val uploaded = json(send("PUT", "/api/platform/organizations/${org.id}/logo", platform, """{"dataBase64":"$b64"}""")).jsonObject
        val logoUrl = uploaded.str("logoUrl")
        assertTrue(logoUrl.isNotBlank())
        assertEquals(logoUrl.substringBefore("?"), json(get("/api/me", org.admin)).jsonObject.getValue("organization").jsonObject.getValue("branding").str("logoUrl").substringBefore("?"))

        val svg = Base64.getEncoder().encodeToString("<svg xmlns='http://www.w3.org/2000/svg'/>".toByteArray())
        assertEquals(400, send("PUT", "/api/platform/organizations/${org.id}/logo", platform, """{"dataBase64":"$svg"}""").status.value)
        val big = Base64.getEncoder().encodeToString(png + ByteArray(600 * 1024))
        assertEquals(400, send("PUT", "/api/platform/organizations/${org.id}/logo", platform, """{"dataBase64":"$big"}""").status.value)

        val removed = json(send("PUT", "/api/platform/organizations/${org.id}/logo", platform, """{}""")).jsonObject
        assertEquals(JsonNull, removed["logoUrl"] ?: JsonNull)
    }

    @Test
    fun `marka yalnizca platform yonetici ve destek tarafindan degistirilir`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val org = newOrganization(platform)
        val finance = platformLogin("finans@kres.test")
        assertEquals(403, send("PUT", "/api/platform/organizations/${org.id}/branding", finance, """{"displayName":"X"}""").status.value)
        val support = platformLogin("destek@kres.test")
        assertEquals(200, get("/api/platform/organizations/${org.id}/branding", support).status.value)
        // Hazır palet listesi kaldırıldı.
        assertEquals(404, get("/api/platform/palette-templates", support).status.value)
        // Kurum kullanıcısı platform uç noktasını çağıramaz (ayrı oturum alanı).
        assertEquals(401, send("PUT", "/api/platform/organizations/${org.id}/branding", org.admin, """{"displayName":"X"}""").status.value)
    }
}
