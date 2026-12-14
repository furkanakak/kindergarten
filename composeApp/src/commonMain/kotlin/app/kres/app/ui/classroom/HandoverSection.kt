package app.kres.app.ui.classroom

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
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
    showMessage: (String) -> Unit,
) {
    val vm = viewModel(key = "handover/$key") { HandoverViewModel(container.classroomRepository, groupId, date) }
    val state by vm.state.collectAsStateWithLifecycle()
    val editable = isToday && access.can(Api.recordHandover)
    var pickupFor by remember { mutableStateOf<ParticipantDto?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }

    LoadStateView(state.rows, onRetry = vm::load) { rows ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = ContentPadding) {
            if (!isToday) item { SectionHint(AppText.classroomGecmisGununKayitlariYeniKayit()) }
            if (rows.isEmpty()) item { EmptyState(AppText.classroomBuSiniftaKayitliCocukYok()) }
            items(rows, key = { it.child.id }) { row ->
                Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${row.child.firstName} ${row.child.lastName}", fontWeight = FontWeight.Medium)
                            val last = row.last
                            Text(
                                if (last == null) AppText.classroomKayitYok() else "${last.type.title} · ${Format.time(last.at, access.timeZone)}" +
                                    (last.personName?.let { " · $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (editable) {
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { vm.record(row.child, RecordHandoverRequest(HandoverType.ARRIVED)) },
                                enabled = !state.busy,
                            ) { Text(AppText.classroomOkulaUlasti()) }
                            OutlinedButton(onClick = { pickupFor = row.child }, enabled = !state.busy) { Text(AppText.classroomTeslimEdildi()) }
                        }
                    }
                }
                HorizontalDivider()
            }
        }
    }

    pickupFor?.let { child ->
        PickupDialog(
            childName = child.firstName,
            onDismiss = { pickupFor = null },
            onConfirm = { request ->
                pickupFor = null
                vm.record(child, request)
            },
        )
    }
}

/** Teslim alan kişinin adı zorunludur (sunucu da denetler). */
@Composable
private fun PickupDialog(childName: String, onDismiss: () -> Unit, onConfirm: (RecordHandoverRequest) -> Unit) {
    var person by remember { mutableStateOf("") }
    var relation by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(AppText.classroomKimeTeslimEdildi(childName)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(person, { person = it }, label = { Text(AppText.classroomTeslimAlaninAdi()) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(AppText.classroomAnne(), AppText.classroomBaba(), AppText.classroomBuyukanne(), AppText.classroomBuyukbaba(), AppText.classroomServis()).forEach { option ->
                        FilterChip(selected = relation == option, onClick = { relation = option }, label = { Text(option) })
                    }
                }
                OutlinedTextField(relation, { relation = it }, label = { Text(AppText.classroomYakinligi()) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text(AppText.commonNotIstegeBagli()) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        RecordHandoverRequest(
                            type = HandoverType.PICKED_UP,
                            personName = person.trim(),
                            relation = relation.trim().ifBlank { null },
                            note = note.trim().ifBlank { null },
                        ),
                    )
                },
                enabled = person.isNotBlank(),
            ) { Text(AppText.commonKaydet()) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(AppText.commonVazgec()) } },
    )
}
