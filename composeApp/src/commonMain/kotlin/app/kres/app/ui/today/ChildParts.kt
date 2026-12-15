package app.kres.app.ui.today

import app.kres.app.ui.classroom.label
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.ui.main.*
import app.kres.app.data.repository.CommunityRepository
import app.kres.app.ui.classroom.describe
import app.kres.shared.model.EventDto
import app.kres.shared.model.AnnouncementDto
import app.kres.shared.model.PollDto
import app.kres.shared.model.HandoverType
import app.kres.shared.model.Feature
import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import app.kres.app.data.repository.ChildRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.BarAction
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.CloudPath
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KLink
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.KeyValues
import app.kres.app.ui.design.motion.FullPlate
import app.kres.app.ui.design.motion.staggerIn
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import app.kres.shared.model.MealAmount
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.PathStep
import app.kres.app.ui.design.QuickAction
import app.kres.app.ui.design.Section
import app.kres.app.ui.design.Stat
import app.kres.app.ui.design.Tile
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.calendar.MealSections
import app.kres.app.ui.media.MediaThumbnail
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import app.kres.shared.i18n.AppText
import app.kres.shared.model.AttendanceStatus
import app.kres.shared.model.ChildTodayDto
import app.kres.shared.model.DailyReportFields
import app.kres.shared.model.MediaDto
import app.kres.shared.model.ParticipantDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/** Günlük rapordan üç özet kutusu (`grid3 .stat`): öğle yemeği, uyku, ruh hâli. Rapor yoksa gösterilmez. */
internal data class DayStat(val icon: KI, val value: String, val label: String)

internal fun dayStats(day: ChildTodayDto): List<DayStat>? {
    val f = day.report?.fields ?: return null
    val list = listOfNotNull(
        f.lunch?.let { DayStat(KI.Meal, it.title, AppText.commonOgleYemegi()) },
        f.napMinutes?.let { DayStat(KI.Sleep, Format.napMinutes(it), AppText.todayUyku()) },
        f.mood?.let { DayStat(KI.Child, it.title, AppText.commonRuhHali()) },
    )
    return list.ifEmpty { null }
}

@Composable
internal fun StatsRow(stats: List<DayStat>) {
    // Kutular sırayla (50 ms arayla) belirir.
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        stats.forEachIndexed { i, s -> Stat(s.value, s.label, color = moduleColor(s.icon), icon = s.icon, modifier = Modifier.weight(1f).staggerIn(i)) }
        repeat(3 - stats.size) { Box(Modifier.weight(1f)) }
    }
}

/**
 * Yoklama kartı (ortak kart standardı: yüzey zemin, 26 köşe, yumuşak gölge). Yoklama henüz alınmadıysa dostça bir
 * "henüz alınmadı" kartı görünür; veli o gün gelmeyecekse buradan bildirir.
 */
@Composable
internal fun AttendanceCard(
    day: ChildTodayDto,
    zone: TimeZone,
    canReportAbsence: Boolean,
    busy: Boolean,
    onReportAbsence: () -> Unit,
) {
    val attendance = day.attendance
    val t = LocalSekerBulut.current
    Section(AppText.todayYoklama()) {
        Card(spacing = 12.dp) {
            if (attendance.status == AttendanceStatus.UNKNOWN) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    IconBubble(KI.Clock)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(AppText.v2homeYoklamaHenuzAlinmadi(), style = MaterialTheme.typography.titleSmall, color = t.ink)
                        Text(AppText.v2homeYoklamaIsaretleninceGorunur(), style = KresType.tileSub, color = t.muted)
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    IconBubble(KI.Att)
                    Column(Modifier.weight(1f)) {
                        Text(attendance.status.title, style = MaterialTheme.typography.titleSmall, color = t.ink)
                        attendance.checkInAt?.let {
                            Text("${AppText.todayGelisSaati()} · ${Format.time(it, zone)}", style = KresType.tileSub, color = t.muted)
                        }
                    }
                    Badge(attendance.status.title, attendance.status.badge())
                }
                val rows = listOfNotNull(
                    attendance.guardianNote?.let { AppText.todayNotunuz() to it },
                    attendance.note?.let { AppText.todayOgretmenNotu() to it },
                )
                if (rows.isNotEmpty()) KeyValues(rows)
            }
            if (canReportAbsence) {
                KButton(AppText.todayBuGunGelmeyecek(), onReportAbsence, kind = ButtonKind.Secondary, icon = KI.Cal, small = true, enabled = !busy, loading = busy)
            }
        }
    }
}

