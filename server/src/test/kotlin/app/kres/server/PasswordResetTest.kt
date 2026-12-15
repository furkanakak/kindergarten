package app.kres.server

import app.kres.server.auth.Codes
import app.kres.server.db.PasswordTokens
import app.kres.server.db.dbQuery
import app.kres.shared.api.Api
import app.kres.shared.api.RateLimit
import io.ktor.client.statement.bodyAsText
import kotlinx.datetime.Clock
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import kotlin.test.*
import kotlin.time.Duration.Companion.minutes

/**
 * "Şifremi unuttum" ve veli profilinden şifre sıfırlama linki:
 *  - Yanıt her durumda aynıdır: e-postanın hesabı olup olmadığı anlaşılmaz; hesap varsa link e-postayla gider.
 *  - Link tek kullanımlık ve sürelidir (1 saat), veritabanında özeti tutulur; yenisi eskisini geçersiz kılar.
 *  - Aynı e-postaya kısa sürede tekrar tekrar e-posta gitmez; uç nokta hassas istek sınırındadır.
 *  - Şifre değişince açık oturumlar ve bekleyen diğer linkler kapanır.
 *  - Veli profilinden yalnızca müdür gönderir; bağlantı yalnızca velinin e-postasına gider, yanıtta bağlantı yoktur
 *    (müdür veli hesabını devralamaz); başka kurumun velisi bulunamaz; kapalı hesaba gönderilmez.
 */
class PasswordResetTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private val JsonElement.arr get() = jsonArray

    private class Guardian(val id: String, val email: String, val token: String)

    private suspend fun ApiClient.newGuardian(admin: String): Guardian {
        val group = json(get("/api/groups", admin)).arr.first().str("id")
        val tag = System.nanoTime()
        val kid = json(send("POST", "/api/participants", admin, """{"groupId":"$group","firstName":"Sifre","lastName":"Unut$tag"}""")).str("id")
        val code = invite(admin, kid, "Anne")
        val email = "unut.$tag@ornek.test"
        val r = send("POST", "/api/auth/invites/redeem", "", """{"code":"$code","phoneCode":"${phoneCode(code)}","displayName":"Unutkan Veli","email":"$email","password":"GizliSifre1"}""")
        assertEquals(200, r.status.value, r.toString())
        val token = loginWith(email, "GizliSifre1")
        return Guardian(json(get("/api/me", token)).jsonObject.getValue("user").str("id"), email, token)
    }

    private suspend fun ApiClient.forgot(email: String) = send("POST", "/api/auth/password-reset", "", """{"email":"$email"}""")

    private fun resetTokens(email: String): List<String> =
        TestServer.mails.to(email).map { it.text }.mapNotNull { Regex("/sifre/([A-Za-z0-9_-]+)").find(it)?.groupValues?.get(1) }

    private suspend fun ApiClient.complete(token: String, password: String) =
        send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$token","password":"$password"}""")

    @Test
    fun `yanit her durumda aynidir, hesap yoksa e-posta gitmez`() = TestServer.run {
        val unknown = "yok.${System.nanoTime()}@ornek.test"
        val r = forgot(unknown)
        assertEquals(200, r.status.value)
        assertTrue(TestServer.mails.to(unknown).isEmpty())
        val admin = login("mudur@papatya.test")
        val g = newGuardian(admin)
        val known = forgot(g.email.uppercase())
        assertEquals(200, known.status.value)
        assertEquals(r.bodyAsText(), known.bodyAsText())
        assertEquals(1, resetTokens(g.email).size)
        // Geçersiz biçimdeki adres de aynı yanıtı alır.
        assertEquals(200, forgot("bozuk-adres").status.value)
        assertEquals(RateLimit.SENSITIVE, Api.forgotPassword.rateLimit)
    }

    @Test
    fun `link tek kullanimlik, sifre degisir ve oturumlar kapanir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val g = newGuardian(admin)
        assertEquals(200, forgot(g.email).status.value)
        val token = resetTokens(g.email).single()
        // Veritabanında linkin kendisi değil özeti durur.
        assertEquals(1L, dbQuery { PasswordTokens.selectAll().where { PasswordTokens.tokenHash eq Codes.sha256(token) }.count() })
        assertEquals("RESET", json(get("/api/auth/password-tokens/$token", "")).str("purpose"))

        assertEquals(200, complete(token, "YeniSifre123").status.value)
        assertEquals(401, get("/api/me", g.token).status.value)
        assertNotEquals(200, send("POST", "/api/auth/login", "", """{"email":"${g.email}","password":"GizliSifre1"}""").status.value)
        loginWith(g.email, "YeniSifre123")
        // İkinci kez kullanılamaz.
        assertEquals("token_used", json(complete(token, "BaskaSifre123")).str("code"))
    }

    @Test
    fun `yeni link eskisini gecersiz kilar, link sureli, ayni e-postaya ust uste gitmez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val g = newGuardian(admin)
        assertEquals(200, forgot(g.email).status.value)
        assertEquals(200, forgot(g.email).status.value)
        // Kısa sürede ikinci istek yeni e-posta göndermez.
        val first = resetTokens(g.email).single()

        // Müdür de hemen ardından gönderemez (aynı hesaba kısa sürede tekrar e-posta gitmez).
        assertEquals("reset_too_soon", json(send("POST", "/api/guardians/${g.id}/password-reset", admin, "{}")).str("code"))
        // Bir dakika sonra müdürün gönderdiği bağlantı öncekini geçersiz kılar.
        dbQuery { PasswordTokens.update({ PasswordTokens.tokenHash eq Codes.sha256(first) }) { it[createdAt] = Clock.System.now() - 2.minutes } }
        assertEquals(200, send("POST", "/api/guardians/${g.id}/password-reset", admin, "{}").status.value)
        val second = resetTokens(g.email).last()
        assertNotEquals(first, second)
        assertEquals("token_used", json(get("/api/auth/password-tokens/$first", "")).str("code"))

        // Süresi dolan link kullanılamaz.
        dbQuery { PasswordTokens.update({ PasswordTokens.tokenHash eq Codes.sha256(second) }) { it[expiresAt] = Clock.System.now() - 1.minutes } }
        assertEquals("token_expired", json(complete(second, "YeniSifre123")).str("code"))
    }

    @Test
    fun `veli profilinden linki yalnizca mudur uretir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val g = newGuardian(admin)
        val path = "/api/guardians/${g.id}/password-reset"
        assertEquals(403, send("POST", path, login("elif@papatya.test"), "{}").status.value)
        assertEquals(403, send("POST", path, login("muhasebe@papatya.test"), "{}").status.value)
        assertEquals(404, send("POST", path, login("mudur@lale.test"), "{}").status.value)
        val teacherId = json(get("/api/staff", admin)).arr.first { it.str("role") == "TEACHER" }.str("id")
        assertEquals(404, send("POST", "/api/guardians/$teacherId/password-reset", admin, "{}").status.value)

        val response = send("POST", path, admin, "{}")
        assertEquals(200, response.status.value)
        val body = response.bodyAsText()
        val obj = Json.parseToJsonElement(body)
        // Bağlantı yalnızca velinin e-postasına gider; yanıtta bağlantı ya da token yoktur.
        val token = resetTokens(g.email).single()
        assertFalse(body.contains(token), body)
        assertFalse(body.contains("/sifre/"), body)
        assertFalse(obj.jsonObject.containsKey("link"))
        assertEquals("Şifre yenileme bağlantısı velinin e-postasına gönderildi", obj.str("message"))
        assertTrue(obj.str("maskedEmail").contains("***@"))
        assertFalse(obj.str("maskedEmail").contains(g.email.substringBefore('@')))
        // Veli bağlantıyla şifresini kendisi belirler.
        assertEquals(200, complete(token, "YeniSifre123").status.value)
        val actions = json(get("/api/audit?entity=GUARDIAN_ACCOUNT", admin)).arr.filter { it.str("entityId") == g.id }.map { it.str("action") }
        assertTrue("PASSWORD_RESET" in actions, actions.toString())

        // Kapalı hesaba link üretilmez.
        assertEquals(200, send("POST", "/api/guardians/${g.id}/deactivate", admin, "{}").status.value)
        assertEquals("account_inactive", json(send("POST", path, admin, "{}")).str("code"))
    }
}
