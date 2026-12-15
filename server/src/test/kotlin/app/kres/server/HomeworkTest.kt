package app.kres.server

import app.kres.server.config.AppEnv
import app.kres.server.core.Services
import app.kres.server.db.*
import app.kres.server.seed.DemoData
import app.kres.server.seed.DemoHomework
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insertIgnore
import org.jetbrains.exposed.sql.selectAll
import kotlin.test.*

/** Ödev takibi: verme, kapsam, veli işareti, fotoğraflar, sayılar, bildirim ve demo verisi. */
class HomeworkTest {
    init {
        // Gömülü veritabanı test süresinin dışında başlasın (ilk test 1 dakikalık sınıra takılmasın).
        TestServer.services
    }

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private fun JsonElement.int(key: String) = jsonObject.getValue(key).jsonPrimitive.int
    private fun JsonElement.bool(key: String) = jsonObject.getValue(key).jsonPrimitive.boolean
    private fun JsonElement.list(key: String) = jsonObject.getValue(key).jsonArray
    private val JsonElement.arr get() = jsonArray

    private suspend fun ApiClient.groupId(token: String, name: String): String =
        json(get("/api/groups", token)).arr.first { it.str("name") == name }.str("id")

    /** veli@papatya.test'in Papatyalar'daki çocuğu. */
    private suspend fun ApiClient.ownChild(veli: String, groupId: String): JsonElement =
        json(get("/api/me", veli)).list("children").first { it.str("groupId") == groupId }

    /** Bir sınıfta Çelik ailesinden olmayan ilk çocuğun velisinin e-postası (KVKK onayı verilmiş). */
    private fun otherGuardianEmail(groupName: String): Pair<String, String> = runBlocking {
        dbQuery {
            Guardianships.join(Participants, JoinType.INNER, Guardianships.participantId, Participants.id)
                .join(Groups, JoinType.INNER, Participants.groupId, Groups.id)
                .join(Users, JoinType.INNER, Guardianships.userId, Users.id)
                .selectAll()
                .where { (Groups.name eq groupName) and (Participants.lastName neq "Çelik") and (Participants.lastName neq "Arslan") and (Users.active eq true) }
                .orderBy(Participants.firstName)
                .first().let { it[Users.email]!! to it[Participants.id].toString() }
        }
    }

    private fun createJson(group: String, title: String, children: List<String> = emptyList(), due: String? = null) =
        buildJsonObject {
            put("groupId", group); put("title", title); put("description", "Açıklama")
            if (due != null) put("dueDate", due)
            putJsonArray("participantIds") { children.forEach { add(it) } }
        }.toString()

    private suspend fun ApiClient.create(token: String, group: String, title: String, children: List<String> = emptyList()): JsonElement {
        val r = send("POST", "/api/homework", token, createJson(group, title, children))
        assertEquals(200, r.status.value, r.toString())
        return json(r)
    }

    private suspend fun ApiClient.putFile(ticket: JsonElement, bytes: ByteArray) {
        val r = upload(ticket.str("uploadUrl"), ticket.jsonObject.getValue("headers").jsonObject.mapValues { it.value.jsonPrimitive.content }, bytes)
        assertTrue(r.status.value in 200..299, r.toString())
    }

    @Test
    fun `sinifa verilen odev yalnizca hedef velilere bildirim olarak gider ve sayilir`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val papatya = groupId(elif, "Papatyalar")
        val active = json(get("/api/groups/$papatya/participants", elif)).arr.count { it.bool("active") }

        val hw = create(elif, papatya, "Yaprak topla ${System.nanoTime()}")
        assertTrue(hw.bool("wholeClass"))
        assertEquals(active, hw.int("targetCount"))
        assertEquals(0, hw.int("doneCount"))
        assertEquals("Papatyalar", hw.str("groupName"))

