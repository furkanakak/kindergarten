package app.kres.app.ui.classroom

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.ClassroomRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.design.motion.MorphTickButton
import app.kres.app.ui.design.motion.doneStripe
import app.kres.app.ui.design.motion.motionItem
import app.kres.app.ui.design.motion.pendingFirst
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.Tile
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
    dayEditable: Boolean,
    key: String,
    padding: PaddingValues,
    showMessage: (String) -> Unit,
    onBadges: (HeaderBadges) -> Unit,
) {
    val vm = viewModel(key = "doses/$key") { DosesViewModel(container.classroomRepository, groupId, date) }
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }

    val doses = state.doses.valueOrNull
    ReportBadges(
        if (doses.isNullOrEmpty()) emptyList() else listOf(
            "${AppText.classroomVerildi()} ${doses.count { it.givenAt != null }}" to BadgeKind.Ok,
            "${AppText.classroomBekleniyor()} ${doses.count { it.givenAt == null }}" to BadgeKind.Warn,
        ),
        onBadges,
    )

    LoadStateView(state.doses, onRetry = vm::load, modifier = belowHeader(padding)) { doses ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!dayEditable) item { PastDayNote() }
            if (doses.isEmpty()) item { EmptyState(AppText.classroomBuGunVerilecekIlacYok()) }
            // İlaç kutucuğu (artifact `ohome` › Yapılacaklar): "12:00 · Elif", ilaç ve doz; sağda "Verildi".
            // Verilmeyenler üstte; verilen ilaç düğmesi tike döner, satır yeşil şeritle kapanır ve listede aşağı kayar.
            items(doses.sortedBy { it.medication.timeOfDay }.pendingFirst { it.givenAt != null }, key = { it.medication.id }) { dose ->
                val med = dose.medication
                val givenAt = dose.givenAt
                Tile(
                    title = "${med.timeOfDay} · ${med.participantName}",
                    modifier = motionItem().doneStripe(givenAt != null, verticalInset = 14.dp),
                    subtitle = listOfNotNull(
                        "${med.name}, ${med.dosage}",
                        med.instructions,
                        givenAt?.let { "${dose.givenByName ?: AppText.classroomVerildi()} · ${Format.time(it, access.timeZone)}" },
                    ).joinToString(" · "),
                    icon = KI.Med,
                    showChevron = false,
                    end = {
                        MorphTickButton(
                            AppText.classroomVerildi(),
                            done = givenAt != null,
                            onClick = { vm.markGiven(dose) },
                            // Geçmiş günün dozu işaretlenemez: düğme soluk ve kapalı.
                            modifier = Modifier.alpha(if (dayEditable || givenAt != null) 1f else 0.45f),
                            enabled = dayEditable && state.recordingId == null,
                        )
                    },
                )
            }
        }
    }
}
