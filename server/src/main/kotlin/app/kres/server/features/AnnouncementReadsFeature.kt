package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.AnnouncementReadReportDto
import app.kres.shared.model.AnnouncementReaderDto
import app.kres.shared.model.OkResponse
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import java.util.UUID

/*
 * Duyuru okundu bilgisi.
 *
 * Görme anı: veli uygulamasında duyuru listesi metnin tamamını gösterir; bu yüzden duyuru kartı velinin ekranına
 * geldiğinde "görüldü" gönderilir (bkz. istemcide AnnouncementsViewModel.markSeen). Kayıt veli + duyuru başına
 * tektir; ilk görme anı saklanır, tekrar göndermek bir şey değiştirmez.
 *
 * Kitle kuralı ([AnnouncementAudience]): duyurunun hedefindeki (kurum geneli ya da sınıf) şu an aktif çocukların,
 * hesabı açık velileri. Birden çok çocuğu olan veli bir kez sayılır. Kitleden çıkmış velinin eski kaydı sayılmaz.
 * Kişisel veri günlüğe yazılmaz.
 */
fun ApiRegistry.announcementReadsFeature(s: Services) {

    handle(Api.markAnnouncementSeen) {
        val id = pathId("announcementId")
        dbQuery {
            val row = Announcements.selectAll().where { (Announcements.id eq id) and (Announcements.orgId eq user.orgId) }.singleOrNull()
                ?: notFound("Duyuru bulunamadı")
            val groupId = row[Announcements.groupId]
            val mine = Access.childIds(user)
            val inAudience = mine.isNotEmpty() && !Participants.select(Participants.id).where {
                val base = (Participants.id inList mine) and (Participants.orgId eq user.orgId) and
                    (Participants.active eq true) and Participants.deletedAt.isNull()
                if (groupId != null) base and (Participants.groupId eq groupId) else base
            }.empty()
            if (!inAudience) forbidden("Bu duyuru sizin için değil")
            AnnouncementReads.insertIgnore {
                it[announcementId] = id
                it[userId] = user.userId
                it[seenAt] = s.clock.now()
            }
        }
        OkResponse()
    }

    handle(Api.announcementReads) {
        val id = pathId("announcementId")
        dbQuery {
            val row = Announcements.selectAll().where { (Announcements.id eq id) and (Announcements.orgId eq user.orgId) }.singleOrNull()
                ?: notFound("Duyuru bulunamadı")
            val groupId = row[Announcements.groupId]
            // Sınıf duyurusunu yalnızca o sınıfa erişen personel görür (listedeki kural); kurum geneli herkese açık.
            groupId?.let { Access.requireStaffGroup(context, it) }
            val audience = AnnouncementAudience.load(user.orgId, Access.staffChildScope(context))
            val members = audience.of(groupId)
            val seenAt = AnnouncementReads.selectAll()
                .where { (AnnouncementReads.announcementId eq id) and (AnnouncementReads.userId inList members.keys) }
                .associate { it[AnnouncementReads.userId] to it[AnnouncementReads.seenAt] }
            val groups = groupNames(members.values.flatten().map { it.groupId })
            val readers = members.map { (guardianId, kids) ->
                AnnouncementReaderDto(
                    guardianId = guardianId.toString(),
                    guardianName = audience.names[guardianId].orEmpty(),
                    childNames = kids.map { it.name }.distinct().sorted(),
                    groupNames = kids.mapNotNull { groups[it.groupId] }.distinct().sorted(),
                    seenAt = seenAt[guardianId],
                )
            }
            val (seen, notSeen) = readers.partition { it.seenAt != null }
            AnnouncementReadReportDto(
                announcementId = id.toString(),
                audienceCount = readers.size,
                seenCount = seen.size,
                seen = seen.sortedBy { it.seenAt },
                notSeen = notSeen.sortedBy { it.guardianName.lowercase() },
            )
        }
    }
}

/**
 * Duyuruların kitlesi: kurumdaki aktif (silinmemiş) çocukların, hesabı açık velileri. [scope] personelin çocuk
 * kapsamıdır (null = kurumun bütün çocukları). Bir `dbQuery` içinden kurulur; birkaç sorguyla bütün duyurular için
 * hesap yapılır (liste N+1 olmaz).
 */
internal class AnnouncementAudience private constructor(
    private val kidsByGuardian: Map<UUID, List<Kid>>,
    val names: Map<UUID, String>,
) {
    class Kid(val id: UUID, val name: String, val groupId: UUID)

    /** Kitledeki veliler ve kitleye giren çocukları. [groupId] null ise kurum geneli. */
    fun of(groupId: UUID?): Map<UUID, List<Kid>> =
        if (groupId == null) kidsByGuardian
        else kidsByGuardian.mapValues { (_, kids) -> kids.filter { it.groupId == groupId } }.filterValues { it.isNotEmpty() }

    companion object {
        fun load(orgId: UUID, scope: Set<UUID>?): AnnouncementAudience {
            if (scope != null && scope.isEmpty()) return AnnouncementAudience(emptyMap(), emptyMap())
            val rows = Guardianships
                .join(Participants, JoinType.INNER, Guardianships.participantId, Participants.id)
                .join(Users, JoinType.INNER, Guardianships.userId, Users.id)
                .select(Guardianships.userId, Users.displayName, Participants.id, Participants.firstName, Participants.lastName, Participants.groupId)
                .where {
                    var op = (Participants.orgId eq orgId) and (Participants.active eq true) and Participants.deletedAt.isNull() and
                        (Users.active eq true) and (Users.orgId eq orgId)
                    if (scope != null) op = op and (Participants.id inList scope)
                    op
                }.toList()
            val kids = rows.groupBy({ it[Guardianships.userId] }) {
                Kid(it[Participants.id], it.participantName, it[Participants.groupId])
            }
            val names = rows.associate { it[Guardianships.userId] to it[Users.displayName] }
            return AnnouncementAudience(kids, names)
        }
    }
}

/** Personel listesi için: duyuru → (gören, kitle). Kitle dışındaki eski kayıtlar sayılmaz. */
internal fun announcementReadCounts(context: UserContext, rows: List<ResultRow>): Map<UUID, Pair<Int, Int>> {
    if (rows.isEmpty()) return emptyMap()
    val audience = AnnouncementAudience.load(context.principal.orgId, Access.staffChildScope(context))
    val ids = rows.map { it[Announcements.id] }
    val seen: Map<UUID, Set<UUID>> = AnnouncementReads.select(AnnouncementReads.announcementId, AnnouncementReads.userId)
        .where { AnnouncementReads.announcementId inList ids }
        .groupBy({ it[AnnouncementReads.announcementId] }) { it[AnnouncementReads.userId] }
        .mapValues { it.value.toSet() }
    val byGroup = HashMap<UUID?, Set<UUID>>()
    return rows.associate { row ->
        val members = byGroup.getOrPut(row[Announcements.groupId]) { audience.of(row[Announcements.groupId]).keys }
        val id = row[Announcements.id]
        id to (seen[id].orEmpty().count { it in members } to members.size)
    }
}

/** Velinin gördüğü duyurular (verilenler arasından). */
internal fun announcementsSeenBy(userId: UUID, ids: List<UUID>): Set<UUID> =
    if (ids.isEmpty()) emptySet()
    else AnnouncementReads.select(AnnouncementReads.announcementId)
        .where { (AnnouncementReads.userId eq userId) and (AnnouncementReads.announcementId inList ids) }
        .map { it[AnnouncementReads.announcementId] }.toSet()
