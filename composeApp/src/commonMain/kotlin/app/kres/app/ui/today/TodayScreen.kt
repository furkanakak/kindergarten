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
import app.kres.app.ui.lessonplan.lessonPlanTodayItem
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
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.PathStep
import app.kres.app.ui.design.QuickAction
import app.kres.app.ui.design.Section
import app.kres.app.ui.design.Stat
import app.kres.app.ui.design.Tile
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.design.motion.CloudRefreshBox
import app.kres.app.ui.design.topInset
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

/**
 * Velinin ana sayfası: seçili çocuğun BUGÜNÜ (tarih seçici yok). Çocuğun günü tek istekte gelir; etkinlik, duyuru ve
 * anket kartları için ayrıca topluluk verisi yüklenir (yüklenemezse o kartlar görünmez).
 */
class TodayViewModel(
    private val children: ChildRepository,
    private val today: LocalDate,
    firstChildId: String,
    private val community: CommunityRepository? = null,
    private val zone: TimeZone = TimeZone.UTC,
) : ViewModel() {
    /** "Yeni" bölümü ve etkinlik kartı: en yakın etkinlik, son duyuru, yanıt bekleyen anket. */
    data class Extras(val nextEvent: EventDto? = null, val latestAnnouncement: AnnouncementDto? = null, val openPoll: PollDto? = null)

    data class UiState(
        val childId: String,
        val date: LocalDate,
        val content: LoadState<ChildTodayDto> = LoadState.Loading,
        val extras: Extras = Extras(),
        val reportingAbsence: Boolean = false,
        val message: String? = null,
        /** Çekip yenile sürüyor: içerik ekranda kalır. */
        val refreshing: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState(childId = firstChildId, date = today))
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var loadJob: Job? = null

    init {
        load()
        loadExtras()
    }

    fun selectChild(id: String) {
        _state.update { it.copy(childId = id) }
        load()
    }

    fun load() {
        val (childId, date) = _state.value.let { it.childId to it.date }
        _state.update { it.copy(content = LoadState.Loading) }
        loadJob?.cancel() // hızlı çocuk değiştirmede eski istek yeni sonucun üstüne yazmasın
        loadJob = viewModelScope.launch {
            val result = loadState { children.today(childId, date) }
            _state.update { it.copy(content = result) }
        }
    }

    /** Çekip yenile: eski gün görünür kalır, yenisi gelince yerine konur (başarısızsa eskisi korunur). */
    fun refresh(quiet: Boolean = false) {
        val s = _state.value
        if (s.refreshing) return
        if (!quiet) _state.update { it.copy(refreshing = true) }
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val result = loadState { children.today(s.childId, s.date) }
            _state.update {
                val keep = result !is LoadState.Ready && it.content is LoadState.Ready
                it.copy(content = if (keep) it.content else result, refreshing = false)
            }
        }
        loadExtras()
    }

    private fun loadExtras() {
        val repo = community ?: return
        viewModelScope.launch {
            val now = Clock.System.now()
            val event = runCatching { repo.events(today, today.plus(DatePeriod(days = 60))) }.getOrNull()
                ?.filter { (it.endsAt ?: it.startsAt) >= now || it.startsAt.toLocalDateTime(zone).date == today }
                ?.minByOrNull { it.startsAt }
            val announcement = runCatching { repo.announcements() }.getOrNull()?.maxByOrNull { it.createdAt }
            val poll = runCatching { repo.polls() }.getOrNull()
                ?.filter { it.myOptionIds.isEmpty() && (it.closesAt == null || it.closesAt!! > now) }
                ?.maxByOrNull { it.createdAt }
            _state.update { it.copy(extras = Extras(event, announcement, poll)) }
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
 * Ekran yığında bekleyip yeniden göründüğünde (alt sayfadan geri, sekmeye dönüş) [onReturn] çağrılır; ilk açılışta
 * çağrılmaz (o zaman ViewModel zaten yükler). Bayrak ekranın kayıtlı durumunda tutulur: yığındaki ekran
 * kompozisyondan çıkıp geri gelince de korunur.
 */
@Composable
internal fun RefreshOnReturn(onReturn: () -> Unit) {
    var shown by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (shown) onReturn() else shown = true }
}

/** Velinin sayfaları aynı çocuğu izler: üstteki seçici değişince sayfanın ViewModel'i de o çocuğa geçer. */
@Composable
internal fun rememberChildDay(container: AppContainer, access: Access, key: String, withExtras: Boolean = false): TodayViewModel {
    val today = remember { access.today() }
    val vm = viewModel(key = key) {
        TodayViewModel(
            container.childRepository, today, (access.selectedChild ?: access.children.first()).id,
            community = container.communityRepository.takeIf { withExtras }, zone = access.timeZone,
        )
    }
    val selectedId = access.selectedChild?.id
    LaunchedEffect(selectedId) { if (selectedId != null && selectedId != vm.state.value.childId) vm.selectChild(selectedId) }
    return vm
}

/**
 * Velinin ana sayfası (Şeker Bulut `home`): başlıkta selam ve çocuk kartı; altında bugünün konu kartları (devam,
 * yemek, günlük rapor, ilaç, teslim, etkinlik), sonra "Yeni" (son duyuru, açık anket, yeni fotoğraflar). Her kart
 * kendi sayfasını açar. Kurumda kapalı modüllerin kartları görünmez.
 */
@Composable
fun TodayScreen(container: AppContainer, access: Access, onNavigate: (Any) -> Unit = {}) {
    val vm = rememberChildDay(container, access, key = "home", withExtras = true)
    val state by vm.state.collectAsStateWithLifecycle()
    // Kartın sayfasından (teslim planı, devamsızlık bildirimi, ilaç) dönünce kartlar sessizce yenilenir.
    RefreshOnReturn { vm.refresh(quiet = true) }
    val child = access.children.firstOrNull { it.id == state.childId } ?: access.selectedChild ?: access.children.first()
    val loaded = (state.content as? LoadState.Ready)?.value
    val lessons = app.kres.app.ui.lessonplan.rememberLessonPlanToday(container, access, child.groupId, refresh = state.refreshing)

    CloudRefreshBox(state.refreshing, onRefresh = vm::refresh, indicatorTop = topInset(), contentDescription = AppText.feedYukleniyor()) {
        Page(
            title = AppText.todayCocukBugun(child.firstName),
            subtitle = greeting(access),
            message = state.message,
            onMessageShown = vm::messageShown,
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
                        val cards = guardianCards(access, day, state.extras)
                        if (cards.isNotEmpty()) item { HomeCardGrid(cards, onNavigate) }
                        lessonPlanTodayItem(lessons, onNavigate)
                        val news = guardianNews(access, day, state.extras)
                        if (news.isNotEmpty()) {
                            item {
                                Section(AppText.akisYeni()) {
                                    news.forEach { n -> Tile(n.title, icon = n.icon, subtitle = n.subtitle, onClick = { onNavigate(n.route) }) }
                                }
                            }
                        }
                        item(key = "meetings-${child.id}") { app.kres.app.ui.meetings.GuardianChildMeetingsSection(container, access, child.id) }
                    }
                }
            }
        }
    }
}

