package app.kres.app.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.ClassroomRepository
import app.kres.app.data.repository.CommunityRepository
import app.kres.app.data.repository.MessagesRepository
import app.kres.app.session.Access
import app.kres.app.session.ClassroomSection
import app.kres.app.ui.classroom.ClassPickerRow
import app.kres.app.ui.classroom.rememberClassSelection
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.loadState
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Section
import app.kres.app.ui.design.Tile
import app.kres.app.ui.design.motion.CloudRefreshBox
import app.kres.app.ui.design.motion.motionItem
import app.kres.app.ui.design.topInset
import app.kres.app.ui.main.AttendanceRoute
import app.kres.app.ui.main.ClassTopicRoute
import app.kres.app.ui.main.ConversationRoute
import app.kres.app.ui.main.EventsRoute
import app.kres.app.ui.messages.titleFor
import app.kres.shared.api.Api
import app.kres.shared.i18n.AppText
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.AttendanceStatus
import app.kres.shared.model.DailyReportDto
import app.kres.shared.model.EventDto
import app.kres.shared.model.HandoverDto
import app.kres.shared.model.HandoverType
import app.kres.shared.model.MedicationDoseDto
import app.kres.shared.model.ThreadDto
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * Kurumun "Bugün" verisi: seçili sınıfların (müdürde "Tüm sınıflar") bugünkü yoklaması, yemek girişi, ilaç dozları ve
 * teslimleri; en yakın etkinlik ve okunmamış mesajlar. Modülü kapalı bölüm istenmez ([Parts]).
 */
class StaffTodayViewModel(
    private val classroom: ClassroomRepository,
    private val community: CommunityRepository,
    private val messages: MessagesRepository,
    private val groupIds: List<String>,
    private val today: LocalDate,
    private val parts: Parts,
) : ViewModel() {
    /** Hangi bölümler yüklensin (kişinin erişimine göre). */
    data class Parts(
        val attendance: Boolean,
        val meals: Boolean,
        val doses: Boolean,
        val handovers: Boolean,
        val events: Boolean,
        val messages: Boolean,
    )

    data class Summary(
        val children: Int,
        val attendance: List<AttendanceEntryDto>?,
        val reports: List<DailyReportDto>?,
        val doses: List<MedicationDoseDto>?,
        val handovers: List<HandoverDto>?,
        val nextEvent: EventDto?,
        val unread: List<ThreadDto>,
    )

    private val _state = MutableStateFlow<LoadState<Summary>>(LoadState.Loading)
    val state: StateFlow<LoadState<Summary>> = _state.asStateFlow()

    /** Çekip yenile sürüyor: içerik ekranda kalır, yeni veri gelince yerine konur. */
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = LoadState.Loading
        viewModelScope.launch { _state.update { fetch() } }
    }

    /** Çekip yenile: eski içerik görünür kalır; yenileme başarısızsa eskisi korunur. */
    fun refresh(quiet: Boolean = false) {
        if (_refreshing.value) return
        if (!quiet) _refreshing.value = true
        viewModelScope.launch {
            val result = fetch()
            _state.update { old -> if (result is LoadState.Ready || old !is LoadState.Ready) result else old }
            _refreshing.value = false
        }
    }

    private suspend fun fetch(): LoadState<Summary> =
            loadState {
                coroutineScope {
                    suspend fun <T> perGroup(on: Boolean, fetch: suspend (String) -> List<T>): List<T>? =
                        if (!on) null else groupIds.map { id -> async { fetch(id) } }.awaitAll().flatten()
                    val children = async { groupIds.map { id -> async { classroom.participants(id).size } }.awaitAll().sum() }
                    val attendance = async { perGroup(parts.attendance) { classroom.attendance(it, today) } }
                    val reports = async { perGroup(parts.meals) { classroom.reports(it, today) } }
                    val doses = async { perGroup(parts.doses) { classroom.doses(it, today) } }
                    val handovers = async { perGroup(parts.handovers) { classroom.handovers(it, today) } }
                    // Etkinlik ve mesaj yalnız ek bilgi: yüklenemezse kart / satır görünmez.
                    val event = async {
                        if (!parts.events) null
                        else runCatching { community.events(today, today.plus(DatePeriod(days = 60))) }.getOrNull()
                            ?.filter { (it.endsAt ?: it.startsAt) >= Clock.System.now() }?.minByOrNull { it.startsAt }
                    }
                    val unread = async {
                        if (!parts.messages) emptyList()
                        else runCatching { messages.threads() }.getOrNull().orEmpty().filter { it.unreadCount > 0 }
                    }
                    Summary(children.await(), attendance.await(), reports.await(), doses.await(), handovers.await(), event.await(), unread.await())
                }
            }
}

