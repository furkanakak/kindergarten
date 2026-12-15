package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import java.util.UUID
import kotlin.time.Duration.Companion.hours

/**
 * Görüşme defteri (bkz. shared `Meetings.kt`).
 *
 * Yetki (sunucuda, her uç noktada):
 * - Personel tarafı yalnızca müdür ve öğretmendir (uç nokta rolü CLASSROOM). Öğretmen yalnızca atandığı sınıfların
 *   çocuklarının görüşmelerini görür ve yönetir (genel "öğretmen bütün sınıfları görür" kuralından dardır: notlar ve
 *   kararlar sınıf öğretmeni ile müdüre özeldir). Müdür kurumun bütün görüşmelerini görür.
 * - Veli: kendi açtığı randevular ve personelin çocuğu için planladığı görüşmeler. Başka velinin açtığı randevu ona
 *   görünmez. Veliye giden her yanıtta kayıt (notlar, kararlar, takip maddeleri) null'dır; özet yalnızca paylaşıldıysa.
 * - Kapsam dışındaki görüşme "yok" gibi davranır (404): varlığı sızdırılmaz.
 *
 * Her değişiklik işlem kaydına yazılır (AuditEntity.MEETING); kayda içerik (konu, not, karar, özet) yazılmaz.
 * Bildirimler yalnızca veliye gider: onay, saat önerisi, ret / iptal, paylaşılan özet. Personelin bildirim kutusu yoktur;
 * yanıt bekleyen istekler Menü'deki rozetten ([Api.meetingPendingCount]) görünür.
 */
