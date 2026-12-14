package app.kres.app.ui.health

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.ChildRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.PageFab
import app.kres.app.ui.common.ReasonDialog
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.ChipRow
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.KDateField
import app.kres.app.ui.design.KTimeField
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix
import app.kres.shared.model.CreateMedicationRequest
import app.kres.shared.model.MedicationDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * Velinin ilaç talimatları: çocuğa okulda verilecek ilaçlar. Veli talimatı girer, öğretmen günün
 * listesinde "Verildi" işaretler ve veliye bildirim gider.
 * Henüz doz verilmemiş bir talimat silinebilir (yanlış girişleri düzeltmek için). Aşılar ayrı ekrandadır.
 */
class ChildMedicationsViewModel(
    private val children: ChildRepository,
    firstChildId: String,
) : ViewModel() {
    data class UiState(
        val childId: String,
        val medications: LoadState<List<MedicationDto>> = LoadState.Loading,
        val saving: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState(childId = firstChildId))
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun selectChild(id: String) {
        _state.update { it.copy(childId = id) }
        load()
    }

    fun load() {
        val childId = _state.value.childId
        _state.update { it.copy(medications = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { children.medications(childId) }
            _state.update { it.copy(medications = result) }
        }
    }

    fun add(request: CreateMedicationRequest, onDone: () -> Unit) {
        val childId = _state.value.childId
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            attempt { children.createMedication(childId, request) }
                .onSuccess { created ->
                    val list = listOf(created) + _state.value.medications.valueOrNull.orEmpty()
                    _state.update { it.copy(medications = LoadState.Ready(list), saving = false, message = AppText.healthTalimatOgretmeneIletildi()) }
                    onDone()
                }
                .onFailure { e -> _state.update { it.copy(saving = false, message = e.userMessage()) } }
        }
    }

    fun cancel(medication: MedicationDto, reason: String) {
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            attempt { children.cancelMedication(medication.id, reason) }
                .onSuccess { cancelled ->
                    val list = _state.value.medications.valueOrNull.orEmpty().map { if (it.id == cancelled.id) cancelled else it }
                    _state.update { it.copy(medications = LoadState.Ready(list), saving = false, message = AppText.healthTalimatiIptalEdildi(medication.name)) }
                }
                .onFailure { e -> _state.update { it.copy(saving = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

/**
 * Şeker Bulut `health` › İlaçlar ve `medreq`: her talimat bir kart (ilaç ikonu, ad ve saat, doz, durum rozeti);
 * yeni talimat alt sayfadaki formla verilir.
 */
@Composable
fun ChildMedicationsScreen(container: AppContainer, access: Access, onBack: () -> Unit) {
    val vm = viewModel { ChildMedicationsViewModel(container.childRepository, (access.selectedChild ?: access.children.first()).id) }
    // Seçili çocuk tek yerden gelir (üstteki seçici ya da bu ekrandaki seçim); ekran onu izler.
    val selectedId = access.selectedChild?.id
    LaunchedEffect(selectedId) { if (selectedId != null && selectedId != vm.state.value.childId) vm.selectChild(selectedId) }
    val state by vm.state.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var cancelling by remember { mutableStateOf<MedicationDto?>(null) }
    val today = remember { access.today() }
    val child = access.children.firstOrNull { it.id == state.childId }

    Page(
        title = AppText.commonIlacTalimatlari(),
        subtitle = child?.let { "${it.firstName} ${it.lastName}" },
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        headerColor = moduleColor(KI.Med),
        floatingActionButton = {
            if (access.canAddMedication) PageFab(AppText.healthTalimat(), onClick = { adding = true })
        },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.medications, onRetry = vm::load, modifier = Modifier.padding(padding)) { meds ->
                LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = padding.calculateTopPadding() + 18.dp, bottom = padding.calculateBottomPadding() + 120.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (access.children.size > 1) {
                        item {
                            ChipRow(Modifier.padding(bottom = 8.dp)) {
                                access.children.forEach { c ->
                                    KChip(c.firstName, selected = c.id == state.childId, onClick = { container.session.selectChild(access.me.user.id, c.id) }, role = Role.RadioButton)
                                }
                            }
                        }
                    }
                    if (meds.isEmpty()) item { EmptyState(AppText.healthKayitliIlacTalimatiYok()) }
                    items(meds, key = { it.id }) { med ->
                        MedicationCard(
                            med = med,
                            today = today,
                            canCancel = access.canCancelMedication,
                            busy = state.saving,
                            onCancel = { cancelling = med },
                        )
                    }
                }
            }
        }
    }

    cancelling?.let { med ->
        ReasonDialog(
            title = AppText.healthTalimatIptalEdilsinMi(),
            text = AppText.healthTalimatIptalAciklama(med.name, med.timeOfDay),
            label = AppText.healthIptalGerekcesi(),
            confirm = AppText.healthIptalEt(),
            onConfirm = { reason -> vm.cancel(med, reason); cancelling = null },
            onDismiss = { cancelling = null },
        )
    }

    KSheet(visible = adding, onDismiss = { adding = false }, title = AppText.healthYeniIlacTalimati()) {
        MedicationForm(today, busy = state.saving, onDismiss = { adding = false }, onSave = { vm.add(it, onDone = { adding = false }) })
    }
}

@Composable
private fun MedicationCard(med: MedicationDto, today: LocalDate, canCancel: Boolean, busy: Boolean, onCancel: () -> Unit) {
    val t = LocalSekerBulut.current
    val cancelled = med.cancelledAt != null
    val active = !cancelled && today in med.startDate..med.endDate
    Card(padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(46.dp).background(mix(moduleColor(KI.Med), 0.20f, t.surface), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) { KIcon(KI.Med, size = 26.dp) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text("${med.name} · ${med.timeOfDay}", style = MaterialTheme.typography.titleSmall, color = t.ink)
                Text(AppText.healthDoz(med.dosage), style = KresType.tileSub, color = t.muted)
            }
            when {
                cancelled -> Badge(AppText.healthIptalEdildi(), BadgeKind.Neutral)
                active -> Badge(AppText.healthDevamEdiyor(), BadgeKind.Ok)
                today < med.startDate -> Badge(AppText.healthBaslamadi(), BadgeKind.Warn)
                else -> Badge(AppText.healthBitti(), BadgeKind.Neutral)
            }
        }
        Text("${Format.date(med.startDate)} – ${Format.date(med.endDate)}", style = MaterialTheme.typography.bodyMedium, color = t.ink)
        med.instructions?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = t.ink) }
        Note(AppText.commonGiren(med.createdByName))
        if (cancelled) {
            Note(AppText.healthIptalEden(med.cancelledByName.orEmpty(), med.cancelReason.orEmpty()))
        } else if (canCancel && today <= med.endDate) {
            KButton(AppText.healthTalimatiIptalEt(), onCancel, kind = ButtonKind.Neutral, icon = KI.X, small = true, enabled = !busy)
        }
    }
}

