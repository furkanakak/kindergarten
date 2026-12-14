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

/** Eski "ödenmedi" işaretinin ödemeleri iptal ederken yazdığı gerekçe. */
private const val UNPAID_REASON = "Ödenmedi olarak işaretlendi"

/*
 * Aidat TAKİBİ. Para uygulama dışında alınır (nakit, havale, kart); burada kaydedilir. Ödeme entegrasyonu yoktur.
 *
 *  - Plan: çocuk başına aylık tutar ve ödeme günü ([FeePlans]).
 *  - Ay: "ayı oluştur" planı süren her çocuğa o ayın borcunu yazar; tekrar çağrılırsa yalnızca eksikleri yazar.
 *  - Tek seferlik dönem (ör. kayıt ücreti): bütün aktif çocuklara aynı tutar (eski "dönem aç").
 *  - Ödeme: tarih, yöntem, not; kısmi ödeme olur. Durum ödemelerden hesaplanır ([FeeLedger.status]).
 *  - Hatırlat: gecikenlerin velilerine uygulama bildirimi.
 *
 * Erişim: muhasebe paketi (FEES; müdür kendiliğinden). Veli yalnızca kendi çocuğunun borcunu görür.
 */
fun ApiRegistry.feesFeature(s: Services) {

    fun ApiCall<*>.today(): LocalDate = s.clock.today(orgTimezone(user))

    // ---------- Dönemler ve borçlar ----------

    handle(Api.feePeriods) {
        dbQuery {
            val periods = FeePeriods.selectAll().where { FeePeriods.orgId eq user.orgId }
                .orderBy(FeePeriods.dueDate, SortOrder.DESC).toList()
            val charges = FeeLedger.charges(s, user.orgId) { FeeCharges.periodId inList periods.map { it[FeePeriods.id] } }
                .groupBy { it.periodId }
            periods.map { FeeLedger.periodDto(it, charges[it[FeePeriods.id].toString()].orEmpty()) }
        }
    }

    handle(Api.createFeePeriod) {
        val req = body
        ensure(req.name.isNotBlank()) { "Dönem adı gerekli (ör. Kayıt ücreti 2027)" }
        ensure(req.amountKurus > 0) { "Tutar sıfırdan büyük olmalı" }
        dbQuery {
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
                this[FeeCharges.dueDate] = req.dueDate
            }
            val period = FeePeriods.selectAll().where { FeePeriods.id eq id }.single()
            FeeLedger.periodDto(period, FeeLedger.charges(s, user.orgId) { FeeCharges.periodId eq id })
        }
    }

    handle(Api.feeCharges) {
        val status = query("status")?.let { v -> FeeStatus.entries.find { it.name == v } ?: badRequest("status PAID, UNPAID ya da OVERDUE olmalı") }
        dbQuery {
            val periodId = queryId("periodId")
            FeeLedger.charges(s, user.orgId) { if (periodId != null) FeeCharges.periodId eq periodId else Op.TRUE }
                .filter { status == null || it.status == status }
                .sortedWith(compareBy({ it.status != FeeStatus.OVERDUE }, { it.groupName }, { it.participantName }))
        }
    }

    handle(Api.participantFees) {
        val participantId = pathId("participantId")
        dbQuery {
            Access.requireParticipant(context, participantId)
            FeeLedger.charges(s, user.orgId) { FeeCharges.participantId eq participantId }.sortedByDescending { it.dueDate }
        }
    }

    // ---------- Ödemeler ----------

    handle(Api.recordPayment) {
        val chargeId = pathId("chargeId")
        val req = body
        ensure(req.amountKurus > 0) { "Tutar sıfırdan büyük olmalı" }
        val note = req.note?.trim()?.ifBlank { null }
        ensure(note == null || note.length <= FeeLedger.MAX_NOTE) { "Not en fazla ${FeeLedger.MAX_NOTE} karakter olabilir" }
        dbQuery {
            val charge = FeeLedger.charges(s, user.orgId) { FeeCharges.id eq chargeId }.singleOrNull() ?: notFound("Borç bulunamadı")
            ensure(req.paidOn <= today()) { "İleri tarihli ödeme girilemez" }
            if (req.amountKurus > charge.remainingKurus) {
                conflict("Ödeme kalan tutarı (${formatTry(charge.remainingKurus)}) aşıyor", "payment_exceeds_balance")
            }
            val now = s.clock.now()
            val paymentId = FeeLedger.addPayment(chargeId, req.amountKurus, req.paidOn, req.method, note, user.userId, now)
            RecordAuditLog.write(
                context, AuditEntity.FEE_PAYMENT, paymentId, AuditAction.CREATED, now, UUID.fromString(charge.participantId),
                "${formatTry(req.amountKurus)}, ${req.paidOn}${req.method?.let { ", ${it.title}" }.orEmpty()}",
            )
            FeeLedger.charges(s, user.orgId) { FeeCharges.id eq chargeId }.single()
        }
    }

    /** Yanlış girilen ödeme silinmez: iptal edilir, toplamlardan düşer, gerekçesiyle listede ve işlem kaydında kalır. */
    handle(Api.cancelPayment) {
        val paymentId = pathId("paymentId")
        val reason = RecordAuditLog.cancelReason(body)
        dbQuery {
            val row = FeePayments.join(FeeCharges, JoinType.INNER, FeePayments.chargeId, FeeCharges.id)
                .join(FeePeriods, JoinType.INNER, FeeCharges.periodId, FeePeriods.id)
                .select(FeePayments.id, FeePayments.chargeId, FeePayments.amountKurus, FeePayments.cancelledAt, FeeCharges.participantId)
                .where { (FeePayments.id eq paymentId) and (FeePeriods.orgId eq user.orgId) }
                .singleOrNull() ?: notFound("Ödeme bulunamadı")
            if (row[FeePayments.cancelledAt] != null) conflict("Bu ödeme zaten iptal edilmiş", "already_cancelled")
            val now = s.clock.now()
            FeeLedger.cancelPayment(paymentId, reason, user.userId, now)
            RecordAuditLog.write(
                context, AuditEntity.FEE_PAYMENT, paymentId, AuditAction.CANCELLED, now, row[FeeCharges.participantId],
                "${formatTry(row[FeePayments.amountKurus])}: $reason",
            )
            FeeLedger.charges(s, user.orgId) { FeeCharges.id eq row[FeePayments.chargeId] }.single()
        }
    }

    /** Eski uç nokta: "ödendi" kalan tutarı bugünün tarihiyle tek ödeme olarak yazar, "ödenmedi" ödemeleri iptal eder. */
    handle(Api.setPayment) {
        val chargeId = pathId("chargeId")
        val req = body
        dbQuery {
            val charge = FeeLedger.charges(s, user.orgId) { FeeCharges.id eq chargeId }.singleOrNull() ?: notFound("Borç bulunamadı")
            val now = s.clock.now()
            val participantId = UUID.fromString(charge.participantId)
            if (req.paid) {
                if (charge.remainingKurus > 0) {
                    val id = FeeLedger.addPayment(chargeId, charge.remainingKurus, today(), null, req.note?.trim()?.ifBlank { null }, user.userId, now)
                    RecordAuditLog.write(context, AuditEntity.FEE_PAYMENT, id, AuditAction.CREATED, now, participantId, formatTry(charge.remainingKurus))
                }
            } else {
                charge.payments.filter { it.cancelledAt == null }.forEach { p ->
                    val id = UUID.fromString(p.id)
                    FeeLedger.cancelPayment(id, UNPAID_REASON, user.userId, now)
                    RecordAuditLog.write(context, AuditEntity.FEE_PAYMENT, id, AuditAction.CANCELLED, now, participantId, "${formatTry(p.amountKurus)}: $UNPAID_REASON")
                }
            }
            FeeLedger.charges(s, user.orgId) { FeeCharges.id eq chargeId }.single()
        }
    }

    // ---------- Aylık plan ----------

    handle(Api.feePlans) {
        dbQuery {
            val children = Participants.join(Groups, JoinType.INNER, Participants.groupId, Groups.id)
                .selectAll().where { (Participants.orgId eq user.orgId) and (Participants.active eq true) }
                .orderBy(Groups.name to SortOrder.ASC, Participants.firstName to SortOrder.ASC).toList()
            val plans = FeePlans.selectAll().where { FeePlans.participantId inList children.map { it[Participants.id] } }
                .associateBy { it[FeePlans.participantId] }
            children.map { FeeLedger.planDto(it, plans[it[Participants.id]]) }
        }
    }

    handle(Api.saveFeePlan) {
        val participantId = pathId("participantId")
        val req = body
        ensure(req.amountKurus > 0) { "Tutar sıfırdan büyük olmalı" }
        ensure(req.dueDay in 1..28) { "Ödeme günü 1-28 arasında olmalı (her ayda bulunsun)" }
        val note = req.note?.trim()?.ifBlank { null }
        ensure(note == null || note.length <= FeeLedger.MAX_NOTE) { "Not en fazla ${FeeLedger.MAX_NOTE} karakter olabilir" }
        dbQuery {
            val child = Access.requireActiveParticipant(context, participantId)
            val start = req.startMonth?.let { FeeMonth.parse(it) } ?: FeeMonth.of(today())
            FeePlans.upsert {
                it[FeePlans.participantId] = participantId
                it[amountKurus] = req.amountKurus
                it[dueDay] = req.dueDay
                it[startMonth] = start
                it[FeePlans.note] = note
                it[updatedBy] = user.userId
                it[updatedAt] = s.clock.now()
            }
            val withGroup = Participants.join(Groups, JoinType.INNER, Participants.groupId, Groups.id)
                .selectAll().where { Participants.id eq child[Participants.id] }.single()
            FeeLedger.planDto(withGroup, FeePlans.selectAll().where { FeePlans.participantId eq participantId }.single())
        }
    }

    handle(Api.endFeePlan) {
        val participantId = pathId("participantId")
        dbQuery {
            Access.requireParticipant(context, participantId)
            FeePlans.deleteWhere { FeePlans.participantId eq participantId }
        }
        OkResponse()
    }

    // ---------- Ay ----------

    handle(Api.feeMonth) {
        val month = FeeMonth.parse(pathString("month"))
        dbQuery { FeeLedger.monthSummary(s, user.orgId, month) }
    }

    handle(Api.generateFeeMonth) {
        val month = FeeMonth.parse(pathString("month"))
        dbQuery {
            val limit = FeeMonth.of(today()).plus(DatePeriod(months = FeeLedger.MAX_MONTHS_AHEAD))
            ensure(month <= limit) { "En fazla ${FeeLedger.MAX_MONTHS_AHEAD} ay ilerisi oluşturulabilir" }
            FeeLedger.generate(s, user.orgId, month)
            FeeLedger.monthSummary(s, user.orgId, month)
        }
    }

    // ---------- Hatırlatma ----------

    handle(Api.feeTemplates) {
        dbQuery {
            MessageTemplates.selectAll()
                .where { (MessageTemplates.orgId eq user.orgId) and (MessageTemplates.category eq TemplateCategory.FEE.name) }
                .orderBy(MessageTemplates.title)
                .map { MessageTemplateDto(it[MessageTemplates.id].toString(), it[MessageTemplates.title], it[MessageTemplates.body], TemplateCategory.FEE) }
        }
    }

    handle(Api.sendFeeReminder) {
        val req = body
        ensure(req.body.isNotBlank()) { "Mesaj metni gerekli" }
        val targets = dbQuery {
            val ids = req.chargeIds.map { parseUuid(it, "chargeId") }
            val charges = if (ids.isEmpty()) FeeLedger.charges(s, user.orgId) { Op.TRUE }.filter { it.status == FeeStatus.OVERDUE }
            else FeeLedger.charges(s, user.orgId) { FeeCharges.id inList ids }.also { ensure(it.size == ids.size) { "Borç bulunamadı" } }
            ensure(charges.none { it.status == FeeStatus.PAID }) { "Ödenmiş borca hatırlatma gönderilemez" }

            val guardians = Guardianships.join(Users, JoinType.INNER, Guardianships.userId, Users.id)
                .select(Guardianships.participantId, Users.id, Users.displayName)
                .where { (Guardianships.participantId inList charges.map { UUID.fromString(it.participantId) }) and (Users.active eq true) }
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
                    .replace("{kalan}", formatTry(charge.remainingKurus))
                    .replace("{sonOdeme}", formatDate(charge.dueDate))
                s.notifier.notify(listOf(guardianId), NotificationType.FEE_REMINDER, req.title, text, mapOf("participantId" to charge.participantId, "chargeId" to charge.id))
                notified++
            }
        }
        SendFeeReminderResponse(notifiedGuardians = notified, charges = targets.size)
    }
}

