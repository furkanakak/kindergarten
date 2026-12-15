package app.kres.app.ui.common

import app.kres.shared.i18n.AppText
import app.kres.shared.model.MealAmount
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toLocalDateTime

/*
 * Ekranlarda görünen bütün tarih, para ve etiket biçimleri. kotlinx-datetime dil desteği içermediği için
 * ay ve gün adları dil paketinden gelir ([AppText]). Ekranlar metni kendisi kurmaz, buradaki fonksiyonları çağırır.
 */
object Format {
    // Anahtar olarak tutulur, her çağrıda metne çevrilir: dil değişince ay ve gün adları da değişir.
    private val months = listOf(
        AppText.commonOcak, AppText.commonSubat, AppText.commonMart, AppText.commonNisan, AppText.commonMayis, AppText.commonHaziran,
        AppText.commonTemmuz, AppText.commonAgustos, AppText.commonEylul, AppText.commonEkim, AppText.commonKasim, AppText.commonAralik,
    )

    fun monthName(month: Int): String = months[month - 1]()

    /** ISO sırası: Pazartesi 1, Pazar 7. (DayOfWeek ortak kodda `expect` enum olduğu için `when` ile eşlenmez.) */
    private val days = listOf(AppText.commonPazartesi, AppText.commonSali, AppText.commonCarsamba, AppText.commonPersembe, AppText.commonCuma, AppText.commonCumartesi, AppText.commonPazar)

    fun dayName(day: DayOfWeek): String = days[day.isoDayNumber - 1]()

    /** 14 Aralık 2026 */
    fun date(date: LocalDate): String = "${date.dayOfMonth} ${monthName(date.monthNumber)} ${date.year}"

    /** Mesajlaşmadaki gün ayracı: "Bugün", "Dün" ya da "14 Aralık 2026". */
    fun chatDay(day: LocalDate, today: LocalDate): String = when (today.toEpochDays() - day.toEpochDays()) {
        0 -> AppText.commonBugun()
        1 -> AppText.messagesDun()
        else -> date(day)
    }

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
        minutes <= 0 -> AppText.commonUyumadi()
        minutes < 60 -> "$minutes dk"
        minutes % 60 == 0 -> "${minutes / 60} saat"
        else -> AppText.commonSaatDk(minutes / 60, minutes % 60)
    }

    private fun Int.pad(): String = toString().padStart(2, '0')
}

// Enum'ların Türkçe etiketleri sözleşmededir (ör. `MealAmount.ALL.title`); burada yalnızca dar alan için kısa biçim durur.

/** Seçim düğmeleri için kısa etiket. */
val MealAmount.shortLabel: String
    get() = when (this) {
        MealAmount.ALL -> AppText.commonHepsi()
        MealAmount.MOST -> AppText.commonCogu()
        MealAmount.HALF -> AppText.commonYarisi()
        MealAmount.LITTLE -> AppText.commonAz()
        MealAmount.NONE -> AppText.commonHic()
    }