/** Velinin bugün kartları. */
internal fun guardianCards(access: Access, day: ChildTodayDto, extras: TodayViewModel.Extras): List<HomeCard> = buildList {
    val zone = access.timeZone
    if (access.has(Feature.ATTENDANCE)) {
        val a = day.attendance
        add(
            HomeCard(
                KI.Att, AppText.akisDevam(),
                if (a.status == AttendanceStatus.UNKNOWN) AppText.akisHenuzIsaretlenmedi() else a.status.title,
                a.checkInAt?.let { Format.time(it, zone) }, ChildAttendanceRoute,
            ),
        )
    }
    if (access.showMenu) {
        val lunch = day.report?.fields?.lunch?.let { AppText.akisOgle(it.title) } ?: day.menu?.lunch
        add(HomeCard(KI.Meal, AppText.classroomYemek(), lunch ?: AppText.todayBuGunIcinMenuGirilmemis(), AppText.akisListeyiAc(), MealListRoute))
    }
    if (access.has(Feature.DAILY_REPORT)) {
        val f = day.report?.fields
        val value = listOfNotNull(f?.napMinutes?.let { Format.napMinutes(it) }, f?.mood?.title).joinToString(" · ")
        add(HomeCard(KI.Sleep, AppText.akisGunlukRapor(), value.ifBlank { AppText.todayOgretmenHenuzGirmedi() }, null, ChildReportRoute))
    }
    if (access.showChildMedications) {
        val doses = day.medications
        val given = doses.count { it.givenAt != null }
        val value = when {
            doses.isEmpty() -> AppText.akisBugunIlacYok()
            given == doses.size -> AppText.akisDozlarVerildi()
            else -> AppText.akisDozBekliyor(doses.size - given)
        }
        add(HomeCard(KI.Med, AppText.classroomIlac(), value, doses.firstOrNull()?.medication?.let { "${it.name} ${it.dosage}" }, ChildMedicationsRoute))
    }
    if (access.has(Feature.HANDOVER)) {
        val picked = day.handovers.lastOrNull { it.type == HandoverType.PICKED_UP }
        val value = when {
            picked != null -> AppText.akisTeslimEdildiSaat(Format.time(picked.at, zone))
            day.pickupPlan != null -> day.pickupPlan!!.describe()
            else -> AppText.akisKimAlacakSec()
        }
        add(HomeCard(KI.Pick, AppText.classroomTeslim(), value, AppText.akisDegistir().takeIf { picked == null && access.canSetPickupPlan }, ChildPickupRoute, home = picked != null))
    }
    if (access.showEvents) {
        val e = extras.nextEvent
        add(
            HomeCard(
                KI.Event, AppText.akisEtkinlik(), e?.title ?: AppText.calendarYaklasanEtkinlikYok(),
                e?.let { Format.dateTime(it.startsAt, zone) + (it.location?.let { l -> " · $l" } ?: "") }, EventsRoute(e?.id),
            ),
        )
    }
}

/** "Yeni" bölümünün satırı. */
internal data class NewsRow(val icon: KI, val title: String, val subtitle: String?, val route: Any)

internal fun guardianNews(access: Access, day: ChildTodayDto, extras: TodayViewModel.Extras): List<NewsRow> = buildList {
    val zone = access.timeZone
    if (access.showAnnouncements) extras.latestAnnouncement?.let {
        add(NewsRow(KI.Ann, AppText.akisDuyuruBaslik(it.title), "${it.createdByName} · ${Format.dateTime(it.createdAt, zone)}", AnnouncementsRoute))
    }
    if (access.showPolls) extras.openPoll?.let {
        add(NewsRow(KI.Poll, AppText.akisAnketBaslik(it.question), it.closesAt?.let { c -> AppText.akisSonGun(Format.dateTime(c, zone)) }, PollsRoute))
    }
    if (access.showMedia && day.latestMedia.isNotEmpty()) {
        add(NewsRow(KI.Gal, AppText.akisYeniFotograflar(), AppText.akisMedyaSayisi(day.latestMedia.size), FeedRoute))
    }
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

