package app.kres.server.seed

import app.kres.server.core.Services
import app.kres.server.db.*
import app.kres.shared.model.MeetingStatus
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.select
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import org.slf4j.LoggerFactory
import java.util.UUID
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * Görüşme defteri demo verisi (yalnızca LOCAL + SEED_DEMO_DATA=true): Papatya'da farklı durumlarda birkaç görüşme ve
 * takip maddeleri. Yeni kurulan ve daha önce kurulmuş demo veritabanlarında açılışta çalışır; kurumda hiç görüşme
 * yoksa ekler, varsa dokunmaz (tekrar çalışınca bir şey eklemez). Canlıda hiçbir şey yapmaz.
 *
 * Veli isteği olan görüşmeler veli@papatya.test hesabının çocuğu Defne'ye aittir (veli uygulamasında görünür).
 */
object DemoMeetings {
    private val log = LoggerFactory.getLogger(DemoMeetings::class.java)

    /** Eklenen görüşme sayısı. */
    suspend fun topUp(s: Services): Int {
        if (!DemoGuardians.allowed(s.config)) return 0
        val added = dbQuery {
            val orgId = DemoGuardians.demoOrgIds().firstOrNull() ?: return@dbQuery 0
            if (!Meetings.selectAll().where { Meetings.orgId eq orgId }.empty()) return@dbQuery 0
            seedOrg(orgId, s.clock.now())
        }
        if (added > 0) log.info("Demo görüşmeleri eklendi: {}", added)
        return added
    }

    private fun userId(orgId: UUID, email: String): UUID? =
        Users.join(Accounts, JoinType.INNER, Users.accountId, Accounts.id).select(Users.id)
            .where { (Users.orgId eq orgId) and (Accounts.email eq email) }.singleOrNull()?.get(Users.id)

    private fun seedOrg(orgId: UUID, now: Instant): Int {
        val tz = TimeZone.of(Organizations.select(Organizations.timezone).where { Organizations.id eq orgId }.single()[Organizations.timezone])
        val admin = userId(orgId, DemoData.admin.email) ?: return 0
        val group = Groups.select(Groups.id).where { (Groups.orgId eq orgId) and (Groups.name eq DemoData.groups.first().name) }.singleOrNull()?.get(Groups.id) ?: return 0
        val teacher = userId(orgId, DemoData.groups.first().teacher.email) ?: admin
        val children = Participants.selectAll()
            .where { (Participants.groupId eq group) and Participants.deletedAt.isNull() and (Participants.active eq true) }
            .orderBy(Participants.firstName to SortOrder.ASC).toList()
        if (children.size < 3) return 0
        val veli = userId(orgId, "veli@papatya.test")
        val defne = children.firstOrNull { veli != null && !Guardianships.selectAll().where { (Guardianships.participantId eq it[Participants.id]) and (Guardianships.userId eq veli) }.empty() }
        val others = children.filter { it != defne }
        val firstChild = defne ?: others.first()
        val requester = if (defne != null) veli else Guardianships.select(Guardianships.userId).where { Guardianships.participantId eq firstChild[Participants.id] }
            .firstOrNull()?.get(Guardianships.userId)

        val today = now.toLocalDateTime(tz).date
        fun at(daysFromToday: Int, hour: Int, minute: Int = 0): Instant =
            today.plus(DatePeriod(days = daysFromToday)).atStartOfDayIn(tz) + hour.hours + minute.minutes

        var count = 0
        fun meeting(
            child: UUID, status: MeetingStatus, topic: String, start: Instant?, requestedBy: UUID?, handledBy: UUID?,
            note: String? = null, location: String? = null, created: Instant = now - 72.hours,
        ): UUID {
            val id = UUID.randomUUID()
            Meetings.insert {
                it[Meetings.id] = id; it[Meetings.orgId] = orgId; it[participantId] = child; it[Meetings.status] = status.name
                it[Meetings.topic] = topic; it[requestNote] = note; it[Meetings.requestedBy] = requestedBy
                it[createdBy] = requestedBy ?: handledBy; it[Meetings.handledBy] = handledBy
                it[startsAt] = start; it[endsAt] = start?.plus(30.minutes); it[Meetings.location] = location
                it[createdAt] = created; it[updatedAt] = created
            }
            count++
            return id
        }
        fun slot(meeting: UUID, i: Int, start: Instant) = MeetingSlots.insert {
            it[id] = UUID.randomUUID(); it[meetingId] = meeting; it[position] = i; it[startsAt] = start; it[endsAt] = start + 1.hours
        }
        fun followUp(meeting: UUID, child: UUID, i: Int, text: String, created: Instant, done: Boolean = false) = MeetingFollowUps.insert {
            it[id] = UUID.randomUUID(); it[meetingId] = meeting; it[participantId] = child; it[position] = i; it[MeetingFollowUps.text] = text
            it[createdBy] = teacher; it[createdAt] = created
            if (done) { it[doneAt] = created + 48.hours; it[doneBy] = teacher }
        }

        val c1 = firstChild[Participants.id]
        // Geçen ay yapılmış, özeti paylaşılmış görüşme; bir maddesi hâlâ açık.
        val pastAt = at(-24, 16)
        val past = meeting(c1, MeetingStatus.HELD, "Uyum süreci", pastAt, requestedBy = null, handledBy = teacher, location = "Papatyalar sınıfı", created = pastAt - 120.hours)
        Meetings.update({ Meetings.id eq past }) {
            it[heldAt] = pastAt; it[attendees] = "Anne, sınıf öğretmeni"
            it[notes] = "Sabah ayrılıkları kısaldı; öğle uykusuna geçişte zorlanıyor."
            it[decisions] = "Uyku öncesi kısa hikâye rutini denenecek."
            it[recordedBy] = teacher; it[recordedAt] = pastAt + 2.hours
            it[summary] = "Uyum süreci iyi gidiyor. Uyku öncesi evde de kısa bir hikâye okumanızı öneriyoruz."
            it[summarySharedAt] = pastAt + 3.hours
        }
        followUp(past, c1, 0, "Uyku öncesi hikâye rutini iki hafta denensin", pastAt + 2.hours)
        followUp(past, c1, 1, "Yedek kıyafet dolabı yenilensin", pastAt + 2.hours, done = true)

        // Veli isteği: onay bekliyor (Menü rozeti), üç uygun zaman.
        val pending = meeting(c1, MeetingStatus.REQUESTED, "Arkadaşlık ilişkileri", null, requestedBy = requester, handledBy = null,
            note = "Son günlerde eve üzgün geliyor, konuşmak isteriz.", created = now - 20.hours)
        listOf(at(2, 15), at(3, 10), at(4, 16)).forEachIndexed { i, t -> slot(pending, i, t) }

        // Planlanmış görüşme (personel planladı).
        val c2 = others[0][Participants.id]
        meeting(c2, MeetingStatus.SCHEDULED, "Dönem değerlendirmesi", at(5, 14), requestedBy = null, handledBy = teacher, location = "Müdür odası")

        // Saati geçmiş, "Görüştüm" bekleyen görüşme.
        val c3 = others[1][Participants.id]
        meeting(c3, MeetingStatus.SCHEDULED, "Beslenme alışkanlıkları", at(-1, 11), requestedBy = null, handledBy = admin, location = "Papatyalar sınıfı")

        // Personelin önerdiği yeni saat, velinin yanıtını bekliyor.
        if (others.size > 2) meeting(others[2][Participants.id], MeetingStatus.PROPOSED, "Konuşma gelişimi", at(6, 9, 30), requestedBy = null, handledBy = teacher)
        return count
    }
}