fun ApiRegistry.meetingsFeature(s: Services) {

    handle(Api.meetings) {
        val participantId = queryId("participantId")
        val mine = query("mine") == "true"
        dbQuery {
            if (participantId != null) Access.requireParticipant(context, participantId)
            val rows = Meetings.selectAll().where { visibleOp(context) and (if (participantId != null) Meetings.participantId eq participantId else Op.TRUE) }
                .let { q ->
                    if (mine && !user.isGuardian) q.andWhere { (Meetings.handledBy eq user.userId) or (Meetings.createdBy eq user.userId) } else q
                }
                .orderBy(Meetings.createdAt, SortOrder.DESC)
                .toList()
            MeetingMapper.dtos(rows, context, detail = false)
        }
    }

    handle(Api.meeting) {
        val id = pathId("meetingId")
        dbQuery { MeetingMapper.one(requireMeeting(context, id), context) }
    }

    handle(Api.meetingPendingCount) {
        dbQuery {
            MeetingPendingCountDto(Meetings.selectAll().where { visibleOp(context) and (Meetings.status eq MeetingStatus.REQUESTED.name) }.count().toInt())
        }
    }

    handle(Api.requestMeeting) {
        val participantId = pathId("participantId")
        val req = body
        val now = s.clock.now()
        val topic = cleanText(req.topic, RequestMeetingRequest.MAX_TOPIC, "Konu")
            ?: badRequest("Görüşmenin konusunu yazın")
        val note = cleanText(req.note, RequestMeetingRequest.MAX_NOTE, "Not")
        ensure(req.slots.isNotEmpty()) { "En az bir uygun zaman ekleyin" }
        ensure(req.slots.size <= RequestMeetingRequest.MAX_SLOTS) { "En fazla ${RequestMeetingRequest.MAX_SLOTS} zaman eklenebilir" }
        req.slots.forEach { validateRange(it.startsAt, it.endsAt, now) }
        dbQuery {
            Access.requireActiveParticipant(context, participantId)
            val id = UUID.randomUUID()
            Meetings.insert {
                it[Meetings.id] = id
                it[orgId] = user.orgId
                it[Meetings.participantId] = participantId
                it[status] = MeetingStatus.REQUESTED.name
                it[Meetings.topic] = topic
                it[requestNote] = note
                it[requestedBy] = user.userId
                it[createdBy] = user.userId
                it[createdAt] = now
                it[updatedAt] = now
            }
            MeetingSlots.batchInsert(req.slots.sortedBy { it.startsAt }.withIndex().toList()) { (i, slot) ->
                this[MeetingSlots.id] = UUID.randomUUID()
                this[MeetingSlots.meetingId] = id
                this[MeetingSlots.position] = i
                this[MeetingSlots.startsAt] = slot.startsAt
                this[MeetingSlots.endsAt] = slot.endsAt
            }
            RecordAuditLog.write(context, AuditEntity.MEETING, id, AuditAction.REQUESTED, now, participantId, "${req.slots.size} uygun zaman")
            MeetingMapper.one(meetingRow(id), context)
        }
    }

    handle(Api.createMeeting) {
        val req = body
        val now = s.clock.now()
        val participantId = parseUuid(req.participantId, "participantId")
        val topic = cleanText(req.topic, RequestMeetingRequest.MAX_TOPIC, "Konu") ?: badRequest("Görüşmenin konusunu yazın")
        val location = cleanText(req.location, 200, "Yer")
        validateRange(req.startsAt, req.endsAt, null)
        val (dto, notice) = dbQuery {
            requireMeetingChild(context, participantId)
            val id = UUID.randomUUID()
            Meetings.insert {
                it[Meetings.id] = id
                it[orgId] = user.orgId
                it[Meetings.participantId] = participantId
                it[status] = MeetingStatus.SCHEDULED.name
                it[Meetings.topic] = topic
                it[createdBy] = user.userId
                it[handledBy] = user.userId
                it[startsAt] = req.startsAt
                it[endsAt] = req.endsAt
                it[Meetings.location] = location
                it[createdAt] = now
                it[updatedAt] = now
            }
            val row = meetingRow(id)
            RecordAuditLog.write(context, AuditEntity.MEETING, id, AuditAction.CREATED, now, participantId, "Planlandı: ${stamp(req.startsAt, user.orgId)}")
            MeetingMapper.one(row, context) to notice(row, "Görüşme planlandı", "${childName(participantId)} için görüşme: ${stamp(req.startsAt, user.orgId)}")
        }
        notice.send(s)
        dto
    }

    handle(Api.approveMeeting) {
        val id = pathId("meetingId")
        val req = body
        val now = s.clock.now()
        val location = cleanText(req.location, 200, "Yer")
        val (dto, notice) = dbQuery {
            val row = requireMeeting(context, id)
            requireStaff(context)
            requireStatus(row, MeetingStatus.REQUESTED)
            val slotId = parseUuid(req.slotId, "slotId")
            val slot = MeetingSlots.selectAll().where { (MeetingSlots.id eq slotId) and (MeetingSlots.meetingId eq id) }.singleOrNull()
                ?: badRequest("Seçilen zaman bu isteğe ait değil")
            if (slot[MeetingSlots.endsAt] <= now) conflict("Seçilen zaman geçti; başka bir saat önerin", "meeting_slot_past")
            Meetings.update({ Meetings.id eq id }) {
                it[status] = MeetingStatus.SCHEDULED.name
                it[startsAt] = slot[MeetingSlots.startsAt]
                it[endsAt] = slot[MeetingSlots.endsAt]
                if (location != null) it[Meetings.location] = location
                it[handledBy] = user.userId
                it[updatedAt] = now
            }
            val at = stamp(slot[MeetingSlots.startsAt], user.orgId)
            RecordAuditLog.write(context, AuditEntity.MEETING, id, AuditAction.APPROVED, now, row[Meetings.participantId], "Onaylanan zaman: $at")
            val updated = meetingRow(id)
            MeetingMapper.one(updated, context) to notice(updated, "Görüşmeniz onaylandı", "${childName(row[Meetings.participantId])} için görüşme: $at")
        }
        notice.send(s)
        dto
    }

    handle(Api.proposeMeeting) {
        val id = pathId("meetingId")
        val req = body
        val now = s.clock.now()
        val location = cleanText(req.location, 200, "Yer")
        validateRange(req.startsAt, req.endsAt, now)
        val (dto, notice) = dbQuery {
            val row = requireMeeting(context, id)
            requireStaff(context)
            requireStatus(row, MeetingStatus.REQUESTED, MeetingStatus.PROPOSED, MeetingStatus.SCHEDULED)
            Meetings.update({ Meetings.id eq id }) {
                it[status] = MeetingStatus.PROPOSED.name
                it[startsAt] = req.startsAt
                it[endsAt] = req.endsAt
                if (location != null) it[Meetings.location] = location
                it[handledBy] = user.userId
                it[updatedAt] = now
            }
            val at = stamp(req.startsAt, user.orgId)
            RecordAuditLog.write(context, AuditEntity.MEETING, id, AuditAction.PROPOSED, now, row[Meetings.participantId], "Önerilen zaman: $at")
            val updated = meetingRow(id)
            val title = if (row[Meetings.status] == MeetingStatus.SCHEDULED.name) "Görüşme saati değişti" else "Görüşme için yeni saat önerildi"
            MeetingMapper.one(updated, context) to notice(updated, title, "${childName(row[Meetings.participantId])}: $at. Uygunsa kabul edin.")
        }
        notice.send(s)
        dto
    }

    handle(Api.rejectMeeting) {
        val id = pathId("meetingId")
        val reason = cleanText(body.reason, CloseMeetingRequest.MAX_REASON, "Gerekçe")
        val now = s.clock.now()
        val (dto, notice) = dbQuery {
            val row = requireMeeting(context, id)
            requireStaff(context)
            requireStatus(row, MeetingStatus.REQUESTED, MeetingStatus.PROPOSED)
            close(id, MeetingStatus.REJECTED, reason, user.userId, now)
            RecordAuditLog.write(context, AuditEntity.MEETING, id, AuditAction.REJECTED, now, row[Meetings.participantId], if (reason != null) "Gerekçeyle" else null)
            val updated = meetingRow(id)
            MeetingMapper.one(updated, context) to
                notice(updated, "Görüşme isteğiniz yanıtlandı", "${childName(row[Meetings.participantId])}: görüşme şu an planlanamıyor." + (reason?.let { " $it" } ?: ""))
        }
        notice.send(s)
        dto
    }

    handle(Api.acceptMeeting) {
        val id = pathId("meetingId")
        val now = s.clock.now()
        dbQuery {
            val row = requireMeeting(context, id)
            requireStatus(row, MeetingStatus.PROPOSED)
            if ((row[Meetings.startsAt] ?: now) <= now) conflict("Önerilen saat geçti; yeni bir görüşme isteyin", "meeting_slot_past")
            Meetings.update({ Meetings.id eq id }) { it[status] = MeetingStatus.SCHEDULED.name; it[updatedAt] = now }
            RecordAuditLog.write(context, AuditEntity.MEETING, id, AuditAction.ACCEPTED, now, row[Meetings.participantId], "Önerilen zaman kabul edildi")
            MeetingMapper.one(meetingRow(id), context)
        }
    }

    handle(Api.cancelMeeting) {
        val id = pathId("meetingId")
        val reason = cleanText(body.reason, CloseMeetingRequest.MAX_REASON, "Gerekçe")
        val now = s.clock.now()
        val (dto, notice) = dbQuery {
            val row = requireMeeting(context, id)
            if (!user.isGuardian) requireStaff(context)
            requireStatus(row, MeetingStatus.REQUESTED, MeetingStatus.PROPOSED, MeetingStatus.SCHEDULED)
            close(id, MeetingStatus.CANCELLED, reason, user.userId, now)
            RecordAuditLog.write(context, AuditEntity.MEETING, id, AuditAction.CANCELLED, now, row[Meetings.participantId], if (reason != null) "Gerekçeyle" else null)
            val updated = meetingRow(id)
            // Veli kendi iptalinde bildirim almaz; personel iptal ettiyse veliye gider.
            val n = if (user.isGuardian) null
            else notice(updated, "Görüşme iptal edildi", "${childName(row[Meetings.participantId])} için görüşme iptal edildi." + (reason?.let { " $it" } ?: ""))
            MeetingMapper.one(updated, context) to n
        }
        notice?.send(s)
        dto
    }

    handle(Api.markMeetingHeld) {
        val id = pathId("meetingId")
        val now = s.clock.now()
        dbQuery {
            val row = requireMeeting(context, id)
            requireStaff(context)
            requireStatus(row, MeetingStatus.SCHEDULED)
            val start = row[Meetings.startsAt] ?: conflict("Görüşmenin saati yok", "meeting_not_started")
            if (start > now) conflict("Görüşme saati henüz gelmedi", "meeting_not_started")
            Meetings.update({ Meetings.id eq id }) {
                it[status] = MeetingStatus.HELD.name
                it[heldAt] = start
                it[handledBy] = row[Meetings.handledBy] ?: user.userId
                it[updatedAt] = now
            }
            RecordAuditLog.write(context, AuditEntity.MEETING, id, AuditAction.HELD, now, row[Meetings.participantId])
            MeetingMapper.one(meetingRow(id), context)
        }
    }

    handle(Api.saveMeetingRecord) {
        val id = pathId("meetingId")
        val req = body
        val now = s.clock.now()
        val max = SaveMeetingRecordRequest.MAX_TEXT
        val topic = cleanText(req.topic, RequestMeetingRequest.MAX_TOPIC, "Konu") ?: badRequest("Görüşmenin konusunu yazın")
        val attendees = cleanText(req.attendees, 500, "Katılımcılar")
        val notes = cleanText(req.notes, max, "Notlar")
        val decisions = cleanText(req.decisions, max, "Kararlar")
        val summary = cleanText(req.summary, max, "Özet")
        ensure(req.followUps.size <= SaveMeetingRecordRequest.MAX_FOLLOW_UPS) { "En fazla ${SaveMeetingRecordRequest.MAX_FOLLOW_UPS} takip maddesi yazılabilir" }
        val items = req.followUps.mapNotNull { f ->
            cleanText(f.text, SaveMeetingRecordRequest.MAX_FOLLOW_UP, "Takip maddesi")?.let { f.id?.let { s -> parseUuid(s, "followUpId") } to it }
        }
        ensure(req.heldAt <= now + 1.hours) { "Görüşme tarihi ileride olamaz" }
        dbQuery {
            val row = requireMeeting(context, id)
            requireStaff(context)
            requireStatus(row, MeetingStatus.HELD)
            if (summary == null && row[Meetings.summarySharedAt] != null) conflict("Paylaşılmış özet boşaltılamaz", "meeting_summary_shared")
            val participantId = row[Meetings.participantId]
            val changed = buildList {
                if (row[Meetings.topic] != topic) add("konu")
                if (row[Meetings.attendees] != attendees) add("katılımcılar")
                if (row[Meetings.notes] != notes) add("notlar")
                if (row[Meetings.decisions] != decisions) add("kararlar")
                if (row[Meetings.summary] != summary) add("özet")
                if (row[Meetings.heldAt] != req.heldAt) add("tarih")
            }
            Meetings.update({ Meetings.id eq id }) {
                it[Meetings.topic] = topic
                it[heldAt] = req.heldAt
                it[Meetings.attendees] = attendees
                it[Meetings.notes] = notes
                it[Meetings.decisions] = decisions
                it[Meetings.summary] = summary
                it[recordedBy] = user.userId
                it[recordedAt] = now
                it[updatedAt] = now
            }
            // Bu görüşmenin kendi maddeleri: gelen liste tam listedir.
            val existing = MeetingFollowUps.selectAll().where { MeetingFollowUps.meetingId eq id }.associateBy { it[MeetingFollowUps.id] }
            val keep = items.mapNotNull { it.first }.toSet()
            keep.forEach { if (it !in existing) badRequest("Takip maddesi bu görüşmeye ait değil") }
            val removed = existing.keys - keep
            if (removed.isNotEmpty()) MeetingFollowUps.deleteWhere { MeetingFollowUps.id inList removed }
            var added = 0
            items.forEachIndexed { i, (fid, text) ->
                if (fid != null) {
                    MeetingFollowUps.update({ MeetingFollowUps.id eq fid }) { it[MeetingFollowUps.text] = text; it[position] = i }
                } else {
                    added++
                    MeetingFollowUps.insert {
                        it[MeetingFollowUps.id] = UUID.randomUUID()
                        it[meetingId] = id
                        it[MeetingFollowUps.participantId] = participantId
                        it[position] = i
                        it[MeetingFollowUps.text] = text
                        it[createdBy] = user.userId
                        it[createdAt] = now
                    }
                }
            }
            val detail = buildList {
                if (changed.isNotEmpty()) add("Değişen: ${changed.joinToString(", ")}")
                if (added > 0) add("$added yeni takip maddesi")
                if (removed.isNotEmpty()) add("${removed.size} takip maddesi silindi")
            }.joinToString("; ").ifBlank { "Kayıt yeniden kaydedildi" }
            RecordAuditLog.write(context, AuditEntity.MEETING, id, AuditAction.UPDATED, now, participantId, detail)
            MeetingMapper.one(meetingRow(id), context)
        }
    }

    handle(Api.shareMeetingSummary) {
        val id = pathId("meetingId")
        val now = s.clock.now()
        val (dto, notice) = dbQuery {
            val row = requireMeeting(context, id)
            requireStaff(context)
            requireStatus(row, MeetingStatus.HELD)
            if (row[Meetings.summary].isNullOrBlank()) badRequest("Önce veliyle paylaşılacak özeti yazın")
            if (row[Meetings.summarySharedAt] != null) return@dbQuery MeetingMapper.one(row, context) to null
            Meetings.update({ Meetings.id eq id }) { it[summarySharedAt] = now; it[updatedAt] = now }
            RecordAuditLog.write(context, AuditEntity.MEETING, id, AuditAction.SHARED, now, row[Meetings.participantId], "Özet veliyle paylaşıldı")
            val updated = meetingRow(id)
            MeetingMapper.one(updated, context) to notice(updated, "Görüşme özeti paylaşıldı", "${childName(row[Meetings.participantId])} ile ilgili görüşmenin özeti hazır.")
        }
        notice?.send(s)
        dto
    }

    handle(Api.setFollowUpDone) {
        val id = pathId("followUpId")
        val req = body
        val now = s.clock.now()
        dbQuery {
            val item = MeetingFollowUps.selectAll().where { MeetingFollowUps.id eq id }.singleOrNull() ?: notFound("Takip maddesi bulunamadı")
            requireMeeting(context, item[MeetingFollowUps.meetingId])
            requireStaff(context)
            val inMeeting = req.meetingId?.let { mid ->
                val m = requireMeeting(context, parseUuid(mid, "meetingId"))
                if (m[Meetings.participantId] != item[MeetingFollowUps.participantId]) badRequest("Görüşme bu çocuğa ait değil")
                m[Meetings.id]
            }
            MeetingFollowUps.update({ MeetingFollowUps.id eq id }) {
                if (req.done) {
                    it[doneAt] = now; it[doneBy] = user.userId; it[doneInMeetingId] = inMeeting
                } else {
                    it[doneAt] = null; it[doneBy] = null; it[doneInMeetingId] = null
                }
            }
            RecordAuditLog.write(
                context, AuditEntity.MEETING, item[MeetingFollowUps.meetingId], AuditAction.UPDATED, now, item[MeetingFollowUps.participantId],
                if (req.done) "Takip maddesi yapıldı" else "Takip maddesi yeniden açıldı",
            )
            MeetingMapper.followUps(MeetingFollowUps.selectAll().where { MeetingFollowUps.id eq id }.toList()).single()
        }
    }
}

