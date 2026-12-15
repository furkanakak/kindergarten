package app.kres.app.ui.meetings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.MeetingsRepository
import app.kres.app.session.Access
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
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KCheckbox
import app.kres.app.ui.design.KDateField
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KTimeField
import app.kres.app.ui.design.KeyValues
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Section
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.MeetingText
import app.kres.shared.model.MeetingDto
import app.kres.shared.model.MeetingFollowUpDto
import app.kres.shared.model.MeetingFollowUpInput
import app.kres.shared.model.MeetingStatus
import app.kres.shared.model.SaveMeetingRecordRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

class MeetingDetailViewModel(private val repo: MeetingsRepository, private val id: String) : ViewModel() {
    data class UiState(
        val meeting: LoadState<MeetingDto> = LoadState.Loading,
        val busy: Boolean = false,
        val message: String? = null,
        /** Form her kayıttan sonra sunucudaki değerlerle yeniden kurulur. */
        val version: Int = 0,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            val result = loadState { repo.get(id) }
            if (result is LoadState.Ready || _state.value.meeting !is LoadState.Ready) _state.update { it.copy(meeting = result, version = it.version + 1) }
        }
    }

    fun run(success: String, block: suspend () -> MeetingDto) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            attempt { block() }
                .onSuccess { m -> _state.update { it.copy(busy = false, message = success, meeting = LoadState.Ready(m), version = it.version + 1) } }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    /** Önceki görüşmeden gelen maddeyi bu görüşmede yapıldı / yapılmadı işaretler (formdaki yazılanlar korunur). */
    fun toggle(item: MeetingFollowUpDto, done: Boolean) {
        viewModelScope.launch {
            attempt { repo.setFollowUpDone(item.id, done, id) }
                .onSuccess { updated ->
                    _state.update { s ->
                        val m = (s.meeting as? LoadState.Ready)?.value ?: return@update s
                        val record = m.record ?: return@update s
                        s.copy(meeting = LoadState.Ready(m.copy(record = record.copy(carriedFollowUps = record.carriedFollowUps.map { if (it.id == updated.id) updated else it }))))
                    }
                }
                .onFailure { e -> _state.update { it.copy(message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

/**
 * Görüşme ayrıntısı. Personel: görüşme bilgisi, "Görüştüm" ve görüşüldüyse kayıt formu (tarih, katılımcılar, konu,
 * notlar, kararlar, takip maddeleri, önceki görüşmelerden açık maddeler, veliyle paylaşılan özet). Veli: görüşme
 * bilgisi, önerilen saati kabul ve paylaşılmışsa özet; notlar ve kararlar veliye hiç gelmez.
 */
@Composable
fun MeetingDetailScreen(container: AppContainer, access: Access, meetingId: String, onBack: () -> Unit) {
    val vm = viewModel(key = "meeting/$meetingId") { MeetingDetailViewModel(container.meetingsRepository, meetingId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val zone = access.timeZone
    val repo = container.meetingsRepository
    val title = (state.meeting as? LoadState.Ready)?.value?.topic ?: MeetingText.gorusme()

    Page(title = title, onBack = onBack, message = state.message, onMessageShown = vm::messageShown, headerColor = moduleColor(KI.Users)) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.meeting, onRetry = vm::load) { m ->
                LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = padding.calculateTopPadding() + 18.dp, bottom = padding.calculateBottomPadding() + 120.dp),
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            InfoCard(m, zone, access.isGuardian)
                            if (access.isGuardian) {
                                if (m.status == MeetingStatus.PROPOSED) {
                                    Note(MeetingText.oneriVeliyeSoru())
                                    KButton(MeetingText.kabulEt(), { vm.run(MeetingText.kabulEdildi()) { repo.accept(m.id) } }, icon = KI.Check, fill = true, loading = state.busy)
                                }
                                if (m.status == MeetingStatus.HELD) {
                                    m.summary?.let { SummaryCard(it) } ?: Note(MeetingText.ozetHenuzYok())
                                }
                            } else if (access.canManageMeetings) {
                                when {
                                    m.status == MeetingStatus.HELD -> key(state.version) {
                                        RecordForm(m, zone, state.busy, vm::toggle, onSave = { req -> vm.run(MeetingText.kaydedildi()) { repo.saveRecord(m.id, req) } }, onShare = {
                                            vm.run(MeetingText.paylasildi()) { repo.shareSummary(m.id) }
                                        })
                                    }
                                    m.awaitingHeld() -> {
                                        KButton(MeetingText.gorustum(), { vm.run(MeetingText.gorusulduIsaretlendi()) { repo.markHeld(m.id) } }, icon = KI.Check, fill = true, loading = state.busy)
                                        Note(MeetingText.kayitIcinGorustum())
                                    }
                                    m.status.isOpen -> Note(MeetingText.kayitIcinGorustum())
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoCard(m: MeetingDto, zone: TimeZone, guardian: Boolean) {
    val t = LocalSekerBulut.current
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(m.participantName, style = MaterialTheme.typography.titleSmall, color = t.ink, modifier = Modifier.weight(1f))
            Badge(if (m.awaitingHeld()) MeetingText.gorustumBekliyor() else m.status.label(), if (m.awaitingHeld()) BadgeKind.Warn else m.status.badge())
        }
        KeyValues(
            buildList {
                m.groupName?.let { add(app.kres.shared.i18n.AppText.v2peopleSinif() to it) }
                m.startsAt?.let { s ->
                    add((if (m.status == MeetingStatus.PROPOSED) MeetingText.onerilenSaat("") .trimEnd(' ', ':') else MeetingText.saat()) to range(s, m.endsAt, zone))
                }
                m.location?.let { add(MeetingText.yerIstegeBagli().substringBefore(" (") to it) }
                m.requestedByName?.takeIf { !guardian }?.let { add(MeetingText.isteyen("").trimEnd(' ', ':') to it) }
                m.handledByName?.let { add(MeetingText.ustlenen("").trimEnd(' ', ':') to it) }
            },
        )
        m.requestNote?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = t.ink) }
        if (m.status == MeetingStatus.REQUESTED && m.slots.isNotEmpty()) {
            Note(MeetingText.uygunZamanlar())
            m.slots.forEach { Text("• " + range(it.startsAt, it.endsAt, zone), style = MaterialTheme.typography.bodyMedium, color = t.ink) }
        }
        m.closedReason?.let { Note(MeetingText.gerekce(it)) }
    }
}

/** Görüşme kaydı formu (yalnız personel, görüşüldükten sonra). */
@Composable
private fun RecordForm(
    m: MeetingDto,
    zone: TimeZone,
    busy: Boolean,
    onToggle: (MeetingFollowUpDto, Boolean) -> Unit,
    onSave: (SaveMeetingRecordRequest) -> Unit,
    onShare: () -> Unit,
) {
    val record = m.record
    val held = (record?.heldAt ?: m.startsAt)?.toLocalDateTime(zone)
    var date by remember { mutableStateOf(held?.date) }
    var time by remember { mutableStateOf(held?.time) }
    var topic by remember { mutableStateOf(m.topic) }
    var attendees by remember { mutableStateOf(record?.attendees.orEmpty()) }
    var notes by remember { mutableStateOf(record?.notes.orEmpty()) }
    var decisions by remember { mutableStateOf(record?.decisions.orEmpty()) }
    var summary by remember { mutableStateOf(m.summary.orEmpty()) }
    val items = remember { mutableStateListOf<Pair<String?, String>>().apply { addAll(record?.followUps.orEmpty().map { it.id to it.text }) } }

    Section(MeetingText.kayit()) {
        Note(MeetingText.kayitNotu())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KDateField(date, { date = it }, label = MeetingText.tarih(), modifier = Modifier.weight(1f))
            KTimeField(time, { time = it }, label = MeetingText.saat(), modifier = Modifier.weight(1f))
        }
        KField(topic, { topic = it }, label = MeetingText.konu())
        KField(attendees, { attendees = it }, label = MeetingText.katilimcilar())
        KField(notes, { notes = it }, label = MeetingText.notlar(), lines = 4)
        KField(decisions, { decisions = it }, label = MeetingText.kararlar(), lines = 3)
    }
    Section(MeetingText.oncekiMaddeler()) {
        val carried = record?.carriedFollowUps.orEmpty()
        if (carried.isEmpty()) Note(MeetingText.oncekiMaddeYok())
        carried.forEach { f ->
            Column {
                KCheckbox(f.text, checked = f.done, onCheckedChange = { onToggle(f, it) })
                f.meetingAt?.let { Note(MeetingText.maddeTarihi(Format.date(it.toLocalDateTime(zone).date))) }
            }
        }
    }
    Section(MeetingText.takipMaddeleri()) {
        items.forEachIndexed { i, (id, text) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KField(text, { items[i] = id to it }, label = MeetingText.takipMaddesi(), modifier = Modifier.weight(1f))
                KButton(null, { items.removeAt(i) }, kind = ButtonKind.Neutral, icon = KI.Trash, small = true, contentDescription = MeetingText.maddeyiKaldir())
            }
        }
        if (items.size < SaveMeetingRecordRequest.MAX_FOLLOW_UPS) {
            KButton(MeetingText.maddeEkle(), { items.add(null to "") }, kind = ButtonKind.Secondary, icon = KI.Plus, small = true)
        }
    }
    Section(MeetingText.ozet()) {
        Note(MeetingText.ozetNotu())
        KField(summary, { summary = it }, label = MeetingText.ozet(), lines = 3)
        m.summarySharedAt?.let { Badge(MeetingText.ozetPaylasildiTarih(Format.dateTime(it, zone)), BadgeKind.Ok) }
    }
    val heldAt = if (date != null && time != null) LocalDateTime(date!!, time!!).toInstant(zone) else null
    KButton(
        MeetingText.kaydet(),
        onClick = {
            onSave(
                SaveMeetingRecordRequest(
                    heldAt = heldAt!!,
                    topic = topic.trim(),
                    attendees = attendees.trim().ifBlank { null },
                    notes = notes.trim().ifBlank { null },
                    decisions = decisions.trim().ifBlank { null },
                    followUps = items.filter { it.second.isNotBlank() }.map { MeetingFollowUpInput(it.first, it.second.trim()) },
                    summary = summary.trim().ifBlank { null },
                ),
            )
        },
        fill = true, icon = KI.Check, loading = busy, enabled = heldAt != null && topic.isNotBlank(),
    )
    if (m.summarySharedAt == null) {
        // Paylaşılan, sunucuda kayıtlı özettir: önce kaydedilmeli.
        val saved = !m.summary.isNullOrBlank() && m.summary == summary.trim()
        KButton(MeetingText.ozetPaylas(), onShare, kind = ButtonKind.Secondary, icon = KI.Send, fill = true, enabled = saved && !busy, modifier = Modifier.fillMaxWidth())
        if (!saved && summary.isNotBlank()) Note(MeetingText.ozetKaydetUyari())
    }
}
