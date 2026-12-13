package app.kres.server.core

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Testlerde zamanı sabitlemek için tek giriş noktası. */
interface AppClock {
    fun now(): Instant
    fun today(timezone: String): LocalDate = now().toLocalDateTime(TimeZone.of(timezone)).date
}

object SystemClock : AppClock {
    override fun now(): Instant = Clock.System.now()
}

class FixedClock(var instant: Instant) : AppClock {
    override fun now(): Instant = instant
}
