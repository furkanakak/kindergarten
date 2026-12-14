package app.kres.app.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import app.kres.app.data.repository.PeopleRepository
import app.kres.app.session.Access
import app.kres.app.ui.classroom.describe
import app.kres.app.ui.classroom.label
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.PageFab
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Section
import app.kres.app.ui.design.Tile
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.design.motion.CloudRefreshBox
import app.kres.app.ui.design.topInset
import app.kres.shared.i18n.AppText
import app.kres.shared.model.Feature
import app.kres.shared.model.HandoverType
import app.kres.shared.model.PickupPersonDto
import app.kres.shared.model.PickupPlanDto
import app.kres.shared.model.PickupPlanRequest
import app.kres.shared.model.PickupPlanWho
import app.kres.shared.model.SavePickupPersonRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Velinin konu sayfalarının ortak iskeleti: başlık, çocuğun günü yüklenince kayan liste. */
@Composable
private fun ChildDayPage(
    title: String,
    icon: KI,
    vm: TodayViewModel,
    access: Access,
    onBack: () -> Unit,
    message: String? = null,
    onMessageShown: () -> Unit = {},
    fab: (@Composable () -> Unit)? = null,
    content: LazyListScope.(app.kres.shared.model.ChildTodayDto) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val child = access.children.firstOrNull { it.id == state.childId } ?: access.children.first()
    CloudRefreshBox(state.refreshing, onRefresh = vm::refresh, indicatorTop = topInset(), contentDescription = AppText.feedYukleniyor()) {
        Page(
            title = title,
            subtitle = "${child.firstName} ${child.lastName} · ${AppText.commonBugun()}",
            onBack = onBack,
            headerColor = moduleColor(icon),
            message = state.message ?: message,
            onMessageShown = { vm.messageShown(); onMessageShown() },
            floatingActionButton = { fab?.invoke() },
        ) { padding ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LoadStateView(state.content, onRetry = vm::load, modifier = Modifier.padding(padding)) { day ->
                    LazyColumn(
                        Modifier.widthIn(max = 720.dp).fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = KresDims.screen,
                            end = KresDims.screen,
                            top = padding.calculateTopPadding() + KresDims.screen,
                            bottom = padding.calculateBottomPadding() + 96.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(KresDims.gap),
                    ) { content(day) }
                }
            }
        }
    }
}

