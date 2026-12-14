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
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.PathStep
import app.kres.app.ui.design.QuickAction
import app.kres.app.ui.design.Section
import app.kres.app.ui.design.Stat
import app.kres.app.ui.design.Tile
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.main.CalendarRoute
import app.kres.app.ui.main.ChildMedicationsRoute
import app.kres.app.ui.main.ChildVaccinationsRoute
import app.kres.app.ui.main.FeedRoute
import app.kres.app.ui.main.MealListRoute
import app.kres.app.ui.main.MessagesRoute
import app.kres.app.ui.main.NotificationsRoute
import app.kres.app.ui.main.OwnFeesRoute
import app.kres.app.ui.main.PollsRoute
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
import app.kres.shared.model.Feature
import app.kres.shared.model.HandoverType
import app.kres.shared.model.MediaDto
import app.kres.shared.model.ParticipantDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Velinin ana ekranı: seçili çocuğun bugünü tek bakışta (ana sayfada gün seçici yok; hep bugün).
 * Yoklama, teslim/servis durumu, yemek ve uyku, ilaçlar, günün menüsü ve son fotoğraflar.
 * Kurumda kapalı olan modüllerin bölümleri gösterilmez.
 */
class TodayViewModel(
    private val children: ChildRepository,
    private val today: LocalDate,
    firstChildId: String,
) : ViewModel() {
    data class UiState(
        val childId: String,
        val date: LocalDate,
        val content: LoadState<ChildTodayDto> = LoadState.Loading,
        val reportingAbsence: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState(childId = firstChildId, date = today))
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var loadJob: Job? = null

    init {
        load()
    }

    fun selectChild(id: String) {
        _state.update { it.copy(childId = id) }
        load()
    }

    fun load() {
        val (childId, date) = _state.value.let { it.childId to it.date }
        _state.update { it.copy(content = LoadState.Loading) }
        loadJob?.cancel() // hızlı gün değiştirmede eski istek yeni sonucun üstüne yazmasın
        loadJob = viewModelScope.launch {
            val result = loadState { children.today(childId, date) }
            _state.update { it.copy(content = result) }
        }
    }

    fun reportAbsence(reason: String) {
        val s = _state.value
        _state.update { it.copy(reportingAbsence = true) }
        viewModelScope.launch {
            attempt { children.reportAbsence(s.childId, s.date, reason.trim().ifBlank { null }) }
                .onSuccess {
                    _state.update { it.copy(reportingAbsence = false, message = AppText.todayOgretmeneBildirildi()) }
                    load()
                }
                .onFailure { e -> _state.update { it.copy(reportingAbsence = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    /** Bugün ya da ileri bir gün için, henüz yoklama alınmamışsa devamsızlık bildirilebilir. */
    fun canReportAbsence(day: ChildTodayDto): Boolean =
        day.date >= today && day.attendance.status == AttendanceStatus.UNKNOWN
}

/**
 * Velinin ana ekranı (Şeker Bulut `home`): başlıkta selam, "<Çocuk> bugün" ve çocuk kartı; altında günün özet
 * kutuları (yemek, uyku, ruh hâli), hızlı işlemler, yoklama, "Bugün okulda" bulut yolu, ilaçlar, menü ve son fotoğraflar.
 * Kurumda kapalı olan modüllerin bölümleri gösterilmez.
 */
@Composable
fun TodayScreen(container: AppContainer, access: Access, onOpenMedia: (MediaDto) -> Unit, onNavigate: (Any) -> Unit = {}) {
    val today = remember { access.today() }
    val vm = viewModel { TodayViewModel(container.childRepository, today, (access.selectedChild ?: access.children.first()).id) }
    // Seçili çocuk tek yerden gelir (üstteki seçici ya da bu ekrandaki seçim); ekran onu izler.
    val selectedId = access.selectedChild?.id
    LaunchedEffect(selectedId) { if (selectedId != null && selectedId != vm.state.value.childId) vm.selectChild(selectedId) }
    val state by vm.state.collectAsStateWithLifecycle()
    var absenceSheet by remember { mutableStateOf(false) }
    val child = access.children.firstOrNull { it.id == state.childId } ?: access.selectedChild ?: access.children.first()
    val loaded = (state.content as? LoadState.Ready)?.value

    Page(
        title = AppText.todayCocukBugun(child.firstName),
        subtitle = greeting(access),
        message = state.message,
        onMessageShown = vm::messageShown,
        actions = {
            BarAction(KI.Bell, AppText.commonBildirimler(), { onNavigate(NotificationsRoute) }, dot = access.me.unreadNotifications > 0)
        },
        header = { KidCard(child, access, loaded) },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.content, onRetry = vm::load, modifier = Modifier.padding(padding)) { day ->
                LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = KresDims.screen,
                        end = KresDims.screen,
                        top = padding.calculateTopPadding() + 8.dp,
                        bottom = padding.calculateBottomPadding() + 40.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(KresDims.gap),
                ) {
                    if (access.has(Feature.DAILY_REPORT)) dayStats(day)?.let { stats -> item { StatsRow(stats) } }
                    quickActions(access).takeIf { it.isNotEmpty() }?.let { qa -> item { QuickGrid(qa, onNavigate) } }
                    if (access.has(Feature.ATTENDANCE)) {
                        item {
                            AttendanceCard(
                                day = day,
                                zone = access.timeZone,
                                canReportAbsence = access.canReportAbsence && vm.canReportAbsence(day),
                                busy = state.reportingAbsence,
                                onReportAbsence = { absenceSheet = true },
                            )
                        }
                    }
                    if (access.has(Feature.ATTENDANCE) || access.has(Feature.HANDOVER)) {
                        item {
                            DayPath(
                                day = day,
                                zone = access.timeZone,
                                showHandovers = access.has(Feature.HANDOVER),
                                showMedications = access.has(Feature.MEDICATION),
                            )
                        }
                    }
                    if (access.has(Feature.DAILY_REPORT)) item { ReportCard(day) }
                    if (access.has(Feature.MEDICATION) && day.medications.isNotEmpty()) item { MedicationSection(day, access.timeZone) }
                    if (access.has(Feature.MENU)) item { MenuSection(day, onOpenList = { onNavigate(MealListRoute) }) }
                    if (access.has(Feature.MEDIA) && day.latestMedia.isNotEmpty()) item { MediaSection(day.latestMedia, onOpenMedia) }
                }
            }
        }
    }

    AbsenceSheet(
        visible = absenceSheet,
        date = state.date,
        onDismiss = { absenceSheet = false },
        onConfirm = { reason ->
            absenceSheet = false
            vm.reportAbsence(reason)
        },
    )
}

/** Günün saatine göre selam: "Günaydın Ayşe". */
private fun greeting(access: Access): String {
    val first = access.me.user.displayName.substringBefore(' ')
    val hour = Clock.System.now().toLocalDateTime(access.timeZone).hour
    return when {
        hour < 12 -> AppText.todayGunaydin(first)
        hour < 18 -> AppText.todayIyiGunler(first)
        else -> AppText.todayIyiAksamlar(first)
    }
}

/** Başlıktaki çocuk kartı (`kidCard`): 52'lik fotoğraf, ad, sınıf ve okulda olup olmadığı. */
@Composable
private fun KidCard(child: ParticipantDto, access: Access, day: ChildTodayDto?) {
    val t = LocalSekerBulut.current
    val group = access.groups.firstOrNull { it.id == child.groupId }?.name
    Card(padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Avatar("${child.firstName} ${child.lastName}", child.photoUrl, size = 52)
            Column(Modifier.weight(1f)) {
                Text("${child.firstName} ${child.lastName}", style = MaterialTheme.typography.titleSmall.copy(fontSize = 17.sp), color = t.ink)
                val line = listOfNotNull(group, child.allergies?.let { AppText.todayAlerji(it) }).joinToString(" · ")
                if (line.isNotEmpty()) Text(line, style = KresType.tileSub, color = t.muted, maxLines = 2)
            }
            day?.attendance?.status?.let { status ->
                if (status == AttendanceStatus.PRESENT && day.handovers.none { it.type == HandoverType.PICKED_UP }) {
                    Badge(AppText.todayOkulda(), BadgeKind.Ok)
                } else if (status != AttendanceStatus.UNKNOWN) {
                    Badge(status.title, status.badge())
                }
            }
        }
    }
}

/** Günlük rapordan üç özet kutusu (`grid3 .stat`): öğle yemeği, uyku, ruh hâli. Rapor yoksa gösterilmez. */
private data class DayStat(val icon: KI, val value: String, val label: String)

private fun dayStats(day: ChildTodayDto): List<DayStat>? {
    val f = day.report?.fields ?: return null
    val list = listOfNotNull(
        f.lunch?.let { DayStat(KI.Meal, it.title, AppText.commonOgleYemegi()) },
        f.napMinutes?.let { DayStat(KI.Sleep, Format.napMinutes(it), AppText.todayUyku()) },
        f.mood?.let { DayStat(KI.Child, it.title, AppText.commonRuhHali()) },
    )
    return list.ifEmpty { null }
}

@Composable
private fun StatsRow(stats: List<DayStat>) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        stats.forEach { s -> Stat(s.value, s.label, color = moduleColor(s.icon), icon = s.icon, modifier = Modifier.weight(1f)) }
        repeat(3 - stats.size) { Box(Modifier.weight(1f)) }
    }
}

