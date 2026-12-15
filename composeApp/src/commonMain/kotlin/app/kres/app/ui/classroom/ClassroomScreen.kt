package app.kres.app.ui.classroom

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kres.app.AppContainer
import app.kres.app.session.Access
import app.kres.app.session.ClassroomSection
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.Page
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KLink
import app.kres.app.ui.design.KTabs
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText
import app.kres.shared.model.DayLock
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** Başlıktaki durum rozetleri ("Geldi 8", "Gelmedi 2"): bölümler kendi sayılarını buraya bildirir. */
internal typealias HeaderBadges = List<Pair<String, BadgeKind>>

/**
 * Personelin sınıf konusu sayfası (Şeker Bulut `att`): tek konu, tek sayfa. Yoklama alt sekmedir; yemek, ilaç ve
 * teslim Bugün kartlarından açılır. Başlıkta sınıf seçici (aramalı liste), gün değiştirici (geçmiş günler salt
 * okunur) ve durum rozetleri; altında konunun listesi kayar.
 *
 * Bölüm kendi ViewModel'ini sınıf + gün anahtarıyla kurar; sınıf ya da gün değişince yeniden yüklenir.
 */
@Composable
fun ClassTopicScreen(container: AppContainer, access: Access, section: ClassroomSection, onBack: (() -> Unit)?) {
    // Gece yarısı ekran açıkken geçerse bugün değişir: gösterilen gün geçmişe düşer ve düzenleme kilitlenir.
    val today = rememberOrgToday(access::today)
    // Yoklamada sınıf seçicinin başında "Tüm öğrenciler" durur: yetkili olunan bütün sınıflar tek listede.
    val allChildren = section == ClassroomSection.ATTENDANCE
    val (selected, select) = rememberClassSelection(access, allowAll = false, allChildrenOption = allChildren)
    val showAll = allChildren && selected == ALL_CHILDREN
    val groupId = selected?.takeIf { !showAll } ?: access.pickerGroups.first().id
    var dateText by rememberSaveable { mutableStateOf(today.toString()) } // LocalDate kaydedilemediği için metin
    val date = LocalDate.parse(dateText)
    val placeName = if (showAll) AppText.classroomTumOgrenciler() else access.groups.first { it.id == groupId }.name

    var message by remember { mutableStateOf<String?>(null) }
    val showMessage: (String) -> Unit = { message = it }
    var badges by remember(section, groupId, dateText) { mutableStateOf<HeaderBadges>(emptyList()) }
    val onBadges: (HeaderBadges) -> Unit = { badges = it }

    Page(
        title = section.pageTitle(),
        subtitle = if (date == today) "$placeName · ${AppText.commonBugun()}" else placeName,
        onBack = onBack,
        headerColor = moduleColor(section.icon),
        message = message,
        onMessageShown = { message = null },
        header = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ClassPickerRow(
                    access, if (showAll) null else groupId, allowAll = allChildren, onSelect = { id -> select(id) },
                    allLabel = AppText.classroomTumOgrenciler().takeIf { allChildren },
                )
                DateRow(date, today, onChange = { dateText = it.toString() })
                if (badges.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        badges.forEach { (text, kind) -> Badge(text, kind) }
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                val key = "${if (showAll) "all" else groupId}/$date"
                // Geçmiş günler salt okunur (sunucu da reddeder); bugün düzenlenebilir.
                val dayEditable = DayLock.isEditable(date, today)
                when (section) {
                    ClassroomSection.ATTENDANCE -> AttendanceSection(container, access, groupId.takeIf { !showAll }, date, dayEditable, key, padding, showMessage, onBadges)
                    ClassroomSection.MEALS -> MealsSection(container, groupId, date, dayEditable, key, padding, showMessage)
                    ClassroomSection.MEDICATION -> DosesSection(container, access, groupId, date, dayEditable, key, padding, showMessage, onBadges)
                    ClassroomSection.HANDOVER -> HandoverSection(container, access, groupId, date, isToday = dayEditable, key, padding, showMessage, onBadges)
                }
            }
        }
    }
}