/** "2027-01" ↔ 2027-01-01. Aylar her yerde ayın ilk günüyle tutulur. */
object FeeMonth {
    val NAMES = listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")
    private val PATTERN = Regex("^(\\d{4})-(\\d{2})$")

    fun parse(value: String): LocalDate {
        val match = PATTERN.matchEntire(value.trim()) ?: badRequest("Ay YYYY-AA biçiminde olmalı (ör. 2027-01)")
        val (year, month) = match.destructured
        ensure(month.toInt() in 1..12) { "Ay 01-12 arasında olmalı" }
        return LocalDate(year.toInt(), month.toInt(), 1)
    }

    fun of(date: LocalDate): LocalDate = LocalDate(date.year, date.monthNumber, 1)
    fun format(month: LocalDate): String = "${month.year}-${month.monthNumber.toString().padStart(2, '0')}"
    fun title(month: LocalDate): String = "${NAMES[month.monthNumber - 1]} ${month.year}"
}

/** Borçların, ödemelerin ve ay özetlerinin hesabı. Hepsi bir `dbQuery` içinden çağrılır. */
object FeeLedger {
    const val MAX_NOTE = 300
    const val MAX_MONTHS_AHEAD = 3

    fun status(amount: Long, paid: Long, dueDate: LocalDate, today: LocalDate): FeeStatus = when {
        paid >= amount -> FeeStatus.PAID
        dueDate < today -> FeeStatus.OVERDUE
        else -> FeeStatus.UNPAID
    }

