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
import app.kres.app.data.repository.PeopleRepository
import app.kres.app.ui.main.ChildDetailRoute
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.pressScale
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
import app.kres.shared.model.PickupPersonDto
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
    private val people: PeopleRepository? = null,
) : ViewModel() {
    /** Çocuk ve o günkü kayıtları. */
    data class Row(val child: ParticipantDto, val handovers: List<HandoverDto>) {
        val last: HandoverDto? get() = handovers.maxByOrNull { it.at }
    }

    data class UiState(
        val rows: LoadState<List<Row>> = LoadState.Loading,
        val busy: Boolean = false,
        val message: String? = null,
        /** Teslim alabilecek kişiler (veliler ve yetkili kişiler), çocuk başına; teslim penceresi açılınca yüklenir. */
        val pickupPeople: Map<String, LoadState<List<PickupPersonDto>>> = emptyMap(),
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
                    _state.update { it.copy(rows = LoadState.Ready(rows), busy = false, message = "${child.firstName}: ${saved.type.label()}") }
                }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    fun loadPickupPeople(childId: String) {
        val repo = people ?: return
        if (_state.value.pickupPeople[childId] is LoadState.Ready) return
        _state.update { it.copy(pickupPeople = it.pickupPeople + (childId to LoadState.Loading)) }
        viewModelScope.launch {
            val result = loadState { repo.pickupPeople(childId) }
            _state.update { it.copy(pickupPeople = it.pickupPeople + (childId to result)) }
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
    val vm = viewModel(key = "handover/$key") { HandoverViewModel(container.classroomRepository, groupId, date, container.peopleRepository) }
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
                    onPickup = {
                        pickupFor = row.child
                        sheetChild = row.child
                        vm.loadPickupPeople(row.child.id)
                    },
                    // Çocuğa dokununca ayrıntısı (velileri ve telefonları) açılır.
                    onOpenChild = if (access.canOpenChild) {
                        { container.navigator.open(ChildDetailRoute(row.child.id, "${row.child.firstName} ${row.child.lastName}")) }
                    } else null,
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
                people = state.pickupPeople[child.id],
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
    onOpenChild: (() -> Unit)?,
) {
    val t = LocalSekerBulut.current
    val last = row.last
    Card(padding = PaddingValues(12.dp), spacing = 10.dp) {
        Row(
            Modifier.then(if (onOpenChild != null) Modifier.pressScale(0.98f, onOpenChild) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val name = "${row.child.firstName} ${row.child.lastName}"
            Avatar(name, row.child.photoUrl, size = 46)
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (last == null) AppText.classroomKayitYok() else "${last.type.label()} · ${Format.time(last.at, access.timeZone)}" +
                        (last.personName?.let { " · $it" } ?: ""),
                    style = KresType.tileSub,
                    color = t.muted,
                )
            }
            if (last != null) {
                Badge(last.type.label(), if (last.type == HandoverType.PICKED_UP) BadgeKind.Ok else BadgeKind.Info)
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

/**
 * Kim teslim aldı: çocuğun velileri ve yetkili kişileri listeden seçilir (kayıt doğrulanmış sayılır) ya da yakınlık
 * seçilir (Anne, Baba, servis …). Seçim yapılınca hemen kaydedilebilir; ad alanı her zaman görünür ama isteğe
 * bağlıdır. Sunucu da listeden kişi, ad ya da yakınlıktan en az birini ister.
 */
@Composable
private fun PickupForm(
    key: String,
    people: LoadState<List<PickupPersonDto>>?,
    onDismiss: () -> Unit,
    onConfirm: (RecordHandoverRequest) -> Unit,
) {
    var chosen by remember(key) { mutableStateOf<PickupPersonDto?>(null) }
    var person by remember(key) { mutableStateOf("") }
    var relation by remember(key) { mutableStateOf("") }
    var note by remember(key) { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FieldLabel(AppText.v2peopleKimAldi())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            people?.valueOrNull.orEmpty().forEach { p ->
                KChip(
                    "${p.name} · ${p.relation}",
                    selected = chosen?.id == p.id,
                    onClick = {
                        chosen = p
                        person = p.name
                        relation = p.relation
                    },
                    role = Role.RadioButton,
                )
            }
            listOf(AppText.classroomAnne(), AppText.classroomBaba(), AppText.classroomBuyukanne(), AppText.classroomBuyukbaba(), AppText.classroomServis()).forEach { option ->
                KChip(
                    option,
                    selected = chosen == null && relation == option,
                    onClick = {
                        chosen = null
                        relation = option
                    },
                    role = Role.RadioButton,
                )
            }
        }
        Note(AppText.v2peopleTeslimSecin())
    }
    KField(
        person,
        { value ->
            person = value
            // Listeden seçilen kişinin adı değiştirilirse artık o kişi değildir.
            if (chosen != null && value != chosen?.name) chosen = null
        },
        label = AppText.v2peopleTeslimAlaninAdiIstege(),
        icon = KI.User,
    )
    KField(note, { note = it }, label = AppText.commonNotIstegeBagli(), lines = 3)
    KButton(
        AppText.commonKaydet(),
        {
            val picked = chosen
            onConfirm(
                if (picked != null) {
                    RecordHandoverRequest(type = HandoverType.PICKED_UP, pickupPersonId = picked.id, note = note.trim().ifBlank { null })
                } else {
                    RecordHandoverRequest(
                        type = HandoverType.PICKED_UP,
                        personName = person.trim().ifBlank { null },
                        relation = relation.trim().ifBlank { null },
                        note = note.trim().ifBlank { null },
                    )
                },
            )
        },
        icon = KI.Check,
        fill = true,
        enabled = chosen != null || person.isNotBlank() || relation.isNotBlank(),
    )
    KButton(AppText.commonVazgec(), onDismiss, kind = ButtonKind.Text, fill = true)
}

/** Teslim türünün kullanıcının dilindeki adı (modeldeki [HandoverType.title] yalnızca Türkçedir). */
internal fun HandoverType.label(): String = when (this) {
    HandoverType.ARRIVED -> AppText.classroomOkulaUlasti()
    HandoverType.PICKED_UP -> AppText.classroomTeslimEdildi()
}
