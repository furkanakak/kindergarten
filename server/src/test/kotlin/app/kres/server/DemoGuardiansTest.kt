package app.kres.server

import app.kres.server.config.AppEnv
import app.kres.server.core.Services
import app.kres.server.db.*
import app.kres.server.seed.DemoGuardians
import app.kres.shared.model.Role
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import java.util.UUID
import kotlin.test.*

/**
 * Demo velileri: iki demo kurumunda her çocuğun velisi var, eski demo veritabanları için tamamlama adımı tekrar
 * çalışınca çoğaltmaz, yerel/demo modu dışında ve demo olmayan kurumda hiçbir şey yapmaz; personelin Veliler
 * sayfası (GET /api/guardians) bu velileri döner.
 */
class DemoGuardiansTest {
    private val s = TestServer.services

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private val JsonElement.arr get() = jsonArray

    private fun orgId(slug: String): UUID = runBlocking {
        dbQuery { Organizations.select(Organizations.id).where { Organizations.slug eq slug }.single()[Organizations.id] }
    }

    /** Demo verisiyle kurulan çocuklar (kurumla aynı anda kaydedilen; testlerin eklediği çocuklar hariç), silinmemiş. */
    private fun seededChildren(orgId: UUID): List<ResultRow> = runBlocking {
        dbQuery {
            val created = Organizations.select(Organizations.createdAt).where { Organizations.id eq orgId }.single()[Organizations.createdAt]
            Participants.selectAll().where {
                (Participants.orgId eq orgId) and (Participants.createdAt eq created) and Participants.deletedAt.isNull()
            }.toList()
        }
    }

    private fun guardianCount(participantId: UUID): Int = runBlocking {
        dbQuery { Guardianships.selectAll().where { Guardianships.participantId eq participantId }.count().toInt() }
    }

    @Test
    fun `iki demo kurumunda her cocugun gerekli alanlari dolu velisi var`() = runBlocking {
        val counts = mutableListOf<String>()
        listOf("papatya", "lale").forEach { slug ->
            val org = orgId(slug)
            val children = seededChildren(org)
            assertTrue(children.isNotEmpty(), "$slug: demo çocukları var")
            val ids = children.map { it[Participants.id] }
            dbQuery {
                val links = Guardianships.join(Users, JoinType.INNER, Guardianships.userId, Users.id)
                    .selectAll().where { Guardianships.participantId inList ids }.toList()
                // Başka bir test veliyi çocuktan ayırmış olabilir: ayrılan bağlantı da "velisi var" sayılır.
                val ended = EndedGuardianships.select(EndedGuardianships.participantId)
                    .where { EndedGuardianships.participantId inList ids }.map { it[EndedGuardianships.participantId] }.toSet()
                children.forEach { c ->
                    val id = c[Participants.id]
                    val own = links.filter { it[Guardianships.participantId] == id }
                    assertTrue(own.isNotEmpty() || id in ended, "$slug: ${c[Participants.firstName]} ${c[Participants.lastName]} velisiz")
                    assertTrue(own.size <= 2, "$slug: bir çocuğun en çok iki velisi var")
                }
                links.forEach { l ->
                    assertEquals(Role.GUARDIAN.name, l[Users.role])
                    assertEquals(org, l[Users.orgId], "Veli üyeliği çocuğun kurumunda")
                    assertTrue(l[Users.displayName].isNotBlank())
                    assertTrue(l[Guardianships.relation].isNotBlank(), "Yakınlık dolu")
                    assertFalse(l[Users.email].isNullOrBlank(), "E-posta dolu")
                    assertTrue(l[Users.email]!!.endsWith(".test"), "Demo e-postası ayrılmış .test alan adında")
                    if (l[Users.email] != "veli@papatya.test") assertFalse(l[Users.phone].isNullOrBlank(), "Telefon dolu")
                }
                val relations = links.groupingBy { it[Guardianships.relation] }.eachCount()
                counts += "$slug: ${children.size} çocuk, ${links.map { it[Users.id] }.toSet().size} veli, yakınlık $relations"
            }
        }
        // Papatya'da anne/baba dışında yakın veliler de var (büyükanne, dede, teyze...).
        val papatya = seededChildren(orgId("papatya")).map { it[Participants.id] }
        val relatives = dbQuery {
            Guardianships.selectAll().where { Guardianships.participantId inList papatya }
                .count { it[Guardianships.relation] !in setOf("Anne", "Baba") }
        }
        assertTrue(relatives > 0, "Bazı çocukların velisi bir yakını")
        println("Demo velileri: " + counts.joinToString(" | "))
    }