    fun addPayment(chargeId: UUID, amount: Long, paidOn: LocalDate, method: PaymentMethod?, note: String?, by: UUID, now: kotlinx.datetime.Instant): UUID {
        val paymentId = UUID.randomUUID()
        FeePayments.insert {
            it[id] = paymentId
            it[FeePayments.chargeId] = chargeId
            it[amountKurus] = amount
            it[FeePayments.paidOn] = paidOn
            it[FeePayments.method] = method?.name
            it[FeePayments.note] = note
            it[recordedBy] = by
            it[recordedAt] = now
        }
        return paymentId
    }

    fun cancelPayment(paymentId: UUID, reason: String, by: UUID, now: kotlinx.datetime.Instant) {
        FeePayments.update({ FeePayments.id eq paymentId }) {
            it[cancelledAt] = now
            it[cancelledBy] = by
            it[cancelReason] = reason
        }
    }

    fun charges(s: Services, orgId: UUID, where: SqlExpressionBuilder.() -> Op<Boolean>): List<FeeChargeDto> {
        val today = s.clock.today(Access.organizationTimezone(orgId))
        val rows = FeeCharges
            .join(FeePeriods, JoinType.INNER, FeeCharges.periodId, FeePeriods.id)
            .join(Participants, JoinType.INNER, FeeCharges.participantId, Participants.id)
            .join(Groups, JoinType.INNER, Participants.groupId, Groups.id)
            // Silinen çocuğun borçları hiçbir listede, toplamda ya da hatırlatmada yer almaz (geri alınırsa döner).
            .selectAll().where { (FeePeriods.orgId eq orgId) and Participants.deletedAt.isNull() and where() }
            .toList()
        val payments = paymentsOf(rows.map { it[FeeCharges.id] })
        return rows.map {
            val id = it[FeeCharges.id]
            val amount = it[FeeCharges.amountKurus]
            val list = payments[id].orEmpty()
            // İptal edilen ödemeler listede görünür ama toplama girmez.
            val valid = list.filter { p -> p.cancelledAt == null }
            val paid = valid.sumOf { p -> p.amountKurus }
            val status = status(amount, paid, it[FeeCharges.dueDate], today)
            val last = valid.maxByOrNull { p -> p.recordedAt }
            FeeChargeDto(
                id = id.toString(),
                periodId = it[FeePeriods.id].toString(),
                periodName = it[FeePeriods.name],
                participantId = it[Participants.id].toString(),
                participantName = it.participantName,
                groupName = it[Groups.name],
                amountKurus = amount,
                dueDate = it[FeeCharges.dueDate],
                status = status,
                paidAt = if (status == FeeStatus.PAID) last?.recordedAt else null,
                paymentNote = last?.note,
                lastReminderAt = it[FeeCharges.lastReminderAt],
                paidKurus = paid,
                remainingKurus = (amount - paid).coerceAtLeast(0),
                payments = list,
                month = it[FeePeriods.month]?.let(FeeMonth::format),
            )
        }
    }

