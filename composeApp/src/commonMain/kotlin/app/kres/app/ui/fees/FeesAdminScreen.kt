package app.kres.app.ui.fees

import app.kres.app.ui.design.motion.MotionProgress
import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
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
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.PageFab
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.KDateField
import kotlinx.datetime.LocalDate
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix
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

/**
 * Şeker Bulut `feesT` kökü: aidat dönemleri birer kart; kartta dönem adı, tutar ve son ödeme günü, altında
 * ödendi / ödenmedi / gecikmiş rozetleri. Yeni dönem alt sayfada açılır.
 */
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
        headerColor = moduleColor(KI.Fee),
        floatingActionButton = { PageFab(AppText.feesDonemAc(), onClick = { creating = true }) },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.periods, onRetry = vm::load, modifier = Modifier.padding(padding)) { periods ->
                LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = padding.calculateTopPadding() + 18.dp, bottom = padding.calculateBottomPadding() + 120.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (periods.isEmpty()) item { EmptyState(AppText.feesHenuzAidatDonemiAcilmadi()) }
                    items(periods, key = { it.id }) { period -> PeriodCard(period, onClick = { onOpenPeriod(period) }) }
                }
            }
        }
    }

    PeriodSheet(visible = creating, busy = state.saving, onDismiss = { creating = false }, onCreate = { vm.create(it, onDone = { creating = false }) })
}

@Composable
private fun PeriodCard(period: FeePeriodDto, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    Card(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(46.dp).background(mix(moduleColor(KI.Fee), 0.20f, t.surface), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) { KIcon(KI.Fee, size = 26.dp) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(period.name, style = MaterialTheme.typography.titleSmall, color = t.ink)
                Text(AppText.feesSonOdeme(Format.money(period.amountKurus), Format.date(period.dueDate)), style = KresType.tileSub, color = t.muted)
            }
            KIcon(KI.Chev, size = 18.dp, tint = t.muted)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Badge(AppText.feesOdendi4(period.paidCount), BadgeKind.Ok)
            Badge(AppText.feesOdenmedi(period.unpaidCount), BadgeKind.Warn)
            if (period.overdueCount > 0) Badge(AppText.feesGecikmis(period.overdueCount), BadgeKind.Bad)
        }
        val total = period.paidCount + period.unpaidCount + period.overdueCount
        if (total > 0) MotionProgress(period.paidCount.toFloat() / total, color = t.ok)
    }
}

@Composable
private fun PeriodSheet(visible: Boolean, busy: Boolean, onDismiss: () -> Unit, onCreate: (CreateFeePeriodRequest) -> Unit) {
    KSheet(visible = visible, onDismiss = onDismiss, title = AppText.feesYeniAidatDonemi()) {
        var name by remember { mutableStateOf("") }
        var amount by remember { mutableStateOf("") }
        var dueDate by remember { mutableStateOf<LocalDate?>(null) }
        val kurus = Format.parseMoney(amount)

        KField(name, { name = it }, label = AppText.feesAdOrOcak2027())
        KField(
            amount, { amount = it },
            label = AppText.feesTutarOr1250000(),
            icon = KI.Fee,
            error = if (amount.isNotBlank() && kurus == null) AppText.designGecersizDeger() else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        KDateField(dueDate, { dueDate = it }, label = AppText.v2formsSonOdemeGunu())
        Note(AppText.feesDonemAcilincaTumAktifCocuklara())
        KButton(
            AppText.feesAc(),
            onClick = { onCreate(CreateFeePeriodRequest(name.trim(), kurus!!, dueDate!!)) },
            fill = true,
            loading = busy,
            enabled = name.isNotBlank() && kurus != null && kurus > 0 && dueDate != null,
        )
        KButton(AppText.commonVazgec(), onClick = onDismiss, kind = ButtonKind.Text, fill = true)
    }
}

/** Aidat durumunun rozet türü; aidat ekranlarının ortak kullanımı için. */
internal fun FeeStatus.badgeKind(): BadgeKind = when (this) {
    FeeStatus.PAID -> BadgeKind.Ok
    FeeStatus.UNPAID -> BadgeKind.Warn
    FeeStatus.OVERDUE -> BadgeKind.Bad
}
