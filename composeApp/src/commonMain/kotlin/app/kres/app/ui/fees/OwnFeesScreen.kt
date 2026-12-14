package app.kres.app.ui.fees

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import app.kres.app.ui.common.ContentPadding
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.SectionCard
import app.kres.app.ui.common.StatusPill
import app.kres.app.ui.common.loadState
import app.kres.shared.model.FeeChargeDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Velinin kendi çocuğunun aidat durumu (salt okunur). Ödeme uygulama içinden alınmaz. */
class OwnFeesViewModel(
    private val children: ChildRepository,
    firstChildId: String,
) : ViewModel() {
    data class UiState(val childId: String, val charges: LoadState<List<FeeChargeDto>> = LoadState.Loading)

    private val _state = MutableStateFlow(UiState(firstChildId))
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
        _state.update { it.copy(charges = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { children.fees(childId).sortedByDescending { it.dueDate } }
            _state.update { it.copy(charges = result) }
        }
    }
}

@Composable
fun OwnFeesScreen(container: AppContainer, access: Access, onBack: () -> Unit) {
    val vm = viewModel { OwnFeesViewModel(container.childRepository, (access.selectedChild ?: access.children.first()).id) }
    // Seçili çocuk tek yerden gelir (üstteki seçici ya da bu ekrandaki seçim); ekran onu izler.
    val selectedId = access.selectedChild?.id
    LaunchedEffect(selectedId) { if (selectedId != null && selectedId != vm.state.value.childId) vm.selectChild(selectedId) }
    val state by vm.state.collectAsStateWithLifecycle()

    Page(title = AppText.commonAidat(), onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            if (access.children.size > 1) {
                ChoiceRow(access.children.map { it.id }, state.childId, label = { id -> access.children.first { it.id == id }.firstName }, onSelect = { id -> container.session.selectChild(access.me.user.id, id) })
            }
            Box(Modifier.weight(1f).widthIn(max = 720.dp)) {
                LoadStateView(state.charges, onRetry = vm::load) { charges ->
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = ContentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (charges.isEmpty()) item { EmptyState(AppText.feesAidatKaydiYok()) }
                        items(charges, key = { it.id }) { charge ->
                            SectionCard(title = charge.periodName, trailing = { StatusPill(charge.status.title, charge.status.color()) }) {
                                Text(Format.money(charge.amountKurus), style = MaterialTheme.typography.headlineSmall)
                                Text(AppText.feesSonOdeme2(Format.date(charge.dueDate)), style = MaterialTheme.typography.bodyMedium)
                                charge.paidAt?.let {
                                    Text(AppText.feesOdemeTarihi(Format.dateTime(it, access.timeZone)), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