    private fun paymentsOf(chargeIds: List<UUID>): Map<UUID, List<FeePaymentDto>> {
        if (chargeIds.isEmpty()) return emptyMap()
        val rows = FeePayments.selectAll().where { FeePayments.chargeId inList chargeIds }.orderBy(FeePayments.paidOn).toList()
        val names = userNames(rows.flatMap { listOfNotNull(it[FeePayments.recordedBy], it[FeePayments.cancelledBy]) })
        return rows.groupBy({ it[FeePayments.chargeId] }) {
            FeePaymentDto(
                id = it[FeePayments.id].toString(),
                amountKurus = it[FeePayments.amountKurus],
                paidOn = it[FeePayments.paidOn],
                method = it[FeePayments.method]?.let(PaymentMethod::valueOf),
                note = it[FeePayments.note],
                recordedByName = it[FeePayments.recordedBy]?.let { u -> names[u] },
                recordedAt = it[FeePayments.recordedAt],
                cancelledAt = it[FeePayments.cancelledAt],
                cancelledByName = it[FeePayments.cancelledBy]?.let { u -> names[u] },
                cancelReason = it[FeePayments.cancelReason],
            )
        }
    }

    fun periodDto(period: ResultRow, charges: List<FeeChargeDto>) = FeePeriodDto(
        id = period[FeePeriods.id].toString(),
        name = period[FeePeriods.name],
        amountKurus = period[FeePeriods.amountKurus],
        dueDate = period[FeePeriods.dueDate],
        paidCount = charges.count { it.status == FeeStatus.PAID },
        unpaidCount = charges.count { it.status == FeeStatus.UNPAID },
        overdueCount = charges.count { it.status == FeeStatus.OVERDUE },
    )

