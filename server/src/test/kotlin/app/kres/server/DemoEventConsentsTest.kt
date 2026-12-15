package app.kres.server

import app.kres.server.config.AppEnv
import app.kres.server.core.Services
import app.kres.server.db.*
import app.kres.server.seed.DemoEventConsents
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.selectAll
import kotlin.test.*

/** Demo izinli etkinlik: yalnızca yerel demo modunda, kararları karışık, ileride; ikinci kez bir şey eklemez. */
class DemoEventConsentsTest {
    // Veritabanı TestServer açılınca bağlanır: dbQuery'den önce başlatılmalı.
    private val s = TestServer.services

    private fun Services.withConfig(change: (app.kres.server.config.AppConfig) -> app.kres.server.config.AppConfig) =
        Services(config = change(config), clock = clock, storage = storage, notifier = notifier, jwt = jwt)

    @Test
    fun `demo izinli etkinlik karisik kararli, canlida atlanir, tekrar eklenmez`() = kotlinx.coroutines.runBlocking {
        val papatya = dbQuery { Organizations.select(Organizations.id).where { Organizations.slug eq "papatya" }.single()[Organizations.id] }
        suspend fun events() = dbQuery {
            Events.selectAll().where { (Events.orgId eq papatya) and (Events.title eq DemoEventConsents.TITLE) }.map { it[Events.id] }
        }
        // Eski demo veritabanı gibi: etkinlik yok.
        dbQuery { Events.deleteWhere { (Events.orgId eq papatya) and (Events.title eq DemoEventConsents.TITLE) } }
        assertEquals(0, DemoEventConsents.topUp(s.withConfig { it.copy(env = AppEnv.PRODUCTION) }), "Canlıda çalışmaz")
        assertEquals(0, DemoEventConsents.topUp(s.withConfig { it.copy(seedDemoData = false) }), "Demo verisi kapalıyken çalışmaz")
        assertEquals(1, DemoEventConsents.topUp(s))
        assertEquals(0, DemoEventConsents.topUp(s), "Tekrar çalıştırılabilir")

        val id = events().single()
        val event = dbQuery { Events.selectAll().where { Events.id eq id }.single() }
        assertNull(event[Events.groupId], "Kurum geneli")
        assertTrue(event[Events.requiresConsent])
        assertTrue(event[Events.startsAt] > s.clock.now())
        val decisions = dbQuery { EventConsents.selectAll().where { EventConsents.eventId eq id }.map { it[EventConsents.decision] } }
        val active = dbQuery {
            Participants.selectAll().where { (Participants.orgId eq papatya) and (Participants.active eq true) and Participants.deletedAt.isNull() }.count()
        }
        assertTrue("APPROVED" in decisions && "DECLINED" in decisions, "$decisions")
        assertTrue(decisions.size < active, "Bekleyen de var")
        // Demo velisinin çocukları beklemede: veli uygulamasında karar verilebilsin.
        val veliChildren = dbQuery {
            val veli = Users.join(Accounts, org.jetbrains.exposed.sql.JoinType.INNER, Users.accountId, Accounts.id).select(Users.id)
                .where { (Users.orgId eq papatya) and (Accounts.email eq "veli@papatya.test") }.single()[Users.id]
            Guardianships.selectAll().where { Guardianships.userId eq veli }.map { it[Guardianships.participantId] }
        }
        val decidedForVeli = dbQuery {
            EventConsents.selectAll().where { (EventConsents.eventId eq id) and (EventConsents.participantId inList veliChildren) }.count()
        }
        assertEquals(0L, decidedForVeli)
    }
}
