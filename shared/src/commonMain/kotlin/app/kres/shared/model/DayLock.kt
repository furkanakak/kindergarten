package app.kres.shared.model

import kotlinx.datetime.LocalDate

/**
 * Geçmiş gün kilidi. Yoklama (geldi / gelmedi), yemek (ne kadar yedi), ilaç dozu ve teslim kayıtları yalnızca ait
 * oldukları gün içinde yazılır, değiştirilir ya da silinir. Gün kurumun saat diliminde gece yarısında biter; ondan
 * sonra o günün kayıtları salt okunurdur. Müdür dahil kimse için istisna yoktur. Aidat bu kurala girmez.
 *
 * Sunucu kuralı her yazma ucunda uygular; uygulama aynı kuralla düzenleme düğmelerini kapatır.
 */
object DayLock {
    /** Geçmiş günün kaydı yazılmak, değiştirilmek ya da silinmek istendi (409). */
    const val PAST_DAY_LOCKED = "past_day_locked"

    /** Henüz gelmemiş bir gün için yoklama, yemek ya da doz girilmek istendi (400). */
    const val FUTURE_DAY = "future_day"

    /** [day] kaydı kurumun bugünü [today] iken düzenlenebilir mi? */
    fun isEditable(day: LocalDate, today: LocalDate): Boolean = day == today

    /** [day] artık kilitli mi (geçmiş gün)? */
    fun isLocked(day: LocalDate, today: LocalDate): Boolean = day < today
}
