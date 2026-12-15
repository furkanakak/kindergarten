package app.kres.server.core

import app.kres.server.db.*
import app.kres.shared.model.BillingPeriod
import app.kres.shared.model.OrganizationStatus
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greaterEq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNotNull
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNull
import java.util.UUID

/**
 * Platformun kurumlardan aldığı ücretin takibi. Fatura kesilmez, ödeme entegrasyonu yoktur: kurum tutarı
 * havale / EFT ile gönderir, platform ekibi dönemi elle "Ödendi" işaretler.
 *
 * Dönemler kurumun [Organizations.billingStartsOn] gününden başlar (deneme bitişinin ertesi günü; deneme yoksa
 * açılış günü) ve ücretlendirme dönemine göre birer ay ya da birer yıl sürer. [ensurePeriods] eksik dönemleri
 * bugünü içeren döneme kadar üretir; deneme sürerken de ilk dönem üretilir ki yeni kurum listede hemen görünsün.
 * Üretim idempotenttir: bir dönemle çakışan (ör. ödenmiş eski) kayıt varsa o dönem yeniden yazılmaz.
 *
 * Kurumların velilerden aldığı aidat ([FeeScheduler]) bununla ilgisizdir.
 */
object PlatformBilling {
    val TZ: TimeZone = TimeZone.of("Europe/Istanbul")

    /** Yalnızca deneme ve aktif kurumlara yeni dönem açılır; pasif ve kapatılan kurumların eski dönemleri kalır. */
    private val BILLABLE = listOf(OrganizationStatus.TRIAL.name, OrganizationStatus.ACTIVE.name)

    /** Bir hatada sonsuz döngüye girmesin diye üst sınır (aylıkta 100 yıl). */
    private const val MAX_PERIODS = 1200

    fun today(now: Instant): LocalDate = now.toLocalDateTime(TZ).date

    /** Deneme bitişinin ertesi günü; deneme yoksa [fallback] (açılış günü ya da bugün). */
    fun startFor(trialEndsAt: LocalDate?, fallback: LocalDate): LocalDate = trialEndsAt?.plus(1, DateTimeUnit.DAY) ?: fallback

    fun periodStart(anchor: LocalDate, period: BillingPeriod, index: Int): LocalDate = when (period) {
        BillingPeriod.MONTHLY -> anchor.plus(DatePeriod(months = index))
        BillingPeriod.YEARLY -> anchor.plus(DatePeriod(years = index))
    }

    fun periodEnd(anchor: LocalDate, period: BillingPeriod, index: Int): LocalDate =
        periodStart(anchor, period, index + 1).minus(1, DateTimeUnit.DAY)

    fun amountFor(monthlyPriceKurus: Long?, period: BillingPeriod): Long =
        (monthlyPriceKurus ?: 0L) * if (period == BillingPeriod.YEARLY) 12 else 1

    private class Existing(val start: LocalDate, val end: LocalDate)

    /**
     * Eksik dönemleri üretir (dbQuery içinde). [only] verilirse yalnızca o kurumlar. Eklenen dönem sayısını döner.
     */
    fun ensurePeriods(now: Instant, only: Collection<UUID>? = null): Int {
        if (only != null && only.isEmpty()) return 0
        val today = today(now)
        val scope: Op<Boolean> = if (only == null) Op.TRUE else (Organizations.id inList only.toSet())
        val orgs = Organizations.selectAll().where { scope and (Organizations.status inList BILLABLE) }.toList()
        if (orgs.isEmpty()) return 0
        val ids = orgs.map { it[Organizations.id] }
        val existing = PlatformPayments.select(PlatformPayments.orgId, PlatformPayments.periodStart, PlatformPayments.periodEnd)
            .where { PlatformPayments.orgId inList ids }
            .groupBy({ it[PlatformPayments.orgId]!! }) { Existing(it[PlatformPayments.periodStart], it[PlatformPayments.periodEnd]) }
        val prices = Plans.select(Plans.id, Plans.monthlyPriceKurus).where { Plans.id inList orgs.mapNotNull { it[Organizations.planId] } }
            .associate { it[Plans.id] to it[Plans.monthlyPriceKurus] }

        var inserted = 0
        for (org in orgs) {
            val orgId = org[Organizations.id]
            val period = BillingPeriod.valueOf(org[Organizations.billingPeriod])
            val anchor = org[Organizations.billingStartsOn]
            val limit = maxOf(today, anchor)
            val taken = existing[orgId].orEmpty()
            val amount = amountFor(org[Organizations.planId]?.let(prices::get), period)
            var index = 0
            while (index < MAX_PERIODS) {
                val start = periodStart(anchor, period, index)
                if (start > limit) break
                val end = periodEnd(anchor, period, index)
                if (taken.none { it.start <= end && it.end >= start }) {
                    val result = PlatformPayments.insertIgnore {
                        it[id] = UUID.randomUUID()
                        it[PlatformPayments.orgId] = orgId
                        it[orgName] = org[Organizations.name]
                        it[billingPeriod] = period.name
                        it[periodStart] = start
                        it[periodEnd] = end
                        it[amountKurus] = amount
                        it[createdAt] = now
                    }
                    if (result.insertedCount > 0) inserted++
                }
                index++
            }
        }
        return inserted
    }

