package app.kres.app.ui.classroom

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.ClassroomRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.ContentPadding
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.StatusPill
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.theme.StatusColors
import app.kres.shared.model.MedicationDoseDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Günün verilecek ilaçları. Öğretmen "Verildi" der; sunucu veliye bildirim gönderir. */
class DosesViewModel(
    private val classroom: ClassroomRepository,
    private val groupId: String,
    private val date: LocalDate,
) : ViewModel() {
    data class UiState(
        val doses: LoadState<List<MedicationDoseDto>> = LoadState.Loading,
        val recordingId: String? = null,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(doses = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { classroom.doses(groupId, date) }
            _state.update { it.copy(doses = result) }
        }
    }

    fun markGiven(dose: MedicationDoseDto) {
        _state.update { it.copy(recordingId = dose.medication.id) }
        viewModelScope.launch {
            attempt { classroom.recordDose(dose.medication.id, date, note = null) }
                .onSuccess { updated ->
                    val list = _state.value.doses.valueOrNull.orEmpty()
                        .map { if (it.medication.id == updated.medication.id) updated else it }
                    _state.update { it.copy(doses = LoadState.Ready(list), recordingId = null, message = AppText.classroomVeliyeBildirildi()) }
                }
                .onFailure { e -> _state.update { it.copy(recordingId = null, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
internal fun DosesSection(
    container: AppContainer,
    access: Access,
    groupId: String,
    date: LocalDate,
    key: String,
    showMessage: (String) -> Unit,
) {
    val vm = viewModel(key = "doses/$key") { DosesViewModel(container.classroomRepository, groupId, date) }
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }

    LoadStateView(state.doses, onRetry = vm::load) { doses ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = ContentPadding) {
            if (doses.isEmpty()) item { EmptyState(AppText.classroomBuGunVerilecekIlacYok()) }
            items(doses.sortedBy { it.medication.timeOfDay }, key = { it.medication.id }) { dose ->
                val med = dose.medication
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${med.timeOfDay} · ${med.participantName}", fontWeight = FontWeight.Medium)
                        Text("${med.name}, ${med.dosage}", style = MaterialTheme.typography.bodyMedium)
                        med.instructions?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    val givenAt = dose.givenAt
                    if (givenAt != null) {
                        StatusPill("${dose.givenByName ?: "Verildi"} · ${Format.time(givenAt, access.timeZone)}", StatusColors.positive)
                    } else {
                        Button(onClick = { vm.markGiven(dose) }, enabled = state.recordingId == null) { Text(AppText.classroomVerildi()) }
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
