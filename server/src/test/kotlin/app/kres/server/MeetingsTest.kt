package app.kres.server

import app.kres.server.core.Services
import app.kres.server.db.*
import app.kres.server.seed.DemoMeetings
import io.ktor.client.statement.bodyAsText
import kotlinx.datetime.Clock
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.selectAll
import java.util.UUID
import kotlin.test.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * Görüşme defteri: istek → onay / öneri / ret / iptal, personelin planladığı görüşme, "Görüştüm", kayıt ve takip
 * maddeleri, yetki (başka sınıfın öğretmeni, başka kurum, başka çocuğun velisi, veli notları hiçbir yanıtta görmez),
 * bildirimlerin yalnız doğru veliye gitmesi ve işlem kaydı.
 */
class MeetingsTest {
    init { TestServer.services }

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private val JsonElement.arr get() = jsonArray

    private fun at(offset: Duration): String = (Clock.System.now() + offset).toString()
    private fun slot(offset: Duration) = """{"startsAt":"${at(offset)}","endsAt":"${at(offset + 1.hours)}"}"""

    private fun assertHidden(status: Int) = assertTrue(status == 404 || status == 403, "beklenen 404 (ya da 403), gelen $status")

    private suspend fun ApiClient.defne(veli: String): JsonElement =
        json(get("/api/me", veli)).jsonObject.getValue("children").arr.first { it.str("firstName") == "Defne" }

    private suspend fun ApiClient.ok(method: String, path: String, token: String, body: String = "{}"): JsonElement {
        val r = send(method, path, token, body)
        assertEquals(200, r.status.value, "$method $path → ${r.bodyAsText()}")
        return json(r)
    }

    private suspend fun ApiClient.request(veli: String, childId: String, topic: String, offsets: List<Duration>): JsonElement =
        ok("POST", "/api/participants/$childId/meetings", veli, """{"topic":"$topic","slots":[${offsets.joinToString(",") { slot(it) }}],"note":"Kısa not"}""")

    /** Papatyalar'dan, verilen velinin çocuğu olmayan bir çocuk ve onun velilerinden birinin e-postası. */
    private suspend fun otherChildWithGuardian(groupId: String, notChild: String): Pair<String, String> = dbQuery {
        Participants.join(Guardianships, JoinType.INNER, Participants.id, Guardianships.participantId)
            .join(Users, JoinType.INNER, Guardianships.userId, Users.id)
            .join(Accounts, JoinType.INNER, Users.accountId, Accounts.id)
            .selectAll()
            .where { (Participants.groupId eq UUID.fromString(groupId)) and (Participants.id neq UUID.fromString(notChild)) and (Users.active eq true) and Participants.deletedAt.isNull() }
            .first { it[Accounts.email]?.endsWith("@ornek.test") == true }
            .let { it[Participants.id].toString() to it[Accounts.email]!! }
    }

    private suspend fun meetingNotifications(meetingId: String): List<UUID> = dbQuery {
        Notifications.selectAll().where { (Notifications.type eq "meeting") }.toList()
            .filter { it[Notifications.data].contains(meetingId) }.map { it[Notifications.userId] }
    }

    private suspend fun audit(meetingId: String): List<Pair<String, String?>> = dbQuery {
        RecordAudit.selectAll().where { RecordAudit.entityId eq UUID.fromString(meetingId) }.orderBy(RecordAudit.at).toList()
            .map { it[RecordAudit.action] to it[RecordAudit.detail] }
    }

    private suspend fun userIdOf(email: String): UUID = dbQuery {
        // Hesabın birden çok kurumda üyeliği olabilir: Papatya'daki kullanıcı.
        val papatya = Organizations.select(Organizations.id).where { Organizations.slug eq "papatya" }.single()[Organizations.id]
        Users.join(Accounts, JoinType.INNER, Users.accountId, Accounts.id).selectAll()
            .where { (Accounts.email eq email) and (Users.orgId eq papatya) }.single()[Users.id]
    }

