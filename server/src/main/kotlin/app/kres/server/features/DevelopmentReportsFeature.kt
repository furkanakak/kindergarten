package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import java.util.UUID

/*
 * Gelişim takibi ve müdür raporları.
 *
 * Gelişim: öğretmen bir çocuğu bir tarihte alan alan (motor, dil, bilişsel, sosyal-duygusal, öz bakım) değerlendirir.
 * Aynı gün için yeniden kaydedilirse o günün değerlendirmesi yenilenir. Veli kendi çocuğununkini görür.
 *
 * Raporlar yalnızca okuma yapar ve kişinin çocuk kapsamına uyar (servis gibi dar kapsamlı roller rapor iznine zaten sahip değil).
 */
fun ApiRegistry.developmentReportsFeature(s: Services) {

    // ---------- Gelişim ----------

    handle(Api.participantDevelopment) {
        val participantId = pathId("participantId")
        dbQuery {
            Access.requireParticipant(context, participantId)
            Development.assessments { DevelopmentAssessments.participantId eq participantId }
        }
    }

    handle(Api.saveDevelopment) {
        val participantId = pathId("participantId")
        val req = body
        ensure(req.items.isNotEmpty()) { "En az bir alan değerlendirilmeli" }
        ensure(req.items.map { it.domain }.toSet().size == req.items.size) { "Her alan bir kez değerlendirilir" }
        val items = req.items.map { it.copy(note = it.note?.trim()?.ifBlank { null }) }
        ensure(items.all { (it.note?.length ?: 0) <= SaveDevelopmentRequest.MAX_NOTE }) { "Not en fazla ${SaveDevelopmentRequest.MAX_NOTE} karakter olabilir" }
        dbQuery {
            Access.requireActiveParticipant(context, participantId)
            ensure(req.assessedOn <= s.clock.today(orgTimezone(user))) { "İleri tarihli değerlendirme girilemez" }
            val existing = DevelopmentAssessments.select(DevelopmentAssessments.id)
                .where { (DevelopmentAssessments.participantId eq participantId) and (DevelopmentAssessments.assessedOn eq req.assessedOn) }
                .singleOrNull()?.get(DevelopmentAssessments.id)
            val id = existing ?: UUID.randomUUID()
            if (existing == null) {
                DevelopmentAssessments.insert {
                    it[DevelopmentAssessments.id] = id
                    it[DevelopmentAssessments.participantId] = participantId
                    it[assessedOn] = req.assessedOn
                    it[assessedBy] = user.userId
                    it[updatedAt] = s.clock.now()
                }
            } else {
                DevelopmentAssessments.update({ DevelopmentAssessments.id eq id }) {
                    it[assessedBy] = user.userId
                    it[updatedAt] = s.clock.now()
                }
                DevelopmentItems.deleteWhere { assessmentId eq id }
            }
            DevelopmentItems.batchInsert(items) { item ->
                this[DevelopmentItems.assessmentId] = id
                this[DevelopmentItems.domain] = item.domain.name
                this[DevelopmentItems.level] = item.level.name
                this[DevelopmentItems.note] = item.note
            }
            Development.assessments { DevelopmentAssessments.id eq id }.single()
        }
    }

    handle(Api.deleteDevelopment) {
        val assessmentId = pathId("assessmentId")
        dbQuery {
            val row = DevelopmentAssessments.selectAll().where { DevelopmentAssessments.id eq assessmentId }.singleOrNull()
                ?: notFound("Değerlendirme bulunamadı")
            Access.requireParticipant(context, row[DevelopmentAssessments.participantId])
            DevelopmentAssessments.deleteWhere { id eq assessmentId }
        }
        OkResponse()
    }

    // ---------- Raporlar ----------

    handle(Api.attendanceReport) {
        dbQuery {
            val range = Reports.range(this@handle, s.clock.today(orgTimezone(user)))
            val children = Reports.children(context, queryId("groupId"))
            val counts = Attendance.select(Attendance.participantId, Attendance.status)
                .where { (Attendance.participantId inList children.map { it[Participants.id] }) and (Attendance.day.between(range.first, range.second)) }
                .groupBy({ it[Attendance.participantId] }, { AttendanceStatus.valueOf(it[Attendance.status]) })
            val rows = children.map { child ->
                val statuses = counts[child[Participants.id]].orEmpty().filter { it != AttendanceStatus.UNKNOWN }
                val present = statuses.count { it == AttendanceStatus.PRESENT }
                AttendanceReportRowDto(
                    participantId = child[Participants.id].toString(),
                    participantName = child.participantName,
                    groupId = child[Groups.id].toString(),
                    groupName = child[Groups.name],
                    schoolDays = statuses.size,
                    present = present,
                    absent = statuses.count { it == AttendanceStatus.ABSENT },
                    reportedAbsent = statuses.count { it == AttendanceStatus.REPORTED_ABSENT },
                    attendanceRate = Reports.percent(present, statuses.size),
                )
            }
            AttendanceReportDto(
                from = range.first, to = range.second, rows = rows,
                averageRate = Reports.percent(rows.sumOf { it.present }, rows.sumOf { it.schoolDays }),
            )
        }
    }

    handle(Api.feeReport) {
        dbQuery {
            val current = FeeMonth.of(s.clock.today(orgTimezone(user)))
            val to = query("to")?.let(FeeMonth::parse) ?: current
            val from = query("from")?.let(FeeMonth::parse) ?: to.minus(DatePeriod(months = 5))
            ensure(from <= to) { "Başlangıç ayı bitişten sonra olamaz" }
            ensure(from.plus(DatePeriod(months = Reports.MAX_FEE_MONTHS)) > to) { "En fazla ${Reports.MAX_FEE_MONTHS} aylık rapor alınabilir" }
            val months = generateSequence(from) { it.plus(DatePeriod(months = 1)) }.takeWhile { it <= to }
                .map { FeeLedger.monthSummary(s, user.orgId, it) }.toList()
            FeeReportDto(
                months = months,
                expectedKurus = months.sumOf { it.expectedKurus },
                collectedKurus = months.sumOf { it.collectedKurus },
                outstandingKurus = months.sumOf { it.outstandingKurus },
            )
        }
    }

    handle(Api.developmentReport) {
        dbQuery {
            val range = Reports.range(this@handle, s.clock.today(orgTimezone(user)))
            val children = Reports.children(context, queryId("groupId"))
            // Dönem içindeki son değerlendirme.
            val latest = Development.assessments {
                (DevelopmentAssessments.participantId inList children.map { it[Participants.id] }) and
                    DevelopmentAssessments.assessedOn.between(range.first, range.second)
            }.groupBy { it.participantId }.mapValues { (_, list) -> list.maxBy { it.assessedOn } }
            val rows = children.map { child ->
                val assessment = latest[child[Participants.id].toString()]
                DevelopmentReportRowDto(
                    participantId = child[Participants.id].toString(),
                    participantName = child.participantName,
                    groupName = child[Groups.name],
                    assessedOn = assessment?.assessedOn,
                    levels = assessment?.items?.associate { it.domain to it.level }.orEmpty(),
                )
            }
            val averages = DevelopmentDomain.entries.mapNotNull { domain ->
                val scores = rows.mapNotNull { it.levels[domain]?.score }
                if (scores.isEmpty()) null else domain to Math.round(scores.average() * 100) / 100.0
            }.toMap()
            DevelopmentReportDto(
                from = range.first, to = range.second, rows = rows, domainAverages = averages,
                assessedCount = rows.count { it.assessedOn != null },
                notAssessedCount = rows.count { it.assessedOn == null },
            )
        }
    }
}

