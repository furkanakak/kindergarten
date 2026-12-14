package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import kotlinx.datetime.LocalDate
import org.jetbrains.exposed.sql.*
import java.util.UUID

/*
 * Aidat takibi (ilk sürüm): kurum dönem açar, her aktif çocuğa borç yazılır, personel "ödendi" işaretler.
 * Son ödeme tarihi geçen ödenmemiş borç "gecikmiş" sayılır. Hatırlatma uygulama bildirimiyle gider.
 * Uygulama içinden ödeme (tahsilat) sonraki aşamada; o zaman yalnızca "ödendi" işaretini ödeme kuruluşu koyar.
 *
 * Erişim: sözleşmedeki FEES izni (müdür, muhasebe). Veli yalnızca kendi çocuğunun borcunu görür.
 */
fun ApiRegistry.feesFeature(s: Services) {

    handle(Api.feePeriods) {
        dbQuery {
            val today = s.clock.today(orgTimezone(user))
            val periods = FeePeriods.selectAll().where { FeePeriods.orgId eq user.orgId }
                .orderBy(FeePeriods.dueDate, SortOrder.DESC).toList()
            val charges = FeeCharges.selectAll().where { FeeCharges.periodId inList periods.map { it[FeePeriods.id] } }
                .groupBy { it[FeeCharges.periodId] }
            periods.map { p ->
                val statuses = charges[p[FeePeriods.id]].orEmpty().map { statusOf(it, p[FeePeriods.dueDate], today) }
                FeePeriodDto(
                    id = p[FeePeriods.id].toString(),
                    name = p[FeePeriods.name],
                    amountKurus = p[FeePeriods.amountKurus],
                    dueDate = p[FeePeriods.dueDate],
                    paidCount = statuses.count { it == FeeStatus.PAID },
                    unpaidCount = statuses.count { it == FeeStatus.UNPAID },
                    overdueCount = statuses.count { it == FeeStatus.OVERDUE },
                )
            }
        }
    }

    handle(Api.createFeePeriod) {
        val req = body
        ensure(req.name.isNotBlank()) { "Dönem adı gerekli (ör. Ocak 2027)" }
        ensure(req.amountKurus > 0) { "Tutar sıfırdan büyük olmalı" }
        val periodId = dbQuery {
            val id = UUID.randomUUID()
            FeePeriods.insert {
                it[FeePeriods.id] = id
                it[orgId] = user.orgId
                it[name] = req.name.trim()
                it[amountKurus] = req.amountKurus
                it[dueDate] = req.dueDate
                it[createdAt] = s.clock.now()
            }
            val children = Participants.select(Participants.id)
                .where { (Participants.orgId eq user.orgId) and (Participants.active eq true) }.map { it[Participants.id] }
            FeeCharges.batchInsert(children) { pid ->
                this[FeeCharges.id] = UUID.randomUUID()
                this[FeeCharges.periodId] = id
                this[FeeCharges.participantId] = pid
                this[FeeCharges.amountKurus] = req.amountKurus
            }
            id
        }
        dbQuery { periodSummary(s, user.orgId, periodId) }
    }

    handle(Api.feeCharges) {
        val status = query("status")?.let { v -> FeeStatus.entries.find { it.name == v } ?: badRequest("status PAID, UNPAID ya da OVERDUE olmalı") }
        dbQuery {
            val periodId = queryId("periodId")
            chargeDtos(s, user.orgId) { if (periodId != null) FeeCharges.periodId eq periodId else Op.TRUE }
                .filter { status == null || it.status == status }
                .sortedWith(compareBy({ it.status != FeeStatus.OVERDUE }, { it.groupName }, { it.participantName }))
        }
    }

    handle(Api.setPayment) {
        val chargeId = pathId("chargeId")
        val req = body
        dbQuery {
            requireCharge(user.orgId, chargeId)
            FeeCharges.update({ FeeCharges.id eq chargeId }) {
                it[paidAt] = if (req.paid) s.clock.now() else null
                it[paymentNote] = req.note?.trim()?.ifBlank { null }
                it[recordedBy] = user.userId
            }
            chargeDtos(s, user.orgId) { FeeCharges.id eq chargeId }.single()
        }
    }

    handle(Api.feeTemplates) {
        dbQuery {
            MessageTemplates.selectAll().where { MessageTemplates.orgId eq user.orgId }.orderBy(MessageTemplates.title)
                .map { MessageTemplateDto(it[MessageTemplates.id].toString(), it[MessageTemplates.title], it[MessageTemplates.body]) }
        }
    }

    handle(Api.sendFeeReminder) {
        val req = body
        ensure(req.body.isNotBlank()) { "Mesaj metni gerekli" }
        val targets = dbQuery {
            val ids = req.chargeIds.map { parseUuid(it, "chargeId") }
            val charges = if (ids.isEmpty()) chargeDtos(s, user.orgId) { Op.TRUE }.filter { it.status == FeeStatus.OVERDUE }
            else chargeDtos(s, user.orgId) { FeeCharges.id inList ids }.also { ensure(it.size == ids.size) { "Borç bulunamadı" } }
            ensure(charges.none { it.status == FeeStatus.PAID }) { "Ödenmiş borca hatırlatma gönderilemez" }

            val guardians = Guardianships.join(Users, JoinType.INNER, Guardianships.userId, Users.id)
                .select(Guardianships.participantId, Users.id, Users.displayName)
                .where { Guardianships.participantId inList charges.map { UUID.fromString(it.participantId) } }
                .groupBy({ it[Guardianships.participantId] }, { it[Users.id] to it[Users.displayName] })

            FeeCharges.update({ FeeCharges.id inList charges.map { UUID.fromString(it.id) } }) { it[lastReminderAt] = s.clock.now() }
            charges.map { it to guardians[UUID.fromString(it.participantId)].orEmpty() }
        }
        var notified = 0
        targets.forEach { (charge, guardians) ->
            guardians.forEach { (guardianId, guardianName) ->
                val text = req.body
                    .replace("{veli}", guardianName)
                    .replace("{cocuk}", charge.participantName)
                    .replace("{donem}", charge.periodName)
                    .replace("{tutar}", formatTry(charge.amountKurus))
                    .replace("{sonOdeme}", formatDate(charge.dueDate))
                s.notifier.notify(listOf(guardianId), NotificationType.FEE_REMINDER, req.title, text, mapOf("participantId" to charge.participantId, "chargeId" to charge.id))
                notified++
            }
        }
        SendFeeReminderResponse(notifiedGuardians = notified, charges = targets.size)
    }

    handle(Api.participantFees) {
        val participantId = pathId("participantId")
        dbQuery {
            Access.requireParticipant(context, participantId)
            chargeDtos(s, user.orgId) { FeeCharges.participantId eq participantId }.sortedByDescending { it.dueDate }
        }
    }
}

