package app.kres.server

import app.kres.server.core.MaintenanceJob
import app.kres.server.db.*
import app.kres.server.seed.DemoData
import io.ktor.client.statement.bodyAsText
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import java.util.UUID
import kotlin.test.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/** Sağlık kartı, teslim alacak kişiler, uyku takibi ve ön kayıt. */
class ChildCareTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private val JsonElement.arr get() = jsonArray

    /**
     * Başka çocuğun velisi (veli2) çocuğu göremez: 404. veli2'nin KVKK onayını AuthorizationTest verir; test sırası
     * değişip henüz onaylamadıysa istek daha önce 403 consent_required ile reddedilir. İkisi de "erişemez" demektir.
     */
    private fun assertStrangerBlocked(status: Int) = assertTrue(status == 404 || status == 403, "beklenen 404 (ya da onaysız 403), gelen $status")

    private suspend fun ApiClient.defne(veli: String): JsonElement =
        json(get("/api/me", veli)).jsonObject.getValue("children").arr.first { it.str("firstName") == "Defne" }

    // ---------- Sağlık kartı ----------

    @Test
    fun `veli saglik kartini doldurur, ogretmen gorur, muhasebe ve servis goremez`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = defne(veli)
        val id = child.str("id")
        val card = """{"bloodType":"A Rh+","allergies":[{"name":"Fıstık","severity":"SEVERE","reaction":"Yüzde şişme"},{"name":"Laktoz"}],
            "conditions":[{"name":"Astım","note":"İnhaler çantada"}],
            "emergencyContacts":[{"name":"Ayşe Çelik","relation":"Anne","phone":"0532 111 22 33"},{"name":"Nermin Yıldız","relation":"Anneanne","phone":"0533 444 55 66"}]}"""
        val saved = send("PUT", "/api/participants/$id/health-card", veli, card)
        assertEquals(200, saved.status.value, saved.toString())
        assertEquals(2, json(saved).jsonObject.getValue("emergencyContacts").arr.size)

        // Çocuk kaydındaki alerji özeti karttan gelir; ağır alerji işaretlidir.
        val elif = login("elif@papatya.test")
        val roster = json(get("/api/groups/${child.str("groupId")}/participants", elif)).arr
        assertEquals("Fıstık (ağır), Laktoz", roster.first { it.str("id") == id }.optStr("allergies"))
        assertEquals("A Rh+", json(get("/api/participants/$id/health-card", elif)).str("bloodType"))

        // Özet forma geri gönderilince şiddet ve tepki notu kaybolmaz.
        val update = """{"groupId":"${child.str("groupId")}","firstName":"Defne","lastName":"${child.str("lastName")}","allergies":"Fıstık (ağır), Laktoz"}"""
        assertEquals(200, send("PUT", "/api/participants/$id", elif, update).status.value)
        val fistik = json(get("/api/participants/$id/health-card", elif)).jsonObject.getValue("allergies").arr.first()
        assertEquals("SEVERE", fistik.str("severity"))
        assertEquals("Yüzde şişme", fistik.str("reaction"))

        assertEquals(403, get("/api/participants/$id/health-card", login("muhasebe@papatya.test")).status.value)
        assertEquals(403, get("/api/participants/$id/health-card", login("servis@papatya.test")).status.value)
        assertStrangerBlocked(get("/api/participants/$id/health-card", login("veli2@papatya.test")).status.value)
    }

    @Test
    fun `saglik karti dogrulanir ve rizasiz kaydedilemez`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val id = defne(veli).str("id")
        assertEquals(400, send("PUT", "/api/participants/$id/health-card", veli, """{"bloodType":"Z+"}""").status.value)
        assertEquals(400, send("PUT", "/api/participants/$id/health-card", veli, """{"emergencyContacts":[{"name":"X","relation":"Y","phone":"abc"}]}""").status.value)
        assertEquals(400, send("PUT", "/api/participants/$id/health-card", veli, """{"allergies":[{"name":"Toz"},{"name":"toz"}]}""").status.value)

        val healthDoc = json(get("/api/legal/documents", veli)).arr.first { it.str("purpose") == "HEALTH" }.str("id")
        try {
            send("POST", "/api/legal/decisions", veli, """{"documentId":"$healthDoc","accepted":false}""")
            val refused = send("PUT", "/api/participants/$id/health-card", veli, """{"allergies":[{"name":"Toz"}]}""")
            assertEquals(409, refused.status.value)
            assertEquals("health_consent_missing", json(refused).str("code"))
        } finally {
            send("POST", "/api/legal/decisions", veli, """{"documentId":"$healthDoc","accepted":true}""")
        }

        // Yeni kayıtta alerji girilemez: henüz velisi (ve rızası) yok.
        val admin = login("mudur@papatya.test")
        val group = json(get("/api/groups", admin)).arr.first().str("id")
        val created = send("POST", "/api/participants", admin, """{"groupId":"$group","firstName":"Yeni","lastName":"Çocuk","allergies":"Fıstık"}""")
        assertEquals(409, created.status.value)
    }

    // ---------- Teslim alacak kişiler ----------

    @Test
    fun `teslimde listeden secilen kisi dogrulanir, listede olmayan isaretlenir`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = defne(veli)
        val id = child.str("id")
        val added = send("POST", "/api/participants/$id/pickup-people", veli, """{"name":"Hasan Demir","relation":"Dede","phone":"0532 000 11 22"}""")
        assertEquals(200, added.status.value, added.toString())
        val personId = json(added).str("id")

        val elif = login("elif@papatya.test")
        val people = json(get("/api/participants/$id/pickup-people", elif)).arr
        assertTrue(people.any { it.str("kind") == "GUARDIAN" })
        assertTrue(people.any { it.str("id") == personId && it.optStr("phone") != null })

        val verified = json(send("POST", "/api/participants/$id/handovers", elif, """{"type":"PICKED_UP","pickupPersonId":"$personId"}"""))
        assertEquals("Hasan Demir", verified.str("personName"))
        assertEquals("true", verified.str("verified"))

        val unverified = json(send("POST", "/api/participants/$id/handovers", elif, """{"type":"PICKED_UP","personName":"Tanımadığım Biri"}"""))
        assertEquals("false", unverified.str("verified"))

        // Başka çocuğun yetkili kişisi seçilemez.
        val other = json(get("/api/groups/${child.str("groupId")}/participants", elif)).arr.first { it.str("id") != id }.str("id")
        assertEquals(400, send("POST", "/api/participants/$other/handovers", elif, """{"type":"PICKED_UP","pickupPersonId":"$personId"}""").status.value)

        // Listeden çıkarılır, geçmiş kayıt kalır.
        assertEquals(200, send("DELETE", "/api/pickup-people/$personId", veli, "").status.value)
        assertTrue(json(get("/api/participants/$id/pickup-people", veli)).arr.none { it.str("id") == personId })
        assertTrue(json(get("/api/participants/$id/handovers", veli)).arr.any { it.optStr("personName") == "Hasan Demir" })
        // Başka veli dokunamaz.
        assertStrangerBlocked(send("POST", "/api/participants/$id/pickup-people", login("veli2@papatya.test"), """{"name":"X","relation":"Y"}""").status.value)
    }

    // ---------- Velinin bugünkü teslim planı ----------

    @Test
    fun `veli bugunku teslim planini kaydeder ve uzerine yazar, ogretmen sinif listesinde gorur`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = defne(veli)
        val id = child.str("id")
        val group = child.str("groupId")

        // Planı olmayan çocuk (velinin öbür çocuğu): null döner.
        val sibling = json(get("/api/me", veli)).jsonObject.getValue("children").arr.first { it.str("firstName") != "Defne" }.str("id")
        assertEquals("null", get("/api/participants/$sibling/pickup-plan", veli).bodyAsText().trim())

        val mother = send("PUT", "/api/participants/$id/pickup-plan", veli, """{"who":"MOTHER","personName":"Yok sayılır"}""")
        assertEquals(200, mother.status.value, mother.toString())
        assertEquals("MOTHER", json(mother).str("who"))
        assertNull(json(mother).optStr("personName"))
        assertEquals("Ayşe Çelik", json(mother).str("setByName"))

        // Aynı gün yeniden seçilince üzerine yazılır (gün başına tek kayıt).
        val other = json(send("PUT", "/api/participants/$id/pickup-plan", veli, """{"who":"OTHER","personName":"  Fatma Demir ","relation":"Teyze"}"""))
        assertEquals("OTHER", other.str("who"))
        assertEquals("Fatma Demir", other.str("personName"))
        assertEquals("Teyze", other.str("relation"))
        val read = json(get("/api/participants/$id/pickup-plan", veli))
        assertEquals("OTHER", read.str("who"))
        assertEquals(read.str("date"), other.str("date"))
        // Başka biri: ad ve yakınlık isteğe bağlı.
        assertEquals(200, send("PUT", "/api/participants/$id/pickup-plan", veli, """{"who":"OTHER"}""").status.value)
        assertEquals(200, send("PUT", "/api/participants/$id/pickup-plan", veli, """{"who":"FATHER"}""").status.value)

        // Çocuğun gününde de görünür.
        assertEquals("FATHER", json(get("/api/participants/$id/today", veli)).jsonObject.getValue("pickupPlan").str("who"))

        // Sınıfın öğretmeni sınıf listesinde ve çocuk üzerinden okur; yalnız veli yazar.
        val elif = login("elif@papatya.test")
        val plans = json(get("/api/groups/$group/pickup-plans", elif)).arr
        assertEquals(listOf("FATHER"), plans.filter { it.str("participantId") == id }.map { it.str("who") })
        assertEquals("FATHER", json(get("/api/participants/$id/pickup-plan", elif)).str("who"))
        assertEquals(403, send("PUT", "/api/participants/$id/pickup-plan", elif, """{"who":"MOTHER"}""").status.value)
    }

    @Test
    fun `teslim planini baska veli ve kapsam disi personel goremez`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = defne(veli)
        val id = child.str("id")
        val group = child.str("groupId")
        assertEquals(200, send("PUT", "/api/participants/$id/pickup-plan", veli, """{"who":"MOTHER"}""").status.value)

        // Başka çocuğun velisi: çocuğun varlığı da sızmaz.
        val veli2 = login("veli2@papatya.test")
        assertStrangerBlocked(send("PUT", "/api/participants/$id/pickup-plan", veli2, """{"who":"FATHER"}""").status.value)
        assertStrangerBlocked(get("/api/participants/$id/pickup-plan", veli2).status.value)
        // Veli sınıf listesini hiç çağıramaz.
        assertEquals(403, get("/api/groups/$group/pickup-plans", veli).status.value)

        // Teslim modülü kapalı personel (yalnız muhasebe) okuyamaz.
        assertEquals(403, get("/api/groups/$group/pickup-plans", login("muhasebe@papatya.test")).status.value)
        // Başka kurumun müdürü: grup ve çocuk bulunmaz (paketinde teslim modülü kapalıysa daha önce 403 alır).
        val lale = login("mudur@lale.test")
        for (path in listOf("/api/groups/$group/pickup-plans", "/api/participants/$id/pickup-plan")) {
            val status = get(path, lale).status.value
            assertTrue(status == 404 || status == 403, "$path: $status")
        }
        // Servis yalnızca rotasındaki çocukları görür: sınıf listesinde başka çocuğun planı yoktur, rotası dışındaki
        // çocuğun planı açılmaz.
        val servis = login("servis@papatya.test")
        val route = json(get("/api/groups/$group/participants", servis)).arr.map { it.str("id") }.toSet()
        val plans = json(get("/api/groups/$group/pickup-plans", servis)).arr.map { it.str("participantId") }
        assertTrue(route.containsAll(plans), "servis rotası dışındaki planı gördü: $plans / $route")
        if (id in route) assertTrue(id in plans) else assertFalse(id in plans)
        val everyone = json(get("/api/groups/$group/participants", login("mudur@papatya.test"))).arr.map { it.str("id") }
        val outside = everyone.first { it !in route }
        assertEquals(404, get("/api/participants/$outside/pickup-plan", servis).status.value)
    }

    // ---------- Uyku ----------

    @Test
    fun `ogretmen toplu uyutur ve uyandirir, veli cocugunun gununde gorur`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = defne(veli)
        val group = child.str("groupId")
        val elif = login("elif@papatya.test")
        val ids = json(get("/api/groups/$group/participants", elif)).arr.map { it.str("id") }.filter { it != child.str("id") }.take(1) + child.str("id")
        val body = """{"participantIds":[${ids.joinToString { "\"$it\"" }}]}"""

        val started = json(send("POST", "/api/groups/$group/sleep/start", elif, body)).arr
        assertEquals(2, started.size)
        assertTrue(started.all { it.optStr("endedAt") == null })
        // Zaten uyuyan çocuk ikinci kez başlatılmaz.
        assertTrue(json(send("POST", "/api/groups/$group/sleep/start", elif, body)).arr.isEmpty())

        val ended = json(send("POST", "/api/groups/$group/sleep/end", elif, body)).arr
        assertEquals(2, ended.size)
        assertTrue(ended.all { it.optStr("minutes") != null })

        val today = json(get("/api/participants/${child.str("id")}/today", veli)).jsonObject
        assertTrue(today.getValue("sleep").arr.any { it.str("id") == ended.first { e -> e.str("participantId") == child.str("id") }.str("id") })

        val future = Clock.System.now() + 30.minutes
        assertEquals(400, send("POST", "/api/groups/$group/sleep/start", elif, """{"participantIds":["${ids.first()}"],"at":"$future"}""").status.value)
        assertEquals(403, get("/api/groups/$group/sleep", login("muhasebe@papatya.test")).status.value)
        assertEquals(403, get("/api/participants/${child.str("id")}/sleep", login("servis@papatya.test")).status.value)

        val record = ended.first().str("id")
        assertEquals(200, send("DELETE", "/api/sleep/$record", elif, "").status.value)
    }

    // ---------- Ön kayıt ----------

    @Test
    fun `aday veli basvurur, mudur onaylar ve kayit acilir`() = TestServer.run {
        val slug = DemoData.ORG_SLUG
        val form = json(get("/api/public/$slug/pre-registration", ""))
        assertTrue(form.jsonObject.getValue("groups").arr.isNotEmpty())
        assertNotNull(form.optStr("privacyNoticeBody"))
        val group = form.jsonObject.getValue("groups").arr.first().str("id")

        fun application(accepted: Boolean, email: String) = """{"childFirstName":"Deniz","childLastName":"Test","childBirthDate":"2022-05-01",
            "desiredGroupId":"$group","guardianName":"Seda Test","guardianRelation":"Anne","guardianPhone":"0532 123 45 67",
            "guardianEmail":"$email","privacyNoticeAccepted":$accepted}"""
        assertEquals(400, send("POST", "/api/public/$slug/pre-registration", "", application(false, "seda@ornek.test")).status.value)
        val receipt = send("POST", "/api/public/$slug/pre-registration", "", application(true, "seda@ornek.test"))
        assertEquals(200, receipt.status.value, receipt.toString())
        val id = json(receipt).str("id")

        // Kayıt bilgisi açık olan listeyi görür; onay yalnız müdürde.
        val elif = login("elif@papatya.test")
        assertTrue(json(get("/api/pre-registrations?status=PENDING", elif)).arr.any { it.str("id") == id })
        assertEquals(403, send("POST", "/api/pre-registrations/$id/approve", elif, """{"groupId":"$group"}""").status.value)
        assertEquals(403, get("/api/pre-registrations", login("servis@papatya.test")).status.value)

        val admin = login("mudur@papatya.test")
        val approved = send("POST", "/api/pre-registrations/$id/approve", admin, """{"groupId":"$group"}""")
        assertEquals(200, approved.status.value, approved.toString())
        val dto = json(approved).jsonObject
        assertEquals("APPROVED", dto.getValue("status").jsonPrimitive.content)
        val participantId = dto.getValue("participantId").jsonPrimitive.content
        assertEquals(200, get("/api/participants/$participantId", admin).status.value)
        assertNotNull(dto["invite"]?.jsonObject?.get("link"))
        assertTrue(TestServer.mails.to("seda@ornek.test").any { it.text.contains("/davet/") })
        assertEquals(409, send("POST", "/api/pre-registrations/$id/approve", admin, """{"groupId":"$group"}""").status.value)

        // Ret: veliye kısa bilgi gider.
        val second = json(send("POST", "/api/public/$slug/pre-registration", "", application(true, "red@ornek.test"))).str("id")
        val rejected = json(send("POST", "/api/pre-registrations/$second/reject", admin, """{"note":"Kontenjan dolu"}"""))
        assertEquals("REJECTED", rejected.str("status"))
        assertTrue(TestServer.mails.to("red@ornek.test").isNotEmpty())

        // Ön kayıt modülü kapalı kurum (deneme paketi) başvuru almaz.
        assertEquals(404, get("/api/public/lale/pre-registration", "").status.value)
    }

    @Test
    fun `karara baglanan basvuru 180 gun sonra silinir`() = TestServer.run {
        val now = Clock.System.now()
        val old = UUID.randomUUID()
        val fresh = UUID.randomUUID()
        dbQuery {
            val org = Organizations.selectAll().where { Organizations.slug eq DemoData.ORG_SLUG }.single()[Organizations.id]
            for ((id, decided) in listOf(old to now - 181.days, fresh to now - 10.days)) {
                PreRegistrations.insert {
                    it[PreRegistrations.id] = id; it[orgId] = org; it[status] = "REJECTED"
                    it[childFirstName] = "Eski"; it[childLastName] = "Başvuru"; it[childBirthDate] = LocalDate(2022, 1, 1)
                    it[guardianName] = "Veli"; it[guardianRelation] = "Anne"; it[guardianPhone] = "05320000000"
                    it[privacyAcceptedAt] = decided; it[createdAt] = decided; it[decidedAt] = decided
                }
            }
        }
        val report = MaintenanceJob(TestServer.services).runOnce(now)
        assertTrue(report.preRegistrations >= 1)
        assertFalse(dbQuery { PreRegistrations.selectAll().where { PreRegistrations.id eq old }.any() })
        assertTrue(dbQuery { PreRegistrations.selectAll().where { PreRegistrations.id eq fresh }.any() })
    }
}
