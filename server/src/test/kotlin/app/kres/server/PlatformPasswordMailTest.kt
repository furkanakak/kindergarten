package app.kres.server

import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * KVKK: platform ekibi bir kurumun yöneticisinin (ya da personelinin) hesabını devralıp çocuk verisine ulaşamaz.
 * Platformun başlattığı şifre belirleme / sıfırlama linki yalnızca hesap sahibinin e-postasına gider; yanıtta link,
 * token ya da adres bulunmaz. Başka kurumda da kullanılan hesaba dokunulmaz.
 */
class PlatformPasswordMailTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content

    private fun assertNoLink(body: String, token: String) {
        assertFalse("/sifre/" in body, body)
        assertFalse(token in body, body)
        listOf("\"link\"", "\"token\"", "\"url\"", "http").forEach { assertFalse(it in body, "$it yanıtta: $body") }
    }

    private suspend fun ApiClient.orgId(platform: String, name: String) =
        json(get("/api/platform/organizations", platform)).jsonArray.first { it.str("name") == name }.str("id")

    @Test
    fun `platform sifre sifirlama linki yalnizca hesap sahibinin e-postasina gider, yanitta link yok`() = TestServer.run {
        val support = platformLogin("destek@kres.test")
        val papatya = orgId(support, "Papatya Çocuk Evi")
        val before = TestServer.mails.to("mudur@papatya.test").size
        val response = send("POST", "/api/platform/organizations/$papatya/password-resets", support, """{"email":"mudur@papatya.test"}""")
        assertEquals(200, response.status.value, response.toString())
        val body = json(response)
        assertEquals(setOf("sentTo", "expiresAt"), body.jsonObject.keys)
        assertEquals("m***@papatya.test", body.str("sentTo"))

        val mails = TestServer.mails.to("mudur@papatya.test")
        assertEquals(before + 1, mails.size)
        assertEquals("Şifre sıfırlama", mails.last().subject)
        val token = TestServer.mailedPasswordToken("mudur@papatya.test")
        assertNoLink(body.toString(), token)
        // E-postayı yalnızca hesap sahibi alır: başka adrese şifre e-postası gitmez.
        assertTrue(TestServer.mails.all().none { it.to != "mudur@papatya.test" && token in it.text })

        val audit = json(get("/api/platform/audit?organizationId=$papatya", platformLogin("platform@kres.test"))).jsonArray
        assertTrue(audit.any { it.str("action") == "support.password_reset" && "e-postasına gönderildi" in it.str("summary") })
        // Kayıtta adres ya da link yok.
        assertTrue(audit.none { token in it.toString() || "mudur@papatya.test" in it.toString() })
    }

    @Test
    fun `platform baska kurumda da kullanilan hesabin sifresini sifirlayamaz`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val papatyaAdmin = login("mudur@papatya.test")
        val laleAdmin = login("mudur@lale.test")
        val tag = System.nanoTime()
        val email = "paylasilan.$tag@ornek.test"
        assertEquals(200, send("POST", "/api/staff", papatyaAdmin, """{"displayName":"Öğretmen $tag","email":"$email","role":"TEACHER"}""").status.value)
        assertEquals(200, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"${TestServer.mailedPasswordToken(email)}","password":"GizliSifre1"}""").status.value)
        val papatya = orgId(platform, "Papatya Çocuk Evi")

        // Henüz yalnız Papatya'da: sıfırlama e-postası gider; o link hesap paylaşılınca geçersiz olur.
        assertEquals(200, send("POST", "/api/platform/organizations/$papatya/password-resets", platform, """{"email":"$email"}""").status.value)
        val early = TestServer.mailedPasswordToken(email)

        // Aynı kişi Lale'de veli olur: hesap iki kurumda.
        val lGroup = json(get("/api/groups", laleAdmin)).jsonArray.first().str("id")
        val lChild = json(send("POST", "/api/participants", laleAdmin, """{"groupId":"$lGroup","firstName":"P","lastName":"Ç$tag"}""")).str("id")
        val code = invite(laleAdmin, lChild, "Anne")
        assertEquals(200, send("POST", "/api/auth/invites/redeem", "", """{"code":"$code","phoneCode":"${phoneCode(code)}","displayName":"X","email":"$email","password":"GizliSifre1"}""").status.value)

        val sent = TestServer.mails.to(email).size
        val refused = send("POST", "/api/platform/organizations/$papatya/password-resets", platform, """{"email":"$email"}""")
        assertEquals(409, refused.status.value)
        assertEquals("account_shared", json(refused).str("code"))
        assertEquals(sent, TestServer.mails.to(email).size)
        // Paylaşılmadan önce gönderilmiş link de artık şifre belirleyemez.
        assertEquals(409, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$early","password":"Ele6Gecir99"}""").status.value)
        assertEquals(401, send("POST", "/api/auth/login", "", """{"email":"$email","password":"Ele6Gecir99"}""").status.value)
    }

    @Test
    fun `platform yonetici hesabi acar, link yanitta yok, yalnizca verilen adrese gider`() = TestServer.run {
        val support = platformLogin("destek@kres.test")
        val lale = orgId(support, "Lale Anaokulu")
        val email = "yeni.yonetici.${System.nanoTime()}@lale.test"
        val response = send("POST", "/api/platform/organizations/$lale/admins", support, """{"displayName":"Yeni Yönetici","email":"$email"}""")
        assertEquals(200, response.status.value, response.toString())
        val body = json(response).jsonObject
        assertEquals(setOf("admin", "passwordMail"), body.keys)
        assertEquals("y***@lale.test", body.getValue("passwordMail").str("sentTo"))
        val mail = TestServer.mails.to(email).single()
        assertEquals("Şifrenizi belirleyin", mail.subject)
        val token = TestServer.mailedPasswordToken(email)
        assertNoLink(body.toString(), token)
        // Hesap sahibi e-postadaki linkle şifresini belirler.
        assertEquals(200, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$token","password":"YeniSifre99"}""").status.value)
        loginWith(email, "YeniSifre99")

        // Var olan bir hesabın adresiyle yönetici açılamaz (sessizce bağlanmaz).
        val taken = send("POST", "/api/platform/organizations/$lale/admins", support, """{"displayName":"X","email":"mudur@papatya.test"}""")
        assertEquals(409, taken.status.value)
        assertEquals("email_taken", json(taken).str("code"))
    }

    @Test
    fun `kurum oturumu platformun sifre ve yonetici uclarini kullanamaz`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val papatya = orgId(platform, "Papatya Çocuk Evi")
        val admin = login("mudur@papatya.test")
        assertEquals(401, send("POST", "/api/platform/organizations/$papatya/password-resets", admin, """{"email":"mudur@papatya.test"}""").status.value)
        assertEquals(401, send("POST", "/api/platform/organizations/$papatya/admins", admin, """{"displayName":"X","email":"x.${System.nanoTime()}@ornek.test"}""").status.value)
        assertEquals(401, send("POST", "/api/platform/organizations", admin, """{"name":"X","adminName":"X","adminEmail":"x.${System.nanoTime()}@ornek.test"}""").status.value)
    }
}