    /**
     * Ücretlendirme dönemi değişti: yeni düzen, süren dönemin bitişinin ertesi gününden başlar (deneme sürüyorsa ilk
     * dönemin başından). O sınırdan sonraki ödenmemiş dönemler silinip yeniden üretilir; ödenmiş dönemler kalır.
     */
    fun changePeriod(orgId: UUID, period: BillingPeriod, now: Instant) {
        val today = today(now)
        val org = Organizations.selectAll().where { Organizations.id eq orgId }.single()
        if (org[Organizations.billingPeriod] == period.name) return
        val periods = PlatformPayments.select(PlatformPayments.periodStart, PlatformPayments.periodEnd)
            .where { PlatformPayments.orgId eq orgId }
            .map { Existing(it[PlatformPayments.periodStart], it[PlatformPayments.periodEnd]) }
        val current = periods.firstOrNull { it.start <= today && it.end >= today }
        val lastPastEnd = periods.filter { it.end < today }.maxOfOrNull { it.end }
        val boundary = current?.end?.plus(1, DateTimeUnit.DAY)
            ?: maxOf(org[Organizations.billingStartsOn], lastPastEnd?.plus(1, DateTimeUnit.DAY) ?: org[Organizations.billingStartsOn])
        PlatformPayments.deleteWhere {
            (PlatformPayments.orgId eq orgId) and PlatformPayments.paidAt.isNull() and (PlatformPayments.periodStart greaterEq boundary)
        }
        Organizations.update({ Organizations.id eq orgId }) {
            it[billingPeriod] = period.name
            it[billingStartsOn] = boundary
        }
    }

    /**
     * Deneme bitişi değişti. Henüz hiç ödeme işaretlenmediyse dönemler yeni başlangıçtan yeniden kurulur;
     * ödenmiş dönem varsa düzen bozulmasın diye dokunulmaz.
     */
    fun trialChanged(orgId: UUID, trialEndsAt: LocalDate?, now: Instant) {
        val anyPaid = !PlatformPayments.select(PlatformPayments.id)
            .where { (PlatformPayments.orgId eq orgId) and PlatformPayments.paidAt.isNotNull() }.limit(1).empty()
        if (anyPaid) return
        PlatformPayments.deleteWhere { PlatformPayments.orgId eq orgId }
        Organizations.update({ Organizations.id eq orgId }) { it[billingStartsOn] = startFor(trialEndsAt, today(now)) }
    }

    /** Paket değişti: bitmemiş ve ödenmemiş dönemlerin tutarı yeni paketin fiyatıyla güncellenir. */
    fun planChanged(orgId: UUID, monthlyPriceKurus: Long?, now: Instant) {
        val today = today(now)
        BillingPeriod.entries.forEach { period ->
            PlatformPayments.update({
                (PlatformPayments.orgId eq orgId) and PlatformPayments.paidAt.isNull() and
                    (PlatformPayments.periodEnd greaterEq today) and (PlatformPayments.billingPeriod eq period.name)
            }) { it[amountKurus] = amountFor(monthlyPriceKurus, period) }
        }
    }
}