/**
 * Kurumun "Bugün" sayfası: yalnız bugün (tarih seçici yok). Üstte sınıf seçici (müdür "Tüm sınıflar"ı da seçer),
 * altında konu kartları (Yoklama → Yoklama sekmesi, Bugünkü yemek, İlaç, Teslim, Etkinlik), sonra "Bekleyenler"
 * (gelmeyen çocuklar, bekleyen ilaç dozları, okunmamış mesajlar). Her kart kendi sayfasını açar.
 */
@Composable
fun StaffTodayScreen(container: AppContainer, access: Access, onNavigate: (Any) -> Unit) {
    val today = remember { access.today() }
    val (selected, select) = rememberClassSelection(access, allowAll = true)
    val groupIds = selected?.let { listOf(it) } ?: access.pickerGroups.map { it.id }
    val parts = StaffTodayViewModel.Parts(
        attendance = access.can(Api.groupAttendance),
        meals = access.can(Api.groupReports),
        doses = access.can(Api.groupDoses),
        handovers = access.can(Api.groupHandovers),
        events = access.showEvents,
        messages = access.showMessages,
    )
    val vm = viewModel(key = "staff-today/${groupIds.joinToString()}") {
        StaffTodayViewModel(container.classroomRepository, container.communityRepository, container.messagesRepository, groupIds, today, parts)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    // Bir kartın sayfasından (yoklama, ilaç, teslim) dönünce kartlar sessizce yenilenir: orada yapılan iş görünür.
    RefreshOnReturn { vm.refresh(quiet = true) }

    CloudRefreshBox(refreshing, onRefresh = vm::refresh, indicatorTop = topInset(), contentDescription = AppText.feedYukleniyor()) {
        Page(
            title = AppText.commonBugun(),
            subtitle = Format.dayWithName(today),
            header = {
                if (access.pickerGroups.isNotEmpty()) ClassPickerRow(access, selected, allowAll = true, onSelect = select)
            },
        ) { padding ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                if (groupIds.isEmpty()) {
                    Note(AppText.akisSinifYok(), Modifier.padding(top = padding.calculateTopPadding() + 24.dp))
                    return@Page
                }
                LoadStateView(state, onRetry = vm::load, modifier = Modifier.padding(top = padding.calculateTopPadding())) { s ->
                    val cards = staffCards(access, s)
                    val waiting = staffWaiting(access, s)
                    LazyColumn(
                        Modifier.widthIn(max = 720.dp).fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = KresDims.screen,
                            end = KresDims.screen,
                            top = padding.calculateTopPadding() + KresDims.screen,
                            bottom = padding.calculateBottomPadding() + 40.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(KresDims.gap),
                    ) {
                        item { HomeCardGrid(cards, onNavigate) }
                        item {
                            Section(AppText.akisBekleyenler()) {
                                if (waiting.isEmpty()) Note(AppText.akisBekleyenYok())
                            }
                        }
                        items(waiting, key = { it.key }) { w ->
                            Tile(
                                w.title,
                                motionItem(),
                                icon = w.icon,
                                subtitle = w.subtitle,
                                end = w.badge?.let { b -> { Badge(b, BadgeKind.Warn) } },
                                onClick = { onNavigate(w.route) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Kurumun bugün kartları (yalnız kişinin açabildiği konular). */
internal fun staffCards(access: Access, s: StaffTodayViewModel.Summary): List<HomeCard> = buildList {
    s.attendance?.let { list ->
        val came = list.count { it.status == AttendanceStatus.PRESENT }
        add(
            HomeCard(
                KI.Att, AppText.classroomYoklama(), AppText.akisGeldiSayisi(came, s.children), AppText.akisYoklamayiAc(), AttendanceRoute,
                count = CardCount(came, s.children) { n, all -> AppText.akisGeldiSayisi(n, all) },
                complete = s.children > 0 && came >= s.children,
            ),
        )
    }
    s.reports?.let { list ->
        val entered = list.count { it.updatedAt != null }
        add(HomeCard(KI.Meal, AppText.akisBugunkuYemek(), AppText.akisGirildiSayisi(entered, s.children), AppText.akisKimNeYedi(), ClassTopicRoute(ClassroomSection.MEALS.name)))
    }
    s.doses?.let { list ->
        val waiting = list.count { it.givenAt == null && it.medication.cancelledAt == null }
        add(
            HomeCard(
                KI.Med, AppText.classroomIlac(),
                if (waiting == 0) AppText.akisBekleyenDozYok() else AppText.akisDozBekliyor(waiting),
                list.firstOrNull { it.givenAt == null }?.let { "${it.medication.timeOfDay} · ${it.medication.participantName}" },
                ClassTopicRoute(ClassroomSection.MEDICATION.name),
            ),
        )
    }
    s.handovers?.let { list ->
        val picked = list.filter { it.type == HandoverType.PICKED_UP }.map { it.participantId }.toSet().size
        add(
            HomeCard(
                KI.Pick, AppText.classroomTeslim(), AppText.akisTeslimSayisi(picked, s.children), AppText.akisCikislar(), ClassTopicRoute(ClassroomSection.HANDOVER.name),
                count = CardCount(picked, s.children) { n, all -> AppText.akisTeslimSayisi(n, all) },
                home = picked > 0,
            ),
        )
    }
    if (access.showEvents) {
        val e = s.nextEvent
        add(
            HomeCard(
                KI.Event, AppText.akisEtkinlik(), e?.title ?: AppText.calendarYaklasanEtkinlikYok(),
                e?.let { Format.dateTime(it.startsAt, access.timeZone) + (it.location?.let { l -> " · $l" } ?: "") }, EventsRoute(e?.id),
            ),
        )
    }
}

/** "Bekleyenler" satırı. */
internal data class WaitingRow(val key: String, val icon: KI, val title: String, val subtitle: String?, val badge: String?, val route: Any)

internal fun staffWaiting(access: Access, s: StaffTodayViewModel.Summary): List<WaitingRow> = buildList {
    s.attendance.orEmpty().filter { it.status == AttendanceStatus.UNKNOWN }.forEach {
        add(WaitingRow("att/${it.participantId}", KI.Att, AppText.akisHenuzGelmedi(it.participantName), AppText.akisYoklamadaBekleniyor(), AppText.akisBekleniyor(), AttendanceRoute))
    }
    s.doses.orEmpty().filter { it.givenAt == null && it.medication.cancelledAt == null }.forEach {
        val m = it.medication
        add(WaitingRow("dose/${m.id}", KI.Med, AppText.akisIlacTalimati(m.participantName), "${m.name} ${m.dosage} · ${m.timeOfDay}", AppText.commonBekliyor(), ClassTopicRoute(ClassroomSection.MEDICATION.name)))
    }
    s.unread.forEach {
        add(WaitingRow("msg/${it.id}", KI.Msg, AppText.akisYeniMesaj(it.titleFor(access)), it.lastMessage, null, ConversationRoute(it.id, it.titleFor(access))))
    }
}
