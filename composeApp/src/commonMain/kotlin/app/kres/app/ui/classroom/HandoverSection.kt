package app.kres.app.ui.classroom

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.ClassroomRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.FieldLabel
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.api.Api
import app.kres.shared.model.HandoverDto
import app.kres.shared.model.HandoverType
import app.kres.shared.model.ParticipantDto
import app.kres.shared.model.RecordHandoverRequest
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/**
 * Teslim zinciri (servis durumu): "Okula ulaştı" ve "Veliye teslim edildi" kayıtları.
 * Kayıt yalnızca bugün için yapılabilir (sunucu kaydı bugünün tarihine yazar); geçmiş günler salt okunurdur.
 */
class HandoverViewModel(
    private val classroom: ClassroomRepository,
    private val groupId: String,
    private val date: LocalDate,
) : ViewModel() {
    /** Çocuk ve o günkü kayıtları. */
    data class Row(val child: ParticipantDto, val handovers: List<HandoverDto>) {
        val last: HandoverDto? get() = handovers.maxByOrNull { it.at }
    }

    data class UiState(
        val rows: LoadState<List<Row>> = LoadState.Loading,
        val busy: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(rows = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState {
                coroutineScope {
                    // İki istek aynı anda gider; ikisi de bitince birleştirilir.
                    val children = async { classroom.participants(groupId) }
                    val handovers = async { classroom.handovers(groupId, date) }
                    val byChild = handovers.await().groupBy { it.participantId }
                    children.await().map { Row(it, byChild[it.id].orEmpty()) }
                }
            }
            _state.update { it.copy(rows = result) }
        }
    }

    fun record(child: ParticipantDto, request: RecordHandoverRequest) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            attempt { classroom.recordHandover(child.id, request) }
                .onSuccess { saved ->
                    val rows = _state.value.rows.valueOrNull.orEmpty()
                        .map { if (it.child.id == child.id) it.copy(handovers = it.handovers + saved) else it }
                    _state.update { it.copy(rows = LoadState.Ready(rows), busy = false, message = "${child.firstName}: ${saved.type.title}") }
                }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
internal fun HandoverSection(
    container: AppContainer,
    access: Access,
    groupId: String,
    date: LocalDate,
    isToday: Boolean,
    key: String,
    padding: PaddingValues,
    showMessage: (String) -> Unit,
    onBadges: (HeaderBadges) -> Unit,
) {
    val vm = viewModel(key = "handover/$key") { HandoverViewModel(container.classroomRepository, groupId, date) }
    val state by vm.state.collectAsStateWithLifecycle()
    val editable = isToday && access.can(Api.recordHandover)
    var pickupFor by remember { mutableStateOf<ParticipantDto?>(null) }
    // Alt sayfa kayarak kapanırken başlığı kaybolmasın diye son seçilen çocuk tutulur.
    var sheetChild by remember { mutableStateOf<ParticipantDto?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }

    // Başlıktaki sayılar (artifact `busT` › x): son kayda göre teslim edilen ve okulda olan.
    val rows = state.rows.valueOrNull
    val lastTypes = rows.orEmpty().mapNotNull { it.last?.type }
    ReportBadges(
        if (rows.isNullOrEmpty()) emptyList() else listOf(
            "${AppText.classroomTeslimEdildi()} ${lastTypes.count { it == HandoverType.PICKED_UP }}" to BadgeKind.Ok,
            "${AppText.classroomOkulaUlasti()} ${lastTypes.count { it == HandoverType.ARRIVED }}" to BadgeKind.Info,
        ),
        onBadges,
    )

    LoadStateView(state.rows, onRetry = vm::load, modifier = belowHeader(padding)) { rows ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!isToday) item { SectionHint(AppText.classroomGecmisGununKayitlariYeniKayit()) }
            if (rows.isEmpty()) item { EmptyState(AppText.classroomBuSiniftaKayitliCocukYok()) }
            items(rows, key = { it.child.id }) { row ->
                HandoverCard(
                    row = row,
                    access = access,
                    editable = editable,
                    busy = state.busy,
                    onArrived = { vm.record(row.child, RecordHandoverRequest(HandoverType.ARRIVED)) },
                    onPickup = { pickupFor = row.child; sheetChild = row.child },
                )
            }
        }
    }

    KSheet(
        visible = pickupFor != null,
        onDismiss = { pickupFor = null },
        title = sheetChild?.let { AppText.classroomKimeTeslimEdildi(it.firstName) },
    ) {
        sheetChild?.let { child ->
            PickupForm(
                key = child.id,
                onDismiss = { pickupFor = null },
                onConfirm = { request ->
                    pickupFor = null
                    vm.record(child, request)
                },
            )
        }
    }
}

