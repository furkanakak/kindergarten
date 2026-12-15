package app.kres.server

import app.kres.server.core.SystemClock
import app.kres.server.db.*
import app.kres.server.notify.*
import app.kres.server.seed.DemoData
import app.kres.shared.model.NotificationType
import app.kres.shared.model.Role
import kotlinx.datetime.Clock
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import kotlin.test.*
import kotlin.time.Duration.Companion.days

/**
 * Bildirim tek yönlüdür: kurum gönderir, veli alır. Kurum tarafının (müdür, öğretmen, bütün personel) bildirim alanı
 * yoktur: personele bildirim kaydı yazılmaz, anlık bildirim gitmez, bildirim uçları personele kapalıdır.
 */
class StaffNoNotificationsTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private val JsonElement.arr get() = jsonArray

    private class RecordingPush : PushSender {
        val sent = mutableListOf<PushMessage>()
        override suspend fun send(messages: List<PushMessage>): Set<String> { sent += messages; return emptySet() }
    }

    /** Personel üyeliklerine yazılmış bildirim sayısı (bütün kurumlar). */
    private suspend fun staffNotificationCount(): Long = dbQuery {
        val staff = Users.select(Users.id).where { Users.role neq Role.GUARDIAN.name }.map { it[Users.id] }
        Notifications.selectAll().where { Notifications.userId inList staff }.count()
    }

    /** Bu türde yazılmış bildirim sayısı (personele yazılmadığı için hepsi veli üyeliklerine). */
    private suspend fun countOf(type: String): Long = dbQuery { Notifications.selectAll().where { Notifications.type eq type }.count() }

    @Test
    fun `personele bildirim gitmeyen olaylar, veliye bildirim gitmeye devam eder`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val elif = login("elif@papatya.test")
        val child = json(get("/api/me", veli)).jsonObject.getValue("children").arr.first { it.str("firstName") == "Defne" }.str("id")
        val today = Clock.System.now().toString().take(10)
        val soon = (Clock.System.now() + 3.days).toString().take(10)
        val before = staffNotificationCount()
        val messagesBefore = countOf("message")
        val dosesBefore = countOf("medication_given")

        // Önceden personele bildirim giden olaylar:
        // veli devamsızlık bildirir (öğretmene "absence"),
        assertEquals(200, send("POST", "/api/participants/$child/absence", veli, """{"date":"$soon","reason":"Ateş"}""").status.value)
        // veli ilaç talimatı girer (öğretmene "medication_added"),
        val medication = send("POST", "/api/participants/$child/medications", veli,
            """{"name":"Şurup","dosage":"5 ml","timeOfDay":"12:00","startDate":"$today","endDate":"$today"}""")
        assertEquals(200, medication.status.value, medication.toString())
        // veli aşı kaydı ekler (öğretmene "vaccination_added"),
        assertEquals(200, send("POST", "/api/participants/$child/vaccinations", veli, """{"vaccine":"Hepatit A","doseLabel":"1. doz","dueOn":"2099-01-01"}""").status.value)
        // veli sağlık kartını günceller (öğretmene "health_card"),
        val card = """{"bloodType":"0 Rh+","allergies":[],"conditions":[],"emergencyContacts":[{"name":"Ayşe Çelik","relation":"Anne","phone":"0532 111 22 33"}]}"""
        assertEquals(200, send("PUT", "/api/participants/$child/health-card", veli, card).status.value)
        // veli sınıf konuşmasına yazar (öğretmene "message"),
        val thread = json(send("POST", "/api/threads", veli, """{"participantId":"$child"}""")).str("id")
        assertEquals(200, send("POST", "/api/threads/$thread/messages", veli, """{"body":"Bugün erken alacağım"}""").status.value)
        // aday veli ön kayıt başvurusu yapar (müdüre "pre_registration"),
        val group = json(get("/api/public/${DemoData.ORG_SLUG}/pre-registration", "")).jsonObject.getValue("groups").arr.first().str("id")
        val application = """{"childFirstName":"Deniz","childLastName":"Bildirimsiz","childBirthDate":"2022-05-01","desiredGroupId":"$group",
            "guardianName":"Seda Test","guardianRelation":"Anne","guardianPhone":"0532 123 45 67","guardianEmail":"bildirimsiz@ornek.test","privacyNoticeAccepted":true}"""
        assertEquals(200, send("POST", "/api/public/${DemoData.ORG_SLUG}/pre-registration", "", application).status.value)
        // platform kuruma duyuru yapar (müdüre "institution_notice").
        val orgId = json(get("/api/me", elif)).jsonObject.getValue("organization").str("id")
        assertEquals(200, send("POST", "/api/platform/announcements", platformLogin("platform@kres.test"),
            """{"title":"Bakım","body":"Kısa bakım.","organizationId":"$orgId"}""").status.value)

        assertEquals(before, staffNotificationCount(), "Personele bildirim kaydı yazılmamalı")

        // Veli bildirimini almaya devam eder: öğretmenin cevabı ve verilen ilaç.
        assertEquals(200, send("POST", "/api/threads/$thread/messages", elif, """{"body":"Tamam, not aldım"}""").status.value)
        val medicationId = json(medication).str("id")
        assertEquals(200, send("POST", "/api/medications/$medicationId/doses", elif, """{"date":"$today"}""").status.value)
        assertTrue(countOf("message") > messagesBefore, "Veliye mesaj bildirimi")
        assertTrue(countOf("medication_given") > dosesBefore, "Veliye ilaç verildi bildirimi")
        assertTrue(json(get("/api/notifications?category=MESSAGES", veli)).arr.any { it.str("body") == "Tamam, not aldım" })
        assertEquals(before, staffNotificationCount())
    }

    @Test
    fun `bildirim uclari personele kapali, veliye acik`() = TestServer.run {
        val veli = login("veli@papatya.test")
        assertEquals(200, get("/api/notifications", veli).status.value)
        assertEquals(200, get("/api/notifications/summary", veli).status.value)
        assertEquals(200, get("/api/me/notification-preferences", veli).status.value)
        for (email in listOf("mudur@papatya.test", "elif@papatya.test", "muhasebe@papatya.test", "servis@papatya.test")) {
            val staff = login(email)
            assertEquals(403, get("/api/notifications", staff).status.value, email)
            assertEquals(403, get("/api/notifications/summary", staff).status.value, email)
            assertEquals(403, get("/api/me/notification-preferences", staff).status.value, email)
            assertEquals(403, send("PUT", "/api/me/notification-preferences", staff, """{"preferences":[]}""").status.value, email)
            assertEquals(403, send("POST", "/api/notifications/read", staff, """{"all":true}""").status.value, email)
            assertEquals(403, send("POST", "/api/notifications/clear", staff, "{}").status.value, email)
            assertEquals(0, json(get("/api/me", staff)).jsonObject.getValue("unreadNotifications").jsonPrimitive.int, email)
        }
    }

    @Test
    fun `personel uyeligine kutu kaydi ve anlik bildirim gitmez, veliye gider`() = TestServer.run {
        val push = RecordingPush()
        val notifier = Notifier(push, SystemClock)
        val (teacher, guardian) = dbQuery {
            val rows = Users.selectAll().where { Users.email inList listOf("elif@papatya.test", "veli2@papatya.test") }.toList()
            val papatya = rows.first { it[Users.email] == "elif@papatya.test" }[Users.orgId]
            val users = rows.filter { it[Users.orgId] == papatya }.associate { it[Users.email] to (it[Users.id] to it[Users.accountId]) }
            val t = users.getValue("elif@papatya.test")
            val g = users.getValue("veli2@papatya.test")
            listOf(t to "tok-personel", g to "tok-veli").forEach { (u, token) ->
                DeviceTokens.insert { it[DeviceTokens.token] = token; it[userId] = u.first; it[accountId] = u.second; it[platform] = "android"; it[updatedAt] = Clock.System.now() }
            }
            t.first to g.first
        }
        try {
            notifier.notify(listOf(teacher, guardian), NotificationType.MESSAGE, "Mesaj", "Merhaba", mapOf("threadId" to "t1"))
            assertEquals(listOf("tok-veli"), push.sent.map { it.token })
            assertFalse(dbQuery { Notifications.selectAll().where { (Notifications.userId eq teacher) and (Notifications.title eq "Mesaj") }.any() })
            assertTrue(dbQuery { Notifications.selectAll().where { (Notifications.userId eq guardian) and (Notifications.title eq "Mesaj") }.any() })

            // Yalnız personel alıcısı varsa hiçbir şey yazılmaz, gönderilmez.
            push.sent.clear()
            notifier.notify(listOf(teacher), NotificationType.MESSAGE, "Yalnız personel", "Merhaba", mapOf("threadId" to "t1"))
            assertTrue(push.sent.isEmpty())
            assertFalse(dbQuery { Notifications.selectAll().where { Notifications.title eq "Yalnız personel" }.any() })
        } finally {
            dbQuery { DeviceTokens.deleteWhere { token inList listOf("tok-personel", "tok-veli") } }
        }
    }
}
