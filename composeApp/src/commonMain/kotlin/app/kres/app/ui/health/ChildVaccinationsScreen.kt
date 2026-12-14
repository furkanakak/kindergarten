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
import app.kres.app.data.network.ApiException
import app.kres.app.data.repository.ChildRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.ChoiceRow
import app.kres.app.ui.common.ConfirmDialog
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
import app.kres.app.ui.theme.StatusColors
import app.kres.shared.model.SaveVaccinationRequest
import app.kres.shared.model.VaccinationDto
import app.kres.shared.model.VaccinationStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Velinin aşı kartı: yapılan aşılar ve yaklaşan / geciken dozlar. Veli girer, çocuğun öğretmeni görür.
 * Sağlık verisi olduğu için kayıt eklemek velinin güncel sağlık açık rızasını ister; yoksa sunucu
 * `409 health_consent_missing` döner ve ekran "Gizlilik ve izinler"e yönlendirir.
 */
class ChildVaccinationsViewModel(
    private val children: ChildRepository,
    firstChildId: String,
) : ViewModel() {
    data class UiState(
        val childId: String,
        val vaccinations: LoadState<List<VaccinationDto>> = LoadState.Loading,
        val saving: Boolean = false,
        val message: String? = null,
        /** Sağlık rızası eksik: ekran izin sayfasına giden bir yol gösterir. */
        val needsHealthConsent: Boolean = false,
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
        _state.update { it.copy(vaccinations = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { children.vaccinations(childId) }
            _state.update { it.copy(vaccinations = result) }
        }
    }

    /** [existing] null ise yeni kayıt, değilse düzeltme. */
    fun save(existing: VaccinationDto?, request: SaveVaccinationRequest, onDone: () -> Unit) {
        val childId = _state.value.childId
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            attempt {
                if (existing == null) children.createVaccination(childId, request) else children.updateVaccination(existing.id, request)
            }
                .onSuccess {
                    _state.update { it.copy(saving = false, message = if (existing == null) AppText.healthAsiKaydiEklendi() else AppText.healthAsiKaydiGuncellendi()) }
                    onDone()
                    load() // sıralama ve durum sunucuda hesaplanır
                }
                .onFailure { e -> fail(e) }
        }
    }

    fun delete(vaccination: VaccinationDto) {
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            attempt { children.deleteVaccination(vaccination.id) }
                .onSuccess {
                    _state.update { it.copy(saving = false, message = AppText.healthKaydiSilindi(vaccination.vaccine)) }
                    load()
                }
                .onFailure { e -> fail(e) }
        }
    }

    private fun fail(e: Throwable) {
        val consent = (e as? ApiException)?.code == ApiException.HEALTH_CONSENT_MISSING
        _state.update { it.copy(saving = false, message = e.userMessage(), needsHealthConsent = consent) }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
fun ChildVaccinationsScreen(container: AppContainer, access: Access, onBack: () -> Unit, onOpenPrivacy: () -> Unit) {
    val vm = viewModel { ChildVaccinationsViewModel(container.childRepository, (access.selectedChild ?: access.children.first()).id) }
    // Seçili çocuk tek yerden gelir (üstteki seçici ya da bu ekrandaki seçim); ekran onu izler.
    val selectedId = access.selectedChild?.id
    LaunchedEffect(selectedId) { if (selectedId != null && selectedId != vm.state.value.childId) vm.selectChild(selectedId) }
    val state by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<VaccinationDto?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<VaccinationDto?>(null) }

    Page(
        title = AppText.commonAsiKarti(),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        floatingActionButton = {
            if (access.canEditVaccinations) {
                ExtendedFloatingActionButton(
                    onClick = { adding = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(AppText.healthAsiEkle()) },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            if (access.children.size > 1) {
                ChoiceRow(access.children.map { it.id }, state.childId, label = { id -> access.children.first { it.id == id }.firstName }, onSelect = { id -> container.session.selectChild(access.me.user.id, id) })
            }
            if (state.needsHealthConsent) {
                SectionCard(modifier = Modifier.widthIn(max = 720.dp).padding(horizontal = 16.dp)) {
                    Text(AppText.healthAsiVeIlacKaydiIcin())
                    TextButton(onClick = onOpenPrivacy) { Text(AppText.healthGizlilikVeIzinler()) }
                }
            }
            Box(Modifier.weight(1f).widthIn(max = 720.dp)) {
                LoadStateView(state.vaccinations, onRetry = vm::load) { list ->
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = ContentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (list.isEmpty()) item { EmptyState(AppText.healthAsiKaydiYokYapilanYa()) }
                        items(list, key = { it.id }) { v ->
                            VaccinationCard(
                                vaccination = v,
                                canEdit = access.canEditVaccinations,
                                busy = state.saving,
                                onEdit = { editing = v },
                                onDelete = { deleting = v },
                            )
                        }
                    }
                }
            }
        }
    }

    if (adding || editing != null) {
        VaccinationDialog(
            existing = editing,
            busy = state.saving,
            onDismiss = { adding = false; editing = null },
            onSave = { request -> vm.save(editing, request, onDone = { adding = false; editing = null }) },
        )
    }
    deleting?.let { v ->
        ConfirmDialog(
            title = AppText.healthKayitSilinsinMi(),
            text = AppText.healthKaydiSilinecek(v.vaccine, v.doseLabel?.let { " ($it)" } ?: ""),
            confirm = AppText.healthSil(),
            onConfirm = { vm.delete(v); deleting = null },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun VaccinationCard(vaccination: VaccinationDto, canEdit: Boolean, busy: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val color = when (vaccination.status) {
        VaccinationStatus.DONE -> StatusColors.positive
        VaccinationStatus.PLANNED -> StatusColors.warning
        VaccinationStatus.OVERDUE -> StatusColors.negative
    }
    SectionCard(
        title = vaccination.vaccine + (vaccination.doseLabel?.let { " · $it" } ?: ""),
        trailing = { StatusPill(vaccination.status.title, color) },
    ) {
        vaccination.administeredOn?.let { Text(AppText.healthYapildi(Format.date(it))) }
        if (vaccination.administeredOn == null) vaccination.dueOn?.let { Text(AppText.healthSonTarih(Format.date(it))) }
        vaccination.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Text(AppText.commonGiren(vaccination.recordedByName), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (canEdit) {
            Row {
                TextButton(onClick = onEdit, enabled = !busy) { Text(AppText.healthDuzelt()) }
                TextButton(onClick = onDelete, enabled = !busy) { Text(AppText.healthSil()) }
            }
        }
    }
}

@Composable
private fun VaccinationDialog(existing: VaccinationDto?, busy: Boolean, onDismiss: () -> Unit, onSave: (SaveVaccinationRequest) -> Unit) {
    var vaccine by remember { mutableStateOf(existing?.vaccine.orEmpty()) }
    var dose by remember { mutableStateOf(existing?.doseLabel.orEmpty()) }
    var done by remember { mutableStateOf(existing?.administeredOn?.let(Format::dateInput).orEmpty()) }
    var due by remember { mutableStateOf(existing?.dueOn?.let(Format::dateInput).orEmpty()) }
    var note by remember { mutableStateOf(existing?.note.orEmpty()) }

    val doneDate = done.takeIf { it.isNotBlank() }?.let(Format::parseDate)
    val dueDate = due.takeIf { it.isNotBlank() }?.let(Format::parseDate)
    val doneValid = done.isBlank() || doneDate != null
    val dueValid = due.isBlank() || dueDate != null
    // Sunucu kuralı: yapıldığı tarih ya da son tarihten en az biri.
    val valid = vaccine.isNotBlank() && doneValid && dueValid && (doneDate != null || dueDate != null)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) AppText.healthAsiKaydi() else AppText.healthAsiKaydiniDuzelt()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(vaccine, { vaccine = it }, label = { Text(AppText.healthAsiOrKkk()) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(dose, { dose = it }, label = { Text(AppText.healthDozOr2Doz()) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(done, { done = it }, label = { Text(AppText.healthYapildigiGun()) }, placeholder = { Text("GG.AA.YYYY") }, singleLine = true, isError = !doneValid, modifier = Modifier.weight(1f))
                    OutlinedTextField(due, { due = it }, label = { Text(AppText.healthSonTarih2()) }, placeholder = { Text("GG.AA.YYYY") }, singleLine = true, isError = !dueValid, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(note, { note = it }, label = { Text(AppText.commonNotIstegeBagli()) }, modifier = Modifier.fillMaxWidth())
                Text(
                    AppText.healthYapilanAsiIcinYapildigiGunu(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        SaveVaccinationRequest(
                            vaccine = vaccine.trim(),
                            doseLabel = dose.trim().ifBlank { null },
                            administeredOn = doneDate,
                            dueOn = dueDate,
                            note = note.trim().ifBlank { null },
                        ),
                    )
                },
                enabled = valid && !busy,
            ) { Text(AppText.commonKaydet()) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(AppText.commonVazgec()) } },
    )
}