// ------------------------------------------------------------------------------------------------ kapsam ve kurallar

/** Görüşmeyi yönetebilecek personel: müdür ve öğretmen (STAFF / DRIVER modül açılsa da giremez). */
private fun requireStaff(ctx: UserContext) {
    if (ctx.principal.role !in AccessRules.CLASSROOM) forbidden()
}

/**
 * Personelin görüşmelerini görebileceği çocuklar: null = kurumdaki hepsi (müdür). Öğretmen: atandığı sınıflardaki
 * çocuklar. Diğer personel: hiçbiri.
 */
internal fun meetingChildScope(ctx: UserContext): Set<UUID>? {
    val user = ctx.principal
    return when (user.role) {
        app.kres.shared.model.Role.ADMIN -> null
        app.kres.shared.model.Role.TEACHER -> {
            val groups = Access.assignedGroupIds(user.userId)
            if (groups.isEmpty()) emptySet()
            else Participants.select(Participants.id).where { Participants.groupId inList groups }.map { it[Participants.id] }.toSet()
        }
        else -> emptySet()
    }
}

/** Kişinin görebildiği görüşmelerin koşulu (kurum + kapsam; silinmiş çocuklar hariç). */
private fun visibleOp(ctx: UserContext): Op<Boolean> = SqlExpressionBuilder.run {
    val user = ctx.principal
    val alive = Participants.select(Participants.id).where { (Participants.orgId eq user.orgId) and Participants.deletedAt.isNull() }
    var op: Op<Boolean> = (Meetings.orgId eq user.orgId) and (Meetings.participantId inSubQuery alive)
    if (user.isGuardian) {
        val children = Access.childIds(user)
        op = op and (Meetings.participantId inList children) and (Meetings.requestedBy.isNull() or (Meetings.requestedBy eq user.userId))
    } else {
        val scope = meetingChildScope(ctx)
        if (scope != null) op = op and (Meetings.participantId inList scope)
    }
    op
}