@Composable
private fun MedicationForm(today: LocalDate, busy: Boolean, onDismiss: () -> Unit, onSave: (CreateMedicationRequest) -> Unit) {
    var name by remember { mutableStateOf("") }
    var dosage by remember { mutableStateOf("") }
    var time by remember { mutableStateOf<LocalTime?>(LocalTime(12, 30)) }
    var startDate by remember { mutableStateOf<LocalDate?>(today) }
    var endDate by remember { mutableStateOf<LocalDate?>(today) }
    var instructions by remember { mutableStateOf("") }

    val rangeValid = startDate != null && endDate != null && startDate!! <= endDate!!
    val valid = name.isNotBlank() && dosage.isNotBlank() && time != null && rangeValid

    KField(name, { name = it }, label = AppText.healthIlacinAdi(), icon = KI.Med)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        KField(dosage, { dosage = it }, label = AppText.healthDozOr5Ml(), modifier = Modifier.weight(1f))
        KTimeField(time, { time = it }, label = AppText.v2formsSaat(), modifier = Modifier.weight(1f))
    }
    // Başlangıç bugünden önce olamaz; bitiş başlangıçtan önce olamaz (başlangıç ileri alınınca bitiş de gelir).
    KDateField(startDate, { d -> startDate = d; if (endDate?.let { it < d } == true) endDate = d }, label = AppText.commonBaslangic(), min = today)
    KDateField(endDate, { endDate = it }, label = AppText.commonBitis(), min = startDate ?: today, error = if (rangeValid) null else AppText.designGecersizDeger())
    KField(instructions, { instructions = it }, label = AppText.healthAciklamaIstegeBagli(), lines = 3)
    Note(AppText.healthGundeBirdenCokDozIcin())
    KButton(
        AppText.commonKaydet(),
        onClick = {
            onSave(
                CreateMedicationRequest(
                    name = name.trim(),
                    dosage = dosage.trim(),
                    instructions = instructions.trim().ifBlank { null },
                    timeOfDay = time!!.let { "${it.hour.toString().padStart(2, '0')}:${it.minute.toString().padStart(2, '0')}" },
                    startDate = startDate!!,
                    endDate = endDate!!,
                ),
            )
        },
        fill = true,
        icon = KI.Send,
        loading = busy,
        enabled = valid,
    )
    KButton(AppText.commonVazgec(), onClick = onDismiss, kind = ButtonKind.Text, fill = true)
}
