package app.kres.app.ui.fees

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.ChildRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.ChipRow
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.Section
import app.kres.app.ui.design.Tile
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.model.FeeChargeDto
import app.kres.shared.model.FeeStatus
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

/**
 * Şeker Bulut `fee`: başlıkta bekleyen (yoksa en son) dönemin tutarı ve durumu, altında "ödemeler okulda yapılır"
 * notu ve dönemlerin geçmişi (her biri tutar ve durum rozetiyle bir satır).
 */
@Composable
fun OwnFeesScreen(container: AppContainer, access: Access, onBack: () -> Unit) {
    val vm = viewModel { OwnFeesViewModel(container.childRepository, (access.selectedChild ?: access.children.first()).id) }
    // Seçili çocuk tek yerden gelir (üstteki seçici ya da bu ekrandaki seçim); ekran onu izler.
    val selectedId = access.selectedChild?.id
    LaunchedEffect(selectedId) { if (selectedId != null && selectedId != vm.state.value.childId) vm.selectChild(selectedId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val child = access.children.firstOrNull { it.id == state.childId }
    val charges = state.charges.valueOrNull
    // Başlıktaki tutar: ödenmemiş en yakın dönem, hepsi ödendiyse en son dönem.
    val current = charges?.let { list -> list.lastOrNull { it.status != FeeStatus.PAID } ?: list.firstOrNull() }

    Page(
        title = AppText.commonAidat(),
        onBack = onBack,
        subtitle = child?.let { "${it.firstName} ${it.lastName}" },
        headerColor = moduleColor(KI.Fee),
        header = current?.let { charge ->
            @Composable {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        Format.money(charge.amountKurus),
                        style = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold),
                        color = LocalSekerBulut.current.ink,
                    )
                    Badge("${charge.periodName} · ${charge.status.title}", charge.status.badgeKind())
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.charges, onRetry = vm::load, modifier = Modifier.padding(padding)) { list ->
                LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = padding.calculateTopPadding() + 18.dp, bottom = padding.calculateBottomPadding() + 40.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (access.children.size > 1) {
                        item {
                            ChipRow {
                                access.children.forEach { c ->
                                    KChip(c.firstName, selected = c.id == state.childId, onClick = { container.session.selectChild(access.me.user.id, c.id) })
                                }
                            }
                        }
                    }
                    item {
                        Card(tint = moduleColor(KI.Fee)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                KIcon(KI.Fee, size = 36.dp)
                                Text(AppText.feesOdemelerOkuldaYapilir(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    if (list.isEmpty()) {
                        item { EmptyState(AppText.feesAidatKaydiYok()) }
                    } else {
                        item {
                            Section(AppText.feesGecmis()) {
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    list.forEach { charge -> ChargeTile(charge, access) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChargeTile(charge: FeeChargeDto, access: Access) {
    val t = LocalSekerBulut.current
    val paid = charge.status == FeeStatus.PAID
    Tile(
        title = charge.periodName,
        icon = if (paid) KI.Okay else KI.Clock,
        color = when (charge.status) {
            FeeStatus.PAID -> t.ok
            FeeStatus.UNPAID -> t.c2
            FeeStatus.OVERDUE -> t.danger
        },
        subtitle = charge.paidAt?.let { AppText.feesOdemeTarihi(Format.dateTime(it, access.timeZone)) }
            ?: AppText.feesSonOdeme2(Format.date(charge.dueDate)),
        showChevron = false,
        end = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(Format.money(charge.amountKurus), style = MaterialTheme.typography.titleSmall, color = t.ink)
                Badge(charge.status.title, charge.status.badgeKind())
            }
        },
    )
}
