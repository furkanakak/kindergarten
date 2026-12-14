package app.kres.app.ui.health

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import app.kres.app.data.repository.ChildRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.ChoiceRow
import app.kres.app.ui.common.ReasonDialog
import app.kres.app.ui.common.ContentPadding
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.SectionCard
import app.kres.app.ui.common.StatusPill
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.theme.StatusColors
import app.kres.shared.model.CreateMedicationRequest
import app.kres.shared.model.MedicationDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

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

    Page(
        title = AppText.commonIlacTalimatlari(),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        floatingActionButton = {
            if (access.canAddMedication) {
                ExtendedFloatingActionButton(
                    onClick = { adding = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(AppText.healthTalimat()) },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            if (access.children.size > 1) {
                ChoiceRow(access.children.map { it.id }, state.childId, label = { id -> access.children.first { it.id == id }.firstName }, onSelect = { id -> container.session.selectChild(access.me.user.id, id) })
            }
            Box(Modifier.weight(1f).widthIn(max = 720.dp)) {
                LoadStateView(state.medications, onRetry = vm::load) { meds ->
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = ContentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (meds.isEmpty()) item { EmptyState(AppText.healthKayitliIlacTalimatiYok()) }
                        items(meds, key = { it.id }) { med ->
                            val cancelled = med.cancelledAt != null
                            val active = !cancelled && today in med.startDate..med.endDate
                            SectionCard(
                                title = "${med.name} · ${med.timeOfDay}",
                                trailing = {
                                    when {
                                        cancelled -> StatusPill(AppText.healthIptalEdildi(), StatusColors.neutral)
                                        active -> StatusPill(AppText.healthDevamEdiyor(), StatusColors.positive)
                                        today < med.startDate -> StatusPill(AppText.healthBaslamadi(), StatusColors.warning)
                                        else -> StatusPill(AppText.healthBitti(), StatusColors.neutral)
                                    }
                                },
                            ) {
                                Text(AppText.healthDoz(med.dosage))
                                Text("${Format.date(med.startDate)} – ${Format.date(med.endDate)}", style = MaterialTheme.typography.bodySmall)
                                med.instructions?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                                Text(AppText.commonGiren(med.createdByName), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (cancelled) {
                                    Text(
                                        AppText.healthIptalEden(med.cancelledByName.orEmpty(), med.cancelReason.orEmpty()),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else if (access.canCancelMedication && today <= med.endDate) {
                                    TextButton(onClick = { cancelling = med }, enabled = !state.saving) { Text(AppText.healthTalimatiIptalEt()) }
                                }
                            }
                        }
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

    if (adding) {
        MedicationDialog(today, busy = state.saving, onDismiss = { adding = false }, onSave = { vm.add(it, onDone = { adding = false }) })
    }
}

@Composable
private fun MedicationDialog(today: LocalDate, busy: Boolean, onDismiss: () -> Unit, onSave: (CreateMedicationRequest) -> Unit) {
    var name by remember { mutableStateOf("") }
    var dosage by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("12:30") }
    var start by remember { mutableStateOf(Format.dateInput(today)) }
    var end by remember { mutableStateOf(Format.dateInput(today)) }
    var instructions by remember { mutableStateOf("") }

    val startDate = Format.parseDate(start)
    val endDate = Format.parseDate(end)
    val timeValid = Format.isValidTime(time)
    val rangeValid = startDate != null && endDate != null && startDate <= endDate
    val valid = name.isNotBlank() && dosage.isNotBlank() && timeValid && rangeValid

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(AppText.healthYeniIlacTalimati()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(AppText.healthIlacinAdi()) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(dosage, { dosage = it }, label = { Text(AppText.healthDozOr5Ml()) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(time, { time = it }, label = { Text(AppText.healthSaatSsDd()) }, singleLine = true, isError = !timeValid, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(start, { start = it }, label = { Text(AppText.commonBaslangic()) }, singleLine = true, isError = startDate == null, modifier = Modifier.weight(1f))
                    OutlinedTextField(end, { end = it }, label = { Text(AppText.commonBitis()) }, singleLine = true, isError = endDate == null || !rangeValid, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(instructions, { instructions = it }, label = { Text(AppText.healthAciklamaIstegeBagli()) }, modifier = Modifier.fillMaxWidth())
                Text(
                    AppText.healthGundeBirdenCokDozIcin(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        CreateMedicationRequest(
                            name = name.trim(),
                            dosage = dosage.trim(),
                            instructions = instructions.trim().ifBlank { null },
                            timeOfDay = time,
                            startDate = startDate!!,
                            endDate = endDate!!,
                        ),
                    )
                },
                enabled = valid && !busy,
            ) { Text(AppText.commonKaydet()) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(AppText.commonVazgec()) } },
    )
}