private fun statusOf(charge: ResultRow, dueDate: LocalDate, today: LocalDate) = when {
    charge[FeeCharges.paidAt] != null -> FeeStatus.PAID
    dueDate < today -> FeeStatus.OVERDUE
    else -> FeeStatus.UNPAID
}

private fun requireCharge(orgId: UUID, chargeId: UUID) {
    FeeCharges.join(FeePeriods, JoinType.INNER, FeeCharges.periodId, FeePeriods.id)
        .select(FeeCharges.id).where { (FeeCharges.id eq chargeId) and (FeePeriods.orgId eq orgId) }
        .singleOrNull() ?: notFound("Borç bulunamadı")
}

private fun chargeDtos(s: Services, orgId: UUID, where: SqlExpressionBuilder.() -> Op<Boolean>): List<FeeChargeDto> {
    val today = s.clock.today(Access.organizationTimezone(orgId))
    val rows = FeeCharges
        .join(FeePeriods, JoinType.INNER, FeeCharges.periodId, FeePeriods.id)
        .join(Participants, JoinType.INNER, FeeCharges.participantId, Participants.id)
        .join(Groups, JoinType.INNER, Participants.groupId, Groups.id)
        .selectAll().where { (FeePeriods.orgId eq orgId) and where() }
        .toList()
    return rows.map {
        FeeChargeDto(
            id = it[FeeCharges.id].toString(),
            periodId = it[FeePeriods.id].toString(),
            periodName = it[FeePeriods.name],
            participantId = it[Participants.id].toString(),
            participantName = it.participantName,
            groupName = it[Groups.name],
            amountKurus = it[FeeCharges.amountKurus],
            dueDate = it[FeePeriods.dueDate],
            status = statusOf(it, it[FeePeriods.dueDate], today),
            paidAt = it[FeeCharges.paidAt],
            paymentNote = it[FeeCharges.paymentNote],
            lastReminderAt = it[FeeCharges.lastReminderAt],
        )
    }
}

private fun periodSummary(s: Services, orgId: UUID, periodId: UUID): FeePeriodDto {
    val p = FeePeriods.selectAll().where { FeePeriods.id eq periodId }.single()
    val statuses = chargeDtos(s, orgId) { FeeCharges.periodId eq periodId }.map { it.status }
    return FeePeriodDto(
        p[FeePeriods.id].toString(), p[FeePeriods.name], p[FeePeriods.amountKurus], p[FeePeriods.dueDate],
        statuses.count { it == FeeStatus.PAID }, statuses.count { it == FeeStatus.UNPAID }, statuses.count { it == FeeStatus.OVERDUE },
    )
}

/** 1250000 → "₺12.500,00" */
fun formatTry(kurus: Long): String {
    val lira = kurus / 100
    val rest = (kurus % 100).toString().padStart(2, '0')
    val grouped = lira.toString().reversed().chunked(3).joinToString(".").reversed()
    return "₺$grouped,$rest"
}

/** 2027-01-05 → "05.01.2027" */
fun formatDate(date: LocalDate): String =
    "${date.dayOfMonth.toString().padStart(2, '0')}.${date.monthNumber.toString().padStart(2, '0')}.${date.year}"