/** Kartın solundaki ikon: modül renginin açık tonunda yuvarlatılmış kutu (yalnız ikon modül renginde). */
@Composable
internal fun IconBubble(icon: KI) {
    val t = LocalSekerBulut.current
    Box(
        Modifier.size(52.dp).background(mix(moduleColor(icon), 0.16f, t.surface), RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center,
    ) { KIcon(icon, size = 30.dp) }
}

/**
 * "Bugün okulda" bulut yolu: geliş, servis ve teslim kayıtları ve verilen ilaçlar saat sırasıyla; son durak "şimdi".
 */
@Composable
internal fun DayPath(day: ChildTodayDto, zone: TimeZone, showHandovers: Boolean, showMedications: Boolean) {
    val brand = LocalBrand.current
    val steps = buildList {
        day.attendance.checkInAt?.let {
            add(it to PathStep(Format.time(it, zone), AppText.todayKreseGeldi(), day.attendance.guardianNote, moduleColor(KI.Att), KI.Att))
        }
        if (showHandovers) {
            day.handovers.forEach { h ->
                val who = listOfNotNull(h.personName, h.relation?.let { "($it)" }).joinToString(" ")
                val detail = listOfNotNull(who.ifBlank { null }, h.note).joinToString(" · ").ifBlank { AppText.todayKaydeden(h.recordedByName) }
                val icon = if (h.type == HandoverType.PICKED_UP) KI.Pick else KI.Bus
                add(h.at to PathStep(Format.time(h.at, zone), h.type.label(), detail, moduleColor(icon), icon))
            }
        }
        if (showMedications) {
            day.medications.forEach { dose ->
                dose.givenAt?.let { add(it to PathStep(Format.time(it, zone), dose.medication.name, dose.medication.dosage, moduleColor(KI.Med), KI.Med)) }
            }
        }
    }.sortedBy { it.first }.map { it.second }
    Section(AppText.todayBugunOkulda()) {
        if (steps.isEmpty()) {
            Note(AppText.commonHenuzKayitYok())
        } else {
            // Yeni durak (ör. teslim) eklenince şerit yeni durağa kadar dolar.
            CloudPath(steps, animateFill = true)
        }
    }
}

@Composable
internal fun ReportCard(day: ChildTodayDto, staggerFrom: Int = 0) {
    val fields = day.report?.fields
    Section(AppText.todayYemekVeUyku()) {
        Card {
            if (fields == null || fields == DailyReportFields()) {
                Note(AppText.todayOgretmenHenuzGirmedi())
                return@Card
            }
            // Satırlar sırayla belirir; öğünü "hepsini yedi" ise yanında dolu tabak çizilir.
            val rows = listOfNotNull(
                fields.breakfast?.let { Triple(AppText.commonKahvalti2(), it.title, it == MealAmount.ALL) },
                fields.lunch?.let { Triple(AppText.commonOgleYemegi(), it.title, it == MealAmount.ALL) },
                fields.snack?.let { Triple(AppText.commonIkindi2(), it.title, it == MealAmount.ALL) },
                fields.napMinutes?.let { Triple(AppText.todayUyku(), Format.napMinutes(it), false) },
                fields.mood?.let { Triple(AppText.commonRuhHali(), it.title, false) },
            )
            val t = LocalSekerBulut.current
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEachIndexed { i, (k, v, full) ->
                    Row(Modifier.staggerIn(staggerFrom + i), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(k, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = t.muted)
                        Text(
                            v,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = t.ink,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f),
                        )
                        if (full) FullPlate(full = true, size = 24.dp)
                    }
                }
            }
            fields.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = LocalSekerBulut.current.ink) }
            day.report?.updatedBy?.let { Note(AppText.commonGiren(it)) }
        }
    }
}

@Composable
internal fun MedicationSection(day: ChildTodayDto, zone: TimeZone) {
    Section(AppText.todayIlaclar()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            day.medications.forEach { dose ->
                val med = dose.medication
                val given = dose.givenAt
                Tile(
                    title = "${med.timeOfDay} · ${med.name}",
                    icon = KI.Med,
                    subtitle = med.dosage,
                    showChevron = false,
                    end = {
                        if (given != null) Badge(AppText.todayVerildi(Format.time(given, zone)), BadgeKind.Ok)
                        else Badge(AppText.commonBekliyor(), BadgeKind.Warn)
                    },
                )
            }
        }
    }
}

/** Günün menüsü: ortak kart, içinde öğün bölmeleri; "Yemek listesi" bağlantısı kendi ekranını açar. */
@Composable
internal fun MenuSection(day: ChildTodayDto, onOpenList: () -> Unit) {
    Section(AppText.todayGununMenusu(), action = { KLink(AppText.calendarYemekListesi(), onOpenList) }) {
        val menu = day.menu
        Card(onClick = onOpenList) {
            if (menu == null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    IconBubble(KI.Meal)
                    Note(AppText.todayBuGunIcinMenuGirilmemis(), Modifier.weight(1f))
                }
            } else {
                MealSections(menu)
            }
        }
    }
}

@Composable
internal fun MediaSection(media: List<MediaDto>, onOpen: (MediaDto) -> Unit) {
    Section(AppText.todaySonFotograflar()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(media, key = { it.id }) { item ->
                MediaThumbnail(item, onClick = { onOpen(item) }, modifier = Modifier.size(104.dp))
            }
        }
    }
}

/** "Bu gün gelmeyecek" alt sayfası: isteğe bağlı kısa not, öğretmene bildirilir. */
@Composable
internal fun AbsenceSheet(visible: Boolean, date: LocalDate, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember(visible) { mutableStateOf("") }
    KSheet(visible = visible, onDismiss = onDismiss, title = AppText.todayGelmeyecek(Format.dayWithName(date))) {
        Text(AppText.todayOgretmeneBildirilecekIstersenizKisaBir(), style = MaterialTheme.typography.bodyLarge, color = LocalSekerBulut.current.muted)
        KField(reason, { reason = it }, label = AppText.commonNotIstegeBagli(), lines = 3, maxLength = 300)
        KButton(AppText.todayBildir(), { onConfirm(reason) }, icon = KI.Send, fill = true)
        KButton(AppText.commonVazgec(), onDismiss, kind = ButtonKind.Neutral, fill = true)
    }
}

internal fun AttendanceStatus.badge() = when (this) {
    AttendanceStatus.PRESENT -> BadgeKind.Ok
    AttendanceStatus.ABSENT -> BadgeKind.Bad
    AttendanceStatus.REPORTED_ABSENT -> BadgeKind.Warn
    AttendanceStatus.UNKNOWN -> BadgeKind.Neutral
}
