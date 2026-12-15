package app.kres.server.seed

import app.kres.server.core.Services
import app.kres.server.db.*
import app.kres.shared.model.ConsentDecision
import app.kres.shared.model.EventCoverPreset
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.batchInsert
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.select
import org.jetbrains.exposed.sql.selectAll
import org.slf4j.LoggerFactory
import java.util.UUID
import kotlin.random.Random
import kotlin.time.Duration.Companion.hours

/**
 * İzin listesi demo verisi (yalnızca LOCAL + SEED_DEMO_DATA=true): Papatya'da önümüzdeki günlerde, velilerden izin
 * formu isteyen kurum geneli bir etkinlik. Çocukların bir kısmı izin vermiş, birkaçı vermemiş, geri kalanı bekliyor;
 * böylece personelin izin listesi (İzin verdi / Vermedi / Bekliyor, sınıf sınıf) dolu görünür.
 *
 * [DemoSeeder]'ın etkinlikleri kurulum gününe göre tarihlenir; eski yerel veritabanlarında hepsi geçmişte kalmış
 * olabilir. Bu yüzden ayrı bir tamamlama adımıdır: aynı adlı etkinlik ileride zaten varsa dokunmaz (tekrar çalışınca
 * bir şey eklemez). veli@papatya.test hesabının çocukları beklemede kalır: veli uygulamasında karar verilebilsin.
 */
object DemoEventConsents {
    private val log = LoggerFactory.getLogger(DemoEventConsents::class.java)

    const val TITLE = "Bilim merkezi gezisi"

    /** Eklenen etkinlik sayısı (0 ya da 1). */
    suspend fun topUp(s: Services): Int {
        if (!DemoGuardians.allowed(s.config)) return 0
        val now = s.clock.now()
        val added = dbQuery {
            val orgId = DemoGuardians.demoOrgIds().firstOrNull() ?: return@dbQuery 0
            val upcoming = !Events.selectAll()
                .where { (Events.orgId eq orgId) and (Events.title eq TITLE) and (Events.startsAt greater now) }.empty()
            if (upcoming) 0 else seedOrg(orgId, now)
        }
        if (added > 0) log.info("Demo izinli etkinlik eklendi: {}", TITLE)
        return added
    }

    private fun userId(orgId: UUID, email: String): UUID? =
        Users.join(Accounts, JoinType.INNER, Users.accountId, Accounts.id).select(Users.id)
            .where { (Users.orgId eq orgId) and (Accounts.email eq email) }.singleOrNull()?.get(Users.id)

    private fun seedOrg(orgId: UUID, now: Instant): Int {
        val tz = TimeZone.of(Organizations.select(Organizations.timezone).where { Organizations.id eq orgId }.single()[Organizations.timezone])
        val admin = userId(orgId, DemoData.admin.email) ?: return 0
        val day = now.toLocalDateTime(tz).date.plus(DatePeriod(days = 12))
        val eventId = UUID.randomUUID()
        Events.insert {
            it[id] = eventId; it[Events.orgId] = orgId; it[groupId] = null
            it[title] = TITLE
            it[description] = "Bütün sınıflarla bilim merkezine servisle gideceğiz; deney atölyesine katılacağız. Lütfen izin formunu doldurun."
            it[startsAt] = LocalDateTime(day.year, day.month, day.dayOfMonth, 9, 30).toInstant(tz)
            it[endsAt] = LocalDateTime(day.year, day.month, day.dayOfMonth, 14, 0).toInstant(tz)
            it[location] = "Bilim merkezi"; it[requiresConsent] = true; it[coverPreset] = EventCoverPreset.SCIENCE.name
            it[createdBy] = admin; it[createdAt] = now - 30.hours
        }
        val veli = userId(orgId, "veli@papatya.test")
        val children = Participants.selectAll()
            .where { (Participants.orgId eq orgId) and (Participants.active eq true) and Participants.deletedAt.isNull() }
            .orderBy(Participants.firstName to SortOrder.ASC).map { it[Participants.id] }
        val guardians = Guardianships.selectAll().where { Guardianships.participantId inList children }
            .groupBy({ it[Guardianships.participantId] }, { it[Guardianships.userId] })
        val r = Random(2028)
        // Yaklaşık %55 izin verdi, %12 vermedi, kalanı bekliyor.
        val decided = children.mapNotNull { child ->
            val who = guardians[child].orEmpty()
            if (who.isEmpty() || (veli != null && veli in who)) return@mapNotNull null
            val roll = r.nextInt(100)
            val decision = when {
                roll < 55 -> ConsentDecision.APPROVED
                roll < 67 -> ConsentDecision.DECLINED
                else -> return@mapNotNull null
            }
            Triple(child, decision, who.first())
        }
        EventConsents.batchInsert(decided) { (child, decision, by) ->
            this[EventConsents.eventId] = eventId
            this[EventConsents.participantId] = child
            this[EventConsents.decision] = decision.name
            this[EventConsents.decidedBy] = by
            this[EventConsents.decidedAt] = now - (1 + r.nextInt(28)).hours
        }
        return 1
    }
}
