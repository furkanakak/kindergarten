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
import app.kres.app.ui.design.motion.HomeBadge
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
import app.kres.shared.model.PickupPersonKind
import app.kres.shared.model.PickupPlanDto
import app.kres.shared.model.PickupPlanWho
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.Tile
import app.kres.app.ui.design.moduleColor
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
    private val loadPlans: Boolean = false,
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
        /** Velilerin bugünkü teslim planları, çocuk başına (yalnız bugün; yüklenemezse boş). */
        val plans: Map<String, PickupPlanDto> = emptyMap(),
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
        val repo = people
        if (loadPlans && repo != null) {
            viewModelScope.launch {
                // Plan yalnızca bilgi: yüklenemezse liste yine açılır.
                attempt { repo.groupPickupPlans(groupId) }.onSuccess { plans ->
                    _state.update { s -> s.copy(plans = plans.associateBy { it.participantId }) }
                }
            }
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
    val vm = viewModel(key = "handover/$key") {
        HandoverViewModel(container.classroomRepository, groupId, date, container.peopleRepository, loadPlans = isToday && access.can(Api.groupPickupPlans))
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val canRecord = access.can(Api.recordHandover)
    // Geçmiş günde düğmeler görünür ama kapalıdır; kayıt yalnızca bugüne yazılır.
    val editable = isToday && canRecord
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
            if (!isToday) item { PastDayNote() }
            if (rows.isEmpty()) item { EmptyState(AppText.classroomBuSiniftaKayitliCocukYok()) }
            items(rows, key = { it.child.id }) { row ->
                HandoverCard(
                    row = row,
                    plan = state.plans[row.child.id],
                    access = access,
                    showActions = canRecord,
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
                plan = state.plans[child.id],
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
    plan: PickupPlanDto?,
    access: Access,
    showActions: Boolean,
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
                // Velinin bugünkü planı (henüz teslim edilmediyse): "Veli: Baba alacak".
                if (plan != null && last?.type != HandoverType.PICKED_UP) {
                    Text(AppText.akisVeliPlani(plan.describe()), style = KresType.tileSub, color = t.ink)
                }
            }
            // Teslim edilince satırda küçük ev belirir.
            HomeBadge(last?.type == HandoverType.PICKED_UP, size = 28.dp)
            if (last != null) {
                Badge(last.type.label(), if (last.type == HandoverType.PICKED_UP) BadgeKind.Ok else BadgeKind.Info)
            }
        }
        if (showActions) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KButton(AppText.classroomOkulaUlasti(), onArrived, Modifier.weight(1f), kind = ButtonKind.Secondary, icon = KI.Att, small = true, fill = true, enabled = editable && !busy)
                KButton(AppText.classroomTeslimEdildi(), onPickup, Modifier.weight(1f), icon = KI.Check, small = true, fill = true, enabled = editable && !busy)
            }
        }
    }
}

/**
 * "<Çocuk> kime teslim edildi?": velinin bugünkü planı (varsa) üstte. Anne ya da baba çipi HEMEN kaydeder (listede o
 * yakınlıkta veli varsa onun kaydıyla: doğrulanmış teslim); diğer yetkili kişilerin satırı dokununca kaydeder.
 * "Başka biri" için ad isteğe bağlıdır, Kaydet ile kaydedilir. Sunucu kişi, ad ya da yakınlıktan birini ister.
 */
@Composable
private fun PickupForm(
    key: String,
    people: LoadState<List<PickupPersonDto>>?,
    plan: PickupPlanDto?,
    onConfirm: (RecordHandoverRequest) -> Unit,
) {
    var person by remember(key) { mutableStateOf("") }
    var note by remember(key) { mutableStateOf("") }
    val list = people?.valueOrNull.orEmpty()
    val t = LocalSekerBulut.current
    Card(tint = moduleColor(KI.Pick), padding = PaddingValues(12.dp)) {
        Text(
            if (plan != null) AppText.akisVeliPlani(plan.describe()) else AppText.akisVeliBildirimiYok(),
            style = MaterialTheme.typography.bodyMedium,
            color = t.ink,
        )
    }
    fun guardianWith(relation: String) = list.firstOrNull { it.kind == PickupPersonKind.GUARDIAN && it.relation.equals(relation, ignoreCase = true) }
    fun save(p: PickupPersonDto?, relation: String?) = onConfirm(
        if (p != null) RecordHandoverRequest(type = HandoverType.PICKED_UP, pickupPersonId = p.id)
        else RecordHandoverRequest(type = HandoverType.PICKED_UP, relation = relation),
    )
    val mother = guardianWith(AppText.classroomAnne()) ?: guardianWith("Anne")
    val father = guardianWith(AppText.classroomBaba()) ?: guardianWith("Baba")
    FieldLabel(AppText.akisAnneYaDaBaba())
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        KChip(
            listOfNotNull(AppText.classroomAnne(), mother?.name).joinToString(" · "),
            selected = plan?.who == PickupPlanWho.MOTHER,
            onClick = { save(mother, AppText.classroomAnne()) },
            role = Role.Button,
        )
        KChip(
            listOfNotNull(AppText.classroomBaba(), father?.name).joinToString(" · "),
            selected = plan?.who == PickupPlanWho.FATHER,
            onClick = { save(father, AppText.classroomBaba()) },
            role = Role.Button,
        )
    }
    // Diğer yetkili kişiler (anne ve baba çipinde olanlar dışındaki veliler dahil): satıra dokununca kaydedilir.
    val others = list.filter { it.id != mother?.id && it.id != father?.id }
    if (people is LoadState.Loading) Note(AppText.feedYukleniyor())
    if (others.isNotEmpty()) {
        FieldLabel(AppText.akisDigerYetkililer())
        others.forEach { p ->
            Tile(
                title = p.name,
                icon = KI.Pick,
                subtitle = listOfNotNull(p.relation, p.note).joinToString(" · "),
                showChevron = false,
                end = { KIcon(KI.Check, size = 20.dp) },
                onClick = { save(p, null) },
            )
        }
    }
    FieldLabel(AppText.akisBaskaBiri())
    KField(person, { person = it }, label = AppText.v2peopleTeslimAlaninAdiIstege(), icon = KI.User)
    KField(note, { note = it }, label = AppText.commonNotIstegeBagli(), lines = 2)
    KButton(
        AppText.commonKaydet(),
        {
            onConfirm(
                RecordHandoverRequest(
                    type = HandoverType.PICKED_UP,
                    personName = person.trim().ifBlank { null },
                    relation = AppText.akisBaskaBiri().takeIf { person.isBlank() },
                    note = note.trim().ifBlank { null },
                ),
            )
        },
        icon = KI.Check,
        fill = true,
    )
}

/** Velinin planı tek satırda: "Baba alacak", "Fatma Demir (Teyze) alacak". */
internal fun PickupPlanDto.describe(): String {
    val who = when (who) {
        PickupPlanWho.MOTHER -> AppText.classroomAnne()
        PickupPlanWho.FATHER -> AppText.classroomBaba()
        PickupPlanWho.OTHER -> listOfNotNull(personName, relation?.let { if (personName != null) "($it)" else it })
            .joinToString(" ").ifBlank { AppText.akisBaskaBiri() }
    }
    return AppText.akisAlacak(who)
}

/** Teslim türünün kullanıcının dilindeki adı (modeldeki [HandoverType.title] yalnızca Türkçedir). */
internal fun HandoverType.label(): String = when (this) {
    HandoverType.ARRIVED -> AppText.classroomOkulaUlasti()
    HandoverType.PICKED_UP -> AppText.classroomTeslimEdildi()
}
