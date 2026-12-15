package app.kres.app.ui.meetings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.ClassroomRepository
import app.kres.app.data.repository.MeetingsRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.PageFab
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.ChipRow
import app.kres.app.ui.design.FieldLabel
import app.kres.app.ui.design.Illustration
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KDialog
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.Loader
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.PillTabs
import app.kres.app.ui.design.Section
import app.kres.app.ui.design.StateMessage
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText
import app.kres.shared.i18n.MeetingText
import app.kres.shared.model.CreateMeetingRequest
import app.kres.shared.model.MeetingDto
import app.kres.shared.model.MeetingSlotInput
import app.kres.shared.model.MeetingStatus
import app.kres.shared.model.ParticipantDto
import app.kres.shared.model.ProposeMeetingRequest
import app.kres.shared.model.RequestMeetingRequest
import app.kres.shared.model.Role as UserRole
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone

/**
 * Görüşmeler listesi. Personel ("Görüşmelerim"): üstte yanıt bekleyenler (istekler, önerilen saatler, saati geçip
 * "Görüştüm" bekleyenler) satır içi işlemleriyle, sonra yaklaşanlar, en altta geçmiş. Veli: seçili çocuğun kendi
 * randevuları ve paylaşılan özetler.
 */
class MeetingsViewModel(
    private val repo: MeetingsRepository,
    private val classroom: ClassroomRepository,
    private val guardian: Boolean,
    firstChildId: String?,
) : ViewModel() {
    data class UiState(
        val childId: String?,
        val mine: Boolean = false,
        val meetings: LoadState<List<MeetingDto>> = LoadState.Loading,
        val busy: Boolean = false,
        val message: String? = null,
        val children: LoadState<List<ParticipantDto>> = LoadState.Loading,
    )

    private val _state = MutableStateFlow(UiState(childId = firstChildId))
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var loading: Job? = null

    init {
        load()
    }

    fun load() {
        val s = _state.value
        if (s.meetings !is LoadState.Ready) _state.update { it.copy(meetings = LoadState.Loading) }
        loading?.cancel()
        loading = viewModelScope.launch {
            val result = loadState { repo.list(participantId = if (guardian) s.childId else null, mine = !guardian && s.mine) }
            if (_state.value.childId != s.childId || _state.value.mine != s.mine) return@launch
            if (result is LoadState.Ready || _state.value.meetings !is LoadState.Ready) _state.update { it.copy(meetings = result) }
        }
    }

    fun selectChild(id: String) {
        if (id == _state.value.childId) return
        _state.update { it.copy(childId = id, meetings = LoadState.Loading) }
        load()
    }

    fun setMine(mine: Boolean) {
        if (mine == _state.value.mine) return
        _state.update { it.copy(mine = mine, meetings = LoadState.Loading) }
        load()
    }

    /** Personelin görüşme planlarken seçeceği çocuklar (yetkili sınıfları). */
    fun loadChildren(groupIds: List<String>) {
        if (_state.value.children is LoadState.Ready) return
        viewModelScope.launch {
            val result = loadState { groupIds.flatMap { classroom.participants(it) }.distinctBy { it.id }.sortedBy { it.firstName } }
            _state.update { it.copy(children = result) }
        }
    }

    fun run(success: String, onDone: (MeetingDto) -> Unit = {}, block: suspend () -> MeetingDto) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            attempt { block() }
                .onSuccess { m ->
                    _state.update { it.copy(busy = false, message = success) }
                    onDone(m)
                    load()
                }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

/** Listenin üç bölümü. */
internal data class MeetingSections(val pending: List<MeetingDto>, val upcoming: List<MeetingDto>, val past: List<MeetingDto>)

internal fun sections(all: List<MeetingDto>): MeetingSections {
    val now = Clock.System.now()
    val pending = all.filter { it.status == MeetingStatus.REQUESTED || it.status == MeetingStatus.PROPOSED || it.awaitingHeld(now) }
        // Önce personelin işi olanlar: istekler ve "Görüştüm" bekleyenler, sonra velinin yanıtı beklenenler.
        .sortedWith(compareBy<MeetingDto> { it.status == MeetingStatus.PROPOSED }.thenBy { it.sortAt() })
    val upcoming = all.filter { it.status == MeetingStatus.SCHEDULED && !it.awaitingHeld(now) }.sortedBy { it.sortAt() }
    val past = all.filter { !it.status.isOpen }.sortedByDescending { it.sortAt() }
    return MeetingSections(pending, upcoming, past)
}

@Composable
fun MeetingsScreen(container: AppContainer, access: Access, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val guardian = access.isGuardian
    val vm = viewModel(key = "meetings") {
        MeetingsViewModel(container.meetingsRepository, container.classroomRepository, guardian, access.selectedChild?.id)
    }
    val selectedId = access.selectedChild?.id
    LaunchedEffect(selectedId) { if (guardian && selectedId != null) vm.selectChild(selectedId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val zone = access.timeZone
    val child = access.children.firstOrNull { it.id == state.childId }

    // Alt sayfalar ve pencereler: hedef görüşme ayrı tutulur, kapanırken içerik kaybolmasın.
    var target by remember { mutableStateOf<MeetingDto?>(null) }
    var slotsOpen by remember { mutableStateOf(false) }
    var proposeOpen by remember { mutableStateOf(false) }
    var closeOpen by remember { mutableStateOf(false) }
    var formOpen by remember { mutableStateOf(false) }

    val canManage = access.canManageMeetings
    Page(
        title = if (guardian) MeetingText.gorusmeler() else MeetingText.gorusmelerim(),
        subtitle = child?.let { "${it.firstName} ${it.lastName}" },
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        headerColor = moduleColor(KI.Users),
        header = if (!guardian && access.role == UserRole.ADMIN) ({
            PillTabs(listOf(MeetingText.tumu(), MeetingText.yalnizBenim()), if (state.mine) 1 else 0, onSelect = { vm.setMine(it == 1) })
        }) else null,
        floatingActionButton = {
            if (guardian && access.canRequestMeeting) PageFab(MeetingText.gorusmeIste(), onClick = { formOpen = true })
            if (!guardian && canManage) PageFab(MeetingText.gorusmePlanla(), onClick = { vm.loadChildren(access.pickerGroups.map { it.id }); formOpen = true })
        },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = padding.calculateTopPadding() + 18.dp, bottom = padding.calculateBottomPadding() + 120.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (guardian && access.children.size > 1) {
                    item(key = "children") {
                        ChipRow(Modifier.padding(bottom = 8.dp)) {
                            access.children.forEach { c ->
                                KChip(c.firstName, selected = c.id == state.childId, onClick = { container.session.selectChild(access.me.user.id, c.id) }, role = Role.RadioButton)
                            }
                        }
                    }
                }
                when (val s = state.meetings) {
                    LoadState.Loading -> item(key = "loading") { Loader(AppText.feedYukleniyor()) }
                    is LoadState.Failed -> item(key = "failed") {
                        StateMessage(Illustration.Error, AppText.designBirSorunOldu(), s.message) { KButton(AppText.commonTekrarDene(), vm::load) }
                    }
                    is LoadState.Ready -> {
                        if (s.value.isEmpty()) item(key = "empty") { EmptyState(if (guardian) MeetingText.bosVeli() else MeetingText.bosPersonel()) }
                        else {
                            val sec = sections(s.value)
                            val card: @Composable (MeetingDto) -> Unit = { m ->
                                MeetingCard(m, zone, showChild = !guardian, onOpen = { onOpen(m.id) }, actions = meetingActions(
                                    m, guardian, canManage, state.busy,
                                    onApprove = {
                                        if (m.slots.size == 1) vm.run(MeetingText.onaylandi()) { container.meetingsRepository.approve(m.id, m.slots.first().id) }
                                        else { target = m; slotsOpen = true }
                                    },
                                    onPropose = { target = m; proposeOpen = true },
                                    onClose = { target = m; closeOpen = true },
                                    onAccept = { vm.run(MeetingText.kabulEdildi()) { container.meetingsRepository.accept(m.id) } },
                                    onHeld = { vm.run(MeetingText.gorusulduIsaretlendi(), onDone = { onOpen(it.id) }) { container.meetingsRepository.markHeld(m.id) } },
                                ))
                            }
                            item(key = "pending-title") {
                                Section(MeetingText.bekleyenler()) { if (sec.pending.isEmpty()) Note(MeetingText.bekleyenYok()) }
                            }
                            items(sec.pending, key = { "p" + it.id }) { card(it) }
                            if (sec.upcoming.isNotEmpty()) {
                                item(key = "upcoming-title") { Section(MeetingText.yaklasanlar(), Modifier.padding(top = 8.dp)) {} }
                                items(sec.upcoming, key = { "u" + it.id }) { card(it) }
                            }
                            if (sec.past.isNotEmpty()) {
                                item(key = "past-title") { Section(MeetingText.gecmis(), Modifier.padding(top = 8.dp)) {} }
                                items(sec.past, key = { "h" + it.id }) { m ->
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        card(m)
                                        if (guardian && m.summary != null) SummaryCard(m.summary!!)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Birden çok aralık: onaylanacak zamanı seç.
    val pick = target
    KSheet(slotsOpen, { slotsOpen = false }, title = MeetingText.zamanSec()) {
        Note(MeetingText.zamanSecNotu())
        pick?.slots?.forEach { slot ->
            KButton(
                range(slot.startsAt, slot.endsAt, zone),
                onClick = { slotsOpen = false; vm.run(MeetingText.onaylandi()) { container.meetingsRepository.approve(pick.id, slot.id) } },
                kind = ButtonKind.Secondary, icon = KI.Cal, fill = true, enabled = !state.busy,
            )
        }
        KButton(MeetingText.baskaSaatOner(), { slotsOpen = false; proposeOpen = true }, kind = ButtonKind.Text, fill = true)
    }

    KSheet(proposeOpen, { proposeOpen = false }, title = if (pick?.status == MeetingStatus.REQUESTED) MeetingText.baskaSaatOner() else MeetingText.saatiDegistir()) {
        key(pick?.id, proposeOpen) {
            var range by remember { mutableStateOf(TimeRange.suggested(access.today())) }
            var location by remember { mutableStateOf(pick?.location.orEmpty()) }
            TimeRangeFields(range, { range = it }, min = access.today())
            KField(location, { location = it }, label = MeetingText.yerIstegeBagli())
            KButton(
                MeetingText.gonder(),
                onClick = {
                    val m = pick ?: return@KButton
                    proposeOpen = false
                    vm.run(MeetingText.onerildi()) {
                        container.meetingsRepository.propose(m.id, ProposeMeetingRequest(range.startInstant(zone)!!, range.endInstant(zone)!!, location.trim().ifBlank { null }))
                    }
                },
                fill = true, icon = KI.Send, enabled = range.valid(zone) && !state.busy,
            )
        }
    }

    CloseDialog(
        visible = closeOpen,
        reject = pick?.status == MeetingStatus.REQUESTED && !guardian,
        askReason = !guardian,
        busy = state.busy,
        onDismiss = { closeOpen = false },
        onConfirm = { reason ->
            val m = pick
            closeOpen = false
            if (m != null) {
                if (m.status == MeetingStatus.REQUESTED && !guardian) vm.run(MeetingText.reddedildi()) { container.meetingsRepository.reject(m.id, reason) }
                else vm.run(MeetingText.iptalEdildi()) { container.meetingsRepository.cancel(m.id, reason) }
            }
        },
    )

    KSheet(formOpen, { formOpen = false }, title = if (guardian) MeetingText.gorusmeIste() else MeetingText.gorusmePlanla()) {
        key(formOpen) {
            if (guardian) {
                RequestForm(access, zone, state.busy, onSend = { req ->
                    val id = state.childId ?: return@RequestForm
                    vm.run(MeetingText.istekGonderildi(), onDone = { formOpen = false }) { container.meetingsRepository.request(id, req) }
                })
            } else {
                CreateForm(access, zone, state.children, state.busy, onSend = { req ->
                    vm.run(MeetingText.planlandi(), onDone = { formOpen = false }) { container.meetingsRepository.create(req) }
                })
            }
        }
    }
}

/** Kartın satır içi işlemleri; yoksa null. */
internal fun meetingActions(
    m: MeetingDto,
    guardian: Boolean,
    canManage: Boolean,
    busy: Boolean,
    onApprove: () -> Unit,
    onPropose: () -> Unit,
    onClose: () -> Unit,
    onAccept: () -> Unit,
    onHeld: () -> Unit,
): (@Composable () -> Unit)? {
    if (!m.status.isOpen) return null
    if (guardian) {
        if (m.status == MeetingStatus.PROPOSED) return {
            ActionButton(MeetingText.kabulEt(), onAccept, kind = ButtonKind.Primary, icon = KI.Check, enabled = !busy)
            ActionButton(MeetingText.iptalEt(), onClose, kind = ButtonKind.Neutral, enabled = !busy)
        }
        // Veli yalnız kendi isteğini ya da kendisine planlanan görüşmeyi iptal eder.
        return { ActionButton(MeetingText.iptalEt(), onClose, kind = ButtonKind.Neutral, enabled = !busy) }
    }
    if (!canManage) return null
    return when {
        m.status == MeetingStatus.REQUESTED -> ({
            ActionButton(MeetingText.kabulEt(), onApprove, kind = ButtonKind.Primary, icon = KI.Check, enabled = !busy)
            ActionButton(MeetingText.baskaSaatOner(), onPropose, enabled = !busy)
            ActionButton(MeetingText.iptalEt(), onClose, kind = ButtonKind.Neutral, enabled = !busy)
        })
        m.awaitingHeld() -> ({
            ActionButton(MeetingText.gorustum(), onHeld, kind = ButtonKind.Primary, icon = KI.Check, enabled = !busy)
            ActionButton(MeetingText.iptalEt(), onClose, kind = ButtonKind.Neutral, enabled = !busy)
        })
        else -> ({
            ActionButton(MeetingText.saatiDegistir(), onPropose, enabled = !busy)
            ActionButton(MeetingText.iptalEt(), onClose, kind = ButtonKind.Neutral, enabled = !busy)
        })
    }
}

/** Ret / iptal onayı; personel isteğe bağlı gerekçe yazar (veliye gider). */
@Composable
internal fun CloseDialog(visible: Boolean, reject: Boolean, askReason: Boolean, busy: Boolean, onDismiss: () -> Unit, onConfirm: (String?) -> Unit) {
    KDialog(visible, onDismiss, title = if (reject) MeetingText.retBaslik() else MeetingText.iptalBaslik(), icon = KI.Cal) {
        key(visible) {
            var reason by remember { mutableStateOf("") }
            if (askReason) KField(reason, { reason = it }, label = MeetingText.gerekceIstegeBagli(), maxLength = 300)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                KButton(MeetingText.iptalEt(), { onConfirm(reason.trim().ifBlank { null }) }, kind = ButtonKind.Danger, fill = true, loading = busy)
                KButton(MeetingText.vazgec(), onDismiss, kind = ButtonKind.Text, fill = true, enabled = !busy)
            }
        }
    }
}

@Composable
internal fun SummaryCard(summary: String) {
    val t = LocalSekerBulut.current
    app.kres.app.ui.design.Card(tint = moduleColor(KI.Users)) {
        FieldLabel(MeetingText.gorusmeOzeti())
        Text(summary, style = MaterialTheme.typography.bodyMedium, color = t.ink)
    }
}

/** Velinin görüşme isteği: konu, kısa not ve en fazla beş uygun zaman. */
@Composable
internal fun RequestForm(access: Access, zone: TimeZone, busy: Boolean, onSend: (RequestMeetingRequest) -> Unit) {
    var topic by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val slots = remember { mutableStateListOf(TimeRange.suggested(access.today())) }
    KField(topic, { topic = it }, label = MeetingText.konu(), maxLength = RequestMeetingRequest.MAX_TOPIC)
    KField(note, { note = it }, label = MeetingText.notIstegeBagli(), lines = 3, maxLength = RequestMeetingRequest.MAX_NOTE)
    FieldLabel(MeetingText.uygunZamanlar())
    Note(MeetingText.uygunZamanNotu(RequestMeetingRequest.MAX_SLOTS))
    slots.forEachIndexed { i, r ->
        TimeRangeFields(r, { slots[i] = it }, min = access.today())
        if (slots.size > 1) KButton(MeetingText.zamaniKaldir(), { slots.removeAt(i) }, kind = ButtonKind.Text, icon = KI.Trash, small = true)
    }
    if (slots.size < RequestMeetingRequest.MAX_SLOTS) KButton(MeetingText.zamanEkle(), { slots.add(TimeRange.suggested(access.today())) }, kind = ButtonKind.Secondary, icon = KI.Plus, small = true)
    val valid = topic.isNotBlank() && slots.isNotEmpty() && slots.all { it.valid(zone) }
    KButton(
        MeetingText.gonder(),
        onClick = {
            onSend(
                RequestMeetingRequest(
                    topic = topic.trim(),
                    slots = slots.map { MeetingSlotInput(it.startInstant(zone)!!, it.endInstant(zone)!!) },
                    note = note.trim().ifBlank { null },
                ),
            )
        },
        fill = true, icon = KI.Send, loading = busy, enabled = valid,
    )
}

/** Personelin görüşme planlaması: çocuk, konu, zaman, yer. */
@Composable
private fun CreateForm(access: Access, zone: TimeZone, children: LoadState<List<ParticipantDto>>, busy: Boolean, onSend: (CreateMeetingRequest) -> Unit) {
    var childId by remember { mutableStateOf<String?>(null) }
    var topic by remember { mutableStateOf("") }
    var range by remember { mutableStateOf(TimeRange.suggested(access.today())) }
    var location by remember { mutableStateOf("") }
    FieldLabel(MeetingText.cocukSec())
    when (children) {
        LoadState.Loading -> Loader(AppText.feedYukleniyor())
        is LoadState.Failed -> Note(children.message)
        is LoadState.Ready -> ChipRow {
            children.value.forEach { c ->
                KChip("${c.firstName} ${c.lastName}", selected = c.id == childId, onClick = { childId = c.id }, role = Role.RadioButton)
            }
        }
    }
    KField(topic, { topic = it }, label = MeetingText.konu(), maxLength = RequestMeetingRequest.MAX_TOPIC)
    TimeRangeFields(range, { range = it }, min = null)
    KField(location, { location = it }, label = MeetingText.yerIstegeBagli())
    KButton(
        AppText.commonKaydet(),
        onClick = {
            onSend(CreateMeetingRequest(childId!!, topic.trim(), range.startInstant(zone)!!, range.endInstant(zone)!!, location.trim().ifBlank { null }))
        },
        fill = true, icon = KI.Check, loading = busy,
        enabled = childId != null && topic.isNotBlank() && range.valid(zone, future = false),
    )
}
