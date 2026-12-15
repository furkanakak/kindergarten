package app.kres.server

import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * Müdürün personel e-postasını değiştirmesi (PUT /api/staff/{id}, alan: email). Giriş hemen yeni adrese geçer;
 * başka hesapta kullanılan adres, başka kurumda da kullanılan hesap, geçersiz biçim, yetkisiz kişi reddedilir.
 * Demo kişileri değiştirilmez; her test kendi personelini açar.
 */
class StaffEmailTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content

    private data class Staff(val id: String, val email: String)

    private fun uniqueEmail(prefix: String = "personel") = "$prefix.${System.nanoTime()}@papatya.test"

    /** Personel açar; [setPassword] ise şifresini de belirler. */
    private suspend fun ApiClient.newStaff(admin: String, role: String = "TEACHER", setPassword: Boolean = true): Staff {
        val email = uniqueEmail()
        val created = send("POST", "/api/staff", admin, """{"displayName":"Test $role","email":"$email","role":"$role"}""")
        assertEquals(200, created.status.value, created.toString())
        val body = json(created).jsonObject
        if (setPassword) {
            val token = body.getValue("passwordLink").str("link").substringAfterLast("/sifre/")
            assertEquals(200, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$token","password":"GizliSifre1"}""").status.value)
        }
        return Staff(body.getValue("member").str("id"), email)
    }

    private suspend fun ApiClient.update(admin: String, id: String, email: String?, extra: String = ""): io.ktor.client.statement.HttpResponse {
        val emailField = email?.let { ""","email":"$it"""" } ?: ""
        return send("PUT", "/api/staff/$id", admin, """{"displayName":"Test TEACHER","role":"TEACHER"$emailField$extra}""")
    }

    private suspend fun ApiClient.loginStatus(email: String, password: String = "GizliSifre1"): Int =
        send("POST", "/api/auth/login", "", """{"email":"$email","password":"$password"}""").status.value

    @Test
    fun `mudur e-postayi degistirir, giris yeni adrese gecer, kayit ve e-postalar yazilir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val staff = newStaff(admin)
        val session = loginWith(staff.email, "GizliSifre1")
        val newEmail = uniqueEmail("yeni")

        // Büyük harf ve boşluk girişteki gibi normalize edilir.
        val r = update(admin, staff.id, "  ${newEmail.uppercase()} ", ""","phone":"0532 000 00 00"""")
        assertEquals(200, r.status.value, r.toString())
        val member = json(r).jsonObject
        assertEquals(newEmail, member.getValue("email").jsonPrimitive.content)
        assertEquals("0532 000 00 00", member.getValue("phone").jsonPrimitive.content)

        assertEquals(200, loginStatus(newEmail))
        assertEquals(401, loginStatus(staff.email))
        // Şifre değişmedi: açık oturum sürer.
        assertEquals(200, get("/api/me", session).status.value)

        // Yeni adrese onay, eski adrese bilgi e-postası.
        assertTrue(TestServer.mails.to(newEmail).any { it.subject == "Giriş e-postanız değişti" })
        val notice = TestServer.mails.to(staff.email).last { it.subject == "Giriş e-postanız değişti" }
        assertFalse(newEmail in notice.text, "eski adrese giden e-postada yeni adres maskelenir")

        // Kayıt: maskeli eski → yeni adres, düz adres yazılmaz.
        val log = json(get("/api/staff/access-log", admin)).jsonArray.filter { it.str("userId") == staff.id }
        val entry = log.first { it.str("action") == "EMAIL_CHANGED" }
        val detail = entry.str("detail")
        assertFalse(staff.email in detail || newEmail in detail, detail)
        assertEquals("p***@papatya.test → y***@papatya.test", detail)
        assertEquals("Selin Aydın", entry.str("by"))

        // Aynı adresle tekrar kaydetmek değişiklik sayılmaz; email gönderilmezse de değişmez (eski istemciler).
        assertEquals(200, update(admin, staff.id, newEmail).status.value)
        assertEquals(200, update(admin, staff.id, null).status.value)
        val after = json(get("/api/staff/access-log", admin)).jsonArray.filter { it.str("userId") == staff.id && it.str("action") == "EMAIL_CHANGED" }
        assertEquals(1, after.size)
        assertEquals(200, loginStatus(newEmail))
    }

    @Test
    fun `bekleyen sifre linki iptal olur, sifresi olmayana yeni adrese kurulum linki gider`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val created = send("POST", "/api/staff", admin, """{"displayName":"Yeni","email":"${uniqueEmail()}","role":"TEACHER"}""")
        val body = json(created).jsonObject
        val id = body.getValue("member").str("id")
        val oldToken = body.getValue("passwordLink").str("link").substringAfterLast("/sifre/")
        val newEmail = uniqueEmail("duzeltme")

        assertEquals(200, update(admin, id, newEmail).status.value)
        // Eski adrese giden link artık çalışmaz.
        assertEquals(409, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$oldToken","password":"GizliSifre1"}""").status.value)
        // Yeni adrese yeni kurulum linki gitti; onunla şifre belirlenir ve yeni adresle girilir.
        val mail = TestServer.mails.to(newEmail).last { it.subject == "Şifrenizi belirleyin" }
        val newToken = Regex("/sifre/([^\\s]+)").find(mail.text)!!.groupValues[1]
        assertEquals(200, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$newToken","password":"GizliSifre1"}""").status.value)
        assertEquals(200, loginStatus(newEmail))
    }

    @Test
    fun `baska hesapta kullanilan adres reddedilir (ayni kurum, baska kurum, platform)`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val staff = newStaff(admin)
        val other = newStaff(admin)
        for (taken in listOf(other.email, "MUDUR@LALE.TEST", "platform@kres.test")) {
            val r = update(admin, staff.id, taken)
            assertEquals(409, r.status.value, taken)
            assertEquals("email_taken", json(r).str("code"))
            assertEquals("Bu e-posta başka bir hesapta kullanılıyor", json(r).str("message"))
        }
        assertEquals(200, loginStatus(staff.email))
    }

    @Test
    fun `gecersiz bicim reddedilir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val staff = newStaff(admin)
        for (bad in listOf("", "adres", "a@b", "a b@c.com")) {
            assertEquals(400, update(admin, staff.id, bad).status.value, bad)
        }
        assertEquals(200, loginStatus(staff.email))
    }

    @Test
    fun `baska kurumda da kullanilan hesabin e-postasini mudur degistiremez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val laleAdmin = login("mudur@lale.test")
        val staff = newStaff(admin)
        // Öğretmenin çocuğu Lale'de: aynı hesap iki kurumda.
        val lGroup = json(get("/api/groups", laleAdmin)).jsonArray.first().str("id")
        val lChild = json(send("POST", "/api/participants", laleAdmin, """{"groupId":"$lGroup","firstName":"Ö","lastName":"Ç${System.nanoTime()}"}""")).str("id")
        val code = invite(laleAdmin, lChild, "Anne")
        assertEquals(200, send("POST", "/api/auth/invites/redeem", "", """{"code":"$code","phoneCode":"${phoneCode(code)}","displayName":"X","email":"${staff.email}","password":"GizliSifre1"}""").status.value)

        val r = update(admin, staff.id, uniqueEmail("yeni"))
        assertEquals(409, r.status.value)
        assertEquals("email_profile_only", json(r).str("code"))
        assertEquals("Bu kişi e-postasını kendi profilinden değiştirebilir", json(r).str("message"))
        assertEquals(200, loginStatus(staff.email))
        // Aynı adresi göndermek (ör. yalnız telefon düzenlemesi) engellenmez.
        assertEquals(200, update(admin, staff.id, staff.email).status.value)
    }

    @Test
    fun `yetkisiz roller ve baska kurum degistiremez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val staff = newStaff(admin)
        val target = uniqueEmail("ele.gecir")
        // Öğretmen, muhasebe, servis: personel yönetimi izni yok.
        for (who in listOf("elif@papatya.test", "muhasebe@papatya.test", "servis@papatya.test")) {
            assertEquals(403, update(login(who), staff.id, target).status.value, who)
        }
        // Başka kurumun müdürü bu kişiyi bulamaz.
        assertEquals(404, update(login("mudur@lale.test"), staff.id, target).status.value)
        assertEquals(200, loginStatus(staff.email))
        assertEquals(401, loginStatus(target))
    }
}
