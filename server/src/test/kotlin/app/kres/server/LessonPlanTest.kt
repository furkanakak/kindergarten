package app.kres.server

import app.kres.server.config.AppEnv
import app.kres.server.core.FixedClock
import app.kres.server.core.Services
import app.kres.server.db.*
import app.kres.server.features.LessonPlans
import app.kres.server.seed.DemoLessonPlans
import app.kres.shared.model.LessonPlanRules
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.like
import java.util.UUID
import kotlin.test.*
import kotlin.time.Duration.Companion.minutes

/**
 * Ders programı: satır ekleme / düzeltme / silme, önceki haftayı kopyalama, yayın ve veli bildirimi (yalnız o sınıfın
 * velilerine, saatte en çok bir, bitmiş haftada hiç), yetki (öğretmen başka sınıf, başka kurum, veli yazamaz, veli
 * taslağı görmez), haftanın kurumun saat dilimine göre hesaplanması ve demo verisi.
 */
class LessonPlanTest {
    // Ortak sunucu (gömülü PostgreSQL + demo verisi) ilk testin 1 dakikalık süresinin dışında kurulur.
    init {
        TestServer.services
    }


    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private fun JsonElement.bool(key: String) = jsonObject.getValue(key).jsonPrimitive.boolean
    private val JsonElement.arr get() = jsonArray
    private fun JsonElement.entries() = jsonObject.getValue("entries").arr

    /** Başka testlerle çakışmasın diye her test kendi uzak haftasını kullanır. */
    private fun week(year: Int, month: Int, day: Int) = LessonPlanRules.weekStart(LocalDate(year, month, day))

    private fun entry(day: LocalDate, start: String, title: String, end: String? = null, area: String = "ART", description: String? = null) =
        buildJsonObject {
            put("day", day.toString()); put("startTime", start); end?.let { put("endTime", it) }
            put("area", area); put("title", title); description?.let { put("description", it) }
        }.toString()

    private suspend fun ApiClient.groupId(token: String, name: String): String =
        json(get("/api/groups", token)).arr.first { it.str("name") == name }.str("id")

    private fun guardiansOf(groupId: String): Set<UUID> = runBlocking {
        dbQuery {
            val children = Participants.select(Participants.id)
                .where { (Participants.groupId eq UUID.fromString(groupId)) and (Participants.active eq true) }.map { it[Participants.id] }
            Guardianships.select(Guardianships.userId).where { Guardianships.participantId inList children }.map { it[Guardianships.userId] }.toSet()
        }
    }

    /** Bu haftanın ders programı bildirimini alan kişiler. */
    private fun notified(groupId: String, weekStart: LocalDate): List<UUID> = runBlocking {
        dbQuery {
            Notifications.select(Notifications.userId)
                .where { (Notifications.type eq "lesson_plan") and (Notifications.data like "%$groupId%") and (Notifications.data like "%$weekStart%") }
                .map { it[Notifications.userId] }
        }
    }

    // ---------- Satırlar ----------

    @Test
    fun `ogretmen kendi sinifinin programini duzenler, baska sinifa yazamaz`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val papatyalar = groupId(elif, "Papatyalar")
        val gelincikler = groupId(elif, "Gelincikler")
        val monday = week(2031, 3, 5)
        val tuesday = monday.plus(DatePeriod(days = 1))

        val created = json(send("POST", "/api/groups/$papatyalar/lesson-plan/entries", elif, entry(monday, "10:00", "  Kuklalar ", end = "10:30", area = "DRAMA", description = "  ")))
        assertEquals(monday.toString(), created.str("weekStart"))
        assertEquals("DRAFT", created.str("status"))
        assertTrue(created.bool("canEdit"))
        val first = created.entries().single()
        assertEquals("Kuklalar", first.str("title"))
        assertNull(first.optStr("description"), "Boş açıklama kaydedilmez")
        assertEquals("DRAMA", first.str("area"))

        // Daha erken saatli satır öne sıralanır.
        val two = json(send("POST", "/api/groups/$papatyalar/lesson-plan/entries", elif, entry(monday, "09:00", "Sabah çemberi", area = "LANGUAGE"))).entries()
        assertEquals(listOf("Sabah çemberi", "Kuklalar"), two.map { it.str("title") })