/** Çocuk kartı: yüz, ad, son kayıt; sağda durum rozeti, altında "Okula ulaştı" ve "Teslim edildi". */
@Composable
private fun HandoverCard(
    row: HandoverViewModel.Row,
    access: Access,
    editable: Boolean,
    busy: Boolean,
    onArrived: () -> Unit,
    onPickup: () -> Unit,
) {
    val t = LocalSekerBulut.current
    val last = row.last
    Card(padding = PaddingValues(12.dp), spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val name = "${row.child.firstName} ${row.child.lastName}"
            Avatar(name, row.child.photoUrl, size = 46)
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (last == null) AppText.classroomKayitYok() else "${last.type.title} · ${Format.time(last.at, access.timeZone)}" +
                        (last.personName?.let { " · $it" } ?: ""),
                    style = KresType.tileSub,
                    color = t.muted,
                )
            }
            if (last != null) {
                Badge(last.type.title, if (last.type == HandoverType.PICKED_UP) BadgeKind.Ok else BadgeKind.Info)
            }
        }
        if (editable) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KButton(AppText.classroomOkulaUlasti(), onArrived, Modifier.weight(1f), kind = ButtonKind.Secondary, icon = KI.Att, small = true, fill = true, enabled = !busy)
                KButton(AppText.classroomTeslimEdildi(), onPickup, Modifier.weight(1f), icon = KI.Check, small = true, fill = true, enabled = !busy)
            }
        }
    }
}

/** Teslim alan kişinin adı zorunludur (sunucu da denetler). */
@Composable
private fun PickupForm(key: String, onDismiss: () -> Unit, onConfirm: (RecordHandoverRequest) -> Unit) {
    var person by remember(key) { mutableStateOf("") }
    var relation by remember(key) { mutableStateOf("") }
    var note by remember(key) { mutableStateOf("") }
    KField(person, { person = it }, label = AppText.classroomTeslimAlaninAdi(), icon = KI.User)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FieldLabel(AppText.classroomYakinligi())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(AppText.classroomAnne(), AppText.classroomBaba(), AppText.classroomBuyukanne(), AppText.classroomBuyukbaba(), AppText.classroomServis()).forEach { option ->
                KChip(option, selected = relation == option, onClick = { relation = option }, role = Role.RadioButton)
            }
        }
    }
    KField(relation, { relation = it }, label = AppText.classroomYakinligi(), icon = KI.Pick)
    KField(note, { note = it }, label = AppText.commonNotIstegeBagli(), lines = 3)
    KButton(
        AppText.commonKaydet(),
        {
            onConfirm(
                RecordHandoverRequest(
                    type = HandoverType.PICKED_UP,
                    personName = person.trim(),
                    relation = relation.trim().ifBlank { null },
                    note = note.trim().ifBlank { null },
                ),
            )
        },
        icon = KI.Check,
        fill = true,
        enabled = person.isNotBlank(),
    )
    KButton(AppText.commonVazgec(), onDismiss, kind = ButtonKind.Text, fill = true)
}
