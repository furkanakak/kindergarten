package app.kres.server

import app.kres.server.db.Invites
import app.kres.server.db.dbQuery
import kotlinx.datetime.Clock
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.update
import kotlin.test.*
import kotlin.time.Duration.Companion.days

/**
 * Veli profilinden "Davet linki gönder": hesabı kapatılmış (sistemden çıkarılmış) veliye müdür yeni, tek kullanımlık ve
 * süreli bir link açar. Link velinin kayıtlı çocuklarını kapsar; yeni link öncekini geçersiz kılar; kabul edilen link
 * ikinci kez çalışmaz. Yalnızca müdür açar; başka kurumun velisi "bulunamadı" döner; hesabı açık veliye link açılmaz.
 */
class GuardianReinviteTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private val JsonElement.arr get() = jsonArray

    private class Guardian(val id: String, val email: String, val phone: String, val children: Set<String>)

    /** İki çocuklu, hesabı açık bir veli (aynı numaraya iki davet, tek hesap). */
    private suspend fun ApiClient.newGuardian(admin: String): Guardian {
        val group = json(get("/api/groups", admin)).arr.first().str("id")
        val tag = System.nanoTime()
        val kids = listOf("Bir", "Iki").map { name ->
            json(send("POST", "/api/participants", admin, """{"groupId":"$group","firstName":"$name","lastName":"Yeniden$tag"}""")).str("id")
        }
        val phone = ApiClient.nextPhone()
        val email = "yeniden.$tag@ornek.test"
        kids.forEach { kid ->
            val code = invite(admin, kid, "Anne", phone)
            val r = redeem(code, phoneCode(code), email)
            assertEquals(200, r.status.value, r.toString())
        }
        val token = loginWith(email, "GizliSifre1")
        return Guardian(json(get("/api/me", token)).jsonObject.getValue("user").str("id"), email, phone, kids.toSet())
    }

    private suspend fun ApiClient.redeem(code: String, phoneCode: String?, email: String) =
        send("POST", "/api/auth/invites/redeem", "", """{"code":"$code",${phoneCode?.let { "\"phoneCode\":\"$it\"," } ?: ""}"displayName":"Veli","email":"$email","password":"GizliSifre1"}""")

    private suspend fun ApiClient.reinvite(token: String, guardianId: String, body: String = "{}") =
        send("POST", "/api/guardians/$guardianId/invite", token, body)

    @Test
    fun `hesabi acik veliye davet linki acilmaz, kapatilinca acilir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val g = newGuardian(admin)
        val active = reinvite(admin, g.id)
        assertEquals(409, active.status.value)
        assertEquals("guardian_account_active", json(active).str("code"))

        assertEquals(200, send("POST", "/api/guardians/${g.id}/deactivate", admin, "{}").status.value)
        val invite = json(reinvite(admin, g.id))
        assertEquals("OPEN", invite.str("status"))
        assertEquals(g.phone, invite.str("phone"))
        assertEquals(g.children, invite.jsonObject.getValue("children").arr.map { it.str("participantId") }.toSet())
        assertTrue(invite.str("link").endsWith("/davet/${invite.str("code")}"))
        assertFalse(invite.jsonObject.getValue("inApp").jsonPrimitive.boolean)

        // İşlem kaydına geçer.
        val actions = json(get("/api/audit?entity=GUARDIAN_ACCOUNT", admin)).arr.filter { it.str("entityId") == g.id }.map { it.str("action") }
        assertTrue("INVITED" in actions, actions.toString())
    }

    @Test
    fun `yeni link oncekini gecersiz kilar, link tek kullanimlik ve sureli`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val g = newGuardian(admin)
        assertEquals(200, send("POST", "/api/guardians/${g.id}/deactivate", admin, "{}").status.value)

        val first = json(reinvite(admin, g.id)).str("code")
        val second = json(reinvite(admin, g.id, """{"sendSms":true}""")).let { dto ->
            assertTrue(dto.jsonObject.getValue("smsSent").jsonPrimitive.boolean)
            assertTrue(TestServer.sms.all().last().text.contains(dto.str("link")))
            dto.str("code")
        }
        assertNotEquals(first, second)
        assertEquals("invite_canceled", json(get("/api/auth/invites/$first", "")).str("code"))
        assertEquals(200, get("/api/auth/invites/$second", "").status.value)

        // Süresi dolan link kabul edilmez.
        dbQuery { Invites.update({ Invites.code eq second }) { it[expiresAt] = Clock.System.now() - 1.days } }
        assertEquals("invite_expired", json(get("/api/auth/invites/$second", "")).str("code"))

        // Yeni link: aynı hesapla kabul edilince kapalı üyelik yeniden açılır ve çocuklar aynen gelir.
        val third = json(reinvite(admin, g.id)).str("code")
        assertEquals(200, redeem(third, phoneCode(third), g.email).status.value)
        val token = loginWith(g.email, "GizliSifre1")
        val me = json(get("/api/me", token)).jsonObject
        assertEquals(g.id, me.getValue("user").str("id"))
        assertEquals(g.children, me.getValue("children").arr.map { it.str("id") }.toSet())

        // Tek kullanım: ikinci kez çalışmaz.
        assertEquals("invite_used", json(get("/api/auth/invites/$third", "")).str("code"))
        assertEquals(409, redeem(third, "123456", "baska.${System.nanoTime()}@ornek.test").status.value)
    }

    @Test
    fun `veli yeni hesapla da kaydolabilir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val g = newGuardian(admin)
        assertEquals(200, send("POST", "/api/guardians/${g.id}/deactivate", admin, "{}").status.value)
        val code = json(reinvite(admin, g.id)).str("code")
        val email = "yeni.${System.nanoTime()}@ornek.test"
        assertEquals(200, redeem(code, phoneCode(code), email).status.value)
        val me = json(get("/api/me", loginWith(email, "GizliSifre1"))).jsonObject
        assertEquals(g.children, me.getValue("children").arr.map { it.str("id") }.toSet())
    }

    @Test
    fun `yalnizca mudur acar, baska kurumun velisi bulunamaz`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val g = newGuardian(admin)
        assertEquals(200, send("POST", "/api/guardians/${g.id}/deactivate", admin, "{}").status.value)
        assertEquals(403, reinvite(login("elif@papatya.test"), g.id).status.value)
        assertEquals(403, reinvite(login("muhasebe@papatya.test"), g.id).status.value)
        assertEquals(404, reinvite(login("mudur@lale.test"), g.id).status.value)
        // Personel kimliği veli değildir.
        val teacherId = json(get("/api/staff", admin)).arr.first { it.str("role") == "TEACHER" }.str("id")
        assertEquals(404, reinvite(admin, teacherId).status.value)
        // Geçersiz numara reddedilir.
        assertEquals(400, reinvite(admin, g.id, """{"phone":"0212 111 22 33"}""").status.value)
    }
}
