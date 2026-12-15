package app.kres.server

import app.kres.server.config.RateLimitConfig
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * Talepler / İletişim: tanıtım sitesindeki form oturumsuz gönderilir, yalnızca Platform Yönetimi (yönetici ve destek)
 * listeler ve durumunu değiştirir. Kurum oturumu ve oturumsuz istek kutuyu göremez.
 */
class ContactRequestsTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content

    private fun form(name: String = "Ayşe Demir", phone: String? = "0532 111 22 33", email: String? = null, message: String = "Kreşimiz için bilgi almak istiyoruz.") =
        buildJsonObject {
            put("name", name)
            put("organizationName", "Papatya Kreşi")
            phone?.let { put("phone", it) }
            email?.let { put("email", it) }
            put("message", message)
        }.toString()

    @Test
    fun `oturumsuz talep gonderilir, platform listeler ve durumunu degistirir`() = TestServer.run {
        val unique = "Talep ${System.nanoTime()}"
        val sent = send("POST", "/api/platform/contact-requests", "", form(name = unique, email = "  Ayse@Ornek.TEST "))
        assertEquals(200, sent.status.value, sent.toString())
        val id = json(sent).str("id")

        val platform = platformLogin("platform@kres.test")
        val list = json(get("/api/platform/contact-requests", platform)).jsonArray
        val mine = list.first { it.str("id") == id }
        assertEquals(unique, mine.str("name"))
        assertEquals("ayse@ornek.test", mine.str("email"))
        assertEquals("NEW", mine.str("status"))
        // Yeniden eskiye sıralı.
        val dates = list.map { it.str("createdAt") }
        assertEquals(dates.sortedDescending(), dates)

        val updated = send("PUT", "/api/platform/contact-requests/$id/status", platform, """{"status":"CALLED"}""")
        assertEquals(200, updated.status.value)
        assertEquals("CALLED", json(updated).str("status"))
        assertEquals("Deniz Kaya", json(updated).str("updatedByName"))

        // Destek ekibi de görür; durum süzgeci çalışır.
        val support = platformLogin("destek@kres.test")
        val called = json(get("/api/platform/contact-requests?status=CALLED", support)).jsonArray
        assertTrue(called.any { it.str("id") == id })
        assertTrue(called.all { it.str("status") == "CALLED" })
        assertEquals(200, send("PUT", "/api/platform/contact-requests/$id/status", support, """{"status":"DONE"}""").status.value)

        // Değişiklik kaydında kişisel veri yok, yalnızca kimlik ve durum.
        val audit = json(get("/api/platform/audit", platform)).jsonArray.filter { it.str("action") == "contact_request.status" }
        assertTrue(audit.isNotEmpty())
        assertTrue(audit.none { it.str("summary").contains(unique) || it.str("summary").contains("ayse@") })
    }

    @Test
    fun `kurum kullanicisi, oturumsuz istek ve finans rolu kutuyu goremez`() = TestServer.run {
        val sent = send("POST", "/api/platform/contact-requests", "", form())
        val id = json(sent).str("id")
        val admin = login("mudur@papatya.test")
        val finance = platformLogin("finans@kres.test")

        assertEquals(401, get("/api/platform/contact-requests", "").status.value)
        assertEquals(401, get("/api/platform/contact-requests", admin).status.value)
        assertEquals(403, get("/api/platform/contact-requests", finance).status.value)
        assertEquals(401, send("PUT", "/api/platform/contact-requests/$id/status", "", """{"status":"DONE"}""").status.value)
        assertEquals(401, send("PUT", "/api/platform/contact-requests/$id/status", admin, """{"status":"DONE"}""").status.value)
        assertEquals(403, send("PUT", "/api/platform/contact-requests/$id/status", finance, """{"status":"DONE"}""").status.value)

        val platform = platformLogin("platform@kres.test")
        assertEquals(404, send("PUT", "/api/platform/contact-requests/00000000-0000-0000-0000-000000000000/status", platform, """{"status":"DONE"}""").status.value)
    }

    @Test
    fun `eksik ya da gecersiz form reddedilir`() = TestServer.run {
        val cases = listOf(
            form(name = "  "),
            form(message = ""),
            form(phone = null, email = null),
            form(phone = "abc"),
            form(phone = null, email = "e-posta-degil"),
            form(name = "a".repeat(101)),
            form(message = "m".repeat(2001)),
        )
        cases.forEach { body ->
            val r = send("POST", "/api/platform/contact-requests", "", body)
            assertEquals(400, r.status.value, body)
        }
        // Yalnızca e-posta da yeter.
        assertEquals(200, send("POST", "/api/platform/contact-requests", "", form(phone = null, email = "veli@ornek.test")).status.value)
    }

    @Test
    fun `ayni adresten saatlik sinir asilinca 429 doner`() {
        val limited = createServices(
            TestServer.services.config.copy(rateLimit = RateLimitConfig(enabled = false, contactPerHour = 2)),
            mailer = TestServer.mails,
        )
        testApplication {
            application { kresModule(limited) }
            val api = ApiClient(client)
            // Geçersiz form sayılmaz.
            assertEquals(400, api.send("POST", "/api/platform/contact-requests", "", form(phone = null, email = null)).status.value)
            assertEquals(200, api.send("POST", "/api/platform/contact-requests", "", form()).status.value)
            assertEquals(200, api.send("POST", "/api/platform/contact-requests", "", form()).status.value)
            val blocked = api.send("POST", "/api/platform/contact-requests", "", form())
            assertEquals(429, blocked.status.value)
            assertEquals("rate_limited", api.json(blocked).str("code"))
            assertNotNull(blocked.headers["Retry-After"])
        }
    }
}
