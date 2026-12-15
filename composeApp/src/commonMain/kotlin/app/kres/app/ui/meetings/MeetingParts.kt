package app.kres.app.ui.meetings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kres.app.ui.common.Format
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KDateField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KTimeField
import app.kres.app.ui.design.Note
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.MeetingText
import app.kres.shared.model.MeetingDto
import app.kres.shared.model.MeetingStatus
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Durumun dile göre adı (enum başlığı Türkçedir; ekran dil paketinden okur). */
internal fun MeetingStatus.label(): String = when (this) {
    MeetingStatus.REQUESTED -> MeetingText.durumIstek()
    MeetingStatus.PROPOSED -> MeetingText.durumOneri()
    MeetingStatus.SCHEDULED -> MeetingText.durumPlanli()
    MeetingStatus.HELD -> MeetingText.durumGorusuldu()
    MeetingStatus.REJECTED -> MeetingText.durumRed()
    MeetingStatus.CANCELLED -> MeetingText.durumIptal()
}

internal fun MeetingStatus.badge(): BadgeKind = when (this) {
    MeetingStatus.REQUESTED, MeetingStatus.PROPOSED -> BadgeKind.Warn
    MeetingStatus.SCHEDULED -> BadgeKind.Info
    MeetingStatus.HELD -> BadgeKind.Ok
    MeetingStatus.REJECTED, MeetingStatus.CANCELLED -> BadgeKind.Neutral
}

/** Planlı ve saati geçmiş: personel "Görüştüm" diyebilir. */
internal fun MeetingDto.awaitingHeld(now: Instant = Clock.System.now()): Boolean =
    status == MeetingStatus.SCHEDULED && (startsAt?.let { it <= now } ?: false)

/** "14 Aralık 15:00–15:30". */
internal fun range(start: Instant, end: Instant?, zone: TimeZone): String =
    Format.dateTime(start, zone) + (end?.let { "–" + Format.time(it, zone) } ?: "")

/** Ekranda kart için kısa zaman satırı. */
internal fun MeetingDto.whenText(zone: TimeZone): String? = when {
    startsAt != null -> range(startsAt!!, endsAt, zone)
    slots.isNotEmpty() -> MeetingText.istekZamanlari(slots.size)
    else -> null
}

/** Kartın sıralama tarihi (yeni → eski listelerde). */
internal fun MeetingDto.sortAt(): Instant = startsAt ?: slots.firstOrNull()?.startsAt ?: createdAt

/**
 * Görüşme kartı: konu, çocuk, zaman, durum rozeti ve isteğe bağlı satır içi işlemler ([actions]).
 * Karta dokununca görüşme açılır.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MeetingCard(
    meeting: MeetingDto,
    zone: TimeZone,
    showChild: Boolean,
    onOpen: () -> Unit,
    actions: (@Composable () -> Unit)? = null,
) {
    val t = LocalSekerBulut.current
    val status = if (meeting.awaitingHeld()) MeetingText.gorustumBekliyor() else meeting.status.label()
    Card(padding = PaddingValues(14.dp), onClick = onOpen, modifier = Modifier.semantics { contentDescription = "${meeting.topic}, $status" }) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(meeting.topic, style = MaterialTheme.typography.titleSmall, color = t.ink)
                val sub = listOfNotNull(
                    meeting.participantName.takeIf { showChild } ?.let { n -> listOfNotNull(n, meeting.groupName).joinToString(" · ") },
                    meeting.whenText(zone),
                    meeting.location,
                ).joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, style = KresType.tileSub, color = t.muted)
            }
            Badge(status, if (meeting.awaitingHeld()) BadgeKind.Warn else meeting.status.badge())
        }
        meeting.requestNote?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = t.ink) }
        meeting.closedReason?.takeIf { meeting.status == MeetingStatus.REJECTED || meeting.status == MeetingStatus.CANCELLED }
            ?.let { Note(MeetingText.gerekce(it)) }
        if (actions != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
        }
    }
}

@Composable
internal fun ActionButton(text: String, onClick: () -> Unit, kind: ButtonKind = ButtonKind.Secondary, icon: KI? = null, enabled: Boolean = true) =
    KButton(text, onClick, kind = kind, icon = icon, small = true, enabled = enabled)

/** Tarih + başlangıç + bitiş saati; kurumun saat diliminde. */
internal data class TimeRange(val date: LocalDate? = null, val start: LocalTime? = null, val end: LocalTime? = null) {
    fun startInstant(zone: TimeZone): Instant? = if (date != null && start != null) LocalDateTime(date, start).toInstant(zone) else null
    fun endInstant(zone: TimeZone): Instant? = if (date != null && end != null) LocalDateTime(date, end).toInstant(zone) else null
    fun valid(zone: TimeZone, future: Boolean = true): Boolean {
        val s = startInstant(zone) ?: return false
        val e = endInstant(zone) ?: return false
        return e > s && (!future || s > Clock.System.now())
    }

    companion object {
        /** Önerilen varsayılan: yarın 15.00–15.30 (kullanıcı değiştirir). */
        fun suggested(today: LocalDate): TimeRange =
            TimeRange(today.plus(1, DateTimeUnit.DAY), LocalTime(15, 0), LocalTime(15, 30))

        fun around(start: Instant?, end: Instant?, zone: TimeZone): TimeRange {
            val s = start?.toLocalDateTime(zone)
            return TimeRange(s?.date, s?.time, end?.toLocalDateTime(zone)?.time)
        }
    }
}

/** Gün ve saat aralığı alanları (alt sayfa formlarında). */
@Composable
internal fun TimeRangeFields(value: TimeRange, onChange: (TimeRange) -> Unit, min: LocalDate?) {
    KDateField(value.date, { onChange(value.copy(date = it)) }, label = MeetingText.gun(), min = min)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        KTimeField(value.start, { onChange(value.copy(start = it, end = value.end ?: it?.let { s -> LocalTime((s.hour + 1).coerceAtMost(23), s.minute) })) }, label = MeetingText.baslangic(), modifier = Modifier.weight(1f))
        KTimeField(value.end, { onChange(value.copy(end = it)) }, label = MeetingText.bitis(), modifier = Modifier.weight(1f))
    }
}
