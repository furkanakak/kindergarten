package app.kres.server

import kotlinx.datetime.Clock
import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * Veli bağlantıları ve birden çok çocuklu veli:
 *  - Müdür veliyi çocuktan ayırır: o çocuğun verisi, konuşması, sınıf duyurusu ve bildirimi hemen kapanır; diğer
 *    çocuğu etkilenmez. Geçmiş kalır, yeniden bağlanabilir, işlem kaydına geçer.
 *  - Müdür veli hesabını pasife alır: giriş ve açık oturum kapanır; yeniden açılabilir.
 *  - Kardeşlerin verisi birbirine karışmaz; başka kurumun çocuğuna ulaşılamaz.
 */
class GuardianLinksTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private val JsonElement.arr get() = jsonArray

    private class Family(val token: String, val guardianId: String, val email: String, val first: String, val second: String, val firstGroup: String, val secondGroup: String)

    /** İki farklı sınıfta iki çocuğu olan yeni bir veli (aynı hesap iki davetle bağlanır). */
    private suspend fun ApiClient.newFamily(): Family {
        val admin = login("mudur@papatya.test")
        val groups = json(get("/api/groups", admin)).arr.map { it.str("id") }
        val (g1, g2) = groups.take(2)
        val tag = System.nanoTime()
        fun child(group: String, name: String) = """{"groupId":"$group","firstName":"$name","lastName":"Aile$tag"}"""
        val first = json(send("POST", "/api/participants", admin, child(g1, "Birinci"))).str("id")
        val second = json(send("POST", "/api/participants", admin, child(g2, "İkinci"))).str("id")
        val email = "aile.$tag@ornek.test"
        for (pid in listOf(first, second)) {
            val code = json(send("POST", "/api/invites", admin, """{"participantId":"$pid","relation":"Anne"}""")).str("code")
            val redeemed = send("POST", "/api/auth/invites/redeem", "", """{"code":"$code","displayName":"Aile Annesi","email":"$email","password":"GizliSifre1"}""")
            assertEquals(200, redeemed.status.value, redeemed.toString())
        }
        val token = loginWith(email, "GizliSifre1")
        json(get("/api/legal/documents", token)).arr.forEach {
            send("POST", "/api/legal/decisions", token, """{"documentId":"${it.str("id")}","accepted":true}""")
        }
        val me = json(get("/api/me", token)).jsonObject
        return Family(token, me.getValue("user").str("id"), email, first, second, g1, g2)
    }

    @Test
    fun `veli cocuktan ayrilinca o cocugun her seyi kapanir, kardesi etkilenmez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val f = newFamily()
        assertEquals(setOf(f.first, f.second), json(get("/api/me", f.token)).jsonObject.getValue("children").arr.map { it.str("id") }.toSet())
        val thread = json(send("POST", "/api/threads", f.token, """{"participantId":"${f.first}"}""")).str("id")
        val today = Clock.System.now().toString().take(10)
        val med = """{"name":"Şurup","dosage":"5 ml","timeOfDay":"12:00","startDate":"$today","endDate":"$today"}"""
        assertEquals(200, send("POST", "/api/participants/${f.first}/medications", f.token, med).status.value)

        // Yalnızca müdür ayırır; başka kurumun müdürü veliyi bulamaz.
        val unlink = "/api/participants/${f.first}/guardians/${f.guardianId}/unlink"
        assertEquals(403, send("POST", unlink, login("elif@papatya.test"), """{"reason":"x"}""").status.value)
        assertEquals(404, send("POST", unlink, login("mudur@lale.test"), """{"reason":"x"}""").status.value)
        assertEquals(200, send("POST", unlink, admin, """{"reason":"Velayet değişikliği"}""").status.value)
        assertEquals(404, send("POST", unlink, admin, "{}").status.value)

        // Ayrılan çocuk: ayrıntı, sağlık, ilaç, aidat, teslim, belgeler, günü ve konuşması kapanır.
        for (path in listOf(
            "/api/participants/${f.first}", "/api/participants/${f.first}/medications", "/api/participants/${f.first}/health-card",
            "/api/participants/${f.first}/fees", "/api/participants/${f.first}/pickup-people", "/api/participants/${f.first}/today",
            "/api/documents?participantId=${f.first}", "/api/media?participantId=${f.first}",
        )) assertEquals(404, get(path, f.token).status.value, path)
        assertTrue(json(get("/api/threads", f.token)).arr.none { it.str("id") == thread })
        assertEquals(404, send("POST", "/api/threads/$thread/messages", f.token, """{"body":"Merhaba"}""").status.value)
        assertEquals(404, send("POST", "/api/participants/${f.first}/medications", f.token, med).status.value)

        // Kardeşi açık; veli artık yalnızca onun sınıfındadır.
        val me = json(get("/api/me", f.token)).jsonObject
        assertEquals(listOf(f.second), me.getValue("children").arr.map { it.str("id") })
        assertEquals(setOf(f.secondGroup), me.getValue("groups").arr.map { it.str("id") }.toSet())
        assertEquals(200, get("/api/participants/${f.second}", f.token).status.value)
        assertEquals(200, get("/api/participants/${f.second}/medications", f.token).status.value)

        // Ayrılan çocuğun sınıfına yapılan duyuru veliye görünmez, bildirimi gelmez.
        val title = "Ayrılan sınıf ${System.nanoTime()}"
        assertEquals(200, send("POST", "/api/announcements", admin, """{"title":"$title","body":"Metin","groupId":"${f.firstGroup}"}""").status.value)
        assertTrue(json(get("/api/announcements", f.token)).arr.none { it.str("title") == title })
        assertTrue(json(get("/api/notifications", f.token)).arr.none { it.str("title").contains(title) || it.str("body").contains(title) })

        // Müdür geçmişi görür; işlem kaydına geçer.
        val detail = json(get("/api/participants/${f.first}", admin)).jsonObject
        assertTrue(detail.getValue("guardians").arr.none { it.str("userId") == f.guardianId })
        val ended = detail.getValue("endedGuardians").arr.single { it.str("userId") == f.guardianId }
        assertEquals("Velayet değişikliği", ended.optStr("reason"))
        assertTrue(json(get("/api/participants/${f.first}", login("elif@papatya.test"))).jsonObject.getValue("endedGuardians").arr.isEmpty())
        val audit = json(get("/api/audit?entity=GUARDIANSHIP&participantId=${f.first}", admin)).arr
        assertTrue(audit.any { it.str("action") == "UNLINKED" && it.str("entityId") == f.guardianId })

        // Yeniden bağlanınca her şey geri gelir (konuşma geçmişi dahil).
        val relink = "/api/participants/${f.first}/guardians/${f.guardianId}/relink"
        assertEquals(200, send("POST", relink, admin, """{"reason":"Mahkeme kararı düzeltildi"}""").status.value)
        assertEquals(404, send("POST", relink, admin, "{}").status.value)
        assertEquals(200, get("/api/participants/${f.first}", f.token).status.value)
        assertTrue(json(get("/api/threads", f.token)).arr.any { it.str("id") == thread })
        assertTrue(json(get("/api/participants/${f.first}", admin)).jsonObject.getValue("endedGuardians").arr.isEmpty())
        assertTrue(json(get("/api/audit?entity=GUARDIANSHIP&participantId=${f.first}", admin)).arr.any { it.str("action") == "RELINKED" })
    }

    @Test
    fun `ayrilan veliye eski konusmadan bildirim gitmez, davetle geri baglanamaz, cocuksuz veli kurum icerigini goremez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val f = newFamily()
        val thread = json(send("POST", "/api/threads", f.token, """{"participantId":"${f.first}"}""")).str("id")
        assertEquals(200, send("POST", "/api/threads/$thread/messages", admin, """{"body":"Önceki yanıt"}""").status.value)
        suspend fun inboxAbout(id: String) = json(get("/api/notifications", f.token)).arr.count { n -> n.jsonObject["data"]?.toString()?.contains(id) == true }
        assertTrue(inboxAbout(thread) > 0)
        // Bekleyen bir davet (ör. diğer ebeveyne verilmiş) ayrılmadan önce üretilmiş olsun.
        val pending = json(send("POST", "/api/invites", admin, """{"participantId":"${f.first}","relation":"Baba"}""")).str("code")

        assertEquals(200, send("POST", "/api/participants/${f.first}/guardians/${f.guardianId}/unlink", admin, "{}").status.value)
        // Kutudaki o çocuğa ait eski bildirimler kalkar; personel eski konuşmaya yazsa da veliye bildirim gitmez.
        assertEquals(0, inboxAbout(thread))
        assertEquals(0, inboxAbout(f.first))
        assertEquals(200, send("POST", "/api/threads/$thread/messages", admin, """{"body":"Ayrıldıktan sonra"}""").status.value)
        assertEquals(0, inboxAbout(thread))

        // Bekleyen davet kodu müdürün ayırdığı bağlantıyı geri açamaz.
        val redeem = send("POST", "/api/auth/invites/redeem", "", """{"code":"$pending","displayName":"Aile Annesi","email":"${f.email}","password":"GizliSifre1"}""")
        assertEquals(409, redeem.status.value)
        assertEquals(404, get("/api/participants/${f.first}", f.token).status.value)

        // Son çocuğundan da ayrılan veli kurum geneli duyuru, etkinlik, anket ve belge göremez.
        assertEquals(200, send("POST", "/api/participants/${f.second}/guardians/${f.guardianId}/unlink", admin, "{}").status.value)
        val title = "Kurum geneli ${System.nanoTime()}"
        assertEquals(200, send("POST", "/api/announcements", admin, """{"title":"$title","body":"Metin"}""").status.value)
        for (path in listOf("/api/announcements", "/api/events", "/api/polls", "/api/documents", "/api/bulletins", "/api/approvals")) {
            assertTrue(json(get(path, f.token)).arr.isEmpty(), path)
        }
        assertTrue(json(get("/api/notifications", f.token)).arr.none { it.str("title").contains(title) })
    }

    @Test
    fun `pasif hesap davetle cocuk ekleyemez, diger veli hesap durumunu gormez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val f = newFamily()
        val coCode = json(send("POST", "/api/invites", admin, """{"participantId":"${f.first}","relation":"Baba"}""")).str("code")
        val coEmail = "baba.${System.nanoTime()}@ornek.test"
        assertEquals(200, send("POST", "/api/auth/invites/redeem", "", """{"code":"$coCode","displayName":"Aile Babası","email":"$coEmail","password":"GizliSifre1"}""").status.value)
        val co = loginWith(coEmail, "GizliSifre1")
        json(get("/api/legal/documents", co)).arr.forEach { send("POST", "/api/legal/decisions", co, """{"documentId":"${it.str("id")}","accepted":true}""") }

        assertEquals(200, send("POST", "/api/guardians/${f.guardianId}/deactivate", admin, "{}").status.value)
        // Diğer veli ayrıntıda hesabın kapandığını görmez; müdür görür.
        val seenByCo = json(get("/api/participants/${f.first}", co)).jsonObject.getValue("guardians").arr.single { it.str("userId") == f.guardianId }
        assertTrue(seenByCo.jsonObject.getValue("active").jsonPrimitive.boolean)
        // Kapalı hesap yeni davetle çocuk ekleyemez.
        val other = json(get("/api/groups/${f.firstGroup}/participants", admin)).arr.map { it.str("id") }.first { it != f.first && it != f.second }
        val code = json(send("POST", "/api/invites", admin, """{"participantId":"$other","relation":"Anne"}""")).str("code")
        val redeem = send("POST", "/api/auth/invites/redeem", "", """{"code":"$code","displayName":"Aile Annesi","email":"${f.email}","password":"GizliSifre1"}""")
        assertEquals(403, redeem.status.value)
        assertEquals(200, send("POST", "/api/guardians/${f.guardianId}/reactivate", admin, "{}").status.value)
        val again = loginWith(f.email, "GizliSifre1")
        assertFalse(other in json(get("/api/me", again)).jsonObject.getValue("children").arr.map { it.str("id") })
    }

    @Test
    fun `veli hesabi pasife alinir ve yeniden acilir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val f = newFamily()
        val path = "/api/guardians/${f.guardianId}"
        assertEquals(403, send("POST", "$path/deactivate", login("elif@papatya.test"), "{}").status.value)
        // Personel hesabı bu uçla kapatılamaz.
        val teacherId = json(get("/api/staff", admin)).arr.first { it.str("role") == "TEACHER" }.str("id")
        assertEquals(404, send("POST", "/api/guardians/$teacherId/deactivate", admin, "{}").status.value)

        assertEquals(200, send("POST", "$path/deactivate", admin, """{"reason":"Kayıt dondu"}""").status.value)
        assertEquals(409, send("POST", "$path/deactivate", admin, "{}").status.value)
        assertEquals(401, get("/api/me", f.token).status.value)
        val login = send("POST", "/api/auth/login", "", """{"email":"${f.email}","password":"GizliSifre1"}""")
        assertNotEquals(200, login.status.value)
        // Çocuğun ayrıntısında hesabın kapalı olduğu görünür; bağlantı durur.
        val guardian = json(get("/api/participants/${f.first}", admin)).jsonObject.getValue("guardians").arr.single { it.str("userId") == f.guardianId }
        assertFalse(guardian.jsonObject.getValue("active").jsonPrimitive.boolean)

        assertEquals(200, send("POST", "$path/reactivate", admin, "{}").status.value)
        val again = loginWith(f.email, "GizliSifre1")
        assertEquals(setOf(f.first, f.second), json(get("/api/me", again)).jsonObject.getValue("children").arr.map { it.str("id") }.toSet())
        val actions = json(get("/api/audit?entity=GUARDIAN_ACCOUNT", admin)).arr.filter { it.str("entityId") == f.guardianId }.map { it.str("action") }
        assertEquals(setOf("DEACTIVATED", "REACTIVATED"), actions.toSet())
    }

    @Test
    fun `iki cocuklu velide kardeslerin verisi karismaz, baska kuruma ulasilamaz`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val children = json(get("/api/me", veli)).jsonObject.getValue("children").arr
        assertEquals(2, children.size)
        val (a, b) = children.map { it.str("id") }
        // Kardeşler farklı sınıflarda: veli iki sınıfı da görür.
        val groups = children.map { it.str("groupId") }.toSet()
        assertEquals(2, groups.size)
        assertEquals(groups, json(get("/api/me", veli)).jsonObject.getValue("groups").arr.map { it.str("id") }.toSet())

        // Her çocuğun aidatı, ilacı, aşısı, teslim kişileri ve günü yalnızca o çocuğa aittir.
        for (child in listOf(a, b)) {
            json(get("/api/participants/$child/fees", veli)).arr.forEach { assertEquals(child, it.str("participantId")) }
            json(get("/api/participants/$child/medications", veli)).arr.forEach { assertEquals(child, it.str("participantId")) }
            json(get("/api/participants/$child/vaccinations", veli)).arr.forEach { assertEquals(child, it.str("participantId")) }
            json(get("/api/participants/$child/pickup-people", veli)).arr.forEach { p -> p.optStr("participantId")?.let { assertEquals(child, it) } }
            assertEquals(child, json(get("/api/participants/$child/today", veli)).jsonObject.getValue("participant").str("id"))
            json(get("/api/documents?participantId=$child", veli)).arr.forEach { d -> d.optStr("participantId")?.let { assertEquals(child, it) } }
        }
        // Fotoğraflarda etiket listesinde yalnızca kendi çocukları görünür.
        json(get("/api/media", veli)).jsonObject["items"]?.arr?.forEach { m ->
            m.jsonObject["participantIds"]?.arr?.forEach { assertTrue(it.jsonPrimitive.content in setOf(a, b)) }
        }

        // Başka bir velinin çocuğu ve başka kurumun hesabı: hiçbir uç açılmaz.
        val admin = login("mudur@papatya.test")
        val stranger = json(get("/api/groups/${children.first().str("groupId")}/participants", admin)).arr
            .map { it.str("id") }.first { it != a && it != b }
        for (path in listOf("", "/medications", "/fees", "/today", "/pickup-people", "/vaccinations")) {
            assertEquals(404, get("/api/participants/$stranger$path", veli).status.value, path)
        }
        val lale = login("mudur@lale.test")
        assertEquals(404, get("/api/participants/$a", lale).status.value)
        assertEquals(404, send("POST", "/api/guardians/${json(get("/api/me", veli)).jsonObject.getValue("user").str("id")}/deactivate", lale, "{}").status.value)

        // Başka çocuk adına izin, onay ya da konuşma açılamaz.
        assertEquals(404, send("POST", "/api/threads", veli, """{"participantId":"$stranger"}""").status.value)
        assertEquals(404, send("POST", "/api/participants/$stranger/absence", veli, """{"date":"2030-01-02"}""").status.value)
    }
}
