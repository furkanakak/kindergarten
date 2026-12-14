package app.kres.app.ui.fees

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.FeesRepository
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
import app.kres.shared.model.CreateFeePeriodRequest
import app.kres.shared.model.FeePeriodDto
import app.kres.shared.model.FeeStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Aidat yönetimi (FEES izni: müdür, muhasebe). Dönemler ve her dönemin ödendi / ödenmedi / gecikmiş sayıları.
 * Bir döneme dokununca borç listesi açılır (bkz. FeeChargesScreen).
 */
class FeesAdminViewModel(private val fees: FeesRepository) : ViewModel() {
    data class UiState(
        val periods: LoadState<List<FeePeriodDto>> = LoadState.Loading,
        val saving: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(periods = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { fees.periods().sortedByDescending { it.dueDate } }
            _state.update { it.copy(periods = result) }
        }
    }

    fun create(request: CreateFeePeriodRequest, onDone: () -> Unit) {
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            attempt { fees.createPeriod(request) }
                .onSuccess { created ->
                    val list = listOf(created) + _state.value.periods.valueOrNull.orEmpty()
                    _state.update { it.copy(periods = LoadState.Ready(list), saving = false, message = AppText.feesDonemAcildiBorclarYazildi()) }
                    onDone()
                }
                .onFailure { e -> _state.update { it.copy(saving = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
fun FeesAdminScreen(container: AppContainer, onBack: (() -> Unit)?, onOpenPeriod: (FeePeriodDto) -> Unit) {
    val vm = viewModel { FeesAdminViewModel(container.feesRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }

    Page(
        title = AppText.commonAidatYonetimi(),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { creating = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(AppText.feesDonemAc()) },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.periods, onRetry = vm::load) { periods ->
                LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = ContentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (periods.isEmpty()) item { EmptyState(AppText.feesHenuzAidatDonemiAcilmadi()) }
                    items(periods, key = { it.id }) { period ->
                        SectionCard(title = period.name, modifier = Modifier.clickable { onOpenPeriod(period) }) {
                            Text(AppText.feesSonOdeme(Format.money(period.amountKurus), Format.date(period.dueDate)), style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                StatusPill(AppText.feesOdendi4(period.paidCount), StatusColors.positive)
                                StatusPill(AppText.feesOdenmedi(period.unpaidCount), StatusColors.neutral)
                                if (period.overdueCount > 0) StatusPill(AppText.feesGecikmis(period.overdueCount), StatusColors.negative)
                            }
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        PeriodDialog(busy = state.saving, onDismiss = { creating = false }, onCreate = { vm.create(it, onDone = { creating = false }) })
    }
}

@Composable
private fun PeriodDialog(busy: Boolean, onDismiss: () -> Unit, onCreate: (CreateFeePeriodRequest) -> Unit) {
    var name by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("") }
    val kurus = Format.parseMoney(amount)
    val dueDate = Format.parseDate(due)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(AppText.feesYeniAidatDonemi()) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(AppText.feesAdOrOcak2027()) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(amount, { amount = it }, label = { Text(AppText.feesTutarOr1250000()) }, singleLine = true, isError = amount.isNotBlank() && kurus == null, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(due, { due = it }, label = { Text("Son ödeme (GG.AA.YYYY)") }, singleLine = true, isError = due.isNotBlank() && dueDate == null, modifier = Modifier.fillMaxWidth())
                Text(
                    AppText.feesDonemAcilincaTumAktifCocuklara(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(CreateFeePeriodRequest(name.trim(), kurus!!, dueDate!!)) },
                enabled = !busy && name.isNotBlank() && kurus != null && kurus > 0 && dueDate != null,
            ) { Text(AppText.feesAc()) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(AppText.commonVazgec()) } },
    )
}

/** Aidat durum renkleri; aidat ekranlarının ortak kullanımı için. */
internal fun FeeStatus.color(): Color = when (this) {
    FeeStatus.PAID -> StatusColors.positive
    FeeStatus.UNPAID -> StatusColors.neutral
    FeeStatus.OVERDUE -> StatusColors.negative
}
