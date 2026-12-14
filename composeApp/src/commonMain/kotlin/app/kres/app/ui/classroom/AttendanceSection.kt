package app.kres.app.ui.classroom

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import app.kres.shared.api.Api
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.AttendanceMark
import app.kres.shared.model.AttendanceStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/**
 * Yoklama. Öğretmen her çocuğu "Geldi" / "Gelmedi" olarak işaretler; değişiklikler yerelde tutulur ve
 * "Kaydet" ile tek istekte gönderilir. Velinin "gelmeyecek" bildirimi ve notu satırda görünür.
 */
class AttendanceViewModel(
    private val classroom: ClassroomRepository,
    private val groupId: String,
    private val date: LocalDate,
) : ViewModel() {
    data class UiState(
        val entries: LoadState<List<AttendanceEntryDto>> = LoadState.Loading,
        /** Kaydedilmemiş değişiklikler: çocuk → yeni durum. */
        val pending: Map<String, AttendanceStatus> = emptyMap(),
        val saving: Boolean = false,
        val message: String? = null,
    ) {
        fun statusOf(entry: AttendanceEntryDto): AttendanceStatus = pending[entry.participantId] ?: entry.status
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(entries = LoadState.Loading, pending = emptyMap()) }
        viewModelScope.launch {
            val result = loadState { classroom.attendance(groupId, date) }
            _state.update { it.copy(entries = result) }
        }
    }

    fun mark(entry: AttendanceEntryDto, status: AttendanceStatus) = _state.update { s ->
        val pending = if (status == entry.status) s.pending - entry.participantId else s.pending + (entry.participantId to status)
        s.copy(pending = pending)
    }

    /** Henüz işaretlenmemiş herkesi "geldi" yapar; veli bildirimi olanlara dokunmaz. */
    fun markRestPresent() {
        val entries = _state.value.entries.valueOrNull ?: return
        entries.filter { _state.value.statusOf(it) == AttendanceStatus.UNKNOWN }
            .forEach { mark(it, AttendanceStatus.PRESENT) }
    }

    fun save() {
        val pending = _state.value.pending
        if (pending.isEmpty()) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            attempt { classroom.saveAttendance(groupId, date, pending.map { (id, status) -> AttendanceMark(id, status) }) }
                .onSuccess { saved -> _state.update { it.copy(entries = LoadState.Ready(saved), pending = emptyMap(), saving = false, message = AppText.classroomYoklamaKaydedildi()) } }
                .onFailure { e -> _state.update { it.copy(saving = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
internal fun AttendanceSection(
    container: AppContainer,
    access: Access,
    groupId: String,
    date: LocalDate,
    key: String,
    showMessage: (String) -> Unit,
) {
    val vm = viewModel(key = "attendance/$key") { AttendanceViewModel(container.classroomRepository, groupId, date) }
    val state by vm.state.collectAsStateWithLifecycle()
    val editable = access.can(Api.saveAttendance) // servis görevlisi yalnızca görür

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }

    LoadStateView(state.entries, onRetry = vm::load) { entries ->
        Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = ContentPadding) {
                item {
                    val present = entries.count { state.statusOf(it) == AttendanceStatus.PRESENT }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(AppText.classroomGeldi(present, entries.size), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (editable) TextButton(onClick = vm::markRestPresent) { Text(AppText.classroomKalanlarGeldi()) }
                    }
                }
                if (entries.isEmpty()) item { EmptyState(AppText.classroomBuSiniftaKayitliCocukYok()) }
                items(entries, key = { it.participantId }) { entry ->
                    AttendanceRow(entry, state.statusOf(entry), editable, access.timeZone, onMark = { vm.mark(entry, it) })
                    HorizontalDivider()
                }
            }
            if (editable && state.pending.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = vm::save,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                ) { Text(if (state.saving) AppText.classroomKaydediliyor() else AppText.classroomKaydet(state.pending.size)) }
            }
        }
    }
}

@Composable
private fun AttendanceRow(
    entry: AttendanceEntryDto,
    status: AttendanceStatus,
    editable: Boolean,
    zone: TimeZone,
    onMark: (AttendanceStatus) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(entry.participantName, fontWeight = FontWeight.Medium)
                entry.checkInAt?.let {
                    Text(AppText.classroomGelis(Format.time(it, zone)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (editable) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = status == AttendanceStatus.PRESENT, onClick = { onMark(AttendanceStatus.PRESENT) }, label = { Text(AppText.classroomGeldi2()) })
                    FilterChip(selected = status == AttendanceStatus.ABSENT, onClick = { onMark(AttendanceStatus.ABSENT) }, label = { Text(AppText.classroomGelmedi()) })
                }
            } else {
                StatusPill(
                    when (status) {
                        AttendanceStatus.PRESENT -> AppText.classroomGeldi2()
                        AttendanceStatus.ABSENT, AttendanceStatus.REPORTED_ABSENT -> AppText.classroomGelmedi()
                        AttendanceStatus.UNKNOWN -> AppText.classroomBekleniyor()
                    },
                    when (status) {
                        AttendanceStatus.PRESENT -> StatusColors.positive
                        AttendanceStatus.UNKNOWN -> StatusColors.neutral
                        else -> StatusColors.negative
                    },
                )
            }
        }
        if (entry.status == AttendanceStatus.REPORTED_ABSENT || entry.guardianNote != null) {
            Text(
                AppText.classroomVeliBildirdiGelmeyecek() + (entry.guardianNote?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = StatusColors.warning,
            )
        }
    }
}