        // Düzelt: aynı hafta içinde başka güne alınabilir, başka haftaya alınamaz.
        val id = first.str("id")
        val moved = json(send("PUT", "/api/lesson-plan-entries/$id", elif, entry(tuesday, "11:00", "Kukla tiyatrosu", end = "11:45", area = "DRAMA", description = "Kendi kuklamızı yapıyoruz")))
        val updated = moved.entries().single { it.str("id") == id }
        assertEquals(tuesday.toString(), updated.str("day"))
        assertEquals("11:45", updated.str("endTime"))
        assertEquals(400, send("PUT", "/api/lesson-plan-entries/$id", elif, entry(monday.plus(DatePeriod(days = 7)), "11:00", "x")).status.value)

        // Doğrulama: hafta sonu, ters saat, boş başlık, bozuk saat.
        val saturday = monday.plus(DatePeriod(days = 5))
        assertEquals(400, send("POST", "/api/groups/$papatyalar/lesson-plan/entries", elif, entry(saturday, "10:00", "Cumartesi")).status.value)
        assertEquals(400, send("POST", "/api/groups/$papatyalar/lesson-plan/entries", elif, entry(monday, "10:00", "Ters", end = "09:00")).status.value)
        assertEquals(400, send("POST", "/api/groups/$papatyalar/lesson-plan/entries", elif, entry(monday, "10:00", "   ")).status.value)
        assertEquals(400, send("POST", "/api/groups/$papatyalar/lesson-plan/entries", elif, entry(monday, "9:00", "Saat")).status.value)

        // Öğretmen başka sınıfı görür ama düzenleyemez.
        val other = json(get("/api/groups/$gelincikler/lesson-plan?week=$monday", elif))
        assertFalse(other.bool("canEdit"))
        assertEquals(403, send("POST", "/api/groups/$gelincikler/lesson-plan/entries", elif, entry(monday, "10:00", "Başka sınıf")).status.value)
        // Müdür her sınıfı düzenler; Burak'ın satırını Elif silemez.
        val mudur = login("mudur@papatya.test")
        val burakRow = json(send("POST", "/api/groups/$gelincikler/lesson-plan/entries", mudur, entry(monday, "10:00", "Müdürden"))).entries().single().str("id")
        assertEquals(403, send("DELETE", "/api/lesson-plan-entries/$burakRow", elif, "").status.value)
        assertEquals(403, send("PUT", "/api/lesson-plan-entries/$burakRow", elif, entry(monday, "10:00", "x")).status.value)
        assertEquals(200, send("DELETE", "/api/lesson-plan-entries/$burakRow", login("burak@papatya.test"), "").status.value)

