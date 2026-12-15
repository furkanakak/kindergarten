package app.kres.server

import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * Platform Yönetimi. En önemli kural: platform oturumu kurum verisine hiç ulaşamaz, kurum oturumu da
 * platform uçlarına. Ardından askıya alma, modül kararları ve görev ayrımı.
 */
class PlatformTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content

    @Test
    fun `platform ekibi cocuk verisine ulasamaz, kurum kullanicisi platform paneline giremez`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val admin = login("mudur@papatya.test")
        val group = json(get("/api/groups", admin)).jsonArray.first().str("id")
        val child = json(get("/api/groups/$group/participants", admin)).jsonArray.first().str("id")

        listOf(
            "/api/me", "/api/media", "/api/groups", "/api/groups/$group/participants",
            "/api/participants/$child", "/api/participants/$child/daily-reports",
            "/api/participants/$child/medications", "/api/participants/$child/vaccinations", "/api/threads",
        ).forEach { path -> assertEquals(401, get(path, platform).status.value, "platform → $path") }

        listOf("/api/platform/organizations", "/api/platform/me", "/api/platform/audit").forEach { path ->
            assertEquals(401, get(path, admin).status.value, "kurum yöneticisi → $path")
        }
    }

    @Test
    fun `kurum listesi kullanim sayilarini verir, kisi listesi vermez`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val orgs = json(get("/api/platform/organizations", platform)).jsonArray
        val papatya = orgs.first { it.str("name") == "Papatya Çocuk Evi" }
        val usage = papatya.jsonObject.getValue("usage").jsonObject
        assertTrue(usage.getValue("participants").jsonPrimitive.int > 30)
        assertTrue(usage.getValue("storageBytes").jsonPrimitive.long > 0)

        val detail = json(get("/api/platform/organizations/${papatya.str("id")}", platform)).jsonObject
        // Ayrıntıda yalnızca kurum yöneticileri var; veli ya da çocuk listesi yok.
        assertEquals(setOf("organization", "entitledFeatures", "enabledFeatures", "overrides", "notes", "admins"), detail.keys)
        assertTrue(detail.getValue("admins").jsonArray.all { it.jsonObject.keys.none { k -> k == "phone" } })
    }

    @Test
    fun `askiya alinan kurumun kullanicilari giremez, oturumlari duser`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val lale = json(get("/api/platform/organizations", platform)).jsonArray.first { it.str("name") == "Lale Anaokulu" }
        val id = lale.str("id")
        val session = login("mudur@lale.test")
        assertEquals(200, get("/api/me", session).status.value)

        fun body(status: String) = """{"name":"Lale Anaokulu","city":"İzmir, Bornova","status":"$status","planId":"${lale.str("planId")}","trialEndsAt":"${lale.str("trialEndsAt")}"}"""
        try {
            assertEquals(200, send("PUT", "/api/platform/organizations/$id", platform, body("SUSPENDED")).status.value)
            assertEquals(401, get("/api/me", session).status.value)
            val retry = send("POST", "/api/auth/login", "", """{"email":"mudur@lale.test","password":"Kres2026!"}""")
            assertEquals(403, retry.status.value)
            assertEquals("organization_suspended", json(retry).str("code"))
        } finally {
            send("PUT", "/api/platform/organizations/$id", platform, body("TRIAL"))
        }
        assertEquals(200, get("/api/me", login("mudur@lale.test")).status.value)
        val audit = json(get("/api/platform/audit?organizationId=$id", platform)).jsonArray
        assertTrue(audit.any { it.str("action") == "organization.suspend" })
    }

    @Test
    fun `platformun kapattigi modul kurum ayarindan bagimsiz kapanir`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val papatya = json(get("/api/platform/organizations", platform)).jsonArray.first { it.str("name") == "Papatya Çocuk Evi" }.str("id")
        val veli = login("veli@papatya.test")
        try {
            send("PUT", "/api/platform/organizations/$papatya/features", platform, """{"overrides":[{"feature":"POLLS","enabled":false}]}""")
            assertEquals("feature_disabled", json(get("/api/polls", veli)).str("code"))
            // Kurum yöneticisi paketinde olmayan modülü açamaz.
            val admin = login("mudur@papatya.test")
            val tryEnable = send("PUT", "/api/organization/features", admin, """{"enabled":["POLLS"]}""")
            assertEquals(403, tryEnable.status.value)
        } finally {
            send("PUT", "/api/platform/organizations/$papatya/features", platform, """{"overrides":[]}""")
        }
        assertEquals(200, get("/api/polls", veli).status.value)
    }

    @Test
    fun `destek paket fiyati degistiremez, finans kurumu askiya alamaz`() = TestServer.run {
        val support = platformLogin("destek@kres.test")
        val finance = platformLogin("finans@kres.test")
        assertEquals(403, send("POST", "/api/platform/plans", support, """{"code":"x","name":"X","monthlyPriceKurus":1,"features":[]}""").status.value)
        assertEquals(403, get("/api/platform/payments", support).status.value)

        val lale = json(get("/api/platform/organizations", finance)).jsonArray.first { it.str("name") == "Lale Anaokulu" }
        val suspend = """{"name":"Lale Anaokulu","city":"İzmir, Bornova","status":"SUSPENDED","planId":"${lale.str("planId")}","trialEndsAt":"${lale.str("trialEndsAt")}"}"""
        assertEquals(403, send("PUT", "/api/platform/organizations/${lale.str("id")}", finance, suspend).status.value)
    }

    @Test
    fun `destek yeni kurum acar, yonetici linkle sifresini belirler`() = TestServer.run {
        val support = platformLogin("destek@kres.test")
        val email = "mudur.${System.nanoTime()}@yeni.test"
        val response = send("POST", "/api/platform/organizations", support, """{"name":"Yeni Kreş","adminName":"Yeni Müdür","adminEmail":"$email","trialDays":14}""")
        assertEquals(200, response.status.value, response.toString())
        val created = json(response).jsonObject
        assertEquals("TRIAL", created.getValue("organization").str("status"))
        // Link yanıtta yok; yalnızca yöneticinin e-postasına gider.
        assertEquals(setOf("organization", "adminPasswordMail"), created.keys)
        assertFalse("/sifre/" in created.toString())
        val token = TestServer.mailedPasswordToken(email)
        assertEquals(200, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$token","password":"YeniSifre99"}""").status.value)
        val admin = loginWith(email, "YeniSifre99")
        assertEquals("Yeni Kreş", json(get("/api/me", admin)).jsonObject.getValue("organization").str("name"))

        // Destek veli hesabının şifresini sıfırlayamaz.
        val papatya = json(get("/api/platform/organizations", support)).jsonArray.first { it.str("name") == "Papatya Çocuk Evi" }.str("id")
        assertEquals(404, send("POST", "/api/platform/organizations/$papatya/password-resets", support, """{"email":"veli@papatya.test"}""").status.value)
        assertEquals(200, send("POST", "/api/platform/organizations/$papatya/password-resets", support, """{"email":"elif@papatya.test"}""").status.value)
    }
}
