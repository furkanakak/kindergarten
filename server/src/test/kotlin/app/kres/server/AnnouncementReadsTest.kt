package app.kres.server

import app.kres.server.config.AppEnv
import app.kres.server.db.*
import app.kres.server.seed.DemoAnnouncementReads
import app.kres.server.seed.DemoData
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Clock
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.util.UUID
import kotlin.test.*

/**
 * Duyuru okundu bilgisi: velinin "gördü" kaydı (tek, ilk an), kitle kuralı, personel raporu ve listedeki sayılar,
 * kurum ayrımı ve yerel demo tamamlaması.
 */
class AnnouncementReadsTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.int(key: String) = jsonObject.getValue(key).jsonPrimitive.int
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private val JsonElement.arr get() = jsonArray

    private suspend fun ApiClient.announce(token: String, title: String, groupId: String?): String {
        val body = buildJsonObject { put("title", title); put("body", "Metin"); groupId?.let { put("groupId", it) } }.toString()
        val r = send("POST", "/api/announcements", token, body)
        assertEquals(200, r.status.value, r.toString())
        return json(r).str("id")
    }

    private suspend fun ApiClient.seen(token: String, id: String) = send("POST", "/api/announcements/$id/seen", token, "{}").status.value

    private suspend fun ApiClient.acceptConsents(t: String) =
        json(get("/api/legal/documents", t)).arr.forEach { send("POST", "/api/legal/decisions", t, """{"documentId":"${it.str("id")}","accepted":true}""") }

    /** Yeni veli hesabı: [participantId] için davet açılır, kodla hesap kurulur; token döner. */
    private suspend fun ApiClient.newGuardian(admin: String, participantId: String, name: String): String {
        val code = invite(admin, participantId, "Anne")
        val email = "okur.${System.nanoTime()}@ornek.test"
        val r = send("POST", "/api/auth/invites/redeem", "", """{"code":"$code","phoneCode":"${phoneCode(code)}","displayName":"$name","email":"$email","password":"GizliSifre1"}""")
        assertEquals(200, r.status.value, r.toString())
        val token = loginWith(email, "GizliSifre1")
        acceptConsents(token)
        return token
    }

    private fun papatyaOrg(): UUID = runBlocking { dbQuery { Organizations.selectAll().where { Organizations.slug eq DemoData.ORG_SLUG }.single()[Organizations.id] } }

    /**
     * Testin kendi kurumu: sayılar demo verisinden etkilenmesin ve demo kurumlara sınıf, çocuk ya da veli eklenmesin
     * (bütün testler aynı veritabanını paylaşır; ör. servisin bütün sınıfları gezdiği test). Yönetici token'ı döner.
     */
    private suspend fun ApiClient.newOrganization(): Pair<UUID, String> {
        val tag = System.nanoTime()
        val email = "okundu.$tag@kurum.test"
        val created = json(send("POST", "/api/platform/organizations", platformLogin("platform@kres.test"),
            """{"name":"Okundu Kreşi $tag","adminName":"Okundu Müdür","adminEmail":"$email","trialDays":14}""")).jsonObject
        val token = created.getValue("adminPasswordLink").str("link").substringAfterLast("/sifre/")
        assertEquals(200, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$token","password":"GizliSifre1"}""").status.value)
        val admin = loginWith(email, "GizliSifre1")
        acceptConsents(admin)
        return UUID.fromString(created.getValue("organization").str("id")) to admin
    }

    private fun newGroup(orgId: UUID, name: String): String = runBlocking {
        dbQuery {
            val id = UUID.randomUUID()
            Groups.insert { it[Groups.id] = id; it[Groups.orgId] = orgId; it[Groups.name] = name; it[createdAt] = Clock.System.now() }
            id.toString()
        }
    }

    private suspend fun ApiClient.child(admin: String, groupId: String, first: String): String =
        json(send("POST", "/api/participants", admin, """{"groupId":"$groupId","firstName":"$first","lastName":"Okur"}""")).str("id")

    @Test
    fun `sinif duyurusu - gordu kaydi tek ve ilk an, sayilar ve listeler dogru`() = TestServer.run {
        val (org, admin) = newOrganization()
        val group = newGroup(org, "Okuma")
        val a = child(admin, group, "Ada")
        val b = child(admin, group, "Bora")
        val c = child(admin, group, "Can")
        val anne = newGuardian(admin, a, "Ayla Okur")
        val baba = newGuardian(admin, b, "Berk Okur")
        newGuardian(admin, c, "Cem Okur")
        // Ayla'nın ikinci çocuğu da aynı sınıfta: kitlede bir kez sayılır.
        val code = invite(admin, b, "Anne")
        assertEquals(200, send("POST", "/api/auth/invites/accept", anne, """{"code":"$code","phoneCode":"${phoneCode(code)}"}""").status.value)

        val id = announce(admin, "Okuma testi", group)
        val listed = json(get("/api/announcements", admin)).arr.single { it.str("id") == id }
        assertEquals(0, listed.int("seenCount"))
        assertEquals(3, listed.int("audienceCount"))

        // Veli listede "gördüm mü" bilgisini alır; ilk görme anı saklanır, tekrarı değiştirmez.
        assertEquals("false", json(get("/api/announcements", anne)).arr.single { it.str("id") == id }.str("seenByMe"))
        assertEquals(200, seen(anne, id))
        val first = json(get("/api/announcements/$id/reads", admin)).jsonObject.getValue("seen").arr.single().str("seenAt")
        assertEquals(200, seen(anne, id))
        assertEquals(200, seen(baba, id))
        assertEquals("true", json(get("/api/announcements", anne)).arr.single { it.str("id") == id }.str("seenByMe"))
        assertNull(json(get("/api/announcements", admin)).arr.single { it.str("id") == id }.optStr("seenByMe"))

        val report = json(get("/api/announcements/$id/reads", admin))
        assertEquals(3, report.int("audienceCount"))
        assertEquals(2, report.int("seenCount"))
        val seenList = report.jsonObject.getValue("seen").arr
        assertEquals(listOf("Ayla Okur", "Berk Okur"), seenList.map { it.str("guardianName") })
        assertEquals(first, seenList.first().str("seenAt"), "İlk görme anı tekrarla değişmez")
        assertEquals(listOf("Ada Okur", "Bora Okur"), seenList.first().jsonObject.getValue("childNames").arr.map { it.jsonPrimitive.content })
        assertTrue(seenList.first().jsonObject.getValue("groupNames").arr.single().jsonPrimitive.content.startsWith("Okuma"))
        val notSeen = report.jsonObject.getValue("notSeen").arr.single()
        assertEquals("Cem Okur", notSeen.str("guardianName"))
        assertNull(notSeen.optStr("seenAt"))
        assertEquals(2L, runBlocking { dbQuery { AnnouncementReads.selectAll().where { AnnouncementReads.announcementId eq UUID.fromString(id) }.count() } })

        val after = json(get("/api/announcements", admin)).arr.single { it.str("id") == id }
        assertEquals(2, after.int("seenCount"))
        assertEquals(3, after.int("audienceCount"))

        // Çocuğu arşivlenen veli kitleden çıkar; eski kaydı sayılmaz.
        runBlocking { dbQuery { Participants.update({ Participants.id eq UUID.fromString(b) }) { it[active] = false } } }
        val archived = json(get("/api/announcements/$id/reads", admin))
        assertEquals(2, archived.int("audienceCount"))
        assertEquals(1, archived.int("seenCount"))
        assertEquals(listOf("Ada Okur"), archived.jsonObject.getValue("seen").arr.single().jsonObject.getValue("childNames").arr.map { it.jsonPrimitive.content })
    }

    @Test
    fun `kurum geneli duyuru - kitle butun aktif cocuklarin velileri, iki cocuklu veli bir kez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val veli = login("veli@papatya.test")
        val id = announce(admin, "Kurum geneli okuma testi", null)
        val before = json(get("/api/announcements/$id/reads", admin))
        val all = before.jsonObject.getValue("notSeen").arr
        assertEquals(before.int("audienceCount"), all.size)
        assertEquals(0, before.int("seenCount"))
        assertEquals(all.size, all.map { it.str("guardianId") }.toSet().size, "Her veli bir kez")
        val expected = runBlocking {
            dbQuery {
                Guardianships.join(Participants, org.jetbrains.exposed.sql.JoinType.INNER, Guardianships.participantId, Participants.id)
                    .join(Users, org.jetbrains.exposed.sql.JoinType.INNER, Guardianships.userId, Users.id)
                    .selectAll().where { (Participants.orgId eq papatyaOrg()) and (Participants.active eq true) and Participants.deletedAt.isNull() and (Users.active eq true) }
                    .map { it[Guardianships.userId] }.toSet().size
            }
        }
        assertEquals(expected, all.size)

        assertEquals(200, seen(veli, id))
        val after = json(get("/api/announcements/$id/reads", admin))
        assertEquals(1, after.int("seenCount"))
        val ayse = after.jsonObject.getValue("seen").arr.single()
        assertEquals(2, ayse.jsonObject.getValue("childNames").arr.size, "Papatya'daki iki çocuğu tek satırda")
        assertEquals(2, ayse.jsonObject.getValue("groupNames").arr.size)
        assertEquals(1, json(get("/api/announcements", admin)).arr.single { it.str("id") == id }.int("seenCount"))
        // Öğretmen de kurum geneli duyurunun raporunu görür.
        assertEquals(200, get("/api/announcements/$id/reads", login("elif@papatya.test")).status.value)
    }

    @Test
    fun `kitle disindaki veli, baska kurum ve veli raporu reddedilir`() = TestServer.run {
        val (org, admin) = newOrganization()
        val veli = login("veli@papatya.test")
        val own = newGroup(org, "Kendi sınıfı")
        val other = newGroup(org, "Başka sınıf")
        val neighbour = newGuardian(admin, child(admin, own, "Ege"), "Ege Veli")
        val stranger = child(admin, other, "Deniz")
        val id = announce(admin, "Başka sınıf duyurusu", other)

        // Aynı kurumdaki veli, çocuğu bu sınıfta değil: 403, kayıt yazılmaz.
        assertEquals(403, seen(neighbour, id))
        assertEquals(0, json(get("/api/announcements/$id/reads", admin)).int("seenCount"))
        // Veli raporu okuyamaz.
        assertEquals(403, get("/api/announcements/$id/reads", neighbour).status.value)
        // Kitledeki veli de raporu okuyamaz.
        val inAudience = newGuardian(admin, stranger, "Deniz Veli")
        assertEquals(200, seen(inAudience, id))
        assertEquals(403, get("/api/announcements/$id/reads", inAudience).status.value)
        // Personel "gördü" gönderemez.
        assertEquals(403, seen(admin, id))
        assertEquals(1, json(get("/api/announcements/$id/reads", admin)).int("seenCount"))

        // Başka kurum (demo Papatya): duyuru yokmuş gibi (404).
        assertEquals(404, get("/api/announcements/$id/reads", login("mudur@papatya.test")).status.value)
        assertEquals(404, seen(veli, id))
        assertEquals(404, seen(veli, UUID.randomUUID().toString()))
    }

    @Test
    fun `demo tamamlamasi yalnizca yerel demoda calisir ve tekrarlanmaz`() = TestServer.run {
        val now = { Clock.System.now() }
        val demoIds = runBlocking {
            dbQuery { Announcements.selectAll().where { Announcements.title inList DemoData.announcements.map { it.title } }.map { it[Announcements.id] } }
        }
        assertTrue(demoIds.isNotEmpty())
        // Test sunucusu yerel demo kurar: demo duyurularının hepsinde "gördü" kaydı var ve kitlenin %60–80'i.
        val admin = login("mudur@papatya.test")
        json(get("/api/announcements", admin)).arr.filter { UUID.fromString(it.str("id")) in demoIds }.forEach {
            val ratio = it.int("seenCount").toDouble() / it.int("audienceCount")
            assertTrue(ratio in 0.5..0.85, "Demo okuma oranı: $ratio")
        }
        assertEquals(0, DemoAnnouncementReads(AppEnv.LOCAL, true, now).topUp(), "Kaydı olan duyuruya dokunulmaz")

        // Kayıtları silinmiş bir demo duyurusu: canlı ayarında ve demo kapalıyken eklenmez, yerel demoda bir kez eklenir.
        val target = demoIds.first()
        fun reads() = runBlocking { dbQuery { AnnouncementReads.selectAll().where { AnnouncementReads.announcementId eq target }.count() } }
        runBlocking { dbQuery { AnnouncementReads.deleteWhere { announcementId eq target } } }
        assertEquals(0, DemoAnnouncementReads(AppEnv.PRODUCTION, true, now).topUp())
        assertEquals(0, DemoAnnouncementReads(AppEnv.PRODUCTION, false, now).topUp())
        assertEquals(0, DemoAnnouncementReads(AppEnv.LOCAL, false, now).topUp())
        assertEquals(0L, reads())
        val added = DemoAnnouncementReads(AppEnv.LOCAL, true, now).topUp()
        assertTrue(added > 0)
        assertEquals(added.toLong(), reads())
        assertEquals(0, DemoAnnouncementReads(AppEnv.LOCAL, true, now).topUp())
        assertEquals(added.toLong(), reads())
        // Görme anları yayından sonra ve gelecekte değil.
        runBlocking {
            dbQuery {
                val published = Announcements.selectAll().where { Announcements.id eq target }.single()[Announcements.createdAt]
                AnnouncementReads.selectAll().where { AnnouncementReads.announcementId eq target }.forEach {
                    assertTrue(it[AnnouncementReads.seenAt] > published && it[AnnouncementReads.seenAt] <= Clock.System.now())
                }
            }
        }
    }
}
