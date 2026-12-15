package app.kres.shared.model

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

/*
 * Ders programı: sınıfın haftalık etkinlik planı. Hafta pazartesi başlar ve kurumun saat diliminde hesaplanır.
 * Her satır bir hafta içi gününe aittir: saat (başlangıç, isteğe bağlı bitiş), alan, başlık ve kısa açıklama.
 *
 * Yayın kuralı:
 * - Yeni hafta taslak açılır; veli taslağı görmez. "Yayınla" ile veliler görür.
 * - Yayındaki haftada yapılan değişiklik veliye hemen görünür; hafta "değişiklik var" diye işaretlenir ve personel
 *   "Değişiklikleri bildir" ile velilere haber verir.
 * - Bildirim: ilk yayında ve değişiklikler bildirilince, yalnız o sınıfın velilerine; hafta bitmişse gönderilmez,
 *   aynı hafta için en çok saatte bir ([LessonPlanRules.NOTIFY_INTERVAL_MINUTES]).
 */

/** Etkinliğin alanı. Renk ve ikon uygulamada, adlar dil paketinde. */
@Serializable
enum class LessonArea(val title: String) {
    LANGUAGE("Türkçe dil"),
    ART("Sanat"),
    MUSIC("Müzik"),
    PLAY("Oyun"),
    SCIENCE("Fen"),
    MATH("Matematik"),
    MOVEMENT("Hareket"),
    DRAMA("Drama"),
    VALUES("Değerler"),
    OTHER("Diğer"),
}

@Serializable
enum class LessonPlanStatus(val title: String) {
    DRAFT("Taslak"),
    PUBLISHED("Yayında"),
}

/** Programın bir satırı. Saatler "SS:DD" (24 saat). */
@Serializable
data class LessonEntryDto(
    val id: String,
    val day: LocalDate,
    val startTime: String,
    val endTime: String? = null,
    val area: LessonArea,
    val title: String,
    val description: String? = null,
)

/**
 * Bir sınıfın bir haftası. [status] null ise hafta henüz açılmamış (ya da veli için yayında değil): satır yoktur.
 * [hasUnpublishedChanges]: yayındaki haftada bildirilmemiş değişiklik var (yalnız personel görür).
 * [canEdit]: isteği yapan kişi bu sınıfın programını düzenleyebilir.
 */
@Serializable
data class LessonPlanWeekDto(
    val groupId: String,
    val weekStart: LocalDate,
    val status: LessonPlanStatus? = null,
    val publishedAt: Instant? = null,
    val lastNotifiedAt: Instant? = null,
    val hasUnpublishedChanges: Boolean = false,
    val canEdit: Boolean = false,
    val entries: List<LessonEntryDto> = emptyList(),
)

/** Satır ekleme ya da düzeltme. Hafta [day]'den çıkarılır (yalnız pazartesi–cuma). */
@Serializable
data class SaveLessonEntryRequest(
    val day: LocalDate,
    val startTime: String,
    val endTime: String? = null,
    val area: LessonArea,
    val title: String,
    val description: String? = null,
)

/** Haftaya yönelik işlem (önceki haftayı kopyala, yayınla). [weekStart] haftanın herhangi bir günü olabilir. */
@Serializable
data class LessonWeekRequest(val weekStart: LocalDate)

object LessonPlanRules {
    const val MAX_TITLE = 80
    const val MAX_DESCRIPTION = 300
    const val MAX_ENTRIES_PER_DAY = 20

    /** Aynı haftanın değişiklik bildirimi en çok bu aralıkla gider. */
    const val NOTIFY_INTERVAL_MINUTES = 60

    /** Hafta içi günleri: program pazartesi–cuma. */
    const val DAYS = 5

    private val TIME = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

    fun isTime(value: String): Boolean = TIME.matches(value)

    /** Tarihin haftasının pazartesisi. */
    fun weekStart(date: LocalDate): LocalDate = date.minus(DatePeriod(days = date.dayOfWeek.isoDayNumber - 1))

    /** Haftanın günleri (pazartesi–cuma). */
    fun days(weekStart: LocalDate): List<LocalDate> = (0 until DAYS).map { weekStart.plus(DatePeriod(days = it)) }

    fun isSchoolDay(date: LocalDate): Boolean = date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY

    /** Haftanın son günü (pazar): bu tarih geçtiyse hafta bitmiştir. */
    fun weekEnd(weekStart: LocalDate): LocalDate = weekStart.plus(DatePeriod(days = 6))

    /** Satırları gün ve saate göre sıralar. */
    fun sorted(entries: List<LessonEntryDto>): List<LessonEntryDto> = entries.sortedWith(compareBy({ it.day }, { it.startTime }, { it.title }))
}