/** Hızlı işlemler (`grid4 .qa`): velinin açık modülleri. */
private data class Qa(val icon: KI, val label: String, val route: Any)

private fun quickActions(access: Access): List<Qa> = buildList {
    if (access.showMessages) add(Qa(KI.Msg, AppText.commonMesajlar(), MessagesRoute))
    if (access.showChildMedications) add(Qa(KI.Med, AppText.commonIlacTalimatlari(), ChildMedicationsRoute))
    if (access.showChildVaccinations) add(Qa(KI.Vac, AppText.commonAsiKarti(), ChildVaccinationsRoute))
    if (access.showOwnFees) add(Qa(KI.Fee, AppText.commonAidat(), OwnFeesRoute))
    if (access.showPolls) add(Qa(KI.Poll, AppText.commonAnketler(), PollsRoute))
    if (access.showCalendar) add(Qa(KI.Cal, AppText.calendarTakvim(), CalendarRoute))
    if (access.showMedia) add(Qa(KI.Gal, AppText.feedAkis(), FeedRoute))
    add(Qa(KI.Bell, AppText.commonBildirimler(), NotificationsRoute))
}.take(8)

@Composable
private fun QuickGrid(items: List<Qa>, onNavigate: (Any) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { q -> QuickAction(q.icon, q.label, { onNavigate(q.route) }, Modifier.weight(1f)) }
                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Yoklama kartı (ortak kart standardı: yüzey zemin, 26 köşe, yumuşak gölge). Yoklama henüz alınmadıysa dostça bir
 * "henüz alınmadı" kartı görünür; veli o gün gelmeyecekse buradan bildirir.
 */
@Composable
private fun AttendanceCard(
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
private fun IconBubble(icon: KI) {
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
private fun DayPath(day: ChildTodayDto, zone: TimeZone, showHandovers: Boolean, showMedications: Boolean) {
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
            CloudPath(steps)
        }
    }
}

@Composable
private fun ReportCard(day: ChildTodayDto) {
    val fields = day.report?.fields
    Section(AppText.todayYemekVeUyku()) {
        Card {
            if (fields == null || fields == DailyReportFields()) {
                Note(AppText.todayOgretmenHenuzGirmedi())
                return@Card
            }
            KeyValues(
                listOfNotNull(
                    fields.breakfast?.let { AppText.commonKahvalti2() to it.title },
                    fields.lunch?.let { AppText.commonOgleYemegi() to it.title },
                    fields.snack?.let { AppText.commonIkindi2() to it.title },
                    fields.napMinutes?.let { AppText.todayUyku() to Format.napMinutes(it) },
                    fields.mood?.let { AppText.commonRuhHali() to it.title },
                ),
            )
            fields.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = LocalSekerBulut.current.ink) }
            day.report?.updatedBy?.let { Note(AppText.commonGiren(it)) }
        }
    }
}