        // Hedef sınıfın velisi bildirim alır; başka sınıfın velisi almaz.
        fun JsonElement.isFor(id: String) = str("type") == "homework" && jsonObject.getValue("data").jsonObject["homeworkId"]?.jsonPrimitive?.content == id
        assertTrue(json(get("/api/notifications?category=DAILY", veli)).arr.any { it.isFor(hw.str("id")) })
        val (gelincikEmail, _) = otherGuardianEmail("Gelincikler")
        val gelincik = login(gelincikEmail)
        assertTrue(json(get("/api/notifications", gelincik)).arr.none { it.isFor(hw.str("id")) })
        assertTrue(json(get("/api/homework", gelincik)).arr.none { it.str("id") == hw.str("id") })
        assertEquals(404, get("/api/homework/${hw.str("id")}", gelincik).status.value)

        // Veli listede yalnızca kendi çocuğunu görür; sayılar onun çocuklarına göredir.
        val mine = json(get("/api/homework", veli)).arr.first { it.str("id") == hw.str("id") }
        assertEquals(1, mine.int("targetCount"))
        assertEquals(listOf(ownChild(veli, papatya).str("id")), mine.list("children").map { it.str("participantId") })

        // Geçmiş teslim günü olmaz; başlık zorunlu.
        assertEquals(400, send("POST", "/api/homework", elif, createJson(papatya, "Eski", due = "2020-01-01")).status.value)
        assertEquals(400, send("POST", "/api/homework", elif, createJson(papatya, "  ")).status.value)
    }

    @Test
    fun `secili cocuklara verilen odevi yalnizca onlarin velileri gorur`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val papatya = groupId(elif, "Papatyalar")
        val defne = ownChild(veli, papatya).str("id")
        val (otherEmail, otherChild) = otherGuardianEmail("Papatyalar")
        val other = login(otherEmail)

        val hw = create(elif, papatya, "Renk avı ${System.nanoTime()}", listOf(defne))
        assertFalse(hw.bool("wholeClass"))
        assertEquals(1, hw.int("targetCount"))
        assertEquals(listOf(defne), hw.list("children").map { it.str("participantId") })

        assertTrue(json(get("/api/homework", veli)).arr.any { it.str("id") == hw.str("id") })
        assertTrue(json(get("/api/homework", other)).arr.none { it.str("id") == hw.str("id") })
        assertEquals(404, get("/api/homework/${hw.str("id")}", other).status.value)
        assertTrue(json(get("/api/notifications", other)).arr.none { it.jsonObject.getValue("data").jsonObject["homeworkId"]?.jsonPrimitive?.content == hw.str("id") })
        // Seçilmeyen çocuk işaretlenemez (velisi için de ödev yok).
        assertEquals(404, send("PUT", "/api/homework/${hw.str("id")}/children/$otherChild/done", other, "{}").status.value)

        // Başka sınıftan çocuk seçilemez.
        val laleler = groupId(elif, "Laleler")
        val lalelerChild = ownChild(veli, laleler).str("id")
        assertEquals(400, send("POST", "/api/homework", elif, createJson(papatya, "Karışık", listOf(defne, lalelerChild))).status.value)
    }

    @Test
    fun `yetki - veli, paket personeli, servis kapsami ve baska kurum`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val papatya = groupId(elif, "Papatyalar")
        val defne = ownChild(veli, papatya).str("id")
        val hw = create(elif, papatya, "Yetki ${System.nanoTime()}")
        val id = hw.str("id")

        // Veli ödev vermez, silmez, ödeve fotoğraf eklemez.
        assertEquals(403, send("POST", "/api/homework", veli, createJson(papatya, "x")).status.value)
        assertEquals(403, send("DELETE", "/api/homework/$id", veli, "").status.value)
        assertEquals(403, send("POST", "/api/homework/$id/photos", veli, """{"contentType":"image/png","sizeBytes":10}""").status.value)
        // Personel veli adına işaretlemez.
        assertEquals(403, send("PUT", "/api/homework/$id/children/$defne/done", elif, "{}").status.value)

        // Muhasebe ve servis paketinde ödev modülü yok.
        val muhasebe = login("muhasebe@papatya.test")
        assertEquals(403, get("/api/homework", muhasebe).status.value)
        assertEquals(403, send("POST", "/api/homework", muhasebe, createJson(papatya, "x")).status.value)
        val servis = login("servis@papatya.test")
        assertEquals(403, get("/api/homework", servis).status.value)

        // Müdür servise modülü açarsa servis yalnızca rotasındaki çocuklarla çalışır.
        val servisId = json(get("/api/me", servis)).jsonObject.getValue("user").str("id")
        assertEquals(200, send("PUT", "/api/staff/$servisId/modules", admin, """{"modules":["HOMEWORK"]}""").status.value)
        try {
            val route = runBlocking {
                dbQuery {
                    RouteStops.join(RouteDrivers, JoinType.INNER, RouteStops.routeId, RouteDrivers.routeId)
                        .select(RouteStops.participantId).where { RouteDrivers.userId eq java.util.UUID.fromString(servisId) }
                        .map { it[RouteStops.participantId].toString() }.toSet()
                }
            }
            val papatyaChildren = json(get("/api/groups/$papatya/participants", elif)).arr.map { it.str("id") }
            val offRoute = papatyaChildren.first { it !in route }
            assertEquals(404, send("POST", "/api/homework", servis, createJson(papatya, "Servis", listOf(offRoute))).status.value)
            // Görünen sayılar da kapsamla sınırlı: rotasında olmayan çocuk sayılmaz.
            val seen = json(get("/api/homework/$id", servis))
            assertTrue(seen.list("children").all { it.str("participantId") in route })
            assertTrue(seen.int("targetCount") < hw.int("targetCount"))
            // Veren kişi değil, sınıf personeli değil: silemez.
            assertEquals(403, send("DELETE", "/api/homework/$id", servis, "").status.value)
        } finally {
            assertEquals(200, send("PUT", "/api/staff/$servisId/modules", admin, """{"modules":[]}""").status.value)
        }

        // Onaylanan modelde öğretmen bütün sınıfları görür (AccessRules.defaultTeacherScope): başka sınıfın öğretmeni de
        // bu sınıfa ödev verebilir. Kapsam "kendi sınıfı" olursa Access.requireStaffGroup bunu 403'e çevirir.
        val burak = login("burak@papatya.test")
        assertEquals(200, get("/api/homework/$id", burak).status.value)

        // Başka kurum: modül açık olsa da Papatya'nın ödevini ve sınıfını görmez.
        val lale = runBlocking {
            dbQuery {
                val org = Organizations.selectAll().where { Organizations.name eq "Lale Anaokulu" }.single()[Organizations.id]
                OrganizationFeatures.insertIgnore { it[orgId] = org; it[feature] = "HOMEWORK" }
                OrganizationFeatureOverrides.insertIgnore { it[orgId] = org; it[feature] = "HOMEWORK"; it[enabled] = true }
                org
            }
        }
        try {
            val laleAdmin = login("mudur@lale.test")
            assertEquals(200, get("/api/homework", laleAdmin).status.value)
            assertTrue(json(get("/api/homework", laleAdmin)).arr.none { it.str("id") == id })
            assertEquals(404, get("/api/homework/$id", laleAdmin).status.value)
            assertEquals(404, send("DELETE", "/api/homework/$id", laleAdmin, "").status.value)
            assertEquals(404, send("POST", "/api/homework", laleAdmin, createJson(papatya, "Sızma")).status.value)
            assertEquals(404, send("POST", "/api/homework/$id/photos", laleAdmin, """{"contentType":"image/png","sizeBytes":10}""").status.value)
        } finally {
            runBlocking {
                dbQuery {
                    OrganizationFeatureOverrides.deleteWhere { (orgId eq lale) and (feature eq "HOMEWORK") }
                    OrganizationFeatures.deleteWhere { (orgId eq lale) and (feature eq "HOMEWORK") }
                }
            }
        }
    }

    @Test
    fun `veli yaptik isaretler ve geri alir, tekrar cagri ayni sonucu verir, sayac ve listeler dogru`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val tolga = login("tolga.celik@ornek.test")
        val papatya = groupId(elif, "Papatyalar")
        val defne = ownChild(veli, papatya).str("id")
        val (otherEmail, otherChild) = otherGuardianEmail("Papatyalar")
        val other = login(otherEmail)
        val hw = create(elif, papatya, "Sayma ${System.nanoTime()}")
        val id = hw.str("id")
        val total = hw.int("targetCount")

        val first = json(send("PUT", "/api/homework/$id/children/$defne/done", veli, "{}"))
        val mark = first.list("children").single()
        assertTrue(mark.bool("done"))
        assertEquals("Ayşe Çelik", mark.str("doneByName"))
        // Tekrar: aynı işaret, ilk zaman korunur.
        val again = json(send("PUT", "/api/homework/$id/children/$defne/done", veli, "{}")).list("children").single()
        assertEquals(mark.str("doneAt"), again.str("doneAt"))
        // Velinin işaretleyemediği çocuklar: başka velinin çocuğu.
        assertEquals(404, send("PUT", "/api/homework/$id/children/$otherChild/done", veli, "{}").status.value)
        assertEquals(200, send("PUT", "/api/homework/$id/children/$otherChild/done", other, "{}").status.value)

        // Öğretmen: 2/N yaptı; yaptı ve henüz yapmadı listeleri.
        val listed = json(get("/api/homework?groupId=$papatya", elif)).arr.first { it.str("id") == id }
        assertEquals(2, listed.int("doneCount"))
        assertEquals(total, listed.int("targetCount"))
        assertTrue(listed.list("children").isEmpty(), "Liste ayrıntı taşımaz")
        val detail = json(get("/api/homework/$id", elif))
        val (done, notDone) = detail.list("children").partition { it.bool("done") }
        assertEquals(setOf(defne, otherChild), done.map { it.str("participantId") }.toSet())
        assertEquals(total - 2, notDone.size)
        assertTrue(done.all { it.str("groupName") == "Papatyalar" && it.optStr("doneAt") != null })
        assertTrue(notDone.all { it.optStr("doneAt") == null })

        // Diğer veli (aynı çocuğun babası) işareti görür ve geri alabilir; geri alma da tekrar çağrılabilir.
        assertTrue(json(get("/api/homework/$id", tolga)).list("children").single().bool("done"))
        val undone = json(send("DELETE", "/api/homework/$id/children/$defne/done", tolga, ""))
        assertFalse(undone.list("children").single().bool("done"))
        assertEquals(200, send("DELETE", "/api/homework/$id/children/$defne/done", veli, "").status.value)
        assertEquals(1, json(get("/api/homework/$id", elif)).int("doneCount"))
    }

    @Test
    fun `odev fotograflari ve velinin fotografi yalnizca odevi gorebilene acilir`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val papatya = groupId(elif, "Papatyalar")
        val defne = ownChild(veli, papatya).str("id")
        val (otherEmail, _) = otherGuardianEmail("Gelincikler")
        val other = login(otherEmail)
        val hw = create(elif, papatya, "Fotoğraflı ${System.nanoTime()}", listOf(defne))
        val id = hw.str("id")

        // Öğretmenin fotoğrafı: bilet → yükle → tamamla. Bildirilen boyut tutmazsa reddedilir.
        val bytes = ByteArray(64) { it.toByte() }
        val bad = json(send("POST", "/api/homework/$id/photos", elif, """{"contentType":"image/png","sizeBytes":10}"""))
        putFile(bad, bytes)
        assertEquals("upload_size_mismatch", json(send("POST", "/api/homework/$id/photos/${bad.str("photoId")}/complete", elif, "{}")).str("code"))
        assertEquals(400, send("POST", "/api/homework/$id/photos", elif, """{"contentType":"application/pdf","sizeBytes":10}""").status.value)
        val ticket = json(send("POST", "/api/homework/$id/photos", elif, """{"contentType":"image/png","sizeBytes":64}"""))
        assertEquals(400, send("POST", "/api/homework/$id/photos/${ticket.str("photoId")}/complete", elif, "{}").status.value, "Yüklenmeden tamamlanmaz")
        putFile(ticket, bytes)
        val withPhoto = json(send("POST", "/api/homework/$id/photos/${ticket.str("photoId")}/complete", elif, "{}"))
        val photoUrl = withPhoto.list("photos").single().str("url")
        assertContentEquals(bytes, download(photoUrl))
        assertEquals(1, json(get("/api/homework/$id", veli)).list("photos").size)
        // Ödevi göremeyen veli fotoğrafın adresini de alamaz.
        assertEquals(404, get("/api/homework/$id", other).status.value)

        // Velinin fotoğrafı: önce "Yaptık" işaretlenmeli; yalnızca kendi çocuğu için.
        val proofReq = """{"contentType":"image/jpeg","sizeBytes":32}"""
        assertEquals("homework_not_done", json(send("POST", "/api/homework/$id/children/$defne/photo", veli, proofReq)).str("code"))
        assertEquals(403, send("POST", "/api/homework/$id/children/$defne/photo", elif, proofReq).status.value)
        assertEquals(404, send("POST", "/api/homework/$id/children/$defne/photo", other, proofReq).status.value)
        assertEquals(200, send("PUT", "/api/homework/$id/children/$defne/done", veli, "{}").status.value)
        val proof = ByteArray(32) { 7 }
        val proofTicket = json(send("POST", "/api/homework/$id/children/$defne/photo", veli, proofReq))
        putFile(proofTicket, proof)
        val proved = json(send("POST", "/api/homework/$id/children/$defne/photo/complete", veli, "{}"))
        val proofUrl = proved.list("children").single().str("proofPhotoUrl")
        assertContentEquals(proof, download(proofUrl))
        // Öğretmen velinin fotoğrafını yaptı listesinde görür.
        val staffView = json(get("/api/homework/$id", elif)).list("children").single { it.str("participantId") == defne }
        assertNotNull(staffView.optStr("proofPhotoUrl"))

        // Yeni fotoğraf eskisinin yerine geçer (eskisi silinir); geri alınca fotoğraf da silinir.
        val second = json(send("POST", "/api/homework/$id/children/$defne/photo", veli, proofReq))
        putFile(second, proof)
        val replaced = json(send("POST", "/api/homework/$id/children/$defne/photo/complete", veli, "{}")).list("children").single().str("proofPhotoUrl")
        assertEquals(404, getRaw(proofUrl))
        assertEquals(200, send("DELETE", "/api/homework/$id/children/$defne/done", veli, "").status.value)
        assertEquals(404, getRaw(replaced))

        // Ödev silinince fotoğrafı da silinir; silinen ödev bulunmaz.
        assertEquals(200, send("DELETE", "/api/homework/$id", elif, "").status.value)
        assertEquals(404, getRaw(photoUrl))
        assertEquals(404, get("/api/homework/$id", veli).status.value)
    }

    @Test
    fun `demo odevleri yerelde bir kez eklenir, canlida eklenmez`() = TestServer.run {
        val s = TestServer.services
        fun copy(env: AppEnv, seed: Boolean) = Services(s.config.copy(env = env, seedDemoData = seed), s.clock, s.storage, s.notifier, s.jwt)
        val titles = listOf("Sonbahar yaprakları", "Renk avı", "Ailecek masal okuyun", "Rakam kartları")
        runBlocking {
            // Ödev modülünden önce kurulmuş demo veritabanı gibi: demo ödevleri yok.
            dbQuery { Homework.deleteWhere { Homework.title inList titles } }
            assertEquals(0, copy(AppEnv.PRODUCTION, seed = true).let { DemoHomework(it).topUp() }, "Canlıda çalışmaz")
            assertEquals(0, copy(AppEnv.LOCAL, seed = false).let { DemoHomework(it).topUp() }, "Demo verisi kapalıyken çalışmaz")
            assertEquals(titles.size, DemoHomework(s).topUp())
            assertEquals(0, DemoHomework(s).topUp(), "Tekrar çalıştırılabilir")
        }
        val elif = login("elif@papatya.test")
        val seeded = json(get("/api/homework", elif)).arr.filter { it.str("title") in titles }
        assertEquals(2, seeded.count { it.str("groupName") == "Papatyalar" })
        // Bir kısmı yapıldı: ne hiç ne hepsi.
        val leaves = seeded.first { it.str("title") == "Sonbahar yaprakları" }
        assertTrue(leaves.int("doneCount") in 1 until leaves.int("targetCount"), leaves.toString())
        assertEquals(1, leaves.list("photos").size)
        val names = runBlocking { dbQuery { Homework.selectAll().where { (Homework.title inList titles) }.count() } }
        assertEquals(titles.size.toLong(), names)
        assertTrue(DemoData.groups.isNotEmpty())
    }
}
