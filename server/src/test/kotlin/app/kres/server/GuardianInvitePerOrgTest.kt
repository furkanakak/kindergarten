package app.kres.server

import app.kres.server.db.Accounts
import app.kres.server.db.dbQuery
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.select
import kotlin.test.*

/**
 * Davet kurumdaki veli başınadır (Furkan'ın onayladığı akış):
 *  - Aynı kurumda aynı velinin iki çocuğu tek davettir; kabul edilince ikisi de bağlanır.
 *  - Sonradan eklenen kardeş için link gitmez; veli uygulamada onaylar (ya da reddeder).
 *  - Başka kurum kendi davetini gönderir; kabulde o numaraya kod gider, çocuk aynı hesapta görünür.
 *  - Kayıtta veli girilince link SMS ile kendiliğinden gider.
 */
class GuardianInvitePerOrgTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.bool(key: String) = jsonObject.getValue(key).jsonPrimitive.boolean
    private fun JsonElement.obj(key: String) = jsonObject.getValue(key)
    private val JsonElement.arr get() = jsonArray

    private suspend fun ApiClient.newChild(admin: String, name: String): String {
        val group = json(get("/api/groups", admin)).arr.first().str("id")
        return json(send("POST", "/api/participants", admin, """{"groupId":"$group","firstName":"$name","lastName":"K${System.nanoTime()}"}""")).str("id")
    }

    private suspend fun ApiClient.redeem(code: String, phoneCode: String?, email: String): String {
        val r = send(
            "POST", "/api/auth/invites/redeem", "",
            """{"code":"$code",${phoneCode?.let { "\"phoneCode\":\"$it\"," } ?: ""}"displayName":"Veli","email":"$email","password":"GizliSifre1"}""",
        )
        assertEquals(200, r.status.value, r.toString())
        return json(r).str("token")
    }

    private suspend fun ApiClient.childIds(token: String, orgId: String? = null): Set<String> =
        json(get("/api/me/contexts", token)).arr
            .filter { orgId == null || it.obj("organization").str("id") == orgId }
            .flatMap { c -> c.obj("children").arr.map { it.str("id") } }.toSet()

    private suspend fun ApiClient.acceptConsents(token: String) =
        json(get("/api/legal/documents", token)).arr.forEach { send("POST", "/api/legal/decisions", token, """{"documentId":"${it.str("id")}","accepted":true}""") }

    private fun smsTo(phone: String) = TestServer.sms.all().filter { it.to == phone }

    @Test
    fun `ayni kurumda bir veliye tek davet, kabul edince kardeslerin hepsi baglanir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val defne = newChild(admin, "Defne")
        val can = newChild(admin, "Can")
        val phone = ApiClient.nextPhone()

        val first = invite(admin, defne, "Anne", phone)
        val second = invite(admin, can, "Anne", phone)
        assertEquals(first, second, "aynı kurumda aynı numaraya ikinci link açılmamalı")
        // Panelde iki çocuğun sayfasında da aynı davet, iki çocukla görünür.
        val listed = json(get("/api/participants/$can/invites", admin)).arr.single()
        assertEquals(setOf(defne, can), listed.obj("children").arr.map { it.str("participantId") }.toSet())
        // Linki açan veli iki çocuğu da görür.
        val preview = json(get("/api/auth/invites/$first", ""))
        assertEquals(setOf("Defne", "Can"), preview.obj("children").arr.map { it.str("firstName") }.toSet())

        val token = redeem(first, phoneCode(first), "kardes.${System.nanoTime()}@ornek.test")
        assertEquals(setOf(defne, can), childIds(token))
        assertEquals("USED", json(get("/api/participants/$defne/invites", admin)).arr.single().str("status"))
    }

    @Test
    fun `sonradan eklenen kardesi veli uygulamada onaylar, link ve kod gerekmez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val defne = newChild(admin, "Defne")
        val phone = ApiClient.nextPhone()
        val first = invite(admin, defne, "Baba", phone)
        val token = redeem(first, phoneCode(first), "uygulama.${System.nanoTime()}@ornek.test")
        acceptConsents(token)
        val membership = json(get("/api/me", token)).obj("user").str("id")

        // Kardeş sonradan geldi: aynı numara eklenince link SMS'i gitmez, uygulama içi istek açılır.
        val smsBefore = smsTo(phone).size
        val ela = newChild(admin, "Ela")
        val request = json(send("POST", "/api/invites", admin, """{"participantId":"$ela","relation":"Baba","phone":"$phone"}"""))
        assertTrue(request.bool("inApp"))
        assertEquals(smsBefore, smsTo(phone).size, "bağlı veliye link SMS'i gitmemeli")

        // Veli isteği uygulamada görür ve kodsuz onaylar; aynı hesap, aynı kurum üyeliği.
        val pending = json(get("/api/me/invites", token)).arr.single()
        assertEquals(listOf("Ela"), pending.obj("children").arr.map { it.str("firstName") })
        val accepted = send("POST", "/api/auth/invites/accept", token, """{"code":"${pending.str("code")}"}""")
        assertEquals(200, accepted.status.value, accepted.toString())
        val after = json(accepted).str("token")
        assertEquals(membership, json(get("/api/me", after)).obj("user").str("id"))
        assertEquals(setOf(defne, ela), childIds(after))
        assertTrue(json(get("/api/me/invites", after)).arr.isEmpty())

        // Aynı kurumda bir kardeş daha: veli bu kez reddeder; çocuk bağlanmaz, panelde iptal görünür.
        val mert = newChild(admin, "Mert")
        val code = json(send("POST", "/api/invites", admin, """{"participantId":"$mert","relation":"Baba","phone":"$phone"}""")).str("code")
        assertEquals(200, send("POST", "/api/me/invites/$code/decline", after, "{}").status.value)
        assertEquals(setOf(defne, ela), childIds(after))
        assertEquals("CANCELED", json(get("/api/participants/$mert/invites", admin)).arr.single().str("status"))

        // Uygulama içi istek başkasının hesabına kodsuz bağlanamaz: link başka birine giderse numaraya kod istenir.
        val eren = newChild(admin, "Eren")
        val other = json(send("POST", "/api/invites", admin, """{"participantId":"$eren","relation":"Baba","phone":"$phone"}""")).str("code")
        val stranger = login("veli@papatya.test")
        val denied = send("POST", "/api/auth/invites/accept", stranger, """{"code":"$other"}""")
        assertEquals("phone_code_required", json(denied).str("code"))
        // Zaten bağlı olduğu çocuğa yeniden eklenemez.
        val again = send("POST", "/api/invites", admin, """{"participantId":"$defne","relation":"Baba","phone":"$phone"}""")
        assertEquals("guardian_already_linked", json(again).str("code"))
    }

    @Test
    fun `baska kurum kendi davetini kodla gonderir, cocuk ayni hesapta gorunur`() = TestServer.run {
        val papatya = login("mudur@papatya.test")
        val lale = login("mudur@lale.test")
        val phone = ApiClient.nextPhone()
        val defne = newChild(papatya, "Defne")
        val code = invite(papatya, defne, "Anne", phone)
        val token = redeem(code, phoneCode(code), "ikikurum.${System.nanoTime()}@ornek.test")

        val ece = newChild(lale, "Ece")
        val laleInvite = json(send("POST", "/api/invites", lale, """{"participantId":"$ece","relation":"Anne","phone":"$phone"}"""))
        assertFalse(laleInvite.bool("inApp"), "başka kurumun daveti uygulama içi onay olmamalı")
        assertTrue(laleInvite.bool("requiresPhoneCode"))
        val laleCode = laleInvite.str("code")
        // Kod istenir; kodla kabul edilince çocuk aynı hesaba eklenir, yeni hesap açılmaz.
        assertEquals("phone_code_required", json(send("POST", "/api/auth/invites/accept", token, """{"code":"$laleCode"}""")).str("code"))
        val pc = phoneCode(laleCode)
        val accepted = send("POST", "/api/auth/invites/accept", token, """{"code":"$laleCode","phoneCode":"$pc"}""")
        assertEquals(200, accepted.status.value, accepted.toString())
        val after = json(accepted).str("token")
        // Tek hesap, iki kurum bağlamı: aynı girişle iki çocuk da görünür.
        assertEquals(2, json(get("/api/me/contexts", after)).arr.size)
        assertEquals(setOf(defne, ece), childIds(after))
        assertEquals(setOf(defne, ece), childIds(token))
    }

    @Test
    fun `kayitta veli girilince davet linki SMS ile kendiliginden gider`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val group = json(get("/api/groups", admin)).arr.first().str("id")
        val mother = ApiClient.nextPhone()
        val father = ApiClient.nextPhone()
        val created = send(
            "POST", "/api/participants", admin,
            """{"groupId":"$group","firstName":"Zeynep","lastName":"K${System.nanoTime()}","guardians":[
                {"relation":"Anne","phone":"$mother","name":"Ayşe"},{"relation":"Baba","phone":"$father"}]}""",
        )
        assertEquals(200, created.status.value, created.toString())
        val child = json(created).str("id")
        val invites = json(get("/api/participants/$child/invites", admin)).arr
        assertEquals(2, invites.size)
        for (number in listOf(mother, father)) {
            val inv = invites.single { it.str("phone") == number }
            val sms = smsTo(number).single()
            assertTrue(sms.text.contains(inv.str("link")) && sms.text.contains("Zeynep"), sms.text)
        }
        // Panelden açılan davet de varsayılan olarak SMS ile gider.
        val aunt = ApiClient.nextPhone()
        invite(admin, child, "Teyze", aunt)
        assertEquals(1, smsTo(aunt).size)
        // Geçersiz numara kaydı hiç açmaz.
        val bad = send("POST", "/api/participants", admin, """{"groupId":"$group","firstName":"X","lastName":"Y","guardians":[{"relation":"Anne","phone":"123"}]}""")
        assertEquals("invalid_phone", json(bad).str("code"))
    }

    @Test
    fun `dogrulanmamis numaraya uygulama ici onay gitmez, kod istenir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        // Demo velinin hesabındaki numara kurumca yazılmıştır, SMS koduyla doğrulanmamıştır.
        val demoPhone = dbQuery {
            Accounts.select(Accounts.phone).where { Accounts.email eq "veli@papatya.test" }.single()[Accounts.phone]
        } ?: error("demo velinin numarası yok")
        val child = newChild(admin, "Yabanci")
        val invite = json(send("POST", "/api/invites", admin, """{"participantId":"$child","relation":"Anne","phone":"$demoPhone"}"""))
        assertFalse(invite.bool("inApp"), "doğrulanmamış numaraya kodsuz onay gitmemeli")
        val veli = login("veli@papatya.test")
        assertEquals("phone_code_required", json(send("POST", "/api/auth/invites/accept", veli, """{"code":"${invite.str("code")}"}""")).str("code"))
    }

    @Test
    fun `yeniden gonderilen davet ayni numaranin diger kardeslerini dusurmez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val a = newChild(admin, "Ada")
        val b = newChild(admin, "Bora")
        val wrong = ApiClient.nextPhone()
        val right = ApiClient.nextPhone()
        val codeA = invite(admin, a, "Anne", wrong)
        invite(admin, b, "Anne", right)
        // A'nın numarası yanlış girilmişti; doğru numarayla yeniden gönderilince B de aynı yeni linkte kalır.
        val renewed = json(send("POST", "/api/invites/$codeA/resend", admin, """{"phone":"$right"}"""))
        assertEquals(setOf(a, b), renewed.obj("children").arr.map { it.str("participantId") }.toSet())
        assertEquals(renewed.str("code"), json(get("/api/participants/$b/invites", admin)).arr.single { it.str("status") == "OPEN" }.str("code"))
    }

    @Test
    fun `ayrilan veli davetle geri eklenemez, mudur yeniden baglar`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val child = newChild(admin, "Deniz")
        val phone = ApiClient.nextPhone()
        val code = invite(admin, child, "Baba", phone)
        val token = redeem(code, phoneCode(code), "ayrilan.${System.nanoTime()}@ornek.test")
        val membership = json(get("/api/me", token)).obj("user").str("id")
        assertEquals(200, send("POST", "/api/participants/$child/guardians/$membership/unlink", admin, "{}").status.value)
        val again = send("POST", "/api/invites", admin, """{"participantId":"$child","relation":"Baba","phone":"$phone"}""")
        assertEquals("guardian_unlinked", json(again).str("code"))
    }
}