/** Görüşme satırı; kapsam dışıysa 404. */
private fun requireMeeting(ctx: UserContext, id: UUID): ResultRow =
    Meetings.selectAll().where { (Meetings.id eq id) and visibleOp(ctx) }.singleOrNull() ?: notFound("Görüşme bulunamadı")

/** Personelin yeni görüşme açabileceği çocuk: kapsamında ve kaydı süren. */
private fun requireMeetingChild(ctx: UserContext, participantId: UUID): ResultRow {
    requireStaff(ctx)
    val row = Access.requireActiveParticipant(ctx, participantId)
    if (meetingChildScope(ctx)?.contains(participantId) == false) notFound("Çocuk bulunamadı")
    return row
}

private fun requireStatus(row: ResultRow, vararg allowed: MeetingStatus) {
    val current = MeetingStatus.valueOf(row[Meetings.status])
    if (current !in allowed) conflict("Görüşme bu işlem için uygun durumda değil (${current.title})", "meeting_state")
}

private fun meetingRow(id: UUID): ResultRow = Meetings.selectAll().where { Meetings.id eq id }.single()

private fun close(id: UUID, status: MeetingStatus, reason: String?, actor: UUID, now: Instant) {
    Meetings.update({ Meetings.id eq id }) {
        it[Meetings.status] = status.name
        it[closedReason] = reason
        it[closedBy] = actor
        it[updatedAt] = now
    }
}