/** Devam: bugünkü yoklama, "bu gün gelmeyecek" bildirimi ve "Bugün okulda" yolu. */
@Composable
fun ChildAttendanceScreen(container: AppContainer, access: Access, onBack: () -> Unit) {
    val vm = rememberChildDay(container, access, key = "child-attendance")
    val state by vm.state.collectAsStateWithLifecycle()
    var absenceSheet by remember { mutableStateOf(false) }
    ChildDayPage(AppText.akisDevam(), KI.Att, vm, access, onBack) { day ->
        item {
            AttendanceCard(
                day = day,
                zone = access.timeZone,
                canReportAbsence = access.canReportAbsence && vm.canReportAbsence(day),
                busy = state.reportingAbsence,
                onReportAbsence = { absenceSheet = true },
            )
        }
        item {
            DayPath(day, access.timeZone, showHandovers = access.has(Feature.HANDOVER), showMedications = access.has(Feature.MEDICATION))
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

/** Günlük rapor: öğretmenin girdiği yemek, uyku, ruh hâli ve notu; bugünün menüsü. */
@Composable
fun ChildReportScreen(container: AppContainer, access: Access, onBack: () -> Unit, onOpenMealList: () -> Unit) {
    val vm = rememberChildDay(container, access, key = "child-report")
    ChildDayPage(AppText.akisGunlukRapor(), KI.Sleep, vm, access, onBack) { day ->
        val stats = dayStats(day)
        stats?.let { item { StatsRow(it) } }
        item { ReportCard(day, staggerFrom = stats?.size ?: 0) }
        if (access.showMenu) item { MenuSection(day, onOpenList = onOpenMealList) }
    }
}

// ---------------------------------------------------------------------------------------------------------- teslim

/** Velinin teslim sayfası: bugünkü plan, teslim alabilecek kişiler (ekleme alt sayfada), bugünkü teslimler. */
class ChildPickupViewModel(private val people: PeopleRepository, private val childId: String) : ViewModel() {
    data class UiState(
        val people: LoadState<List<PickupPersonDto>> = LoadState.Loading,
        val plan: PickupPlanDto? = null,
        val saving: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(people = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { people.pickupPeople(childId) }
            _state.update { it.copy(people = result) }
        }
        viewModelScope.launch {
            attempt { people.pickupPlan(childId) }.onSuccess { plan -> _state.update { it.copy(plan = plan) } }
        }
    }

    /** Anne ya da baba seçilince hemen, "başka biri" alt sayfadan kaydedilir. */
    fun savePlan(request: PickupPlanRequest, done: String) {
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            attempt { people.savePickupPlan(childId, request) }
                .onSuccess { plan -> _state.update { it.copy(plan = plan, saving = false, message = done) } }
                .onFailure { e -> _state.update { it.copy(saving = false, message = e.userMessage()) } }
        }
    }

    fun addPerson(request: SavePickupPersonRequest, onDone: () -> Unit) {
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            attempt { people.addPickupPerson(childId, request) }
                .onSuccess { added ->
                    val list = (_state.value.people as? LoadState.Ready)?.value.orEmpty() + added
                    _state.update { it.copy(people = LoadState.Ready(list), saving = false, message = AppText.akisKaydedildi()) }
                    onDone()
                }
                .onFailure { e -> _state.update { it.copy(saving = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
fun ChildPickupScreen(container: AppContainer, access: Access, onBack: () -> Unit) {
    val dayVm = rememberChildDay(container, access, key = "child-pickup")
    val dayState by dayVm.state.collectAsStateWithLifecycle()
    val vm = viewModel(key = "pickup/${dayState.childId}") { ChildPickupViewModel(container.peopleRepository, dayState.childId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val child = access.children.firstOrNull { it.id == dayState.childId } ?: access.children.first()
    var otherSheet by remember { mutableStateOf(false) }
    var personSheet by remember { mutableStateOf(false) }
    val canAddPerson = access.can(app.kres.shared.api.Api.addPickupPerson)

    ChildDayPage(
        AppText.classroomTeslim(), KI.Pick, dayVm, access, onBack,
        message = state.message, onMessageShown = vm::messageShown,
        fab = if (canAddPerson) ({ PageFab(AppText.akisKisiEkle(), { personSheet = true }) }) else null,
    ) { day ->
        if (access.canSetPickupPlan) {
            item {
                Section(AppText.akisKimAlacak(child.firstName)) {
                    val plan = state.plan
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(PickupPlanWho.MOTHER to AppText.classroomAnne(), PickupPlanWho.FATHER to AppText.classroomBaba()).forEach { (who, text) ->
                            KChip(
                                text,
                                selected = plan?.who == who,
                                enabled = !state.saving,
                                role = Role.RadioButton,
                                onClick = { vm.savePlan(PickupPlanRequest(who), AppText.akisAlacakKaydedildi(text)) },
                            )
                        }
                        KChip(
                            AppText.akisBaskaBiri(),
                            selected = plan?.who == PickupPlanWho.OTHER,
                            enabled = !state.saving,
                            role = Role.RadioButton,
                            onClick = { otherSheet = true },
                        )
                    }
                    Note(plan?.let { AppText.akisPlanKaydi(it.describe(), Format.time(it.setAt, access.timeZone)) } ?: AppText.akisPlanNotu())
                }
            }
        }
        item {
            Section(AppText.akisTeslimAlabilecekler()) {
                when (val p = state.people) {
                    LoadState.Loading -> Note(AppText.feedYukleniyor())
                    is LoadState.Failed -> KButton(AppText.commonTekrarDene(), vm::load, kind = ButtonKind.Neutral, small = true)
                    is LoadState.Ready -> if (p.value.isEmpty()) EmptyState(AppText.akisKisiYok()) else p.value.forEach { person ->
                        Tile(
                            person.name,
                            icon = KI.User,
                            subtitle = listOfNotNull(person.relation, person.phone, person.note).joinToString(" · "),
                            showChevron = false,
                        )
                    }
                }
            }
        }
        item {
            Section(AppText.akisBugunkuTeslimler()) {
                if (day.handovers.isEmpty()) Note(AppText.commonHenuzKayitYok())
                day.handovers.forEach { h ->
                    Tile(
                        "${Format.time(h.at, access.timeZone)} · ${h.type.label()}",
                        icon = if (h.type == HandoverType.PICKED_UP) KI.Pick else KI.Bus,
                        subtitle = listOfNotNull(h.personName, h.relation).joinToString(" · ").ifBlank { AppText.todayKaydeden(h.recordedByName) },
                        showChevron = false,
                        end = if (h.verified == false) ({ Badge(AppText.akisListedeYok(), BadgeKind.Warn) }) else null,
                    )
                }
            }
        }
    }

    // "Başka biri alacak": ad ve yakınlık isteğe bağlı.
    KSheet(visible = otherSheet, onDismiss = { otherSheet = false }, title = AppText.akisBaskaBiriAlacak()) {
        var name by remember(otherSheet) { mutableStateOf("") }
        var relation by remember(otherSheet) { mutableStateOf("") }
        KField(name, { name = it }, label = AppText.akisAdSoyadIstegeBagli(), icon = KI.User, maxLength = 100)
        KField(relation, { relation = it }, label = AppText.akisYakinlikIstegeBagli(), maxLength = 100)
        KButton(AppText.commonKaydet(), {
            otherSheet = false
            vm.savePlan(
                PickupPlanRequest(PickupPlanWho.OTHER, name.trim().ifBlank { null }, relation.trim().ifBlank { null }),
                AppText.akisKaydedildi(),
            )
        }, icon = KI.Check, fill = true)
    }

    // Teslim alabilecek kişi ekle.
    KSheet(visible = personSheet, onDismiss = { personSheet = false }, title = AppText.akisKisiEkle()) {
        var name by remember(personSheet) { mutableStateOf("") }
        var relation by remember(personSheet) { mutableStateOf("") }
        var phone by remember(personSheet) { mutableStateOf("") }
        var note by remember(personSheet) { mutableStateOf("") }
        KField(name, { name = it }, label = AppText.akisAdSoyad(), icon = KI.User, maxLength = 100)
        KField(relation, { relation = it }, label = AppText.akisYakinlik(), maxLength = 50)
        KField(phone, { phone = it }, label = AppText.akisTelefonIstegeBagli(), icon = KI.Phone, maxLength = 20)
        KField(note, { note = it }, label = AppText.commonNotIstegeBagli(), lines = 2, maxLength = 300)
        KButton(
            AppText.commonKaydet(),
            {
                vm.addPerson(
                    SavePickupPersonRequest(name.trim(), relation.trim(), phone.trim().ifBlank { null }, note.trim().ifBlank { null }),
                    onDone = { personSheet = false },
                )
            },
            icon = KI.Check,
            fill = true,
            loading = state.saving,
            enabled = name.isNotBlank() && relation.isNotBlank(),
        )
    }
}
