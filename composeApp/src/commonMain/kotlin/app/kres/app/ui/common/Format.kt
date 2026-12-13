package app.kres.app.ui.common

import app.kres.shared.model.AttendanceStatus
import app.kres.shared.model.FeeStatus
import app.kres.shared.model.HandoverType
import app.kres.shared.model.MealAmount
import app.kres.shared.model.Mood
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/*
 * Ekranlarda görünen bütün tarih, para ve etiket biçimleri. kotlinx-datetime dil desteği içermediği için
 * Türkçe ay ve gün adları burada tutulur. Ekranlar metni kendisi kurmaz, buradaki fonksiyonları çağırır.
 */
object Format {
    private val months = listOf(
        "Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran",
        "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık",
    )

    fun monthName(month: Int): String = months[month - 1]

    fun dayName(day: DayOfWeek): String = when (day) {
        DayOfWeek.MONDAY -> "Pazartesi"
        DayOfWeek.TUESDAY -> "Salı"
        DayOfWeek.WEDNESDAY -> "Çarşamba"
        DayOfWeek.THURSDAY -> "Perşembe"
        DayOfWeek.FRIDAY -> "Cuma"
        DayOfWeek.SATURDAY -> "Cumartesi"
        DayOfWeek.SUNDAY -> "Pazar"
    }

    /** 14 Aralık 2026 */
    fun date(date: LocalDate): String = "${date.dayOfMonth} ${monthName(date.monthNumber)} ${date.year}"

    /** 14 Aralık Pazartesi */
    fun dayWithName(date: LocalDate): String = "${date.dayOfMonth} ${monthName(date.monthNumber)} ${dayName(date.dayOfWeek)}"

    /** Aralık 2026 */
    fun month(year: Int, month: Int): String = "${monthName(month)} $year"

    /** 09:05 */
    fun time(instant: Instant, zone: TimeZone): String {
        val t = instant.toLocalDateTime(zone)
        return "${t.hour.pad()}:${t.minute.pad()}"
    }

    /** 14 Aralık 09:05 */
    fun dateTime(instant: Instant, zone: TimeZone): String {
        val t = instant.toLocalDateTime(zone)
        return "${t.dayOfMonth} ${monthName(t.monthNumber)} ${t.hour.pad()}:${t.minute.pad()}"
    }

    /** Kuruş → "₺12.500,00" */
    fun money(kurus: Long): String {
        val negative = kurus < 0
        val abs = if (negative) -kurus else kurus
        val lira = (abs / 100).toString().reversed().chunked(3).joinToString(".").reversed()
        val cents = (abs % 100).toInt().pad()
        return (if (negative) "-" else "") + "₺$lira,$cents"
    }

    /** "12.500,50" ya da "12500" → kuruş. Geçersizse null. */
    fun parseMoney(text: String): Long? {
        val clean = text.trim().removePrefix("₺").replace(".", "").replace(" ", "")
        if (clean.isEmpty()) return null
        val parts = clean.split(',')
        if (parts.size > 2) return null
        val lira = parts[0].toLongOrNull() ?: return null
        val cents = when {
            parts.size == 1 -> 0
            parts[1].length == 1 -> parts[1].toIntOrNull()?.times(10) ?: return null
            parts[1].length == 2 -> parts[1].toIntOrNull() ?: return null
            else -> return null
        }
        return lira * 100 + cents
    }

    /** "GG.AA.YYYY" → LocalDate. Geçersizse null. */
    fun parseDate(text: String): LocalDate? {
        val parts = text.trim().split('.')
        if (parts.size != 3) return null
        val (d, m, y) = parts.map { it.toIntOrNull() ?: return null }
        return runCatching { LocalDate(y, m, d) }.getOrNull()
    }

    /** LocalDate → "GG.AA.YYYY" (giriş alanları için). */
    fun dateInput(date: LocalDate): String = "${date.dayOfMonth.pad()}.${date.monthNumber.pad()}.${date.year}"

    /** "09:30" saat girişini doğrular. */
    fun isValidTime(text: String): Boolean {
        val parts = text.split(':')
        if (parts.size != 2 || parts.any { it.length != 2 }) return false
        val h = parts[0].toIntOrNull() ?: return false
        val m = parts[1].toIntOrNull() ?: return false
        return h in 0..23 && m in 0..59
    }

    fun napMinutes(minutes: Int): String = when {
        minutes <= 0 -> "Uyumadı"
        minutes < 60 -> "$minutes dk"
        minutes % 60 == 0 -> "${minutes / 60} saat"
        else -> "${minutes / 60} saat ${minutes % 60} dk"
    }

    private fun Int.pad(): String = toString().padStart(2, '0')
}

// ---- Sözleşmedeki enum'ların Türkçe etiketleri ----

val MealAmount.label: String
    get() = when (this) {
        MealAmount.ALL -> "Hepsini yedi"
        MealAmount.MOST -> "Çoğunu yedi"
        MealAmount.HALF -> "Yarısını yedi"
        MealAmount.LITTLE -> "Az yedi"
        MealAmount.NONE -> "Yemedi"
    }

/** Seçim düğmeleri için kısa etiket. */
val MealAmount.shortLabel: String
    get() = when (this) {
        MealAmount.ALL -> "Hepsi"
        MealAmount.MOST -> "Çoğu"
        MealAmount.HALF -> "Yarısı"
        MealAmount.LITTLE -> "Az"
        MealAmount.NONE -> "Hiç"
    }

val Mood.label: String
    get() = when (this) {
        Mood.HAPPY -> "Mutlu"
        Mood.CALM -> "Sakin"
        Mood.TIRED -> "Yorgun"
        Mood.UPSET -> "Huzursuz"
        Mood.SICK -> "Rahatsız"
    }

val AttendanceStatus.label: String
    get() = when (this) {
        AttendanceStatus.PRESENT -> "Geldi"
        AttendanceStatus.ABSENT -> "Gelmedi"
        AttendanceStatus.REPORTED_ABSENT -> "Veli bildirdi: gelmeyecek"
        AttendanceStatus.UNKNOWN -> "Henüz alınmadı"
    }

val HandoverType.label: String
    get() = when (this) {
        HandoverType.ARRIVED -> "Okula ulaştı"
        HandoverType.PICKED_UP -> "Teslim edildi"
    }

val FeeStatus.label: String
    get() = when (this) {
        FeeStatus.PAID -> "Ödendi"
        FeeStatus.UNPAID -> "Ödenmedi"
        FeeStatus.OVERDUE -> "Gecikmiş"
    }