    fun planDto(child: ResultRow, plan: ResultRow?) = FeePlanDto(
        participantId = child[Participants.id].toString(),
        participantName = child.participantName,
        groupName = child[Groups.name],
        amountKurus = plan?.get(FeePlans.amountKurus),
        dueDay = plan?.get(FeePlans.dueDay),
        startMonth = plan?.get(FeePlans.startMonth)?.let(FeeMonth::format),
        note = plan?.get(FeePlans.note),
    )

    /** Planı bu ayı kapsayan aktif çocuklar ve planları. */
    private fun plansFor(orgId: UUID, month: LocalDate): List<ResultRow> =
        FeePlans.join(Participants, JoinType.INNER, FeePlans.participantId, Participants.id)
            .selectAll()
            .where { (Participants.orgId eq orgId) and (Participants.active eq true) and (FeePlans.startMonth lessEq month) }
            .toList()

    private fun monthPeriod(orgId: UUID, month: LocalDate): ResultRow? =
        FeePeriods.selectAll().where { (FeePeriods.orgId eq orgId) and (FeePeriods.month eq month) }.singleOrNull()

    /** Ayın dönemini (yoksa) açar ve planı olup borcu yazılmamış çocuklara borç yazar. */
    fun generate(s: Services, orgId: UUID, month: LocalDate) {
        val plans = plansFor(orgId, month)
        val lastDay = month.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))
        val periodId = monthPeriod(orgId, month)?.get(FeePeriods.id) ?: UUID.randomUUID().also { id ->
            FeePeriods.insert {
                it[FeePeriods.id] = id
                it[FeePeriods.orgId] = orgId
                it[name] = "${FeeMonth.title(month)} aidatı"
                // Aylık dönemde tutar çocuktan çocuğa değişir; dönemin kendi tutarı yoktur.
                it[amountKurus] = 0
                it[dueDate] = lastDay
                it[createdAt] = s.clock.now()
                it[FeePeriods.month] = month
            }
        }
        val existing = FeeCharges.select(FeeCharges.participantId).where { FeeCharges.periodId eq periodId }
            .map { it[FeeCharges.participantId] }.toSet()
        val missing = plans.filter { it[FeePlans.participantId] !in existing }
        FeeCharges.batchInsert(missing) { plan ->
            this[FeeCharges.id] = UUID.randomUUID()
            this[FeeCharges.periodId] = periodId
            this[FeeCharges.participantId] = plan[FeePlans.participantId]
            this[FeeCharges.amountKurus] = plan[FeePlans.amountKurus]
            this[FeeCharges.dueDate] = LocalDate(month.year, month.monthNumber, plan[FeePlans.dueDay])
        }
    }

    fun monthSummary(s: Services, orgId: UUID, month: LocalDate): FeeMonthSummaryDto {
        val period = monthPeriod(orgId, month)
        val charges = period?.let { p -> charges(s, orgId) { FeeCharges.periodId eq p[FeePeriods.id] } }.orEmpty()
        val nextMonth = month.plus(DatePeriod(months = 1))
        val collected = FeePayments.join(FeeCharges, JoinType.INNER, FeePayments.chargeId, FeeCharges.id)
            .join(FeePeriods, JoinType.INNER, FeeCharges.periodId, FeePeriods.id)
            .select(FeePayments.method, FeePayments.amountKurus)
            .where {
                (FeePeriods.orgId eq orgId) and (FeePayments.paidOn greaterEq month) and (FeePayments.paidOn less nextMonth) and
                    FeePayments.cancelledAt.isNull()
            }
            .toList()
        val charged = charges.map { UUID.fromString(it.participantId) }.toSet()
        return FeeMonthSummaryDto(
            month = FeeMonth.format(month),
            periodId = period?.get(FeePeriods.id)?.toString(),
            generated = period != null,
            chargeCount = charges.size,
            expectedKurus = charges.sumOf { it.amountKurus },
            collectedKurus = charges.sumOf { it.paidKurus },
            outstandingKurus = charges.sumOf { it.remainingKurus },
            paidCount = charges.count { it.status == FeeStatus.PAID },
            pendingCount = charges.count { it.status == FeeStatus.UNPAID },
            overdueCount = charges.count { it.status == FeeStatus.OVERDUE },
            collectedByMethod = collected.filter { it[FeePayments.method] != null }
                .groupBy({ PaymentMethod.valueOf(it[FeePayments.method]!!) }, { it[FeePayments.amountKurus] })
                .mapValues { (_, amounts) -> amounts.sum() },
            missingCharges = plansFor(orgId, month).count { it[FeePlans.participantId] !in charged },
        )
    }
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
