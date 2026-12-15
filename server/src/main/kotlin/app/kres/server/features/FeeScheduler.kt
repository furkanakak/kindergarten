package app.kres.server.features

import app.kres.server.core.Services
import app.kres.server.db.OrganizationFeatures
import app.kres.server.db.Organizations
import app.kres.server.db.dbQuery
import app.kres.shared.model.Feature
import app.kres.shared.model.OrganizationStatus
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.Op
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.slf4j.LoggerFactory
import java.util.UUID

/**
 * Aylık aidat borçlarını yazan iş. Sunucu açılırken ve sonra saatte bir çalışır (bkz. Application.kt).
 *
 * Kurallar:
 *  - "Bu ay" her kurumun kendi saat diliminde hesaplanır (İstanbul'da 1 Ocak 00:30, UTC'de hâlâ 31 Aralık'tır).
 *  - Yalnızca İÇİNDE BULUNULAN ay yazılır. Sunucu bir ay hiç çalışmadıysa geçmiş ay geriye dönük yazılmaz
 *    (gerekirse tek seferlik borçla girilir); ay içinde kaçırılan günler ise sonraki ilk çalışmada yakalanır.
 *  - Aidatı olan ve iş çalıştığında aktif olan (arşivlenmemiş, silinmemiş) her çocuk; ay içinde kaydolan çocuk da
 *    o ayın borcunu alır (son ödeme günü geçmişse kayıt günü son ödeme günü olur, bkz. [FeeLedger.dueDateFor]).
 *    Ayın ortasında arşivlenen çocuğun yazılmış borcu kalır; sonraki aylar yazılmaz.
 *  - Aidat planı başlangıç ayı ileride olan çocuk o aya kadar atlanır.
 *  - Çocuk + ay tektir: tekrar çalışmak (ya da iki sunucunun aynı anda çalışması) çift borç yazmaz.
 *  - Aidat modülü kapalı, askıdaki ya da kapatılmış kurumlara dokunulmaz.
 */
class FeeScheduler(private val s: Services) {
    private val log = LoggerFactory.getLogger(FeeScheduler::class.java)

    data class Report(val organizations: Int, val created: Int)

    /** [only] verilirse yalnızca o kurumlar (testler ve elle çalıştırma). */
    suspend fun runOnce(now: Instant = s.clock.now(), only: Collection<UUID>? = null): Report {
        val organizations = dbQuery {
            Organizations.join(OrganizationFeatures, JoinType.INNER, Organizations.id, OrganizationFeatures.orgId)
                .select(Organizations.id, Organizations.timezone)
                .where {
                    var op: Op<Boolean> = (OrganizationFeatures.feature eq Feature.FEES.name) and
                        (Organizations.status inList listOf(OrganizationStatus.TRIAL.name, OrganizationStatus.ACTIVE.name))
                    if (only != null) op = op and (Organizations.id inList only)
                    op
                }
                .map { it[Organizations.id] to it[Organizations.timezone] }
        }
        var created = 0
        for ((orgId, timezone) in organizations) {
            val month = FeeMonth.of(now.toLocalDateTime(TimeZone.of(timezone)).date)
            // Kurum başına ayrı işlem: biri hata verse de diğerleri yazılır.
            created += runCatching { dbQuery { FeeLedger.generate(s, orgId, month) } }
                .onFailure { log.error("Aidat borçları yazılamadı (kurum {})", orgId, it) }
                .getOrDefault(0)
        }
        if (created > 0) log.info("Aylık aidat: {} borç yazıldı", created)
        return Report(organizations.size, created)
    }
}