private fun validateRange(start: Instant, end: Instant, now: Instant?) {
    ensure(end > start) { "Bitiş saati başlangıçtan sonra olmalı" }
    ensure(end - start <= 8.hours) { "Bir görüşme aralığı en fazla 8 saat olabilir" }
    if (now != null) ensure(start > now) { "Geçmiş bir zaman seçilemez" }
}

private fun cleanText(value: String?, max: Int, label: String): String? {
    val text = value?.trim()?.ifBlank { null } ?: return null
    ensure(text.length <= max) { "$label en fazla $max karakter olabilir" }
    return text
}

private fun childName(participantId: UUID): String = participantNames(listOf(participantId))[participantId].orEmpty()

/** "12.01.2027 14:00" (kurumun saat diliminde). */
private fun stamp(at: Instant, orgId: UUID): String {
    val t = at.toLocalDateTime(TimeZone.of(Access.organizationTimezone(orgId)))
    fun Int.p() = toString().padStart(2, '0')
    return "${t.dayOfMonth.p()}.${t.monthNumber.p()}.${t.year} ${t.hour.p()}:${t.minute.p()}"
}

/** Gönderilecek veli bildirimi (işlem bittikten sonra gönderilir). */
private class MeetingNotice(val recipients: Set<UUID>, val title: String, val body: String, val data: Map<String, String>) {
    suspend fun send(s: Services) = s.notifier.notify(recipients, NotificationType.MEETING, title, body, data)
}

