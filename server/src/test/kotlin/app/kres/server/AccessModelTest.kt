package app.kres.server

import app.kres.server.core.MaintenanceJob
import kotlinx.datetime.Clock
import kotlinx.serialization.json.*
import kotlin.test.*
import kotlin.time.Duration.Companion.days

/**
 * Sadeleştirilmiş rol belgesinin rol-dışı kuralları, doğrudan API üzerinden:
 *  - Müdür gizli bir modülü tek kişiye açar.
 *  - "Öğretmen sağlık ve ilaç verisini yalnız kendi sınıfında görsün" kurum ayarı (varsayılan kapalı).
 *  - İlaç talimatını yalnız veli girer; talimat ve ödeme silinmez, iptal edilir; işlem kaydı tutulur.
 *  - Çocuk kaydı silinir, 30 gün içinde geri alınır, sonra kalıcı silinir.
 *  - Anonim ankette kimin yanıtladığı görünmez.
 *  - Muhasebe ve servis veliyle birebir yazışır; sınıf konuşmasını görmez.
 */
class AccessModelTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private val JsonElement.arr get() = jsonArray

    private suspend fun ApiClient.staffId(admin: String, email: String) =
        json(get("/api/staff", admin)).arr.first { it.optStr("email") == email }.str("id")

    private suspend fun ApiClient.groups(token: String) = json(get("/api/groups", token)).arr.map { it.str("id") }

    @Test
    fun `mudur gizli modulu kisiye acar ve kapatir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val muhasebeId = staffId(admin, "muhasebe@papatya.test")
        val child = json(get("/api/groups/${groups(admin).first()}/participants", admin)).arr.first().str("id")
        assertEquals(403, get("/api/participants/$child/health-card", login("muhasebe@papatya.test")).status.value)

        try {
            val granted = send("PUT", "/api/staff/$muhasebeId/modules", admin, """{"modules":["HEALTH","FEES"],"reason":"Revir sorumlusu"}""")
            assertEquals(200, granted.status.value, granted.toString())
            // Paketten zaten gelen (aidat) kişiye özel yazılmaz.
            assertEquals(listOf("HEALTH"), json(granted).jsonObject.getValue("grantedModules").arr.map { it.jsonPrimitive.content })
            assertTrue("HEALTH" in json(granted).jsonObject.getValue("modules").arr.map { it.jsonPrimitive.content })

            val muhasebe = login("muhasebe@papatya.test")
            assertTrue("HEALTH" in json(get("/api/me", muhasebe)).jsonObject.getValue("user").jsonObject.getValue("modules").arr.map { it.jsonPrimitive.content })
            assertEquals(200, get("/api/participants/$child/health-card", muhasebe).status.value)
            // Açılan modül yalnızca o modüldür: günlük bakım hâlâ kapalı.
            assertEquals(403, get("/api/participants/$child/today", muhasebe).status.value)
            // Aidat tek başına açılmaz (muhasebe paketiyle gelir); servise verilemez.
            val driverId = staffId(admin, "servis@papatya.test")
            assertEquals(400, send("PUT", "/api/staff/$driverId/modules", admin, """{"modules":["FEES"],"reason":"x"}""").status.value)

            val log = json(get("/api/staff/access-log", admin)).arr
            assertTrue(log.any { it.str("userId") == muhasebeId && it.str("action") == "MODULE_GRANTED" && it.optStr("detail").orEmpty().startsWith("Sağlık") })
        } finally {
            send("PUT", "/api/staff/$muhasebeId/modules", admin, """{"modules":[],"reason":"Görev bitti"}""")
        }
        assertEquals(403, get("/api/participants/$child/health-card", login("muhasebe@papatya.test")).status.value)

        // Yalnız günlük bakım açılan kişiye "çocuğun günü" ilaç, fotoğraf ve teslim bölümlerini taşımaz.
        try {
            send("PUT", "/api/staff/$muhasebeId/modules", admin, """{"modules":["DAILY_CARE"],"reason":"Yemek takibi"}""")
            val today = json(get("/api/participants/$child/today", login("muhasebe@papatya.test"))).jsonObject
            for (key in listOf("medications", "latestMedia", "handovers")) assertTrue(today.getValue(key).arr.isEmpty(), key)
        } finally {
            send("PUT", "/api/staff/$muhasebeId/modules", admin, """{"modules":[],"reason":"Görev bitti"}""")
        }

        // Öğretmen zaten her modülü görür; kişiye özel modül anlamsız.
        val teacher = send("PUT", "/api/staff/${staffId(admin, "elif@papatya.test")}/modules", admin, """{"modules":["HEALTH"],"reason":"x"}""")
        assertEquals(409, teacher.status.value)
        // Yalnızca müdür açar.
        assertEquals(403, send("PUT", "/api/staff/$muhasebeId/modules", login("elif@papatya.test"), """{"modules":["HEALTH"],"reason":"x"}""").status.value)
    }

    @Test
    fun `kurum ayari ogretmenin saglik verisini kendi sinifina daraltir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val elif = login("elif@papatya.test")
        val own = json(get("/api/me", elif)).jsonObject.getValue("assignedGroupIds").arr.single().jsonPrimitive.content
        val other = groups(admin).first { it != own }
        val ownChild = json(get("/api/groups/$own/participants", admin)).arr.first().str("id")
        val otherChild = json(get("/api/groups/$other/participants", admin)).arr.first().str("id")
        assertFalse(json(get("/api/organization/settings", admin)).jsonObject.getValue("teacherHealthOwnClassOnly").jsonPrimitive.boolean)
        assertEquals(200, get("/api/participants/$otherChild/health-card", elif).status.value)

        try {
            assertEquals(403, send("PUT", "/api/organization/health-scope", elif, """{"teacherOwnClassOnly":true}""").status.value)
            val saved = json(send("PUT", "/api/organization/health-scope", admin, """{"teacherOwnClassOnly":true}"""))
            assertTrue(saved.jsonObject.getValue("teacherHealthOwnClassOnly").jsonPrimitive.boolean)

            assertEquals(200, get("/api/participants/$ownChild/health-card", elif).status.value)
            for (path in listOf("health-card", "medications", "vaccinations")) {
                assertEquals(403, get("/api/participants/$otherChild/$path", elif).status.value, path)
            }
            // Çocuğun diğer bilgileri açık kalır, sağlık alanları boş gelir; müdür etkilenmez.
            val detail = json(get("/api/participants/$otherChild", elif)).jsonObject.getValue("participant")
            assertNull(detail.optStr("allergies"))
            assertEquals(200, get("/api/participants/$otherChild/health-card", admin).status.value)
        } finally {
            send("PUT", "/api/organization/health-scope", admin, """{"teacherOwnClassOnly":false}""")
        }
    }

    @Test
    fun `ilac talimatini veli girer, silinmez iptal edilir`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val elif = login("elif@papatya.test")
        val admin = login("mudur@papatya.test")
        val child = json(get("/api/me", veli)).jsonObject.getValue("children").arr.first().str("id")
        val today = Clock.System.now().toString().take(10)
        val body = """{"name":"Şurup","dosage":"5 ml","timeOfDay":"12:00","startDate":"$today","endDate":"$today"}"""

        assertEquals(403, send("POST", "/api/participants/$child/medications", elif, body).status.value)
        val created = send("POST", "/api/participants/$child/medications", veli, body)
        assertEquals(200, created.status.value, created.toString())
        val id = json(created).str("id")

        assertTrue(send("DELETE", "/api/medications/$id", veli, "").status.value in setOf(404, 405), "Silme ucu yok")
        val cancelled = json(send("POST", "/api/medications/$id/cancel", veli, """{"reason":"Doktor ilacı değiştirdi"}"""))
        assertEquals("Doktor ilacı değiştirdi", cancelled.optStr("cancelReason"))
        assertNotNull(cancelled.optStr("cancelledAt"))
        assertEquals(409, send("POST", "/api/medications/$id/cancel", veli, """{"reason":"tekrar"}""").status.value)
        assertEquals(409, send("POST", "/api/medications/$id/doses", elif, """{"date":"$today"}""").status.value)

        // Talimat geçmişte kalır; günün doz listesinde yoktur.
        assertTrue(json(get("/api/participants/$child/medications", veli)).arr.any { it.str("id") == id })
        val group = json(get("/api/participants/$child", veli)).jsonObject.getValue("participant").str("groupId")
        assertTrue(json(get("/api/groups/$group/medication-doses", elif)).arr.none { it.jsonObject.getValue("medication").str("id") == id })

        val audit = json(get("/api/audit?participantId=$child", admin)).arr.filter { it.str("entityId") == id }
        assertEquals(setOf("CREATED", "CANCELLED"), audit.map { it.str("action") }.toSet())
        assertTrue(audit.all { it.str("actorName").isNotBlank() })
    }

    @Test
    fun `cocuk kaydi silinir, 30 gun icinde geri alinir, sonra kalici silinir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val elif = login("elif@papatya.test")
        val group = groups(admin).first()
        fun create(name: String) = """{"groupId":"$group","firstName":"$name","lastName":"Silme"}"""
        val id = json(send("POST", "/api/participants", admin, create("Geri"))).str("id")

        assertEquals(403, send("DELETE", "/api/participants/$id", elif, "").status.value)
        assertEquals(200, send("DELETE", "/api/participants/$id", admin, "").status.value)
        assertTrue(json(get("/api/groups/$group/participants?includeInactive=true", admin)).arr.none { it.str("id") == id })
        assertEquals(404, get("/api/participants/$id", admin).status.value)
        val deleted = json(get("/api/participants/deleted", admin)).arr.single { it.str("id") == id }
        assertNotNull(deleted.optStr("restorableUntil"))
        assertEquals(403, get("/api/participants/deleted", elif).status.value)

        val restored = send("POST", "/api/participants/$id/restore", admin, "{}")
        assertEquals(200, restored.status.value, restored.toString())
        assertTrue(json(get("/api/groups/$group/participants", admin)).arr.any { it.str("id") == id })
        assertEquals(404, send("POST", "/api/participants/$id/restore", admin, "{}").status.value)
        val audit = json(get("/api/audit?entity=PARTICIPANT&participantId=$id", admin)).arr.map { it.str("action") }
        assertEquals(setOf("DELETED", "RESTORED"), audit.toSet())

        // Süre geçince bakım işi kalıcı siler; geri alınamaz.
        val gone = json(send("POST", "/api/participants", admin, create("Kalıcı"))).str("id")
        assertEquals(200, send("DELETE", "/api/participants/$gone", admin, "").status.value)
        val report = MaintenanceJob(TestServer.services).runOnce(Clock.System.now() + 31.days)
        assertTrue(report.deletedParticipants >= 1)
        assertEquals(404, send("POST", "/api/participants/$gone/restore", admin, "{}").status.value)
        assertTrue(json(get("/api/participants/deleted", admin)).arr.none { it.str("id") == gone })
        assertTrue(json(get("/api/groups/$group/participants", admin)).arr.any { it.str("id") == id })
    }

    @Test
    fun `silinen cocuk aidat, mesaj, belge ve davetten de kaybolur, geri alininca arsiv durumu korunur`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val muhasebe = login("muhasebe@papatya.test")
        val veli = login("veli@papatya.test")
        val child = json(get("/api/me", veli)).jsonObject.getValue("children").arr.first().str("id")
        val guardianId = json(get("/api/me", veli)).jsonObject.getValue("user").str("id")
        val thread = json(send("POST", "/api/threads", veli, """{"participantId":"$child"}""")).str("id")
        val invite = json(send("POST", "/api/invites", admin, """{"participantId":"$child","relation":"Teyze"}""")).str("code")
        assertTrue(json(get("/api/fees/charges", muhasebe)).arr.any { it.str("participantId") == child })

        assertEquals(200, send("DELETE", "/api/participants/$child", admin, "").status.value)
        try {
            assertTrue(json(get("/api/fees/charges", muhasebe)).arr.none { it.str("participantId") == child })
            assertTrue(json(get("/api/threads", veli)).arr.none { it.str("id") == thread })
            assertTrue(json(get("/api/threads", admin)).arr.none { it.str("id") == thread })
            assertEquals(404, send("POST", "/api/threads/$thread/messages", veli, """{"body":"Merhaba"}""").status.value)
            assertEquals(404, get("/api/auth/invites/$invite", "").status.value)
            assertTrue(json(get("/api/me", veli)).jsonObject.getValue("children").arr.none { it.str("id") == child })
        } finally {
            assertEquals(200, send("POST", "/api/participants/$child/restore", admin, "{}").status.value)
        }
        assertTrue(json(get("/api/threads", veli)).arr.any { it.str("id") == thread && it.str("guardianId") == guardianId })

        // Arşivlenmiş çocuk silinip geri alınınca arşivde kalır (aidat ve duyuru almaya başlamaz).
        val group = groups(admin).first()
        val archived = json(send("POST", "/api/participants", admin, """{"groupId":"$group","firstName":"Arşivli","lastName":"Geri"}""")).str("id")
        send("PUT", "/api/participants/$archived", admin, """{"groupId":"$group","firstName":"Arşivli","lastName":"Geri","active":false}""")
        assertEquals(200, send("DELETE", "/api/participants/$archived", admin, "").status.value)
        val restored = json(send("POST", "/api/participants/$archived/restore", admin, "{}"))
        assertFalse(restored.jsonObject.getValue("active").jsonPrimitive.boolean)
    }

    @Test
    fun `servis ve paketsiz personel kurum geneli paylasim yapmaz, toplu mesaj gondermez`() = TestServer.run {
        val servis = login("servis@papatya.test")
        val permissions = json(get("/api/me", servis)).jsonObject.getValue("user").jsonObject.getValue("permissions").arr.map { it.jsonPrimitive.content }
        assertFalse("ORG_BROADCAST" in permissions)
        assertTrue("ORG_BROADCAST" in json(get("/api/me", login("muhasebe@papatya.test"))).jsonObject.getValue("user").jsonObject.getValue("permissions").arr.map { it.jsonPrimitive.content })
        assertEquals(403, send("POST", "/api/announcements", servis, """{"title":"Kurum","body":"Herkese"}""").status.value)
        for (who in listOf(servis, login("muhasebe@papatya.test"))) {
            assertEquals(403, send("POST", "/api/compose/preview", who, """{"body":"x","channels":["IN_APP"]}""").status.value)
        }
    }

    @Test
    fun `anonim ankette yanitlayanin adi kimseye gorunmez`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val group = json(get("/api/participants/${json(get("/api/me", veli)).jsonObject.getValue("children").arr.first().str("id")}", veli))
            .jsonObject.getValue("participant").str("groupId")
        val poll = json(send("POST", "/api/polls", elif,
            """{"question":"Öğretmenimizi nasıl buluyorsunuz?","kind":"SINGLE","allowComment":true,"anonymous":true,"options":["İyi","Çok iyi"],"groupId":"$group"}"""))
        assertTrue(poll.jsonObject.getValue("anonymous").jsonPrimitive.boolean)
        val option = poll.jsonObject.getValue("options").arr.first().str("id")
        send("POST", "/api/polls/${poll.str("id")}/votes", veli, """{"optionIds":["$option"],"comment":"Teşekkürler"}""")

        for (viewer in listOf(elif, login("mudur@papatya.test"))) {
            val view = json(get("/api/polls", viewer)).arr.first { it.str("id") == poll.str("id") }
            val comment = view.jsonObject.getValue("comments").arr.single()
            assertEquals("Teşekkürler", comment.str("text"))
            assertNull(comment.optStr("userName"))
        }
    }

    @Test
    fun `muhasebe veliyle birebir yazisir, sinif konusmasini gormez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val muhasebe = login("muhasebe@papatya.test")
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val child = json(get("/api/me", veli)).jsonObject.getValue("children").arr.first().str("id")
        val guardianId = json(get("/api/me", veli)).jsonObject.getValue("user").str("id")

        // Sınıf konuşması (öğretmen) ve muhasebenin birebir konuşması ayrı kanallardır.
        val classThread = json(send("POST", "/api/threads", elif, """{"participantId":"$child","guardianId":"$guardianId"}"""))
        assertNull(classThread.optStr("staffId"))
        val direct = json(send("POST", "/api/threads", muhasebe, """{"participantId":"$child","guardianId":"$guardianId"}"""))
        assertEquals(staffId(admin, "muhasebe@papatya.test"), direct.optStr("staffId"))
        assertNotEquals(classThread.str("id"), direct.str("id"))
        send("POST", "/api/threads/${direct.str("id")}/messages", muhasebe, """{"body":"Bu ayın aidatı hakkında"}""")

        val muhasebeThreads = json(get("/api/threads", muhasebe)).arr.map { it.str("id") }
        assertTrue(direct.str("id") in muhasebeThreads)
        assertFalse(classThread.str("id") in muhasebeThreads)
        assertEquals(404, get("/api/threads/${classThread.str("id")}/messages", muhasebe).status.value)
        assertFalse(direct.str("id") in json(get("/api/threads", elif)).arr.map { it.str("id") })
        assertTrue(direct.str("id") in json(get("/api/threads", admin)).arr.map { it.str("id") })

        val veliView = json(get("/api/threads", veli)).arr.first { it.str("id") == direct.str("id") }
        assertTrue(veliView.str("staffName").isNotBlank())
        // Veli muhasebeye birebir yazabilir; aynı konuşma gelir.
        val fromGuardian = json(send("POST", "/api/threads", veli, """{"participantId":"$child","staffId":"${direct.str("staffId")}"}"""))
        assertEquals(direct.str("id"), fromGuardian.str("id"))
    }

    @Test
    fun `veli rotasi disindaki servisle yazisamaz`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val admin = login("mudur@papatya.test")
        val driver = login("servis@papatya.test")
        val onRoute = json(get("/api/transport/routes", driver)).arr.single().jsonObject.getValue("stops").arr
            .map { it.str("participantId") }.toSet()
        val driverId = staffId(admin, "servis@papatya.test")
        val children = json(get("/api/me", veli)).jsonObject.getValue("children").arr.map { it.str("id") }
        children.forEach { child ->
            val opened = send("POST", "/api/threads", veli, """{"participantId":"$child","staffId":"$driverId"}""")
            assertEquals(if (child in onRoute) 200 else 404, opened.status.value, child)
        }
    }
}