    @Test
    fun `veli ister, ogretmen bir araligi onaylar, bildirim yalniz isteyen veliye, islem kaydi tutulur`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = defne(veli)
        val m = request(veli, child.str("id"), "Uyum", listOf(2.days, 3.days))
        assertEquals("REQUESTED", m.str("status"))
        assertEquals(2, m.jsonObject.getValue("slots").arr.size)
        assertTrue(m.jsonObject["record"] == null || m.jsonObject["record"] is JsonNull)
        val id = m.str("id")

        val elif = login("elif@papatya.test")
        // Menü rozeti: bekleyen istek sayılır.
        assertTrue(json(get("/api/meetings/pending-count", elif)).jsonObject.getValue("count").jsonPrimitive.int >= 1)
        val slotId = m.jsonObject.getValue("slots").arr[1].str("id")
        val approved = ok("POST", "/api/meetings/$id/approve", elif, """{"slotId":"$slotId","location":"Sınıf"}""")
        assertEquals("SCHEDULED", approved.str("status"))
        assertEquals(m.jsonObject.getValue("slots").arr[1].str("startsAt"), approved.str("startsAt"))
        assertEquals("true", approved.str("handledByMe"))
        // İkinci onay: durum uygun değil.
        assertEquals(409, send("POST", "/api/meetings/$id/approve", elif, """{"slotId":"$slotId"}""").status.value)