/**
 * Bildirimin alıcıları: veli isteğiyse yalnızca isteyen veli (hâlâ çocuğa bağlı ve hesabı açıksa), personel
 * planladıysa çocuğun bütün açık hesaplı velileri.
 */
private fun notice(row: ResultRow, title: String, body: String): MeetingNotice {
    val participantId = row[Meetings.participantId]
    val guardians = Access.guardianIdsOf(listOf(participantId))
    val requester = row[Meetings.requestedBy]
    val recipients = if (requester != null) guardians.filter { it == requester }.toSet() else guardians
    return MeetingNotice(recipients, title, body, mapOf("participantId" to participantId.toString(), "meetingId" to row[Meetings.id].toString()))
}

// --------------------------------------------------------------------------------------------------------- dönüşüm

internal object MeetingMapper {

    fun one(row: ResultRow, ctx: UserContext): MeetingDto = dtos(listOf(row), ctx, detail = true).single()

    fun dtos(rows: List<ResultRow>, ctx: UserContext, detail: Boolean): List<MeetingDto> {
        if (rows.isEmpty()) return emptyList()
        val viewer = ctx.principal
        val staff = !viewer.isGuardian
        val ids = rows.map { it[Meetings.id] }
        val slots = MeetingSlots.selectAll().where { MeetingSlots.meetingId inList ids }
            .orderBy(MeetingSlots.position).groupBy { it[MeetingSlots.meetingId] }
        val children = Participants.select(Participants.id, Participants.firstName, Participants.lastName, Participants.groupId)
            .where { Participants.id inList rows.map { it[Meetings.participantId] } }.associateBy { it[Participants.id] }
        val groups = groupNames(children.values.map { it[Participants.groupId] })
        val names = userNames(rows.flatMap { listOf(it[Meetings.requestedBy], it[Meetings.handledBy], it[Meetings.recordedBy]) })
        val ownFollowUps = if (staff) followUps(MeetingFollowUps.selectAll().where { MeetingFollowUps.meetingId inList ids }.orderBy(MeetingFollowUps.position).toList())
            .groupBy { it.meetingId } else emptyMap()
        return rows.map { row ->
            val id = row[Meetings.id]
            val child = children.getValue(row[Meetings.participantId])
            val shared = row[Meetings.summarySharedAt]
            MeetingDto(
                id = id.toString(),
                participantId = row[Meetings.participantId].toString(),
                participantName = child.participantName,
                groupId = child[Participants.groupId].toString(),
                groupName = groups[child[Participants.groupId]],
                status = MeetingStatus.valueOf(row[Meetings.status]),
                topic = row[Meetings.topic],
                requestNote = row[Meetings.requestNote],
                slots = slots[id].orEmpty().map { MeetingSlotDto(it[MeetingSlots.id].toString(), it[MeetingSlots.startsAt], it[MeetingSlots.endsAt]) },
                startsAt = row[Meetings.startsAt],
                endsAt = row[Meetings.endsAt],
                location = row[Meetings.location],
                closedReason = row[Meetings.closedReason],
                requestedByName = row[Meetings.requestedBy]?.let { names[it] },
                requestedByMe = row[Meetings.requestedBy] == viewer.userId,
                handledByName = row[Meetings.handledBy]?.let { names[it] },
                handledByMe = row[Meetings.handledBy] == viewer.userId,
                createdAt = row[Meetings.createdAt],
                updatedAt = row[Meetings.updatedAt],
                // Veli özeti yalnızca paylaşıldıysa görür; personel taslağı da görür.
                summary = if (staff || shared != null) row[Meetings.summary] else null,
                summarySharedAt = shared,
                record = if (!staff) null else MeetingRecordDto(
                    heldAt = row[Meetings.heldAt],
                    attendees = row[Meetings.attendees],
                    notes = row[Meetings.notes],
                    decisions = row[Meetings.decisions],
                    followUps = ownFollowUps[id.toString()].orEmpty(),
                    carriedFollowUps = if (detail) carried(row) else emptyList(),
                    recordedByName = row[Meetings.recordedBy]?.let { names[it] },
                    recordedAt = row[Meetings.recordedAt],
                ),
            )
        }
    }