@Composable
private fun MedicationSection(day: ChildTodayDto, zone: TimeZone) {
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
private fun MenuSection(day: ChildTodayDto, onOpenList: () -> Unit) {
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
private fun MediaSection(media: List<MediaDto>, onOpen: (MediaDto) -> Unit) {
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
private fun AbsenceSheet(visible: Boolean, date: LocalDate, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember(visible) { mutableStateOf("") }
    KSheet(visible = visible, onDismiss = onDismiss, title = AppText.todayGelmeyecek(Format.dayWithName(date))) {
        Text(AppText.todayOgretmeneBildirilecekIstersenizKisaBir(), style = MaterialTheme.typography.bodyLarge, color = LocalSekerBulut.current.muted)
        KField(reason, { reason = it }, label = AppText.commonNotIstegeBagli(), lines = 3, maxLength = 300)
        KButton(AppText.todayBildir(), { onConfirm(reason) }, icon = KI.Send, fill = true)
        KButton(AppText.commonVazgec(), onDismiss, kind = ButtonKind.Neutral, fill = true)
    }
}

private fun AttendanceStatus.badge() = when (this) {
    AttendanceStatus.PRESENT -> BadgeKind.Ok
    AttendanceStatus.ABSENT -> BadgeKind.Bad
    AttendanceStatus.REPORTED_ABSENT -> BadgeKind.Warn
    AttendanceStatus.UNKNOWN -> BadgeKind.Neutral
}
