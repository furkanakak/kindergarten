package app.kres.shared.model

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/*
 * Aidat TAKİBİ (tahsilat entegrasyonu yok: para uygulama dışında alınır, burada kaydedilir).
 *
 *  - Plan: her çocuk için aylık tutar ve ayın ödeme günü (1-28).
 *  - Aylık kayıt: ay "oluşturulunca" planı süren her çocuğa o ayın borcu yazılır ([FeeChargeDto], month dolu).
 *  - Ödeme: tarih, yöntem (nakit / havale / kart), not; kısmi ödeme olur, durum ödemelerden hesaplanır.
 *  - Gecikenlere "Hatırlat" (uygulama bildirimi), muhasebe için aylık özet.
 *
 * Tutarlar kuruş cinsindendir (1250000 = ₺12.500,00).
 */

@Serializable
enum class PaymentMethod(val title: String) {
    CASH("Nakit"),
    TRANSFER("Havale / EFT"),
    CARD("Kart"),
}

@Serializable
data class FeePaymentDto(
    val id: String,
    val amountKurus: Long,
    val paidOn: LocalDate,
    /** Eski "ödendi" işaretinden taşınan kayıtlarda boş. */
    val method: PaymentMethod? = null,
    val note: String? = null,
    val recordedByName: String? = null,
    val recordedAt: Instant,
    /** İptal edilen ödeme silinmez; toplamlara girmez, gerekçesiyle listede kalır. */
    val cancelledAt: Instant? = null,
    val cancelledByName: String? = null,
    val cancelReason: String? = null,
)

@Serializable
data class RecordPaymentRequest(
    val amountKurus: Long,
    val paidOn: LocalDate,
    val method: PaymentMethod,
    val note: String? = null,
)

/** Çocuğun aylık aidat planı. */
@Serializable
data class FeePlanDto(
    val participantId: String,
    val participantName: String,
    val groupName: String,
    /** Plan yoksa boş. */
    val amountKurus: Long? = null,
    /** Ayın kaçında ödenir (1-28). */
    val dueDay: Int? = null,
    /** Plan hangi aydan başlar (YYYY-AA). */
    val startMonth: String? = null,
    val note: String? = null,
)

@Serializable
data class SaveFeePlanRequest(
    val amountKurus: Long,
    val dueDay: Int,
    /** YYYY-AA; verilmezse içinde bulunulan ay. */
    val startMonth: String? = null,
    val note: String? = null,
)

/** Bir ayın muhasebe özeti. */
@Serializable
data class FeeMonthSummaryDto(
    /** YYYY-AA */
    val month: String,
    val periodId: String? = null,
    /** Ay oluşturuldu mu (borçlar yazıldı mı)? */
    val generated: Boolean,
    val chargeCount: Int,
    val expectedKurus: Long,
    val collectedKurus: Long,
    val outstandingKurus: Long,
    val paidCount: Int,
    val pendingCount: Int,
    val overdueCount: Int,
    /** Bu ay içinde alınan ödemeler, yönteme göre (ay hangi döneme ait olursa olsun). */
    val collectedByMethod: Map<PaymentMethod, Long> = emptyMap(),
    /** Planı olup bu ay için borcu yazılmamış çocuk sayısı (ay oluşturulmadıysa hepsi). */
    val missingCharges: Int = 0,
)

// ---------- Raporlar ----------

@Serializable
data class AttendanceReportRowDto(
    val participantId: String,
    val participantName: String,
    val groupId: String,
    val groupName: String,
    val schoolDays: Int,
    val present: Int,
    val absent: Int,
    val reportedAbsent: Int,
    /** Yüzde, 0-100 (yoklama alınan günlere göre). */
    val attendanceRate: Int,
)

@Serializable
data class AttendanceReportDto(
    val from: LocalDate,
    val to: LocalDate,
    val rows: List<AttendanceReportRowDto>,
    /** Kurum (ya da seçilen sınıf) ortalaması, 0-100. */
    val averageRate: Int,
)

@Serializable
data class FeeReportDto(
    val months: List<FeeMonthSummaryDto>,
    val expectedKurus: Long,
    val collectedKurus: Long,
    val outstandingKurus: Long,
)

// ---------- Gelişim ----------

@Serializable
enum class DevelopmentDomain(val title: String) {
    MOTOR("Motor gelişim"),
    LANGUAGE("Dil gelişimi"),
    COGNITIVE("Bilişsel gelişim"),
    SOCIAL_EMOTIONAL("Sosyal-duygusal gelişim"),
    SELF_CARE("Öz bakım becerileri"),
}

@Serializable
enum class DevelopmentLevel(val title: String, val score: Int) {
    EMERGING("Desteklenmeli", 1),
    DEVELOPING("Gelişiyor", 2),
    ACHIEVED("Kazanıldı", 3),
    ADVANCED("Yaşının üzerinde", 4),
}

@Serializable
data class DevelopmentItemDto(
    val domain: DevelopmentDomain,
    val level: DevelopmentLevel,
    val note: String? = null,
)

/** Bir çocuğun bir tarihteki gelişim değerlendirmesi (alan başına bir seviye). */
@Serializable
data class DevelopmentAssessmentDto(
    val id: String,
    val participantId: String,
    val assessedOn: LocalDate,
    val items: List<DevelopmentItemDto>,
    val assessedByName: String? = null,
    val updatedAt: Instant,
)

/** Aynı gün için yeniden kaydedilirse o günün değerlendirmesi yenilenir. */
@Serializable
data class SaveDevelopmentRequest(
    val assessedOn: LocalDate,
    val items: List<DevelopmentItemDto>,
) {
    companion object {
        const val MAX_NOTE = 500
    }
}

@Serializable
data class DevelopmentReportRowDto(
    val participantId: String,
    val participantName: String,
    val groupName: String,
    val assessedOn: LocalDate? = null,
    /** Alan başına son seviye (dönem içindeki son değerlendirme). */
    val levels: Map<DevelopmentDomain, DevelopmentLevel> = emptyMap(),
)

@Serializable
data class DevelopmentReportDto(
    val from: LocalDate,
    val to: LocalDate,
    val rows: List<DevelopmentReportRowDto>,
    /** Alan başına ortalama puan (1-4), değerlendirilen çocuklar üzerinden; iki ondalık. */
    val domainAverages: Map<DevelopmentDomain, Double> = emptyMap(),
    val assessedCount: Int,
    val notAssessedCount: Int,
)