    /** Aynı çocuğun önceki görüşmelerinden açık kalan maddeler ve bu görüşmede yapıldı işaretlenenler. */
    private fun carried(row: ResultRow): List<MeetingFollowUpDto> {
        val id = row[Meetings.id]
        val created = row[Meetings.createdAt]
        val items = MeetingFollowUps.join(Meetings, JoinType.INNER, MeetingFollowUps.meetingId, Meetings.id)
            .select(MeetingFollowUps.columns)
            .where {
                (MeetingFollowUps.participantId eq row[Meetings.participantId]) and (MeetingFollowUps.meetingId neq id) and
                    (Meetings.createdAt lessEq created) and
                    (MeetingFollowUps.doneAt.isNull() or (MeetingFollowUps.doneInMeetingId eq id))
            }
            .orderBy(MeetingFollowUps.createdAt to SortOrder.ASC, MeetingFollowUps.position to SortOrder.ASC)
            .toList()
        return followUps(items)
    }

    fun followUps(rows: List<ResultRow>): List<MeetingFollowUpDto> {
        if (rows.isEmpty()) return emptyList()
        val names = userNames(rows.map { it[MeetingFollowUps.doneBy] })
        val meetingAt = Meetings.select(Meetings.id, Meetings.heldAt, Meetings.startsAt, Meetings.createdAt)
            .where { Meetings.id inList rows.map { it[MeetingFollowUps.meetingId] }.toSet() }
            .associate { it[Meetings.id] to (it[Meetings.heldAt] ?: it[Meetings.startsAt] ?: it[Meetings.createdAt]) }
        return rows.map {
            MeetingFollowUpDto(
                id = it[MeetingFollowUps.id].toString(),
                meetingId = it[MeetingFollowUps.meetingId].toString(),
                text = it[MeetingFollowUps.text],
                done = it[MeetingFollowUps.doneAt] != null,
                doneAt = it[MeetingFollowUps.doneAt],
                doneByName = it[MeetingFollowUps.doneBy]?.let { u -> names[u] },
                meetingAt = meetingAt[it[MeetingFollowUps.meetingId]],
            )
        }
    }
}
