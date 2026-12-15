package app.kres.server

import app.kres.server.db.RouteDrivers
import app.kres.server.db.RouteStops
import app.kres.server.db.dbQuery
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Clock
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import kotlinx.serialization.json.*
import kotlin.test.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

/**
 * Daha önce testi olmayan uç noktalar: etkinlik takvimi ve izin formu, aylık yemek listesi, ek aidat dönemi ve eski
 * "ödendi işaretle" uç noktası, platform ekibinin kuruma duyuruları.
 */
class EventsMenusFeePeriodsTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.int(key: String) = jsonObject.getValue(key).jsonPrimitive.int
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private val JsonElement.arr get() = jsonArray

    private suspend fun ApiClient.defne(veli: String): JsonElement =
        json(get("/api/me", veli)).jsonObject.getValue("children").arr.first { it.str("firstName") == "Defne" }

    private fun event(title: String, groupId: String?, startsIn: kotlin.time.Duration, consent: Boolean, endsIn: kotlin.time.Duration? = null): String {
        val starts = Clock.System.now() + startsIn
        val ends = endsIn?.let { Clock.System.now() + it }
        return buildJsonObject {
            put("title", title)
            put("description", "Açıklama")
            put("startsAt", starts.toString())
            ends?.let { put("endsAt", it.toString()) }
            groupId?.let { put("groupId", it) }
            put("requiresConsent", consent)
            put("location", "  ")
        }.toString()
    }

    // ---------- Etkinlik ve izin formu ----------

    @Test
    fun `veli sinifinin etkinligini gorur, izin verir, personel durumu gorur`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val child = defne(veli)
        val group = child.str("groupId")

        val created = json(send("POST", "/api/events", elif, event("Hayvanat bahçesi gezisi", group, 7.days, consent = true)))
        val eventId = created.str("id")
        assertEquals("true", created.str("requiresConsent"))
        assertNull(created.optStr("location"), "Boş konum kaydedilmez")

        // Veli takviminde görür; izin kararı henüz yok, bildirim gelmiştir.
        val seen = json(get("/api/events", veli)).arr.single { it.str("id") == eventId }
        val mine = seen.jsonObject.getValue("myConsents").arr.single { it.str("participantId") == child.str("id") }
        assertNull(mine.optStr("decision"))
        assertTrue(json(get("/api/notifications", veli)).arr.any {
            it.str("type") == "event" && it.jsonObject.getValue("data").jsonObject["eventId"]?.jsonPrimitive?.content == eventId
        })

        val decided = json(send("POST", "/api/events/$eventId/consents", veli, """{"participantId":"${child.str("id")}","decision":"APPROVED"}"""))
        assertEquals("APPROVED", decided.str("decision"))
        assertNotNull(decided.optStr("decidedByName"))

        // Veli fikrini değiştirebilir (etkinlik başlamadan); son karar geçerlidir.
        assertEquals("DECLINED", json(send("POST", "/api/events/$eventId/consents", veli, """{"participantId":"${child.str("id")}","decision":"DECLINED"}""")).str("decision"))

        val consents = json(get("/api/events/$eventId/consents", elif)).arr
        assertEquals("DECLINED", consents.single { it.str("participantId") == child.str("id") }.str("decision"))
        assertTrue(consents.size > 1, "Sınıfın bütün çocukları listelenir")
        val summary = json(get("/api/events", elif)).arr.single { it.str("id") == eventId }
        assertEquals(1, summary.int("declinedCount"))
        assertEquals(consents.size - 1, summary.int("pendingCount"))

        // İzin formunu yalnız veli verir; durum listesini yalnız personel görür.
        assertEquals(403, send("POST", "/api/events/$eventId/consents", elif, """{"participantId":"${child.str("id")}","decision":"APPROVED"}""").status.value)
        assertEquals(403, get("/api/events/$eventId/consents", veli).status.value)
    }

    @Test
    fun `izin listesi - kurum geneli etkinlikte cocuklar sinifiyla, bekleyenler karsiz, kapsam servis rotasi`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val child = defne(veli)

        val eventId = json(send("POST", "/api/events", admin, event("Planetaryum gezisi", null, 9.days, consent = true))).str("id")
        assertEquals(200, send("POST", "/api/events/$eventId/consents", veli, """{"participantId":"${child.str("id")}","decision":"APPROVED"}""").status.value)

        val all = json(get("/api/events/$eventId/consents", admin)).arr
        val groups = json(get("/api/groups", admin)).arr.associate { it.str("id") to it.str("name") }
        // Kurum geneli: bütün sınıfların aktif çocukları, her biri sınıfının adıyla; birden çok sınıf var.
        assertTrue(all.map { it.str("groupId") }.toSet().size > 1)
        all.forEach { assertEquals(groups[it.str("groupId")], it.str("groupName")) }
        groups.keys.forEach { g ->
            val active = json(get("/api/groups/$g/participants", admin)).arr.map { it.str("id") }.toSet()
            assertEquals(active, all.filter { it.str("groupId") == g }.map { it.str("participantId") }.toSet(), "Sınıfın bütün aktif çocukları listede")
        }
        // Karar veren çocuk: kim ve ne zaman; geri kalanlar bekliyor (karar, karar veren ve an boş).
        val defne = all.single { it.str("participantId") == child.str("id") }
        assertEquals("APPROVED", defne.str("decision"))
        assertNotNull(defne.optStr("decidedByName"))
        assertNotNull(defne.optStr("decidedAt"))
        val pending = all.filter { it.optStr("decision") == null }
        assertEquals(all.size - 1, pending.size)
        assertTrue(pending.all { it.optStr("decidedByName") == null && it.optStr("decidedAt") == null })
        val summary = json(get("/api/events", admin)).arr.single { it.str("id") == eventId }
        assertEquals(1, summary.int("approvedCount"))
        assertEquals(pending.size, summary.int("pendingCount"))

        // Öğretmen (öntanımlı kapsam: bütün sınıflar) müdürle aynı listeyi görür.
        assertEquals(all.map { it.str("participantId") }.toSet(), json(get("/api/events/$eventId/consents", elif)).arr.map { it.str("participantId") }.toSet())

        // Formsuz etkinlikte liste boş.
        val noForm = json(send("POST", "/api/events", admin, event("Bahçe pikniği", null, 4.days, consent = false))).str("id")
        assertEquals(0, json(get("/api/events/$noForm/consents", admin)).arr.size)

        // Servis görevlisi (duyuru ve etkinlik herkese açık temel modül) yalnızca rotasındaki çocukları görür; sayılar da öyle.
        val servis = login("servis@papatya.test")
        val servisId = json(get("/api/me", servis)).jsonObject.getValue("user").str("id")
        val route = runBlocking {
            dbQuery {
                RouteStops.join(RouteDrivers, JoinType.INNER, RouteStops.routeId, RouteDrivers.routeId)
                    .select(RouteStops.participantId).where { RouteDrivers.userId eq java.util.UUID.fromString(servisId) }
                    .map { it[RouteStops.participantId].toString() }.toSet()
            }
        }
        val seen = json(get("/api/events/$eventId/consents", servis)).arr
        assertTrue(seen.isNotEmpty() && seen.size < all.size, "Servis: ${seen.size} / ${all.size}")
        assertTrue(seen.all { it.str("participantId") in route })
        val servisSummary = json(get("/api/events", servis)).arr.single { it.str("id") == eventId }
        assertEquals(seen.count { it.optStr("decision") == null }, servisSummary.int("pendingCount"))
        assertEquals(200, send("DELETE", "/api/events/$eventId", admin, "").status.value)
        assertEquals(200, send("DELETE", "/api/events/$noForm", admin, "").status.value)
    }

    @Test
    fun `izin formu kurallari - formsuz etkinlik, baslamis etkinlik, baska sinif`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val child = defne(veli)
        val body = """{"participantId":"${child.str("id")}","decision":"APPROVED"}"""

        val noForm = json(send("POST", "/api/events", elif, event("Pijama günü", child.str("groupId"), 3.days, consent = false))).str("id")
        assertEquals(400, send("POST", "/api/events/$noForm/consents", veli, body).status.value)

        val started = json(send("POST", "/api/events", elif, event("Bahçe oyunu", child.str("groupId"), (-1).hours, consent = true))).str("id")
        val late = send("POST", "/api/events/$started/consents", veli, body)
        assertEquals(409, late.status.value)
        assertEquals("event_started", json(late).str("code"))

        val otherGroup = json(get("/api/groups", elif)).arr.first { it.str("id") != child.str("groupId") }.str("id")
        val other = json(send("POST", "/api/events", elif, event("Laleler tiyatrosu", otherGroup, 5.days, consent = true))).str("id")
        assertEquals(400, send("POST", "/api/events/$other/consents", veli, body).status.value)
        assertTrue(json(get("/api/events", veli)).arr.none { it.str("id") == other }, "Veli başka sınıfın etkinliğini görmez")

        assertEquals(404, send("POST", "/api/events/00000000-0000-0000-0000-000000000000/consents", veli, body).status.value)
    }

    @Test
    fun `etkinlik dogrulama, duzenleme ve silme`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val group = defne(veli).str("groupId")

        assertEquals(400, send("POST", "/api/events", elif, event(" ", group, 2.days, consent = false)).status.value)
        assertEquals(400, send("POST", "/api/events", elif, event("Ters tarih", group, 2.days, consent = false, endsIn = 1.days)).status.value)
        assertEquals(403, send("POST", "/api/events", veli, event("Veli etkinliği", group, 2.days, consent = false)).status.value)

        val id = json(send("POST", "/api/events", elif, event("Resim atölyesi", group, 2.days, consent = true))).str("id")
        val updated = json(send("PUT", "/api/events/$id", elif, event("  Resim ve heykel atölyesi  ", group, 3.days, consent = true)))
        assertEquals("Resim ve heykel atölyesi", updated.str("title"))
        assertEquals(403, send("PUT", "/api/events/$id", veli, event("x", group, 3.days, consent = true)).status.value)

        assertEquals(200, send("DELETE", "/api/events/$id", elif, "").status.value)
        assertTrue(json(get("/api/events", elif)).arr.none { it.str("id") == id })
        assertEquals(404, get("/api/events/$id/consents", elif).status.value)
    }

    // ---------- Yemek listesi ----------

    @Test
    fun `yemek listesi ay ay kaydedilir, veli okur, yetkisiz yazamaz`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        // Başka testlerle çakışmasın diye uzak bir ay.
        val days = """{"days":[
            {"date":"2031-03-04","breakfast":" Peynir, zeytin ","lunch":"Mercimek çorbası","snack":"Elma"},
            {"date":"2031-03-03","breakfast":"Yumurta","lunch":"Pilav","snack":"Süt"}
        ]}"""
        val saved = json(send("PUT", "/api/menus", elif, days)).arr
        assertEquals(listOf("2031-03-03", "2031-03-04"), saved.map { it.str("date") })
        assertEquals("Peynir, zeytin", saved[1].str("breakfast"))

        // Aynı gün yeniden yazılınca güncellenir, yeni satır açılmaz.
        json(send("PUT", "/api/menus", elif, """{"days":[{"date":"2031-03-03","breakfast":"Menemen","lunch":"Pilav","snack":"Süt"}]}"""))
        val month = json(get("/api/menus?month=2031-03", veli)).arr
        assertEquals(2, month.size)
        assertEquals("Menemen", month.first().str("breakfast"))
        assertTrue(json(get("/api/menus?month=2031-04", veli)).arr.isEmpty())

        assertEquals(400, get("/api/menus", veli).status.value)
        assertEquals(400, get("/api/menus?month=2031-3x", veli).status.value)
        assertEquals(400, send("PUT", "/api/menus", elif, """{"days":[]}""").status.value)
        assertEquals(400, send("PUT", "/api/menus", elif,
            """{"days":[{"date":"2031-03-05","breakfast":"a","lunch":"b","snack":"c"},{"date":"2031-03-05","breakfast":"a","lunch":"b","snack":"c"}]}""").status.value)
        val one = """{"days":[{"date":"2031-03-06","breakfast":"a","lunch":"b","snack":"c"}]}"""
        assertEquals(403, send("PUT", "/api/menus", veli, one).status.value)
        assertEquals(403, send("PUT", "/api/menus", login("servis@papatya.test"), one).status.value)
    }

    // ---------- Ek aidat dönemi ----------

    @Test
    fun `ek aidat donemi her aktif cocuga borc yazar ve odeme isareti sayilara yansir`() = TestServer.run {
        val muhasebe = login("muhasebe@papatya.test")
        assertEquals(400, send("POST", "/api/fees/periods", muhasebe, """{"name":" ","amountKurus":1000,"dueDate":"2031-09-01"}""").status.value)
        assertEquals(400, send("POST", "/api/fees/periods", muhasebe, """{"name":"Sıfır","amountKurus":0,"dueDate":"2031-09-01"}""").status.value)

        val period = json(send("POST", "/api/fees/periods", muhasebe, """{"name":"  Kayıt ücreti 2031 ","amountKurus":150000,"dueDate":"2031-09-01"}"""))
        assertEquals("Kayıt ücreti 2031", period.str("name"))
        val children = period.int("unpaidCount")
        assertTrue(children > 0)
        assertEquals(0, period.int("paidCount"))

        val charges = json(get("/api/fees/charges?periodId=${period.str("id")}", muhasebe)).arr
        assertEquals(children, charges.size)
        assertTrue(charges.all { it.str("status") == "UNPAID" && it.str("amountKurus") == "150000" })
        assertEquals(charges.map { it.str("participantId") }.toSet().size, charges.size, "Çocuk başına tek borç")

        // Eski uç nokta: ödendi / ödenmedi işareti (tamamını kapatır, geri alınca ödemeler iptal edilir).
        val chargeId = charges.first().str("id")
        val paid = json(send("POST", "/api/fees/charges/$chargeId/payment", muhasebe, """{"paid":true,"note":"Elden"}"""))
        assertEquals("PAID", paid.str("status"))
        assertEquals(1, json(get("/api/fees/periods", muhasebe)).arr.single { it.str("id") == period.str("id") }.int("paidCount"))
        assertEquals("UNPAID", json(send("POST", "/api/fees/charges/$chargeId/payment", muhasebe, """{"paid":false}""")).str("status"))

        assertEquals(400, get("/api/fees/charges?status=BOGUS", muhasebe).status.value)
        assertEquals(404, send("POST", "/api/fees/charges/00000000-0000-0000-0000-000000000000/payment", muhasebe, """{"paid":true}""").status.value)
        assertEquals(403, get("/api/fees/periods", login("veli@papatya.test")).status.value)
        assertEquals(403, send("POST", "/api/fees/periods", login("servis@papatya.test"), """{"name":"x","amountKurus":1,"dueDate":"2031-09-01"}""").status.value)
    }

    // ---------- Teslim kaydını geri alma ----------

    @Test
    fun `yanlis teslim kaydi bugun geri alinir, veli silemez`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val child = defne(veli)
        val id = child.str("id")

        assertEquals(400, send("POST", "/api/participants/$id/handovers", elif, """{"type":"PICKED_UP"}""").status.value)
        val record = json(send("POST", "/api/participants/$id/handovers", elif, """{"type":"PICKED_UP","personName":"  Yanlış Kişi  ","note":" "}"""))
        assertEquals("Yanlış Kişi", record.str("personName"))
        assertNull(record.optStr("note"))

        val group = json(get("/api/groups/${child.str("groupId")}/handovers", elif)).arr
        assertTrue(group.any { it.str("id") == record.str("id") })
        assertEquals(403, get("/api/groups/${child.str("groupId")}/handovers", veli).status.value)

        assertEquals(403, send("DELETE", "/api/handovers/${record.str("id")}", veli, "").status.value)
        assertEquals(200, send("DELETE", "/api/handovers/${record.str("id")}", elif, "").status.value)
        assertTrue(json(get("/api/participants/$id/handovers", veli)).arr.none { it.str("id") == record.str("id") })
        assertEquals(404, send("DELETE", "/api/handovers/${record.str("id")}", elif, "").status.value)
    }

    // ---------- Platform duyurusu ----------

    @Test
    fun `platform duyurusu kurum yoneticisinde gorunur, ogretmen goremez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val orgId = json(get("/api/me", admin)).jsonObject.getValue("organization").str("id")
        val platform = platformLogin("platform@kres.test")
        val notice = json(send("POST", "/api/platform/announcements", platform,
            """{"title":"Bakım çalışması","body":"Pazar 03.00'te kısa bakım.","organizationId":"$orgId"}"""))

        val notices = json(get("/api/organization/notices", admin)).arr
        assertEquals("Pazar 03.00'te kısa bakım.", notices.single { it.str("id") == notice.str("id") }.str("body"))
        // Kurum tarafının bildirim alanı yok: duyuru bildirim olarak gitmez, kurum duyurularında görülür.
        assertEquals(403, get("/api/notifications", admin).status.value)
        assertEquals(403, get("/api/organization/notices", login("elif@papatya.test")).status.value)
        assertEquals(403, get("/api/organization/notices", login("veli@papatya.test")).status.value)
    }
}