    @Test
    fun `tamamlama yalnizca yerel demo modunda, yalnizca demo kurumunda ve bir kez ekler`() = runBlocking {
        val papatya = orgId("papatya")
        val now = s.clock.now()
        val orphan = UUID.randomUUID()
        val otherOrg = UUID.randomUUID()
        val otherChild = UUID.randomUUID()
        dbQuery {
            val group = Groups.select(Groups.id).where { Groups.orgId eq papatya }.first()[Groups.id]
            Participants.insert {
                it[id] = orphan; it[orgId] = papatya; it[groupId] = group; it[firstName] = "Velisiz"; it[lastName] = "Deneme"
                it[active] = true; it[createdAt] = now
            }
            // Demo olmayan kurum: kısa adı ve müdürü demo değil.
            Organizations.insert {
                it[id] = otherOrg; it[name] = "Başka Kreş"; it[kind] = "kindergarten"; it[timezone] = "Europe/Istanbul"
                it[slug] = "baska-kres-${otherOrg.toString().take(8)}"; it[createdAt] = now
                it[status] = "ACTIVE"; it[teacherHealthOwnClass] = false
                it[billingStartsOn] = kotlinx.datetime.LocalDate(2026, 1, 1)
            }
            val otherGroup = UUID.randomUUID()
            Groups.insert { it[id] = otherGroup; it[orgId] = otherOrg; it[name] = "Sınıf"; it[createdAt] = now }
            Participants.insert {
                it[id] = otherChild; it[orgId] = otherOrg; it[groupId] = otherGroup; it[firstName] = "Başka"; it[lastName] = "Çocuk"
                it[active] = true; it[createdAt] = now
            }
        }
        val addedAccounts = mutableListOf<UUID>()
        try {
            // Canlı ayarla ve demo verisi kapalıyken hiçbir şey eklenmez.
            val production = s.withConfig { it.copy(env = AppEnv.PRODUCTION) }
            assertFalse(DemoGuardians.allowed(production.config))
            assertEquals(0, DemoGuardians.topUp(production))
            val seedOff = s.withConfig { it.copy(seedDemoData = false) }
            assertFalse(DemoGuardians.allowed(seedOff.config))
            assertEquals(0, DemoGuardians.topUp(seedOff))
            assertEquals(0, guardianCount(orphan))

            // Yerel demo modunda velisiz çocuk 1–2 veli alır; demo olmayan kurumun çocuğuna dokunulmaz.
            assertTrue(DemoGuardians.allowed(s.config))
            val added = DemoGuardians.topUp(s)
            val count = guardianCount(orphan)
            assertTrue(count in 1..2, "Velisiz çocuğa 1–2 veli eklendi ($count)")
            // Başka testlerin velisiz eklediği çocuklar da tamamlanmış olabilir.
            assertTrue(added >= count)
            assertEquals(0, guardianCount(otherChild), "Demo olmayan kuruma dokunulmaz")
            dbQuery {
                val guardians = Guardianships.join(Users, JoinType.INNER, Guardianships.userId, Users.id)
                    .join(Accounts, JoinType.INNER, Users.accountId, Accounts.id)
                    .selectAll().where { Guardianships.participantId eq orphan }.toList()
                addedAccounts += guardians.map { it[Accounts.id] }
                guardians.forEach { g ->
                    assertEquals(Role.GUARDIAN.name, g[Users.role]); assertEquals(papatya, g[Users.orgId])
                    assertTrue(g[Users.displayName].isNotBlank()); assertTrue(g[Guardianships.relation].isNotBlank())
                    assertTrue(g[Users.phone]!!.startsWith("0500 "), "Hayali numara")
                    assertTrue(g[Users.email]!!.endsWith("@ornek.test"))
                    assertNotNull(g[Accounts.passwordHash], "Uygulama hesabı var")
                }
                val contacts = EmergencyContacts.selectAll().where { EmergencyContacts.participantId eq orphan }.toList()
                assertEquals(count, contacts.size, "Veliler acil durum kişisi; ilki birincil")
                assertEquals(0, contacts.minOf { it[EmergencyContacts.position] })
            }

            // İkinci çalıştırma bir şey eklemez.
            assertEquals(0, DemoGuardians.topUp(s))
            assertEquals(count, guardianCount(orphan))

            // Eklenen veli personelin Veliler sayfasında görünür.
            TestServer.run {
                val admin = login("mudur@papatya.test")
                val list = json(get("/api/guardians", admin)).arr
                val shown = list.filter { g -> g.jsonObject.getValue("children").arr.any { it.str("participantId") == orphan.toString() } }
                assertEquals(count, shown.size)
            }
        } finally {
            dbQuery {
                Participants.deleteWhere { Participants.id inList listOf(orphan, otherChild) }
                if (addedAccounts.isNotEmpty()) Accounts.deleteWhere { Accounts.id inList addedAccounts }
                Organizations.deleteWhere { Organizations.id eq otherOrg }
            }
        }
    }

