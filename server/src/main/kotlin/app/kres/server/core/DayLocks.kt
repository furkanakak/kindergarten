package app.kres.server.core

import app.kres.shared.model.DayLock
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate

/**
 * Geçmiş gün kilidi (bkz. [DayLock]): yoklama, yemek, ilaç dozu ve teslim kayıtları yalnızca kendi günlerinde
 * yazılır. [today] kurumun saat dilimindeki bugündür (`clock.today(orgTimezone(user))`). Müdür için de istisna yoktur.
 */
const val PAST_DAY_MESSAGE = "Geçmiş günler değiştirilemez"

/** [day] geçmiş bir günse 409 `past_day_locked`. Gelecek günler (ör. velinin "gelmeyecek" bildirimi) serbesttir. */
fun requireNotPastDay(day: LocalDate, today: LocalDate) {
    if (DayLock.isLocked(day, today)) throw ApiException(HttpStatusCode.Conflict, DayLock.PAST_DAY_LOCKED, PAST_DAY_MESSAGE)
}

/** Kayıt yalnızca bugün için: geçmiş gün 409 `past_day_locked`, gelecek gün 400 `future_day`. */
fun requireToday(day: LocalDate, today: LocalDate) {
    requireNotPastDay(day, today)
    if (!DayLock.isEditable(day, today)) badRequest("Henüz gelmemiş bir gün için kayıt yapılamaz", DayLock.FUTURE_DAY)
}
