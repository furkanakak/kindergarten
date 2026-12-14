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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kres.app.AppContainer
import app.kres.app.session.Access
import app.kres.app.session.ClassroomSection
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.Page
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.ChipRow
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KLink
import app.kres.app.ui.design.KTabs
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText
import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** Başlıktaki durum rozetleri ("Geldi 8", "Gelmedi 2"): bölümler kendi sayılarını buraya bildirir. */
internal typealias HeaderBadges = List<Pair<String, BadgeKind>>

/**
 * Personelin sınıf ekranı (Şeker Bulut `ohome` / `att`). Bulutlu başlıkta selam, "<Sınıf> bugün", sınıf çipleri,
 * gün değiştirici ve bölüm sekmeleri (yoklama, yemek, ilaç, teslim) durur; altında seçili bölümün listesi kayar.
 * Hangi bölümlerin görüneceğini [Access.classroomSections] belirler: örneğin servis görevlisi yalnızca
 * yoklamayı (salt okunur) ve teslim zincirini görür.
 *
 * Her bölüm kendi ViewModel'ini sınıf + gün anahtarıyla kurar; sınıf ya da gün değişince bölüm yeniden yüklenir.
 */
@Composable
fun ClassroomScreen(container: AppContainer, access: Access) {
    val today = remember { access.today() }
    val sections = access.classroomSections
    var groupId by rememberSaveable { mutableStateOf(access.groups.first().id) }
    var dateText by rememberSaveable { mutableStateOf(today.toString()) } // LocalDate kaydedilemediği için metin
    var sectionIndex by rememberSaveable { mutableStateOf(0) }
    val date = LocalDate.parse(dateText)
    val section = sections[sectionIndex.coerceIn(sections.indices)]
    val group = access.groups.first { it.id == groupId }

    var message by remember { mutableStateOf<String?>(null) }
    val showMessage: (String) -> Unit = { message = it }
    var badges by remember(section, groupId, dateText) { mutableStateOf<HeaderBadges>(emptyList()) }
    val onBadges: (HeaderBadges) -> Unit = { badges = it }

    val greeting = remember {
        val hour = Clock.System.now().toLocalDateTime(access.timeZone).hour
        val firstName = access.me.user.displayName.substringBefore(' ')
        when {
            hour < 12 -> AppText.todayGunaydin(firstName)
            hour < 18 -> AppText.todayIyiGunler(firstName)
            else -> AppText.todayIyiAksamlar(firstName)
        }
    }

    Page(
        title = if (date == today) AppText.todayCocukBugun(group.name) else group.name,
        subtitle = greeting,
        headerColor = moduleColor(section.icon),
        message = message,
        onMessageShown = { message = null },
        header = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (access.groups.size > 1) {
                    ChipRow {
                        access.groups.forEach { g ->
                            KChip(g.name, selected = g.id == groupId, onClick = { groupId = g.id }, role = Role.RadioButton)
                        }
                    }
                }
                DateRow(date, today, onChange = { dateText = it.toString() })
                if (sections.size > 1) {
                    KTabs(sections.map { it.title }, sections.indexOf(section), onSelect = { sectionIndex = it })
                }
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
                val key = "$groupId/$date"
                when (section) {
                    ClassroomSection.ATTENDANCE -> AttendanceSection(container, access, groupId, date, key, padding, showMessage, onBadges)
                    ClassroomSection.MEALS -> MealsSection(container, groupId, date, key, padding, showMessage)
                    ClassroomSection.MEDICATION -> DosesSection(container, access, groupId, date, key, padding, showMessage, onBadges)
                    ClassroomSection.HANDOVER -> HandoverSection(container, access, groupId, date, isToday = date == today, key, padding, showMessage, onBadges)
                }
            }
        }
    }
}

/** Bölümün başlık rengi ve ikonu (artifact `SMOD`). */
private val ClassroomSection.icon: KI
    get() = when (this) {
        ClassroomSection.ATTENDANCE -> KI.Att
        ClassroomSection.MEALS -> KI.Meal
        ClassroomSection.MEDICATION -> KI.Med
        ClassroomSection.HANDOVER -> KI.Bus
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

/** Bölümlerin üstündeki açıklama satırı (`.note`). */
@Composable
internal fun SectionHint(text: String) {
    Note(text, Modifier.padding(horizontal = 4.dp))
}
