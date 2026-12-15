package app.kres.server.seed

import app.kres.server.config.AppEnv
import app.kres.server.core.Services
import app.kres.server.db.*
import app.kres.server.features.FeeLedger
import app.kres.server.features.FeeMonth
import app.kres.shared.model.Feature
import app.kres.shared.model.PaymentMethod
import kotlinx.datetime.*
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.batchInsert
import org.jetbrains.exposed.sql.insertIgnore
import org.jetbrains.exposed.sql.selectAll
import org.slf4j.LoggerFactory
import java.util.UUID

/**
 * Yerel demo veritabanını yeni aidat düzenine tamamlar (önceden kurulmuş `.data` klasörleri de dahil):
 *  - aidatı olmayan aktif çocuklara aylık tutar ve farklı ödeme günleri (1, 5, 10, 15, 20, 28, 31),
 *  - son üç ayın eksik aidat borçları (bir kısmı ödenmemiş) ve bu ayın borcu.
 *
 * Tekrar çalışması güvenlidir: var olan plan ve borçlara dokunulmaz, yalnızca eksikler yazılır.
 * Yalnızca APP_ENV=local ve SEED_DEMO_DATA=true iken çalışır; canlıda hiçbir şey yapmaz (null döner).
 */
class DemoFees(private val s: Services) {
    private val log = LoggerFactory.getLogger(DemoFees::class.java)

    data class Report(val plans: Int, val charges: Int)

    suspend fun topUp(now: Instant = s.clock.now()): Report? {
        if (s.config.env != AppEnv.LOCAL || !s.config.seedDemoData) return null
        val report = dbQuery {
            val orgs = Organizations.join(OrganizationFeatures, JoinType.INNER, Organizations.id, OrganizationFeatures.orgId)
                .select(Organizations.id, Organizations.timezone)
                .where { OrganizationFeatures.feature eq Feature.FEES.name }
                .map { it[Organizations.id] to TimeZone.of(it[Organizations.timezone]) }
            var plans = 0
            var charges = 0
            for ((orgId, zone) in orgs) {
                val thisMonth = FeeMonth.of(now.toLocalDateTime(zone).date)
                val firstMonth = thisMonth.minus(DatePeriod(months = HISTORY_MONTHS))
                val children = Participants.selectAll()
                    .where { (Participants.orgId eq orgId) and (Participants.active eq true) and Participants.deletedAt.isNull() }
                    .map { it[Participants.id] }
                val planned = FeePlans.select(FeePlans.participantId).where { FeePlans.participantId inList children }
                    .map { it[FeePlans.participantId] }.toSet()
                val missing = children.filter { it !in planned }
                FeePlans.batchInsert(missing) { id ->
                    this[FeePlans.participantId] = id
                    this[FeePlans.amountKurus] = if (roll(id, 0) < 15) 1_300_000L else 1_450_000L
                    this[FeePlans.dueDay] = DUE_DAYS[roll(id, 1) % DUE_DAYS.size]
                    this[FeePlans.startMonth] = firstMonth
                    this[FeePlans.updatedAt] = now
                }
                plans += missing.size

                // Geçmiş aylar: aidatı o ayı kapsayan çocuklara eksik borç; yaklaşık dörtte biri ödenmemiş kalır.
                val allPlans = FeePlans.selectAll().where { FeePlans.participantId inList children }.toList()
                if (allPlans.isEmpty()) continue
                for (back in HISTORY_MONTHS downTo 1) {
                    val month = thisMonth.minus(DatePeriod(months = back))
                    FeePeriods.insertIgnore {
                        it[id] = UUID.randomUUID(); it[FeePeriods.orgId] = orgId; it[name] = "${FeeMonth.title(month)} aidatı"
                        it[amountKurus] = 0; it[dueDate] = month.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))
                        it[createdAt] = now; it[FeePeriods.month] = month
                    }
                    val periodId = FeePeriods.select(FeePeriods.id)
                        .where { (FeePeriods.orgId eq orgId) and (FeePeriods.month eq month) }.single()[FeePeriods.id]
                    val charged = FeeCharges.select(FeeCharges.participantId).where { FeeCharges.periodId eq periodId }
                        .map { it[FeeCharges.participantId] }.toSet()
                    val due = allPlans.filter { it[FeePlans.participantId] !in charged && it[FeePlans.startMonth] <= month }
                        .map { plan -> Triple(UUID.randomUUID(), plan, FeeLedger.dueDateFor(month, plan[FeePlans.dueDay])) }
                    FeeCharges.batchInsert(due, ignore = true) { (chargeId, plan, dueDate) ->
                        this[FeeCharges.id] = chargeId; this[FeeCharges.periodId] = periodId; this[FeeCharges.participantId] = plan[FeePlans.participantId]
                        this[FeeCharges.amountKurus] = plan[FeePlans.amountKurus]; this[FeeCharges.dueDate] = dueDate
                    }
                    charges += due.size
                    val paid = due.filter { (_, plan, _) -> roll(plan[FeePlans.participantId], back + 10) < PAID_PERCENT }
                    FeePayments.batchInsert(paid, ignore = true) { (chargeId, plan, dueDate) ->
                        val child = plan[FeePlans.participantId]
                        this[FeePayments.id] = UUID.randomUUID(); this[FeePayments.chargeId] = chargeId; this[FeePayments.amountKurus] = plan[FeePlans.amountKurus]
                        this[FeePayments.paidOn] = dueDate.minus(DatePeriod(days = roll(child, back) % 4))
                        this[FeePayments.method] = PaymentMethod.entries[roll(child, back + 20) % PaymentMethod.entries.size].name
                        this[FeePayments.recordedAt] = now
                    }
                }
                charges += FeeLedger.generate(s, orgId, thisMonth)
            }
            Report(plans, charges)
        }
        if (report.plans > 0 || report.charges > 0) log.info("Demo aidat tamamlandı: {} plan, {} borç", report.plans, report.charges)
        return report
    }

    /** Çocuğa ve tura göre sabit "zar" (0-99): her açılışta aynı sonuç. */
    private fun roll(id: UUID, salt: Int): Int = Math.floorMod(id.hashCode() * 31 + salt * 7919, 100)

    companion object {
        const val HISTORY_MONTHS = 3
        const val PAID_PERCENT = 75
        val DUE_DAYS = listOf(1, 5, 10, 15, 20, 28, 31)
    }
}