private object Development {
    fun assessments(where: SqlExpressionBuilder.() -> Op<Boolean>): List<DevelopmentAssessmentDto> {
        val rows = DevelopmentAssessments.selectAll().where(where)
            .orderBy(DevelopmentAssessments.assessedOn, SortOrder.DESC).toList()
        val items = DevelopmentItems.selectAll().where { DevelopmentItems.assessmentId inList rows.map { it[DevelopmentAssessments.id] } }
            .groupBy({ it[DevelopmentItems.assessmentId] }) {
                DevelopmentItemDto(DevelopmentDomain.valueOf(it[DevelopmentItems.domain]), DevelopmentLevel.valueOf(it[DevelopmentItems.level]), it[DevelopmentItems.note])
            }
        val names = userNames(rows.map { it[DevelopmentAssessments.assessedBy] })
        return rows.map {
            DevelopmentAssessmentDto(
                id = it[DevelopmentAssessments.id].toString(),
                participantId = it[DevelopmentAssessments.participantId].toString(),
                assessedOn = it[DevelopmentAssessments.assessedOn],
                items = items[it[DevelopmentAssessments.id]].orEmpty().sortedBy { item -> item.domain.ordinal },
                assessedByName = it[DevelopmentAssessments.assessedBy]?.let { u -> names[u] },
                updatedAt = it[DevelopmentAssessments.updatedAt],
            )
        }
    }
}

private object Reports {
    const val MAX_RANGE_DAYS = 366
    const val MAX_FEE_MONTHS = 24

    /** `from` / `to` sorgusu; verilmezse ayın başından bugüne. */
    fun range(call: ApiCall<*>, today: LocalDate): Pair<LocalDate, LocalDate> {
        val to = call.queryDate("to") ?: today
        val from = call.queryDate("from") ?: LocalDate(to.year, to.monthNumber, 1)
        ensure(from <= to) { "Başlangıç tarihi bitişten sonra olamaz" }
        ensure(from.plus(DatePeriod(days = MAX_RANGE_DAYS)) > to) { "En fazla $MAX_RANGE_DAYS günlük rapor alınabilir" }
        return from to to
    }

    /** Kişinin görebildiği aktif çocuklar (grup verilirse yalnızca o grup), sınıf ve ada göre sıralı. */
    fun children(ctx: UserContext, groupId: UUID?): List<ResultRow> {
        if (groupId != null) Access.requireStaffGroup(ctx, groupId)
        val scope = Access.staffChildScope(ctx)
        return Participants.join(Groups, JoinType.INNER, Participants.groupId, Groups.id)
            .selectAll()
            .where {
                var op = (Participants.orgId eq ctx.principal.orgId) and (Participants.active eq true)
                if (groupId != null) op = op and (Participants.groupId eq groupId)
                if (scope != null) op = op and (Participants.id inList scope)
                op
            }
            .orderBy(Groups.name to SortOrder.ASC, Participants.firstName to SortOrder.ASC).toList()
    }

    fun percent(part: Int, total: Int): Int = if (total == 0) 0 else Math.round(part * 100.0 / total).toInt()
}
