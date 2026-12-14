package app.kres.app.ui.calendar

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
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
import app.kres.app.data.repository.CommunityRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.AudiencePicker
import app.kres.app.ui.common.ContentPadding
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.SectionCard
import app.kres.app.ui.common.StatusPill
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.defaultAudience
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.theme.StatusColors
import app.kres.shared.model.ConsentDecision
import app.kres.shared.model.ConsentDto
import app.kres.shared.model.CreateEventRequest
import app.kres.shared.model.EventDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Etkinlik takvimi: son bir haftadan önümüzdeki üç aya kadar. */
class EventsViewModel(
    private val community: CommunityRepository,
    private val today: LocalDate,
) : ViewModel() {
    data class UiState(
        val events: LoadState<List<EventDto>> = LoadState.Loading,
        val busy: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(events = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState {
                community.events(from = today.minus(DatePeriod(days = 7)), to = today.plus(DatePeriod(months = 3)))
                    .sortedBy { it.startsAt }
            }
            _state.update { it.copy(events = result) }
        }
    }

    /** Veli: çocuğu için izin formunu onaylar ya da reddeder. */
    fun decide(event: EventDto, consent: ConsentDto, decision: ConsentDecision) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            attempt { community.decideEventConsent(event.id, consent.participantId, decision) }
                .onSuccess { updated ->
                    val list = _state.value.events.valueOrNull.orEmpty().map { e ->
                        if (e.id != event.id) e
                        else e.copy(myConsents = e.myConsents.map { if (it.participantId == updated.participantId) updated else it })
                    }
                    _state.update { it.copy(events = LoadState.Ready(list), busy = false, message = AppText.calendarKararinizIletildi()) }
                }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    fun create(request: CreateEventRequest, onDone: () -> Unit) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            attempt { community.createEvent(request) }
                .onSuccess { created ->
                    val list = (_state.value.events.valueOrNull.orEmpty() + created).sortedBy { it.startsAt }
                    _state.update { it.copy(events = LoadState.Ready(list), busy = false, message = AppText.calendarEtkinlikEklendi()) }
                    onDone()
                }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
internal fun EventsPart(container: AppContainer, access: Access, showMessage: (String) -> Unit) {
    val vm = viewModel { EventsViewModel(container.communityRepository, access.today()) }
    val state by vm.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }

    Box(Modifier.fillMaxSize()) {
        LoadStateView(state.events, onRetry = vm::load) { events ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = ContentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (events.isEmpty()) item { EmptyState(AppText.calendarYaklasanEtkinlikYok()) }
                items(events, key = { it.id }) { event ->
                    EventCard(event, access, busy = state.busy, onDecide = { consent, decision -> vm.decide(event, consent, decision) })
                }
            }
        }
        if (access.canCreateEvent) {
            ExtendedFloatingActionButton(
                onClick = { creating = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(AppText.calendarEtkinlik()) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }

    if (creating) {
        EventDialog(
            access = access,
            busy = state.busy,
            onDismiss = { creating = false },
            onCreate = { vm.create(it, onDone = { creating = false }) },
        )
    }
}

@Composable
private fun EventCard(event: EventDto, access: Access, busy: Boolean, onDecide: (ConsentDto, ConsentDecision) -> Unit) {
    val zone = access.timeZone
    val start = event.startsAt.toLocalDateTime(zone)
    SectionCard(title = event.title) {
        Text(
            listOfNotNull(
                "${Format.dayWithName(start.date)} ${Format.time(event.startsAt, zone)}" +
                    (event.endsAt?.let { " – ${Format.time(it, zone)}" } ?: ""),
                event.location,
                event.groupName ?: AppText.commonTumKurum(),
            ).joinToString(" · "),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(6.dp))
        Text(event.description, style = MaterialTheme.typography.bodyMedium)

        if (event.requiresConsent) {
            Spacer(Modifier.height(10.dp))
            if (access.isGuardian) {
                event.myConsents.forEach { consent -> GuardianConsentRow(consent, busy, enabled = access.canGiveEventConsent, onDecide) }
            } else {
                Text(
                    AppText.calendarIzinFormuOnayRetBekleyen(event.approvedCount, event.declinedCount, event.pendingCount),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun GuardianConsentRow(
    consent: ConsentDto,
    busy: Boolean,
    enabled: Boolean,
    onDecide: (ConsentDto, ConsentDecision) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(AppText.calendarIcinIzin(consent.participantName), modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
            when (consent.decision) {
                ConsentDecision.APPROVED -> StatusPill(AppText.calendarIzinVerildi(), StatusColors.positive)
                ConsentDecision.DECLINED -> StatusPill(AppText.calendarIzinVerilmedi(), StatusColors.negative)
                null -> StatusPill(AppText.commonBekliyor(), StatusColors.warning)
            }
        }
        if (enabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                if (consent.decision != ConsentDecision.APPROVED) {
                    Button(onClick = { onDecide(consent, ConsentDecision.APPROVED) }, enabled = !busy) { Text(AppText.calendarIzinVeriyorum()) }
                }
                if (consent.decision != ConsentDecision.DECLINED) {
                    OutlinedButton(onClick = { onDecide(consent, ConsentDecision.DECLINED) }, enabled = !busy) { Text(AppText.calendarIzinVermiyorum()) }
                }
            }
        }
    }
}

/** Yeni etkinlik formu. Tarih "GG.AA.YYYY", saat "SS:DD" biçiminde girilir; saat kurumun saat dilimindedir. */
@Composable
private fun EventDialog(access: Access, busy: Boolean, onDismiss: () -> Unit, onCreate: (CreateEventRequest) -> Unit) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf(Format.dateInput(access.today())) }
    var startText by remember { mutableStateOf("10:00") }
    var endText by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var groupId by remember { mutableStateOf(access.defaultAudience()) }
    var requiresConsent by remember { mutableStateOf(false) }

    val date = Format.parseDate(dateText)
    val startValid = Format.isValidTime(startText)
    val endValid = endText.isBlank() || Format.isValidTime(endText)
    val valid = title.isNotBlank() && description.isNotBlank() && date != null && startValid && endValid

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(AppText.calendarYeniEtkinlik()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AudiencePicker(access, groupId, onChange = { groupId = it })
                OutlinedTextField(title, { title = it }, label = { Text(AppText.commonBaslik()) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(description, { description = it }, label = { Text(AppText.commonAciklama()) }, minLines = 3, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    dateText, { dateText = it }, label = { Text("Tarih (GG.AA.YYYY)") }, singleLine = true,
                    isError = date == null, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(startText, { startText = it }, label = { Text(AppText.commonBaslangic()) }, singleLine = true, isError = !startValid, modifier = Modifier.weight(1f))
                    OutlinedTextField(endText, { endText = it }, label = { Text(AppText.commonBitis()) }, singleLine = true, isError = !endValid, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(location, { location = it }, label = { Text(AppText.calendarYerIstegeBagli()) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = requiresConsent, onCheckedChange = { requiresConsent = it })
                    Text(AppText.calendarVelidenIzinFormuIste())
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val day = date ?: return@TextButton
                    onCreate(
                        CreateEventRequest(
                            title = title.trim(),
                            description = description.trim(),
                            startsAt = day.at(startText, access.timeZone),
                            endsAt = endText.takeIf { it.isNotBlank() }?.let { day.at(it, access.timeZone) },
                            location = location.trim().ifBlank { null },
                            groupId = groupId,
                            requiresConsent = requiresConsent,
                        ),
                    )
                },
                enabled = valid && !busy,
            ) { Text(AppText.calendarEkle()) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(AppText.commonVazgec()) } },
    )
}

/** "09:30" saatini kurumun saat diliminde o günün anına çevirir. */
private fun LocalDate.at(time: String, zone: TimeZone) =
    LocalDateTime(this, LocalTime.parse(time)).toInstant(zone)
