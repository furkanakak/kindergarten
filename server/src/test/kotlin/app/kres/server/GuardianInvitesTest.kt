package app.kres.server

import app.kres.server.db.Invites
import app.kres.server.db.InviteChildren
import app.kres.server.db.PhoneCodesTable
import app.kres.server.db.dbQuery
import kotlinx.datetime.Clock
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.update
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.select
import kotlin.test.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/**
 * Bir çocuğun birden çok velisi: her veliye müdür kendi numarasına bağlı ayrı bir davet açar; her veli kendi hesabıyla
 * aynı uygulamayı kullanır. Link tek kullanımlık ve sürelidir; kabulden önce davetteki numaraya gelen kod istenir.
 */
class GuardianInvitesTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private val JsonElement.arr get() = jsonArray

    private suspend fun ApiClient.newChild(admin: String, tag: Long, name: String): String {
        val group = json(get("/api/groups", admin)).arr.first().str("id")
        return json(send("POST", "/api/participants", admin, """{"groupId":"$group","firstName":"$name","lastName":"V$tag"}""")).str("id")
    }

    private suspend fun ApiClient.redeem(code: String, phoneCode: String?, email: String) =
        send("POST", "/api/auth/invites/redeem", "", """{"code":"$code",${phoneCode?.let { "\"phoneCode\":\"$it\"," } ?: ""}"displayName":"Veli","email":"$email","password":"GizliSifre1"}""")

    @Test
    fun `daveti yalnizca mudur acar, yeniden gonderir ve iptal eder`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val teacher = login("elif@papatya.test")
        val muhasebe = login("muhasebe@papatya.test")
        val child = newChild(admin, System.nanoTime(), "Yetki")
        val body = """{"participantId":"$child","relation":"Anne","phone":"0532 111 22 33"}"""
        assertEquals(403, send("POST", "/api/invites", teacher, body).status.value)
        assertEquals(403, send("POST", "/api/invites", muhasebe, body).status.value)
        // Çocuk kaydı da yalnızca müdürde.
        val group = json(get("/api/groups", admin)).arr.first().str("id")
        assertEquals(403, send("POST", "/api/participants", teacher, """{"groupId":"$group","firstName":"X","lastName":"Y"}""").status.value)

        // Numara zorunlu ve cep numarası olmalı.
        assertEquals(400, send("POST", "/api/invites", admin, """{"participantId":"$child","relation":"Anne"}""").status.value)
        assertEquals(400, send("POST", "/api/invites", admin, """{"participantId":"$child","relation":"Anne","phone":"0212 111 22 33"}""").status.value)

        val created = json(send("POST", "/api/invites", admin, body))
        assertEquals("+905321112233", created.str("phone"))
        assertEquals("OPEN", created.str("status"))
        val code = created.str("code")
        assertEquals(403, send("POST", "/api/invites/$code/resend", teacher, "{}").status.value)
        assertEquals(403, send("POST", "/api/invites/$code/cancel", teacher, "{}").status.value)
        // Öğretmen davetlerin durumunu görebilir (kayıt bilgisi), değiştiremez.
        assertEquals(200, get("/api/participants/$child/invites", teacher).status.value)

        // Yeniden gönderme: eski link geçersiz, yenisi aynı veliye; SMS seçilirse link numaraya gider.
        val resent = json(send("POST", "/api/invites/$code/resend", admin, """{"sendSms":true}"""))
        assertNotEquals(code, resent.str("code"))
        assertTrue(resent.jsonObject.getValue("smsSent").jsonPrimitive.boolean)
        assertTrue(TestServer.sms.all().last().text.contains(resent.str("link")))
        assertEquals("invite_canceled", json(get("/api/auth/invites/$code", "")).str("code"))

        // İptal: link kullanılamaz.
        val newCode = resent.str("code")
        assertEquals("CANCELED", json(send("POST", "/api/invites/$newCode/cancel", admin, "{}")).str("status"))
        assertEquals(409, get("/api/auth/invites/$newCode", "").status.value)
        // Başka kurumun müdürü bu daveti göremez ve değiştiremez.
        assertEquals(404, send("POST", "/api/invites/$newCode/resend", login("mudur@lale.test"), "{}").status.value)
    }

    @Test
    fun `her velinin bir acik daveti olur, link tek kullanimlik ve sureli`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val child = newChild(admin, System.nanoTime(), "Tek")
        val phone = ApiClient.nextPhone()
        val first = invite(admin, child, "Anne", phone)
        // Aynı numara yeniden eklenince yeni link açılmaz: velinin kurumda tek geçerli linki vardır.
        val second = invite(admin, child, "Anne", phone)
        assertEquals(first, second)
        val list = json(get("/api/participants/$child/invites", admin)).arr
        assertEquals(1, list.count { it.str("status") == "OPEN" })

        // Süresi dolan link kabul edilmez; yeniden göndermek yeni link üretir, eskisi iptal olur.
        dbQuery { Invites.update({ Invites.code eq second }) { it[expiresAt] = Clock.System.now() - 1.days } }
        assertEquals("invite_expired", json(get("/api/auth/invites/$second", "")).str("code"))
        assertEquals("EXPIRED", json(get("/api/participants/$child/invites", admin)).arr.first { it.str("code") == second }.str("status"))
        val third = json(send("POST", "/api/invites/$second/resend", admin, "{}")).str("code")
        assertEquals("invite_canceled", json(get("/api/auth/invites/$second", "")).str("code"))

        // Tek kullanım: kabul edilen link ikinci kez çalışmaz.
        assertEquals(200, redeem(third, phoneCode(third), "tek.${System.nanoTime()}@ornek.test").status.value)
        assertEquals("invite_used", json(get("/api/auth/invites/$third", "")).str("code"))
        assertEquals(409, redeem(third, "123456", "baska.${System.nanoTime()}@ornek.test").status.value)
    }

    @Test
    fun `cocuk ancak davetteki numaraya gelen kodla baglanir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val child = newChild(admin, System.nanoTime(), "Kod")
        val phone = ApiClient.nextPhone()
        val code = invite(admin, child, "Baba", phone)
        val preview = json(get("/api/auth/invites/$code", ""))
        assertTrue(preview.jsonObject.getValue("phoneVerification").jsonPrimitive.boolean)
        assertTrue(preview.str("maskedPhone").endsWith(phone.takeLast(2)))
        assertFalse(preview.str("maskedPhone").contains(phone.drop(4).take(5)))

        val email = "kod.${System.nanoTime()}@ornek.test"
        // Kodsuz kabul olmaz.
        assertEquals("phone_code_required", json(redeem(code, null, email)).str("code"))
        // Kod davetteki numaraya gider.
        val sent = send("POST", "/api/auth/invites/$code/phone-code", "", "{}")
        assertEquals(200, sent.status.value)
        assertEquals(phone, TestServer.sms.all().last().to)
        val right = lastSmsCode()
        // Bir dakika dolmadan yeni kod istenemez.
        assertEquals("phone_code_too_soon", json(send("POST", "/api/auth/invites/$code/phone-code", "", "{}")).str("code"))
        // Yanlış kod reddedilir; beşinci yanlıştan sonra doğru kod da kilitlenir.
        val wrong = if (right == "000000") "111111" else "000000"
        assertEquals("phone_code_wrong", json(redeem(code, wrong, email)).str("code"))
        repeat(4) { redeem(code, wrong, email) }
        assertEquals("phone_code_locked", json(redeem(code, right, email)).str("code"))
        // Davet kullanılmamış kalır; müdür yeniden gönderir, veli yeni kodla bağlanır.
        val fresh = json(send("POST", "/api/invites/$code/resend", admin, "{}")).str("code")
        assertEquals(200, redeem(fresh, phoneCode(fresh), email).status.value)
        // Hesaba doğrulanmış numara yazılır.
        val token = loginWith(email, "GizliSifre1")
        assertEquals(phone, json(get("/api/me", token)).jsonObject.getValue("user").str("phone"))
    }

    @Test
    fun `kod tahmini davet basina sinirlidir, eski numarasiz davet numarasiz yenilenmez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val child = newChild(admin, System.nanoTime(), "Sinir")
        val code = invite(admin, child, "Anne")
        val email = "sinir.${System.nanoTime()}@ornek.test"
        // Her kodda 5 yanlış deneme; bir dakikalık bekleme veritabanında geri alınarak hızlandırılır.
        repeat(3) {
            assertEquals(200, send("POST", "/api/auth/invites/$code/phone-code", "", "{}").status.value)
            val wrong = if (lastSmsCode() == "000000") "111111" else "000000"
            repeat(5) { redeem(code, wrong, email) }
            dbQuery { PhoneCodesTable.update({ PhoneCodesTable.subject eq code }) { it[createdAt] = Clock.System.now() - 2.minutes } }
        }
        // Toplam 15 yanlıştan sonra yeni kod verilmez; müdür daveti yeniden gönderince açılır.
        assertEquals("phone_code_limit", json(send("POST", "/api/auth/invites/$code/phone-code", "", "{}")).str("code"))
        val fresh = json(send("POST", "/api/invites/$code/resend", admin, "{}")).str("code")
        assertEquals(200, redeem(fresh, phoneCode(fresh), email).status.value)

        // Numarasız eski davet: yeniden gönderirken numara istenir.
        val legacy = "ESKI${System.nanoTime() % 10000}".padEnd(8, 'X').take(8)
        val adminUser = java.util.UUID.fromString(json(get("/api/me", admin)).jsonObject.getValue("user").str("id"))
        dbQuery {
            Invites.insert {
                it[Invites.code] = legacy; it[orgId] = Invites.select(Invites.orgId).where { Invites.code eq fresh }.single()[Invites.orgId]
                it[createdBy] = adminUser
                it[createdAt] = Clock.System.now(); it[expiresAt] = Clock.System.now() + 1.days
            }
            InviteChildren.insert { it[InviteChildren.code] = legacy; it[InviteChildren.participantId] = java.util.UUID.fromString(child); it[InviteChildren.relation] = "Baba" }
        }
        assertFalse(json(get("/api/participants/$child/invites", admin)).arr.first { it.str("code") == legacy }.jsonObject.getValue("requiresPhoneCode").jsonPrimitive.boolean)
        assertEquals(400, send("POST", "/api/invites/$legacy/resend", admin, "{}").status.value)
        val renewed = json(send("POST", "/api/invites/$legacy/resend", admin, """{"phone":"0533 222 33 44"}"""))
        assertEquals("+905332223344", renewed.str("phone"))
        assertTrue(renewed.jsonObject.getValue("requiresPhoneCode").jsonPrimitive.boolean)
    }

    @Test
    fun `bir cocugun iki velisi ayri hesaplarla baglanir, biri ayrilinca oburu etkilenmez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val tag = System.nanoTime()
        val child = newChild(admin, tag, "Ortak")
        val mother = "anne.$tag@ornek.test"
        val father = "baba.$tag@ornek.test"
        val motherCode = invite(admin, child, "Anne")
        val fatherCode = invite(admin, child, "Baba")
        assertEquals(200, redeem(motherCode, phoneCode(motherCode), mother).status.value)
        assertEquals(200, redeem(fatherCode, phoneCode(fatherCode), father).status.value)
        val motherToken = loginWith(mother, "GizliSifre1")
        val fatherToken = loginWith(father, "GizliSifre1")
        val motherId = json(get("/api/me", motherToken)).jsonObject.getValue("user").str("id")
        val fatherId = json(get("/api/me", fatherToken)).jsonObject.getValue("user").str("id")
        assertNotEquals(motherId, fatherId)
        val guardians = json(get("/api/participants/$child", admin)).jsonObject.getValue("guardians").arr.map { it.str("userId") }.toSet()
        assertEquals(setOf(motherId, fatherId), guardians)
        listOf(motherToken, fatherToken).forEach { t ->
            json(get("/api/legal/documents", t)).arr.forEach { send("POST", "/api/legal/decisions", t, """{"documentId":"${it.str("id")}","accepted":true}""") }
            assertEquals(200, get("/api/participants/$child", t).status.value)
        }

        // Anne çocuktan ayrılır: baba aynen sürer.
        assertEquals(200, send("POST", "/api/participants/$child/guardians/$motherId/unlink", admin, "{}").status.value)
        assertEquals(404, get("/api/participants/$child", motherToken).status.value)
        assertEquals(200, get("/api/participants/$child", fatherToken).status.value)
        // Baba pasife alınır: annenin bağlantısını müdür geri kurar, babanınki kapalı kalır.
        assertEquals(200, send("POST", "/api/guardians/$fatherId/deactivate", admin, "{}").status.value)
        assertEquals(401, get("/api/me", fatherToken).status.value)
        assertEquals(200, send("POST", "/api/participants/$child/guardians/$motherId/relink", admin, "{}").status.value)
        assertEquals(200, get("/api/participants/$child", motherToken).status.value)
    }

    @Test
    fun `cocuk kurumdan ayrilinca velinin o kurumdaki erisimi biter, obur kurum surer`() = TestServer.run {
        val papatyaAdmin = login("mudur@papatya.test")
        val laleAdmin = login("mudur@lale.test")
        val tag = System.nanoTime()
        val email = "ayrilis.$tag@ornek.test"
        val pChild = newChild(papatyaAdmin, tag, "Kalan")
        val lChild = newChild(laleAdmin, tag, "Giden")
        val pCode = invite(papatyaAdmin, pChild, "Anne")
        assertEquals(200, redeem(pCode, phoneCode(pCode), email).status.value)
        val pToken = loginWith(email, "GizliSifre1")
        val lCode = invite(laleAdmin, lChild, "Anne")
        val lToken = json(send("POST", "/api/auth/invites/accept", pToken, """{"code":"$lCode","phoneCode":"${phoneCode(lCode)}"}""")).str("token")
        listOf(pToken, lToken).forEach { t ->
            json(get("/api/legal/documents", t)).arr.forEach { send("POST", "/api/legal/decisions", t, """{"documentId":"${it.str("id")}","accepted":true}""") }
        }
        assertEquals(2, json(get("/api/me/contexts", pToken)).arr.size)

        // Lale'deki çocuk kurumdan ayrılır (kayıt silinir).
        assertEquals(200, send("DELETE", "/api/participants/$lChild", laleAdmin, "").status.value)
        // Lale'nin çocuğu, sınıfları ve kurum geneli içeriği artık görünmez.
        assertEquals(404, get("/api/participants/$lChild", lToken).status.value)
        assertTrue(json(get("/api/me", lToken)).jsonObject.getValue("children").arr.isEmpty())
        assertTrue(json(get("/api/groups", lToken)).arr.isEmpty())
        assertTrue(json(get("/api/announcements", lToken)).arr.isEmpty())
        // Seçicide Lale kalmaz; Papatya'daki çocuk ve erişim aynen sürer.
        assertEquals(listOf(pChild), json(get("/api/me/contexts", pToken)).arr.flatMap { it.jsonObject.getValue("children").arr.map { c -> c.str("id") } })
        assertEquals(200, get("/api/participants/$pChild", pToken).status.value)
    }

    @Test
    fun `veli numarasini kodla degistirir, hesap ve cocuklar ayni kalir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val tag = System.nanoTime()
        val child = newChild(admin, tag, "Numara")
        val email = "numara.$tag@ornek.test"
        val oldPhone = ApiClient.nextPhone()
        val code = invite(admin, child, "Anne", oldPhone)
        assertEquals(200, redeem(code, phoneCode(code), email).status.value)
        val token = loginWith(email, "GizliSifre1")
        val before = json(get("/api/me", token)).jsonObject

        assertEquals(400, send("POST", "/api/me/phone/code", token, """{"phone":"12345"}""").status.value)
        val newPhone = ApiClient.nextPhone()
        val sent = json(send("POST", "/api/me/phone/code", token, """{"phone":"$newPhone"}"""))
        assertTrue(sent.str("maskedPhone").endsWith(newPhone.takeLast(2)))
        assertEquals(newPhone, TestServer.sms.all().last().to)
        val right = lastSmsCode()
        assertEquals("phone_code_wrong", json(send("PUT", "/api/me/phone", token, """{"code":"${if (right == "999999") "888888" else "999999"}"}""")).str("code"))
        assertEquals(200, send("PUT", "/api/me/phone", token, """{"code":"$right"}""").status.value)
        // Kod tek kullanımlık.
        assertEquals(409, send("PUT", "/api/me/phone", token, """{"code":"$right"}""").status.value)

        val after = json(get("/api/me", token)).jsonObject
        assertEquals(newPhone, after.getValue("user").str("phone"))
        assertEquals(before.getValue("user").str("id"), after.getValue("user").str("id"))
        assertEquals(listOf(child), after.getValue("children").arr.map { it.str("id") })
        // Giriş aynen sürer; KVKK onayından sonra çocuk görünür.
        val again = loginWith(email, "GizliSifre1")
        json(get("/api/legal/documents", again)).arr.forEach { send("POST", "/api/legal/decisions", again, """{"documentId":"${it.str("id")}","accepted":true}""") }
        assertEquals(200, get("/api/participants/$child", again).status.value)
    }
}
