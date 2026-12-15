package app.kres.server

import app.kres.server.db.AccountAuditLog
import app.kres.server.db.Accounts
import app.kres.server.db.PhoneCodesTable
import app.kres.server.db.dbQuery
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.util.UUID
import kotlin.test.*

/**
 * Kişinin kendi giriş e-postasını Profil'den değiştirmesi: mevcut şifre, yeni adrese kod, kodla onay.
 * Giriş adresi yalnızca onaydan sonra değişir. Demo kişileri değiştirilmez; her test kendi hesabını açar.
 */
class EmailChangeTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content

    private data class Person(val email: String, val token: String, val membershipId: String)

    private fun uniqueEmail(prefix: String) = "$prefix.${System.nanoTime()}@ornek.test"

    /** Papatya'da şifresini belirlemiş bir öğretmen ve açık oturumu. */
    private suspend fun ApiClient.teacher(admin: String): Person {
        val email = uniqueEmail("ogretmen")
        val created = json(send("POST", "/api/staff", admin, """{"displayName":"Öğretmen","email":"$email","role":"TEACHER"}"""))
        val setup = created.jsonObject.getValue("passwordLink").str("link").substringAfterLast("/sifre/")
        assertEquals(200, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$setup","password":"GizliSifre1"}""").status.value)
        return Person(email, loginWith(email, "GizliSifre1"), created.jsonObject.getValue("member").str("id"))
    }

    private suspend fun ApiClient.requestCode(token: String, newEmail: String, password: String = "GizliSifre1") =
        send("POST", "/api/me/email/code", token, """{"newEmail":"$newEmail","currentPassword":"$password"}""")

    private suspend fun ApiClient.confirm(token: String, code: String) =
        send("PUT", "/api/me/email", token, """{"code":"$code"}""")

    private suspend fun ApiClient.loginStatus(email: String, password: String = "GizliSifre1") =
        send("POST", "/api/auth/login", "", """{"email":"$email","password":"$password"}""").status.value

    private fun codeSentTo(email: String): String =
        TestServer.mails.to(email).last { it.subject == "E-posta doğrulama kodunuz" }.text.let { Regex("\\b(\\d{6})\\b").find(it)!!.groupValues[1] }

    private suspend fun auditOf(email: String): List<Pair<String, String?>> = dbQuery {
        val accountId = Accounts.selectAll().where { Accounts.email eq email }.single()[Accounts.id]
        AccountAuditLog.selectAll().where { AccountAuditLog.accountId eq accountId }.orderBy(AccountAuditLog.at, SortOrder.ASC)
            .map { it[AccountAuditLog.action] to it[AccountAuditLog.detail] }
    }

    @Test
    fun `giris adresi yalnizca kodla onaydan sonra degisir, eski adrese bilgi gider, kayit yazilir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val me = teacher(admin)
        val newEmail = uniqueEmail("yeni")

        val sent = requestCode(me.token, "  ${newEmail.uppercase()} ")
        assertEquals(200, sent.status.value, sent.toString())
        assertEquals("y***@ornek.test", json(sent).str("maskedEmail"))
        // Onaydan önce giriş eski adresle sürer.
        assertEquals(200, loginStatus(me.email))
        assertEquals(401, loginStatus(newEmail))

        // Müdürün ürettiği, kullanılmamış sıfırlama linki (eski adrese gitti).
        val reset = json(send("POST", "/api/staff/${me.membershipId}/password-reset", admin, "{}")).str("link").substringAfterLast("/sifre/")

        val code = codeSentTo(newEmail)
        assertEquals(200, confirm(me.token, code).status.value)
        assertEquals(200, loginStatus(newEmail))
        assertEquals(401, loginStatus(me.email))
        // Oturum sürer, profilde yeni adres görünür.
        val user = json(get("/api/me", me.token)).jsonObject.getValue("user")
        assertEquals(newEmail, user.str("email"))

        // Eski adrese bilgi; yeni adres maskeli.
        val notice = TestServer.mails.to(me.email).last { it.subject == "E-postanız değişti" }
        assertFalse(newEmail in notice.text)
        assertTrue("y***@ornek.test" in notice.text)

        // Bekleyen sıfırlama linki iptal.
        assertEquals(409, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$reset","password":"Ele6Gecir99"}""").status.value)

        // Kod tek kullanımlık.
        assertEquals(409, confirm(me.token, code).status.value)

        // Kayıt: istek ve onay, adresler maskeli.
        val audit = auditOf(newEmail)
        assertEquals(listOf("EMAIL_CHANGE_REQUESTED", "EMAIL_CHANGED"), audit.map { it.first })
        assertTrue(audit.all { (_, detail) -> detail == "o***@ornek.test → y***@ornek.test" }, audit.toString())
    }

    @Test
    fun `yanlis sifre reddedilir ve giris kilidine sayilir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val me = teacher(admin)
        val target = uniqueEmail("hedef")
        val wrong = requestCode(me.token, target, password = "Yanlis123")
        assertEquals(400, wrong.status.value)
        assertEquals("wrong_password", json(wrong).str("code"))
        assertTrue(TestServer.mails.to(target).isEmpty())
        // Girişteki sınırla aynı sayaç: 10 hatalı denemeden sonra hem bu uç hem giriş kilitlenir.
        repeat(9) { assertEquals(400, requestCode(me.token, target, password = "Yanlis123").status.value) }
        assertEquals(429, requestCode(me.token, target).status.value)
        assertEquals(429, loginStatus(me.email))
    }

    @Test
    fun `kullanilan adres, ayni adres ve gecersiz bicim reddedilir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val me = teacher(admin)
        for (taken in listOf("veli@papatya.test", "MUDUR@LALE.TEST", "platform@kres.test")) {
            val r = requestCode(me.token, taken)
            assertEquals(409, r.status.value, taken)
            assertEquals("email_taken", json(r).str("code"))
        }
        assertEquals(400, requestCode(me.token, me.email.uppercase()).status.value)
        assertEquals(400, requestCode(me.token, "gecersiz").status.value)
    }

    @Test
    fun `kodun suresi dolar, yeniden istemek oncekinin yerine gecer, yanlis kod reddedilir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val me = teacher(admin)
        val first = uniqueEmail("ilk")
        assertEquals(200, requestCode(me.token, first).status.value)
        val firstCode = codeSentTo(first)

        // Yeniden istemek (bir dakika sonra) öncekini geçersiz kılar.
        val accountId = dbQuery { Accounts.selectAll().where { Accounts.email eq me.email }.single()[Accounts.id] }
        ageCodes(accountId, minutes = 2)
        val second = uniqueEmail("ikinci")
        assertEquals(200, requestCode(me.token, second).status.value)
        val secondCode = codeSentTo(second)
        // Önceki kod artık eşleşmez (yalnızca son gönderilen kod geçerlidir).
        if (firstCode != secondCode) assertEquals(400, confirm(me.token, firstCode).status.value)

        // Yanlış kod.
        val wrong = if (secondCode == "000000") "111111" else "000000"
        assertEquals(400, confirm(me.token, wrong).status.value)

        // Süresi dolan kod çalışmaz; giriş adresi değişmez.
        ageCodes(accountId, minutes = 31)
        assertEquals(409, confirm(me.token, secondCode).status.value)
        assertEquals(200, loginStatus(me.email))
        assertEquals(401, loginStatus(second))
    }

    @Test
    fun `veli de kendi e-postasini degistirir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val group = json(get("/api/groups", admin)).jsonArray.first().str("id")
        val child = json(send("POST", "/api/participants", admin, """{"groupId":"$group","firstName":"E","lastName":"D${System.nanoTime()}"}""")).str("id")
        val code = invite(admin, child, "Anne")
        val email = uniqueEmail("veli")
        val redeemed = send("POST", "/api/auth/invites/redeem", "", """{"code":"$code","phoneCode":"${phoneCode(code)}","displayName":"Veli","email":"$email","password":"GizliSifre1"}""")
        assertEquals(200, redeemed.status.value)
        val token = json(redeemed).str("token")
        val newEmail = uniqueEmail("veli.yeni")
        assertEquals(200, requestCode(token, newEmail).status.value)
        assertEquals(200, confirm(token, codeSentTo(newEmail)).status.value)
        assertEquals(200, loginStatus(newEmail))
        assertEquals(401, loginStatus(email))
    }

    /** Hesabın e-posta kodlarını [minutes] dakika geriye çeker (bekleme ve süre dolumu için). */
    private suspend fun ageCodes(accountId: UUID, minutes: Int) = dbQuery {
        val rows = PhoneCodesTable.selectAll()
            .where { (PhoneCodesTable.purpose eq "EMAIL_CHANGE") and (PhoneCodesTable.subject eq accountId.toString()) }.toList()
        rows.forEach { row ->
            val shift = kotlin.time.Duration.parse("${minutes}m")
            PhoneCodesTable.update({ PhoneCodesTable.id eq row[PhoneCodesTable.id] }) {
                it[createdAt] = row[PhoneCodesTable.createdAt] - shift
                it[expiresAt] = row[PhoneCodesTable.expiresAt] - shift
            }
        }
    }
}