        assertEquals(listOf(userIdOf("veli@papatya.test")), meetingNotifications(id))
        assertEquals(listOf("REQUESTED", "APPROVED"), audit(id).map { it.first })
    }

    @Test
    fun `ogretmen yeni saat onerir, veli kabul eder ya da iptal eder, ret gerekceli`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val childId = defne(veli).str("id")
        val elif = login("elif@papatya.test")

        val a = request(veli, childId, "Öneri", listOf(2.days)).str("id")
        val proposed = ok("POST", "/api/meetings/$a/propose", elif, """{"startsAt":"${at(4.days)}","endsAt":"${at(4.days + 30.minutes)}"}""")
        assertEquals("PROPOSED", proposed.str("status"))
        // Kabul yalnız velinin işi.
        assertEquals(403, send("POST", "/api/meetings/$a/accept", elif, "{}").status.value)
        assertEquals("SCHEDULED", ok("POST", "/api/meetings/$a/accept", veli).str("status"))

        val b = request(veli, childId, "İptal", listOf(2.days)).str("id")
        val cancelled = ok("POST", "/api/meetings/$b/cancel", veli, """{"reason":"Vazgeçtik"}""")
        assertEquals("CANCELLED", cancelled.str("status"))
        assertTrue(meetingNotifications(b).isEmpty(), "veli kendi iptalinde bildirim almaz")
        assertEquals(409, send("POST", "/api/meetings/$b/accept", veli, "{}").status.value)

        val c = request(veli, childId, "Ret", listOf(2.days)).str("id")
        val rejected = ok("POST", "/api/meetings/$c/reject", elif, """{"reason":"Bu hafta dolu"}""")
        assertEquals("REJECTED", rejected.str("status"))
        assertEquals("Bu hafta dolu", rejected.str("closedReason"))
        assertEquals(1, meetingNotifications(c).size)
        assertEquals(listOf("REQUESTED", "REJECTED"), audit(c).map { it.first })
        assertEquals(listOf("REQUESTED", "PROPOSED", "ACCEPTED"), audit(a).map { it.first })

        // Geçmiş zaman istenemez, en fazla 5 aralık.
        assertEquals(400, send("POST", "/api/participants/$childId/meetings", veli, """{"topic":"X","slots":[${slot((-2).days)}]}""").status.value)
        val six = (1..6).joinToString(",") { slot(it.days) }
        assertEquals(400, send("POST", "/api/participants/$childId/meetings", veli, """{"topic":"X","slots":[$six]}""").status.value)
    }

    @Test
    fun `personel istek olmadan planlar, gorustum yalniz saat gecince, kayit ve ozet paylasimi`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = defne(veli)
        val childId = child.str("id")
        val elif = login("elif@papatya.test")

        val future = ok("POST", "/api/meetings", elif, """{"participantId":"$childId","topic":"Planlı","startsAt":"${at(1.days)}","endsAt":"${at(1.days + 30.minutes)}"}""")
        assertEquals("SCHEDULED", future.str("status"))
        assertEquals(409, send("POST", "/api/meetings/${future.str("id")}/held", elif, "{}").status.value, "saati gelmeden görüşüldü denemez")
        assertTrue(userIdOf("veli@papatya.test") in meetingNotifications(future.str("id")))

        val past = ok("POST", "/api/meetings", elif, """{"participantId":"$childId","topic":"Geçmiş","startsAt":"${at((-2).hours)}","endsAt":"${at((-1).hours)}"}""")
        val id = past.str("id")
        // Kayıt yalnız görüşüldükten sonra.
        val record = """{"heldAt":"${at((-2).hours)}","topic":"Geçmiş","attendees":"Anne","notes":"GIZLI-NOT-123","decisions":"GIZLI-KARAR-456",
            "followUps":[{"text":"GIZLI-TAKIP-789"}],"summary":"Paylaşılan özet metni"}"""
        assertEquals(409, send("PUT", "/api/meetings/$id/record", elif, record).status.value)
        val notified = meetingNotifications(id).size
        assertEquals("HELD", ok("POST", "/api/meetings/$id/held", elif).str("status"))
        assertEquals(notified, meetingNotifications(id).size, "görüşüldü işareti veliye bildirim göndermez")
        val saved = ok("PUT", "/api/meetings/$id/record", elif, record)
        assertEquals("GIZLI-NOT-123", saved.jsonObject.getValue("record").str("notes"))
        assertEquals(1, saved.jsonObject.getValue("record").jsonObject.getValue("followUps").arr.size)

        // Paylaşılmadan önce veli özeti de görmez.
        val before = get("/api/meetings/$id", veli).bodyAsText()
        assertFalse(before.contains("Paylaşılan özet metni"))
        ok("POST", "/api/meetings/$id/share-summary", elif)
        assertTrue(meetingNotifications(id).size > notified)
        val after = json(get("/api/meetings/$id", veli))
        assertEquals("Paylaşılan özet metni", after.str("summary"))

        // Veli notları, kararları ve takip maddelerini hiçbir yanıtta görmez.
        val responses = listOf(
            get("/api/meetings/$id", veli).bodyAsText(),
            get("/api/meetings", veli).bodyAsText(),
            get("/api/meetings?participantId=$childId", veli).bodyAsText(),
        )
        responses.forEach { body ->
            assertFalse(body.contains("GIZLI-"), "veliye gizli kayıt sızdı: $body")
            assertFalse(body.contains("\"notes\""), body)
        }
        assertTrue(after.jsonObject["record"] == null || after.jsonObject["record"] is JsonNull)

        // İşlem kaydı içerik taşımaz.
        val log = audit(id)
        assertEquals(listOf("CREATED", "HELD", "UPDATED", "SHARED"), log.map { it.first })
        assertTrue(log.none { (_, detail) -> detail?.contains("GIZLI") == true || detail?.contains("özet metni") == true })
        // Veli kayıt yazamaz, görüşüldü diyemez, özet paylaşamaz.
        assertEquals(403, send("PUT", "/api/meetings/$id/record", veli, record).status.value)
        assertEquals(403, send("POST", "/api/meetings/$id/held", veli, "{}").status.value)
    }

    @Test
    fun `acik takip maddeleri sonraki gorusmeye tasinir ve yapildi isaretlenir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val elif = login("elif@papatya.test")
        val groupId = json(get("/api/me", elif)).jsonObject.getValue("assignedGroupIds").arr.first().jsonPrimitive.content
        val childId = json(get("/api/groups/$groupId/participants", elif)).arr.last().str("id")

        suspend fun held(topic: String, items: List<String>): String {
            val id = ok("POST", "/api/meetings", elif, """{"participantId":"$childId","topic":"$topic","startsAt":"${at((-3).hours)}","endsAt":"${at((-2).hours)}"}""").str("id")
            ok("POST", "/api/meetings/$id/held", elif)
            ok("PUT", "/api/meetings/$id/record", elif, """{"heldAt":"${at((-3).hours)}","topic":"$topic","followUps":[${items.joinToString(",") { """{"text":"$it"}""" }}]}""")
            return id
        }
        val first = held("İlk", listOf("Madde-A", "Madde-B"))
        val second = held("İkinci", emptyList())
        val carried = json(get("/api/meetings/$second", elif)).jsonObject.getValue("record").jsonObject.getValue("carriedFollowUps").arr
        val a = carried.first { it.str("text") == "Madde-A" }
        assertTrue(carried.any { it.str("text") == "Madde-B" })
        assertEquals(first, a.str("meetingId"))
        assertEquals("false", a.str("done"))

        val done = ok("POST", "/api/meeting-follow-ups/${a.str("id")}/done", admin, """{"done":true,"meetingId":"$second"}""")
        assertEquals("true", done.str("done"))
        // İşaretlendiği görüşmede yapıldı olarak kalır; sonraki görüşmeye taşınmaz.
        val again = json(get("/api/meetings/$second", elif)).jsonObject.getValue("record").jsonObject.getValue("carriedFollowUps").arr
        assertEquals("true", again.first { it.str("text") == "Madde-A" }.str("done"))
        val third = held("Üçüncü", emptyList())
        val next = json(get("/api/meetings/$third", elif)).jsonObject.getValue("record").jsonObject.getValue("carriedFollowUps").arr
        assertTrue(next.none { it.str("text") == "Madde-A" })
        assertTrue(next.any { it.str("text") == "Madde-B" })
        assertTrue(audit(first).any { it.second == "Takip maddesi yapıldı" })

        // Kendi maddeleri tam liste: listede olmayan silinir.
        val own = json(get("/api/meetings/$first", elif)).jsonObject.getValue("record").jsonObject.getValue("followUps").arr
        val keep = own.first { it.str("text") == "Madde-B" }.str("id")
        val updated = ok("PUT", "/api/meetings/$first/record", elif, """{"heldAt":"${at((-3).hours)}","topic":"İlk","followUps":[{"id":"$keep","text":"Madde-B2"}]}""")
        assertEquals(listOf("Madde-B2"), updated.jsonObject.getValue("record").jsonObject.getValue("followUps").arr.map { it.str("text") })
    }

    @Test
    fun `baska sinifin ogretmeni, baska kurum, baska cocugun velisi ve muhasebe gorusmeye erisemez`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = defne(veli)
        val childId = child.str("id")
        val id = request(veli, childId, "Gizli konu", listOf(2.days)).str("id")
        val slotId = json(get("/api/meetings/$id", veli)).jsonObject.getValue("slots").arr.first().str("id")

        val burak = login("burak@papatya.test")
        assertEquals(404, get("/api/meetings/$id", burak).status.value)
        assertEquals(404, send("POST", "/api/meetings/$id/approve", burak, """{"slotId":"$slotId"}""").status.value)
        assertEquals(404, send("POST", "/api/meetings/$id/cancel", burak, "{}").status.value)
        assertTrue(json(get("/api/meetings", burak)).arr.none { it.str("id") == id })
        assertEquals(404, send("POST", "/api/meetings", burak, """{"participantId":"$childId","topic":"X","startsAt":"${at(1.days)}","endsAt":"${at(1.days + 1.hours)}"}""").status.value)

        val lale = login("mudur@lale.test")
        assertHidden(get("/api/meetings/$id", lale).status.value)
        assertHidden(send("POST", "/api/meetings/$id/reject", lale, "{}").status.value)

        val (otherChild, otherEmail) = otherChildWithGuardian(child.str("groupId"), childId)
        val stranger = login(otherEmail)
        assertHidden(get("/api/meetings/$id", stranger).status.value)
        assertHidden(send("POST", "/api/meetings/$id/cancel", stranger, "{}").status.value)
        assertHidden(send("POST", "/api/participants/$childId/meetings", stranger, """{"topic":"X","slots":[${slot(2.days)}]}""").status.value)
        val strangerList = get("/api/meetings", stranger)
        if (strangerList.status.value == 200) assertTrue(json(strangerList).arr.none { it.str("id") == id })

        assertEquals(403, get("/api/meetings/$id", login("muhasebe@papatya.test")).status.value)

        // Müdür bütün sınıfları görür; "Yalnız benim" süzgeci üstlendiği görüşmelerle sınırlar.
        val admin = login("mudur@papatya.test")
        assertEquals(200, get("/api/meetings/$id", admin).status.value)
        assertTrue(json(get("/api/meetings?mine=true", admin)).arr.none { it.str("id") == id })
        ok("POST", "/api/meetings/$id/approve", admin, """{"slotId":"$slotId"}""")
        assertTrue(json(get("/api/meetings?mine=true", admin)).arr.any { it.str("id") == id })

        // Personelin planladığı görüşmede bildirim yalnız o çocuğun velilerine gider.
        val planned = ok("POST", "/api/meetings", admin, """{"participantId":"$otherChild","topic":"Planlı","startsAt":"${at(2.days)}","endsAt":"${at(2.days + 1.hours)}"}""").str("id")
        val recipients = meetingNotifications(planned).toSet()
        val guardians = dbQuery { Guardianships.selectAll().where { Guardianships.participantId eq UUID.fromString(otherChild) }.map { it[Guardianships.userId] }.toSet() }
        assertTrue(recipients.isNotEmpty())
        assertTrue(guardians.containsAll(recipients))
        assertFalse(userIdOf("veli@papatya.test") in recipients)
    }
}

/** Demo görüşmeleri: yalnızca yerel demo modunda, eski demo veritabanını tamamlar, ikinci kez bir şey eklemez. */
class DemoMeetingsTest {
    // Veritabanı TestServer açılınca bağlanır: dbQuery'den önce başlatılmalı.
    private val s = TestServer.services

    private fun Services.withConfig(change: (app.kres.server.config.AppConfig) -> app.kres.server.config.AppConfig) =
        Services(config = change(config), clock = clock, storage = storage, notifier = notifier, jwt = jwt)

    @Test
    fun `demo gorusmeleri farkli durumlarda ve takip maddeli, canlida atlanir, tekrar eklenmez`() = kotlinx.coroutines.runBlocking {
        val papatya = dbQuery { Organizations.select(Organizations.id).where { Organizations.slug eq "papatya" }.single()[Organizations.id] }
        suspend fun statuses() = dbQuery { Meetings.selectAll().where { Meetings.orgId eq papatya }.map { it[Meetings.status] }.toSet() }

        assertEquals(0, DemoMeetings.topUp(s.withConfig { it.copy(env = app.kres.server.config.AppEnv.PRODUCTION) }))
        assertEquals(0, DemoMeetings.topUp(s.withConfig { it.copy(seedDemoData = false) }))
        // Açılışta eklendi; ikinci çalıştırma bir şey eklemez.
        assertEquals(0, DemoMeetings.topUp(s))
        assertTrue(statuses().containsAll(setOf("REQUESTED", "SCHEDULED", "HELD")), "${statuses()}")

        // Görüşme defterinden önce kurulmuş demo veritabanı: görüşmesi yoksa tamamlanır.
        dbQuery { Meetings.deleteWhere { Meetings.orgId eq papatya } }
        assertEquals(0, DemoMeetings.topUp(s.withConfig { it.copy(env = app.kres.server.config.AppEnv.PRODUCTION) }))
        assertTrue(DemoMeetings.topUp(s) >= 4)
        assertEquals(0, DemoMeetings.topUp(s))
        assertTrue(statuses().containsAll(setOf("REQUESTED", "SCHEDULED", "HELD", "PROPOSED")))
        assertTrue(dbQuery { !MeetingFollowUps.selectAll().empty() })
        val shared = dbQuery { Meetings.selectAll().where { (Meetings.orgId eq papatya) and Meetings.summarySharedAt.isNotNull() }.count() }
        assertEquals(1L, shared)
    }
}