        // Sil.
        assertEquals(200, send("DELETE", "/api/lesson-plan-entries/$id", elif, "").status.value)
        val after = json(get("/api/groups/$papatyalar/lesson-plan?week=$tuesday", elif))
        assertEquals(listOf("Sabah çemberi"), after.entries().map { it.str("title") })
        assertEquals(404, send("DELETE", "/api/lesson-plan-entries/$id", elif, "").status.value)
    }

    // ---------- Önceki haftayı kopyala ----------

    @Test
    fun `onceki hafta tarihleri kaydirilarak kopyalanir`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val group = groupId(elif, "Papatyalar")
        val previous = week(2031, 5, 7)
        val target = previous.plus(DatePeriod(days = 7))
        send("POST", "/api/groups/$group/lesson-plan/entries", elif, entry(previous, "09:30", "Ritim", area = "MUSIC"))
        send("POST", "/api/groups/$group/lesson-plan/entries", elif, entry(previous.plus(DatePeriod(days = 4)), "14:00", "Tohum ekme", end = "14:45", area = "SCIENCE", description = "Fasulye"))
        // Kaynak yayındaysa da kopya taslaktır.
        json(send("POST", "/api/groups/$group/lesson-plan/publish", elif, """{"weekStart":"$previous"}"""))

        // Hedef haftanın herhangi bir günü verilebilir.
        val copied = json(send("POST", "/api/groups/$group/lesson-plan/copy-previous", elif, """{"weekStart":"${target.plus(DatePeriod(days = 2))}"}"""))
        assertEquals(target.toString(), copied.str("weekStart"))
        assertEquals("DRAFT", copied.str("status"))
        val rows = copied.entries()
        assertEquals(listOf(target.toString(), target.plus(DatePeriod(days = 4)).toString()), rows.map { it.str("day") })
        assertEquals("Fasulye", rows[1].str("description"))
        assertEquals("14:45", rows[1].str("endTime"))

        // Dolu haftaya ve boş kaynaktan kopyalanmaz.
        val again = send("POST", "/api/groups/$group/lesson-plan/copy-previous", elif, """{"weekStart":"$target"}""")
        assertEquals(409, again.status.value)
        assertEquals("lesson_plan_week_not_empty", json(again).str("code"))
        val empty = send("POST", "/api/groups/$group/lesson-plan/copy-previous", elif, """{"weekStart":"${previous.minus(DatePeriod(days = 21))}"}""")
        assertEquals(409, empty.status.value)
        assertEquals("lesson_plan_previous_empty", json(empty).str("code"))
        // Başka sınıfın öğretmeni kopyalayamaz.
        assertEquals(403, send("POST", "/api/groups/$group/lesson-plan/copy-previous", login("burak@papatya.test"), """{"weekStart":"${target.plus(DatePeriod(days = 7))}"}""").status.value)
    }

    // ---------- Yayın ve bildirim ----------

    @Test
    fun `yayin - veli taslagi gormez, bildirim yalniz o sinifin velilerine gider`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val group = groupId(elif, "Papatyalar")
        val other = groupId(elif, "Gelincikler")
        val monday = week(2031, 9, 10)
        val path = "/api/groups/$group/lesson-plan"

        // Boş hafta yayınlanamaz.
        val empty = send("POST", "$path/publish", elif, """{"weekStart":"$monday"}""")
        assertEquals(409, empty.status.value)
        assertEquals("lesson_plan_empty", json(empty).str("code"))

        send("POST", "$path/entries", elif, entry(monday, "09:30", "Mıknatıs deneyi", area = "SCIENCE"))
        // Veli taslağı görmez: hafta açılmamış gibi döner.
        val hidden = json(get("$path?week=$monday", veli))
        assertNull(hidden.optStr("status"))
        assertTrue(hidden.entries().isEmpty())
        assertFalse(hidden.bool("canEdit"))
        assertTrue(notified(group, monday).isEmpty())

        val published = json(send("POST", "$path/publish", elif, """{"weekStart":"$monday"}"""))
        assertEquals("PUBLISHED", published.str("status"))
        assertNotNull(published.optStr("publishedAt"))
        assertNotNull(published.optStr("lastNotifiedAt"))
        assertFalse(published.bool("hasUnpublishedChanges"))

        // Bildirim: Papatyalar'ın velilerine birer tane; yalnız Gelincikler'de çocuğu olan veliye hiç.
        val recipients = notified(group, monday)
        val expected = guardiansOf(group)
        assertTrue(expected.isNotEmpty())
        assertEquals(expected, recipients.toSet())
        assertEquals(recipients.size, recipients.toSet().size, "Veli başına tek bildirim")
        assertTrue((guardiansOf(other) - expected).none { it in recipients }, "Başka sınıfın velisine bildirim gitmez")
        // Veli bildirimi kutusunda görür; dokununca haftaya gidecek veriyi taşır.
        val note = json(get("/api/notifications", veli)).arr.first { it.str("type") == "lesson_plan" && it.jsonObject.getValue("data").jsonObject["weekStart"]?.jsonPrimitive?.content == monday.toString() }
        assertEquals(group, note.jsonObject.getValue("data").jsonObject.getValue("groupId").jsonPrimitive.content)

        // Veli yayındaki haftayı görür.
        assertEquals(listOf("Mıknatıs deneyi"), json(get("$path?week=$monday", veli)).entries().map { it.str("title") })
        // Değişiklik yoksa yeniden yayınlanmaz.
        assertEquals(409, send("POST", "$path/publish", elif, """{"weekStart":"$monday"}""").status.value)

        // Yayındaki haftada değişiklik veliye hemen görünür; personel "değişiklik var" görür, veli görmez.
        send("POST", "$path/entries", elif, entry(monday.plus(DatePeriod(days = 1)), "10:00", "Bahçe oyunu", area = "MOVEMENT"))
        assertTrue(json(get("$path?week=$monday", elif)).bool("hasUnpublishedChanges"))
        val seen = json(get("$path?week=$monday", veli))
        assertEquals(2, seen.entries().size)
        assertFalse(seen.bool("hasUnpublishedChanges"))
        assertNull(seen.optStr("lastNotifiedAt"))

        // Değişiklikleri bildir: aynı saat içinde ikinci bildirim gitmez, işaret yine kalkar.
        val republished = json(send("POST", "$path/publish", elif, """{"weekStart":"$monday"}"""))
        assertFalse(republished.bool("hasUnpublishedChanges"))
        assertEquals(published.str("lastNotifiedAt"), republished.str("lastNotifiedAt"))
        assertEquals(recipients.size, notified(group, monday).size)
    }

    @Test
    fun `bitmis haftanin yayini bildirim gondermez`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val group = groupId(elif, "Papatyalar")
        val past = week(2024, 2, 7)
        send("POST", "/api/groups/$group/lesson-plan/entries", elif, entry(past, "09:30", "Geçmiş hafta"))
        val published = json(send("POST", "/api/groups/$group/lesson-plan/publish", elif, """{"weekStart":"$past"}"""))
        assertEquals("PUBLISHED", published.str("status"))
        assertNull(published.optStr("lastNotifiedAt"))
        assertTrue(notified(group, past).isEmpty())
    }

    @Test
    fun `bildirim kurali - ilk yayin, saatlik sinir ve bitmis hafta`() {
        val monday = week(2026, 12, 21)
        val now = Instant.parse("2026-12-22T09:00:00Z")
        val today = LocalDate(2026, 12, 22)
        assertTrue(LessonPlans.shouldNotify(first = true, monday, today, lastNotifiedAt = null, now = now))
        assertTrue(LessonPlans.shouldNotify(first = false, monday, today, lastNotifiedAt = null, now = now))
        assertFalse(LessonPlans.shouldNotify(first = false, monday, today, lastNotifiedAt = now - 59.minutes, now = now))
        assertTrue(LessonPlans.shouldNotify(first = false, monday, today, lastNotifiedAt = now - 60.minutes, now = now))
        // Pazar hâlâ haftadır; pazartesi gelince hafta bitmiştir.
        assertTrue(LessonPlans.shouldNotify(first = true, monday, LocalDate(2026, 12, 27), null, now))
        assertFalse(LessonPlans.shouldNotify(first = true, monday, LocalDate(2026, 12, 28), null, now))
        assertEquals("21–25 Aralık", LessonPlans.rangeText(monday))
        assertEquals("29 Aralık – 2 Ocak", LessonPlans.rangeText(LocalDate(2025, 12, 29)))
    }

    // ---------- Yetki ----------

    @Test
    fun `veli yazamaz ve baska sinifi goremez, baska kurum hicbirini goremez`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val lale = login("mudur@lale.test")
        val group = groupId(elif, "Papatyalar")
        val other = groupId(elif, "Gelincikler")
        val monday = week(2032, 1, 14)
        val row = json(send("POST", "/api/groups/$group/lesson-plan/entries", elif, entry(monday, "09:30", "Satır"))).entries().single().str("id")

        assertEquals(403, send("POST", "/api/groups/$group/lesson-plan/entries", veli, entry(monday, "10:00", "Veli")).status.value)
        assertEquals(403, send("PUT", "/api/lesson-plan-entries/$row", veli, entry(monday, "10:00", "Veli")).status.value)
        assertEquals(403, send("DELETE", "/api/lesson-plan-entries/$row", veli, "").status.value)
        assertEquals(403, send("POST", "/api/groups/$group/lesson-plan/publish", veli, """{"weekStart":"$monday"}""").status.value)
        assertEquals(403, send("POST", "/api/groups/$group/lesson-plan/copy-previous", veli, """{"weekStart":"$monday"}""").status.value)
        // Velinin çocuğu Gelincikler'de değil.
        assertEquals(404, get("/api/groups/$other/lesson-plan?week=$monday", veli).status.value)

        // Başka kurumun müdürü (modül onda da açıkken): sınıf da satır da yok sayılır.
        val laleOrg = dbQuery { Organizations.select(Organizations.id).where { Organizations.slug eq "lale" }.single()[Organizations.id] }
        dbQuery {
            OrganizationFeatureOverrides.insertIgnore { it[orgId] = laleOrg; it[feature] = "LESSON_PLAN"; it[enabled] = true }
            OrganizationFeatures.insertIgnore { it[orgId] = laleOrg; it[feature] = "LESSON_PLAN" }
        }
        try {
        assertEquals(404, get("/api/groups/$group/lesson-plan?week=$monday", lale).status.value)
        assertEquals(404, send("POST", "/api/groups/$group/lesson-plan/entries", lale, entry(monday, "10:00", "Lale")).status.value)
        assertEquals(404, send("PUT", "/api/lesson-plan-entries/$row", lale, entry(monday, "10:00", "Lale")).status.value)
        assertEquals(404, send("DELETE", "/api/lesson-plan-entries/$row", lale, "").status.value)
        assertEquals(404, send("POST", "/api/groups/$group/lesson-plan/publish", lale, """{"weekStart":"$monday"}""").status.value)
        } finally {
            dbQuery {
                OrganizationFeatureOverrides.deleteWhere { (OrganizationFeatureOverrides.orgId eq laleOrg) and (OrganizationFeatureOverrides.feature eq "LESSON_PLAN") }
                OrganizationFeatures.deleteWhere { (OrganizationFeatures.orgId eq laleOrg) and (OrganizationFeatures.feature eq "LESSON_PLAN") }
            }
        }

        // Muhasebe (paket personeli) modülü açık değil.
        assertEquals(403, get("/api/groups/$group/lesson-plan?week=$monday", login("muhasebe@papatya.test")).status.value)
    }

    // ---------- Hafta sınırı ----------

    @Test
    fun `bu hafta kurumun saat dilimine gore hesaplanir`() {
        val base = TestServer.services
        // Pazar 22:30 UTC = İstanbul'da pazartesi 01:30: kurumun haftası yeni haftadır (UTC'ye göre önceki hafta olurdu).
        val clock = FixedClock(Instant.parse("2026-12-20T22:30:00Z"))
        val fixed = Services(config = base.config, clock = clock, storage = base.storage, notifier = base.notifier, jwt = base.jwt)
        var token = ""
        TestServer.run { token = login("elif@papatya.test") }
        testApplication {
            application { kresModule(fixed) }
            val api = ApiClient(client)
            val group = api.groupId(token, "Papatyalar")
            assertEquals("2026-12-21", api.json(api.get("/api/groups/$group/lesson-plan", token)).str("weekStart"))
            // Verilen gün haftasının pazartesisine yuvarlanır (pazar → aynı haftanın pazartesi).
            assertEquals("2026-12-14", api.json(api.get("/api/groups/$group/lesson-plan?week=2026-12-20", token)).str("weekStart"))
            clock.instant = Instant.parse("2026-12-20T20:30:00Z") // İstanbul'da hâlâ pazar 23:30
            assertEquals("2026-12-14", api.json(api.get("/api/groups/$group/lesson-plan", token)).str("weekStart"))
        }
    }

    // ---------- Demo verisi ----------

    @Test
    fun `demo programi yalnizca yerel demo modunda ve bir kez eklenir`() = runBlocking {
        val s = TestServer.services
        val production = Services(config = s.config.copy(env = AppEnv.PRODUCTION), clock = s.clock, storage = s.storage, notifier = s.notifier, jwt = s.jwt)
        assertEquals(0, DemoLessonPlans.topUp(production))
        val seedOff = Services(config = s.config.copy(seedDemoData = false), clock = s.clock, storage = s.storage, notifier = s.notifier, jwt = s.jwt)
        assertEquals(0, DemoLessonPlans.topUp(seedOff))
        // Açılışta zaten eklendi: tekrar çalışınca bir şey eklemez.
        assertEquals(0, DemoLessonPlans.topUp(s))

        val thisWeek = LessonPlanRules.weekStart(Clock.System.todayIn(TimeZone.of("Europe/Istanbul")))
        dbQuery {
            val papatya = Organizations.select(Organizations.id).where { Organizations.slug eq "papatya" }.single()[Organizations.id]
            val groups = Groups.select(Groups.id).where { Groups.orgId eq papatya }.map { it[Groups.id] }
            groups.forEach { g ->
                val current = LessonPlans.weekRow(g, thisWeek)
                assertNotNull(current, "Bu haftanın programı var")
                assertEquals("PUBLISHED", current[LessonPlanWeeks.status])
                assertTrue(LessonPlans.entryRows(current[LessonPlanWeeks.id]).size >= LessonPlanRules.DAYS)
                val next = LessonPlans.weekRow(g, thisWeek.plus(DatePeriod(days = 7)))
                assertNotNull(next, "Gelecek haftanın taslağı var")
                assertEquals("DRAFT", next[LessonPlanWeeks.status])
            }
            // Demo velisine bildirim gönderilmedi.
            assertTrue(Notifications.selectAll().where { (Notifications.type eq "lesson_plan") and (Notifications.data like "%$thisWeek%") }.empty())
        }
        // Veli bu haftayı görür, gelecek haftanın taslağını görmez.
        TestServer.run {
            val veli = login("veli@papatya.test")
            val group = json(get("/api/me", veli)).jsonObject.getValue("children").arr.first { it.str("firstName") == "Defne" }.str("groupId")
            assertTrue(json(get("/api/groups/$group/lesson-plan", veli)).entries().isNotEmpty())
            assertTrue(json(get("/api/groups/$group/lesson-plan?week=${thisWeek.plus(DatePeriod(days = 7))}", veli)).entries().isEmpty())
        }
    }
}
