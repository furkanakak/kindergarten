package app.kres.app.ui.fees

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.FeesRepository
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.design.Illustration
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.Loader
import app.kres.app.ui.design.Stat
import app.kres.app.ui.design.StateMessage
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText
import app.kres.shared.model.FeeChargeDto
import app.kres.shared.model.FeeStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Bir çocuğun aidat geçmişi: bütün ayların (ve tek seferlik) borçları, yeniden eskiye; ödendi / ödenmedi değiştirilebilir. */
class ChildFeesViewModel(private val fees: FeesRepository, private val participantId: String) : ViewModel() {
    data class UiState(
        val charges: LoadState<List<FeeChargeDto>> = LoadState.Loading,
        val busy: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(charges = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { fees.childCharges(participantId).sortedByDescending { it.dueDate } }
            _state.update { it.copy(charges = result) }
        }
    }

    fun setPaid(charge: FeeChargeDto, paid: Boolean) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            attempt { fees.setPaid(charge.id, paid, null) }
                .onSuccess { updated ->
                    val list = _state.value.charges.valueOrNull.orEmpty().map { if (it.id == updated.id) updated else it }
                    _state.update { it.copy(charges = LoadState.Ready(list), busy = false) }
                }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
fun ChildFeesScreen(container: AppContainer, participantId: String, name: String, onBack: () -> Unit) {
    val vm = viewModel(key = "child-fees/$participantId") { ChildFeesViewModel(container.feesRepository, participantId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val t = LocalSekerBulut.current
    Page(
        title = name,
        subtitle = AppText.feesAidatGecmisi(),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        headerColor = moduleColor(KI.Fee),
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = padding.calculateTopPadding() + 18.dp, bottom = padding.calculateBottomPadding() + 40.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (val s = state.charges) {
                    LoadState.Loading -> item { Loader(AppText.feedYukleniyor()) }
                    is LoadState.Failed -> item {
                        StateMessage(Illustration.Error, AppText.designBirSorunOldu(), s.message) { KButton(AppText.commonTekrarDene(), vm::load) }
                    }
                    is LoadState.Ready -> {
                        if (s.value.isEmpty()) item { EmptyState(AppText.feesAidatKaydiYok()) }
                        else item {
                            val unpaidMonths = s.value.count { it.month != null && it.status != FeeStatus.PAID }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Stat(unpaidMonths.toString(), AppText.feesOdenmemisAy(), Modifier.weight(1f), color = if (unpaidMonths > 0) t.danger else t.ok)
                                Stat(Format.money(s.value.sumOf { it.remainingKurus }), AppText.feesToplamBorc(), Modifier.weight(1f))
                            }
                        }
                        items(s.value, key = { it.id }) { charge ->
                            FeeRow(
                                charge = charge,
                                busy = state.busy,
                                onToggle = { vm.setPaid(charge, paid = charge.status != FeeStatus.PAID) },
                                onOpenChild = null,
                                showChild = false,
                            )
                        }
                    }
                }
            }
        }
    }
}