    @Test
    fun `veliler sayfasi mudure tum, ogretmene kapsamindaki demo velilerini doner`() = TestServer.run {
        val papatya = orgId("papatya")
        val seeded = seededChildren(papatya)
        val expected = dbQuery {
            Guardianships.selectAll().where { Guardianships.participantId inList seeded.map { it[Participants.id] } }
                .groupBy({ it[Guardianships.participantId] }, { it[Guardianships.userId].toString() })
        }

        val admin = json(get("/api/guardians", login("mudur@papatya.test"))).arr
        val adminIds = admin.map { it.str("userId") }.toSet()
        assertTrue(expected.values.flatten().all { it in adminIds }, "Müdür bütün demo velilerini görür")
        admin.forEach { g ->
            assertTrue(g.str("displayName").isNotBlank())
            assertFalse(g.jsonObject["phone"].let { it == null || it is JsonNull }, "Personel telefonu görür")
            assertTrue(g.jsonObject.getValue("children").arr.isNotEmpty())
        }

        // Öğretmen: kapsamındaki (sınıflarındaki) çocukların velileri; kapsam dışı çocuk görünmez.
        val elif = login("elif@papatya.test")
        val visible = json(get("/api/groups", elif)).arr
            .flatMap { g -> json(get("/api/groups/${g.str("id")}/participants", elif)).arr }.map { it.str("id") }.toSet()
        val teacher = json(get("/api/guardians", elif)).arr
        assertTrue(teacher.isNotEmpty())
        teacher.forEach { g -> g.jsonObject.getValue("children").arr.forEach { c ->
            // Arşivlenen çocuk listede "ayrıldı" olarak durur; sınıf listesinde görünmez.
            if (c.jsonObject.getValue("active").jsonPrimitive.boolean) assertTrue(c.str("participantId") in visible, "Öğretmen kapsamı dışında: ${c.str("firstName")} ${c.str("lastName")} (${c.str("groupName")}, ${c.jsonObject["active"]})")
        } }
        val teacherIds = teacher.map { it.str("userId") }.toSet()
        expected.filterKeys { it.toString() in visible }.values.flatten().forEach { assertTrue(it in teacherIds, "Öğretmen sınıfının velisini görür") }
        // Öntanımlı kapsam "bütün sınıflar" (AccessRules.defaultTeacherScope): öğretmen müdürden fazlasını görmez.
        assertTrue(teacher.size <= admin.size)

        // Lale Anaokulu müdürü kendi kurumunun velisini görür.
        val lale = json(get("/api/guardians", login("mudur@lale.test"))).arr
        assertTrue(lale.any { it.str("displayName") == "Ayşe Çelik" })
    }

    /** Aynı bağımlılıklarla farklı ayar (canlı / demo kapalı) denemek için. */
    private fun Services.withConfig(change: (app.kres.server.config.AppConfig) -> app.kres.server.config.AppConfig) =
        Services(config = change(config), clock = clock, storage = storage, notifier = notifier, jwt = jwt)
}
