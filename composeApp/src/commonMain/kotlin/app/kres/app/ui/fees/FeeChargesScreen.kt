package app.kres.app.ui.fees

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import app.kres.app.data.repository.FeesRepository
import app.kres.app.ui.common.ChoiceRow
import app.kres.app.ui.common.ContentPadding
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.StatusPill
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.shared.model.FeeChargeDto
import app.kres.shared.model.FeeStatus
import app.kres.shared.model.MessageTemplateDto
import app.kres.shared.model.SendFeeReminderRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

/** Bir aidat döneminin borçları: durum süzgeci, ödendi işaretleme, hatırlatma gönderme. */
class FeeChargesViewModel(
    private val fees: FeesRepository,
    private val periodId: String,
) : ViewModel() {
    data class UiState(
        /** null: tümü */
        val status: FeeStatus? = null,
        val charges: LoadState<List<FeeChargeDto>> = LoadState.Loading,
        val templates: List<MessageTemplateDto> = emptyList(),
        val busy: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            attempt { fees.templates() }.onSuccess { list -> _state.update { it.copy(templates = list) } }
        }
    }

    fun selectStatus(status: FeeStatus?) {
        _state.update { it.copy(status = status) }
        load()
    }

    fun load() {
        val status = _state.value.status
        _state.update { it.copy(charges = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { fees.charges(periodId, status).sortedBy { it.participantName } }
            _state.update { it.copy(charges = result) }
        }
    }

    fun setPaid(charge: FeeChargeDto, paid: Boolean, note: String?) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            attempt { fees.setPaid(charge.id, paid, note) }
                .onSuccess { updated ->
                    val list = _state.value.charges.valueOrNull.orEmpty().map { if (it.id == updated.id) updated else it }
                    _state.update { it.copy(charges = LoadState.Ready(list), busy = false, message = "${updated.participantName}: ${updated.status.title}") }
                }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    fun sendReminder(chargeIds: List<String>, title: String, body: String, onDone: () -> Unit) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            attempt { fees.sendReminder(SendFeeReminderRequest(chargeIds = chargeIds, body = body, title = title)) }
                .onSuccess { result ->
                    _state.update { it.copy(busy = false, message = AppText.feesVeliyeHatirlatmaGonderildi(result.notifiedGuardians)) }
                    onDone()
                    load() // "son hatırlatma" tarihleri güncellensin
                }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
fun FeeChargesScreen(container: AppContainer, periodId: String, periodName: String, onBack: () -> Unit) {
    val vm = viewModel { FeeChargesViewModel(container.feesRepository, periodId) }
    val state by vm.state.collectAsStateWithLifecycle()
    var payFor by remember { mutableStateOf<FeeChargeDto?>(null) }
    /** Hatırlatma gönderilecek borçlar; null ise form kapalı. */
    var remindFor by remember { mutableStateOf<List<FeeChargeDto>?>(null) }
    val zone = remember { TimeZone.currentSystemDefault() }
    val unpaid = state.charges.valueOrNull.orEmpty().filter { it.status != FeeStatus.PAID }

    Page(
        title = periodName,
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        floatingActionButton = {
            if (unpaid.isNotEmpty()) {
                ExtendedFloatingActionButton(onClick = { remindFor = unpaid }, text = { Text(AppText.feesHatirlat(unpaid.size)) }, icon = {})
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            ChoiceRow(
                items = listOf(null, FeeStatus.OVERDUE, FeeStatus.UNPAID, FeeStatus.PAID),
                selected = state.status,
                label = { it?.title ?: AppText.commonTumu() },
                onSelect = vm::selectStatus,
            )
            Box(Modifier.weight(1f).widthIn(max = 720.dp)) {
                LoadStateView(state.charges, onRetry = vm::load) { charges ->
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = ContentPadding) {
                        if (charges.isEmpty()) item { EmptyState(AppText.feesBuSuzgecteBorcYok()) }
                        items(charges, key = { it.id }) { charge ->
                            ChargeRow(
                                charge = charge,
                                zone = zone,
                                busy = state.busy,
                                onMarkPaid = { payFor = charge },
                                onMarkUnpaid = { vm.setPaid(charge, paid = false, note = null) },
                                onRemind = { remindFor = listOf(charge) },
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    payFor?.let { charge ->
        PaymentDialog(charge, onDismiss = { payFor = null }, onConfirm = { note ->
            payFor = null
            vm.setPaid(charge, paid = true, note = note)
        })
    }
    remindFor?.let { targets ->
        ReminderDialog(
            targets = targets,
            templates = state.templates,
            busy = state.busy,
            onDismiss = { remindFor = null },
            onSend = { title, body -> vm.sendReminder(targets.map { it.id }, title, body, onDone = { remindFor = null }) },
        )
    }
}

@Composable
private fun ChargeRow(
    charge: FeeChargeDto,
    zone: TimeZone,
    busy: Boolean,
    onMarkPaid: () -> Unit,
    onMarkUnpaid: () -> Unit,
    onRemind: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(charge.participantName, fontWeight = FontWeight.Medium)
                Text("${charge.groupName} · ${Format.money(charge.amountKurus)}", style = MaterialTheme.typography.bodySmall)
            }
            StatusPill(charge.status.title, charge.status.color())
        }
        val details = listOfNotNull(
            charge.paidAt?.let { AppText.feesOdendi(Format.dateTime(it, zone)) },
            charge.paymentNote,
            charge.lastReminderAt?.let { AppText.feesSonHatirlatma(Format.dateTime(it, zone)) },
        )
        if (details.isNotEmpty()) {
            Text(details.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            if (charge.status == FeeStatus.PAID) {
                OutlinedButton(onClick = onMarkUnpaid, enabled = !busy) { Text(AppText.feesOdenmediYap()) }
            } else {
                OutlinedButton(onClick = onMarkPaid, enabled = !busy) { Text(AppText.feesOdendi2()) }
                OutlinedButton(onClick = onRemind, enabled = !busy) { Text(AppText.feesHatirlat2()) }
            }
        }
    }
}

@Composable
private fun PaymentDialog(charge: FeeChargeDto, onDismiss: () -> Unit, onConfirm: (String?) -> Unit) {
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(AppText.feesOdendi3(charge.participantName)) },
        text = {
            OutlinedTextField(note, { note = it }, label = { Text(AppText.feesNotOrHavaleNakit()) }, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(onClick = { onConfirm(note.trim().ifBlank { null }) }) { Text(AppText.commonKaydet()) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(AppText.commonVazgec()) } },
    )
}

/**
 * Hatırlatma formu. Hazır şablon seçilebilir ya da metin elle yazılır. Metindeki {veli}, {cocuk}, {donem},
 * {tutar}, {sonOdeme} yer tutucularını sunucu her veli için doldurur.
 */
@Composable
private fun ReminderDialog(
    targets: List<FeeChargeDto>,
    templates: List<MessageTemplateDto>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSend: (title: String, body: String) -> Unit,
) {
    var title by remember { mutableStateOf(AppText.feesAidatHatirlatmasi()) }
    var body by remember { mutableStateOf(templates.firstOrNull()?.body ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (targets.size == 1) AppText.feesVelisineHatirlatma(targets.first().participantName) else AppText.feesBorcIcinHatirlatma(targets.size)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (templates.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        templates.forEach { template ->
                            FilterChip(selected = body == template.body, onClick = { body = template.body; title = template.title }, label = { Text(template.title) })
                        }
                    }
                }
                OutlinedTextField(title, { title = it }, label = { Text(AppText.commonBaslik()) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(body, { body = it }, label = { Text(AppText.feesMesaj()) }, minLines = 4, modifier = Modifier.fillMaxWidth())
                Text(
                    AppText.feesYerTutucularVeliCocukDonem(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSend(title.trim(), body.trim()) }, enabled = !busy && title.isNotBlank() && body.isNotBlank()) { Text(AppText.commonGonder()) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(AppText.commonVazgec()) } },
    )
}