/** Sayfa başlığı: Yoklama, Bugünkü yemek, İlaç, Teslim. */
internal fun ClassroomSection.pageTitle(): String = when (this) {
    ClassroomSection.ATTENDANCE -> AppText.classroomYoklama()
    ClassroomSection.MEALS -> AppText.akisBugunkuYemek()
    ClassroomSection.MEDICATION -> AppText.classroomIlac()
    ClassroomSection.HANDOVER -> AppText.classroomTeslim()
}

/** Bölümün başlık rengi ve ikonu (artifact `SMOD`). */
internal val ClassroomSection.icon: KI
    get() = when (this) {
        ClassroomSection.ATTENDANCE -> KI.Att
        ClassroomSection.MEALS -> KI.Meal
        ClassroomSection.MEDICATION -> KI.Med
        ClassroomSection.HANDOVER -> KI.Pick
    }

/** "‹ Bugün · 14 Aralık 2026 ›" gün değiştirici; başlığın içinde, kenar boşluğu olmadan. Geleceğe geçilemez. */
@Composable
private fun DateRow(date: LocalDate, today: LocalDate, onChange: (LocalDate) -> Unit) {
    val t = LocalSekerBulut.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        KButton(null, { onChange(date.minus(DatePeriod(days = 1))) }, kind = ButtonKind.Neutral, icon = KI.Larr, small = true, contentDescription = AppText.commonOncekiGun())
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (date == today) AppText.commonBugun() else Format.dayName(date.dayOfWeek),
                style = KresType.link,
                color = LocalBrand.current.ink,
            )
            Text(Format.date(date), style = MaterialTheme.typography.titleSmall, color = t.ink)
        }
        if (date != today) KLink(AppText.commonBugun(), { onChange(today) }, Modifier.padding(end = 8.dp))
        KButton(
            null,
            { onChange(date.plus(DatePeriod(days = 1))) },
            kind = ButtonKind.Neutral,
            icon = KI.Rarr,
            small = true,
            enabled = date < today,
            contentDescription = AppText.commonSonrakiGun(),
        )
    }
}

/** Bölüm listelerinin dış boşluğu: başlığın altından başlar, alt menünün üstünde biter. */
internal fun listPadding(padding: PaddingValues, extraBottom: androidx.compose.ui.unit.Dp = 0.dp) = PaddingValues(
    start = 18.dp,
    end = 18.dp,
    top = padding.calculateTopPadding() + 18.dp,
    bottom = padding.calculateBottomPadding() + 40.dp + extraBottom,
)

/** Yükleniyor / hata görünümü başlığın altında dursun. */
internal fun belowHeader(padding: PaddingValues): Modifier = Modifier.padding(top = padding.calculateTopPadding())

/** Bölüm başlığın rozetlerini bildirir; liste değişince günceller. */
@Composable
internal fun ReportBadges(badges: HeaderBadges, onBadges: (HeaderBadges) -> Unit) {
    LaunchedEffect(badges) { onBadges(badges) }
}

/**
 * Kurumun bugünü; ekran açıkken gece yarısı geçerse kendiliğinden yenilenir (yarım dakikada bir ve uygulama öne
 * gelince bakılır). Yeniden başlatmadan geçmiş güne düşen kayıtların düzenlemesi kapanır.
 */
@Composable
internal fun rememberOrgToday(today: () -> LocalDate): LocalDate {
    var value by remember { mutableStateOf(today()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(TODAY_TICK_MILLIS)
            value = today()
        }
    }
    LifecycleResumeEffect(Unit) {
        value = today()
        onPauseOrDispose { }
    }
    return value
}

internal const val TODAY_TICK_MILLIS = 30_000L

/** Geçmiş gün bölümlerinin üstündeki uyarı: "Geçmiş günler değiştirilemez". */
@Composable
internal fun PastDayNote() {
    SectionHint(AppText.classroomGecmisGunlerDegistirilemez())
}

/** Bölümlerin üstündeki açıklama satırı (`.note`). */
@Composable
internal fun SectionHint(text: String) {
    Note(text, Modifier.padding(horizontal = 4.dp))
}
