package app.kres.app.ui.fees

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.FeesRepository
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.BarAction
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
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
import app.kres.app.ui.design.Illustration
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KDateField
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.Loader
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Stat
import app.kres.app.ui.design.StateMessage
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.design.motion.MotionProgress
import app.kres.app.ui.design.motion.TickPop
import app.kres.app.ui.main.ChildFeesRoute
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText
import app.kres.shared.model.CreateFeePeriodRequest
import app.kres.shared.model.FeeChargeDto
import app.kres.shared.model.FeeStatus
import app.kres.shared.model.RemindUnpaidResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/**
 * Aidat takibi (FEES izni: müdür, muhasebe). Aylık borçları sunucu her ay kendisi yazar; burada ay seçilir, her
 * çocuğun borcu (ay, tutar, son ödeme, gecikme) görülür, ödendi / ödenmedi işaretlenir ve "hepsine hatırlat" gönderilir.
 * Geçmiş aylar kilitlenmez: her değişiklik sunucuda işlem kaydına yazılır. Tek seferlik borç (ör. kayıt ücreti) FAB'dan.
 */
class FeesAdminViewModel(private val fees: FeesRepository, today: LocalDate) : ViewModel() {
    data class UiState(
        /** Seçili ayın ilk günü. */
        val month: LocalDate,
        val charges: LoadState<List<FeeChargeDto>> = LoadState.Loading,
        val busy: Boolean = false,
        val saving: Boolean = false,
        val reminding: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState(month = LocalDate(today.year, today.monthNumber, 1)))
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun previousMonth() = selectMonth(_state.value.month.minus(DatePeriod(months = 1)))
    fun nextMonth() = selectMonth(_state.value.month.plus(DatePeriod(months = 1)))

    private fun selectMonth(month: LocalDate) {
        _state.update { it.copy(month = month) }
        load()
    }

    fun load() {
        val month = _state.value.month
        _state.update { it.copy(charges = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { fees.monthCharges(monthKey(month)) }
            // Bu arada başka ay seçildiyse eski yanıt yazılmaz.
            if (_state.value.month == month) _state.update { it.copy(charges = result) }
        }
    }

    /** Ödendi / ödenmedi. Geçmiş aylar da değiştirilebilir; sunucu her değişikliği işlem kaydına yazar. */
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

    fun remindAll() {
        _state.update { it.copy(reminding = true) }
        viewModelScope.launch {
            attempt { fees.remindUnpaid(monthKey(_state.value.month)) }
                .onSuccess { result -> _state.update { it.copy(reminding = false, message = reminderMessage(result)) }; load() }
                .onFailure { e -> _state.update { it.copy(reminding = false, message = e.userMessage()) } }
        }
    }

    fun createOneOff(request: CreateFeePeriodRequest, onDone: () -> Unit) {
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            attempt { fees.createPeriod(request) }
                .onSuccess {
                    _state.update { it.copy(saving = false, message = AppText.feesTekSeferlikYazildi()) }
                    onDone()
                    load()
                }
                .onFailure { e -> _state.update { it.copy(saving = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    companion object {
        /** 2026-12-01 → "2026-12" */
        fun monthKey(month: LocalDate): String = "${month.year}-${month.monthNumber.toString().padStart(2, '0')}"

        /** "3 veliye hatırlatma gönderildi (4 borç) · 2 borç son 24 saatte hatırlatıldığı için atlandı" */
        fun reminderMessage(result: RemindUnpaidResponse): String {
            if (result.messages == 0 && result.skippedRecent == 0) return AppText.feesHatirlatilacakYok()
            val parts = buildList {
                if (result.messages > 0 || result.skippedRecent == 0) add(AppText.feesHatirlatmaSonucu(result.messages, result.charges))
                if (result.skippedRecent > 0) add(AppText.feesHatirlatmaAtlandi(result.skippedRecent))
            }
            return parts.joinToString(" · ")
        }
    }
}

/** Ay toplamları: beklenen, tahsil edilen, kalan ve durum sayıları (listede görünen borçlardan). */
data class FeeMonthTotals(val expected: Long, val collected: Long, val outstanding: Long, val paid: Int, val pending: Int, val overdue: Int) {
    companion object {
        fun of(list: List<FeeChargeDto>) = FeeMonthTotals(
            expected = list.sumOf { it.amountKurus },
            collected = list.sumOf { it.paidKurus },
            outstanding = list.sumOf { it.remainingKurus },
            paid = list.count { it.status == FeeStatus.PAID },
            pending = list.count { it.status == FeeStatus.UNPAID },
            overdue = list.count { it.status == FeeStatus.OVERDUE },
        )
    }
}

@Composable
fun FeesAdminScreen(container: AppContainer, onBack: (() -> Unit)?, today: LocalDate) {
    val vm = viewModel { FeesAdminViewModel(container.feesRepository, today) }
    val state by vm.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    val charges = state.charges.valueOrNull
    val t = LocalSekerBulut.current

    Page(
        title = AppText.akisAidatTakibi(),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        headerColor = moduleColor(KI.Fee),
        header = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BarAction(KI.Larr, AppText.feesOncekiAy(), vm::previousMonth)
                Text(
                    Format.month(state.month.year, state.month.monthNumber),
                    style = MaterialTheme.typography.titleMedium,
                    color = t.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).testTag(MONTH_TAG),
                )
                BarAction(KI.Rarr, AppText.feesSonrakiAy(), vm::nextMonth)
            }
        },
        floatingActionButton = { PageFab(AppText.feesTekSeferlikBorc(), onClick = { creating = true }) },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = padding.calculateTopPadding() + 18.dp, bottom = padding.calculateBottomPadding() + 120.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (val s = state.charges) {
                    LoadState.Loading -> item { Loader(AppText.feedYukleniyor()) }
                    is LoadState.Failed -> item {
                        StateMessage(Illustration.Error, AppText.designBirSorunOldu(), s.message) { KButton(AppText.commonTekrarDene(), vm::load) }
                    }
                    is LoadState.Ready -> {
                        if (s.value.isEmpty()) item { EmptyState(AppText.feesBuAyAidatYok()) }
                        else {
                            item { MonthSummary(FeeMonthTotals.of(s.value)) }
                            if (s.value.any { it.status != FeeStatus.PAID }) item {
                                KButton(AppText.feesHepsineHatirlat(), vm::remindAll, kind = ButtonKind.Secondary, icon = KI.Bell, fill = true, loading = state.reminding)
                            }
                        }
                        items(s.value, key = { it.id }) { charge ->
                            FeeRow(
                                charge = charge,
                                busy = state.busy,
                                onToggle = { vm.setPaid(charge, paid = charge.status != FeeStatus.PAID) },
                                onOpenChild = { container.navigator.open(ChildFeesRoute(charge.participantId, charge.participantName)) },
                            )
                        }
                    }
                }
            }
        }
    }

    OneOffSheet(visible = creating, busy = state.saving, onDismiss = { creating = false }, onCreate = { vm.createOneOff(it, onDone = { creating = false }) })
}

const val MONTH_TAG = "fees-month"

@Composable
private fun MonthSummary(totals: FeeMonthTotals) {
    val t = LocalSekerBulut.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(Format.money(totals.expected), AppText.feesBeklenen(), Modifier.weight(1f), icon = null)
            Stat(Format.money(totals.collected), AppText.feesTahsilEdilen(), Modifier.weight(1f), color = t.ok)
            Stat(Format.money(totals.outstanding), AppText.feesKalan(), Modifier.weight(1f), color = t.danger)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Badge(AppText.feesOdendi4(totals.paid), BadgeKind.Ok)
            Badge(AppText.feesOdenmedi(totals.pending + totals.overdue), BadgeKind.Warn)
            if (totals.overdue > 0) Badge(AppText.feesGecikmis(totals.overdue), BadgeKind.Bad)
        }
        val total = totals.paid + totals.pending + totals.overdue
        if (total > 0) MotionProgress(totals.paid.toFloat() / total, color = t.ok)
    }
}

/** Satırdaki "ay" etiketi: aylık aidatta ayın adı ("Aralık"), tek seferlik borçta borcun adı. */
fun FeeChargeDto.monthLabel(): String =
    month?.let { key -> key.substringAfter('-').toIntOrNull()?.let { Format.monthName(it) } } ?: periodName

/** Geçmiş listesindeki başlık: aylık aidatta "Aralık 2026", tek seferlik borçta borcun adı. */
fun FeeChargeDto.monthTitle(): String = month?.let { key ->
    val (y, m) = key.split('-').map { it.toIntOrNull() }.let { it.getOrNull(0) to it.getOrNull(1) }
    if (y != null && m != null) Format.month(y, m) else null
} ?: periodName

/** Durum metni: "Ödendi", "Bekliyor" ya da "5 gün gecikti". */
fun FeeChargeDto.statusText(): String = when (status) {
    FeeStatus.PAID -> AppText.feesOdendi2()
    FeeStatus.UNPAID -> AppText.feesBekliyor()
    FeeStatus.OVERDUE -> AppText.feesGunGecikti(overdueDays)
}

/** Bir borç satırı: çocuk, ay, tutar, son ödeme günü, durum (gecikme günüyle) ve ödendi / ödenmedi düğmesi. */
@Composable
fun FeeRow(charge: FeeChargeDto, busy: Boolean, onToggle: () -> Unit, onOpenChild: (() -> Unit)?, showChild: Boolean = true) {
    val t = LocalSekerBulut.current
    Card(padding = PaddingValues(12.dp), onClick = onOpenChild) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (showChild) Avatar(charge.participantName, null, size = 44)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(if (showChild) charge.participantName else charge.monthTitle(), style = MaterialTheme.typography.titleSmall, color = t.ink)
                val first = if (showChild) "${charge.monthLabel()} · " else ""
                Text("$first${Format.money(charge.amountKurus)} · ${AppText.feesSonOdeme2(Format.date(charge.dueDate))}", style = KresType.tileSub, color = t.muted)
                if (charge.status != FeeStatus.PAID && charge.paidKurus > 0) {
                    Text("${AppText.feesKalan()}: ${Format.money(charge.remainingKurus)}", style = KresType.tileSub, color = t.muted)
                }
            }
            TickPop(charge.status == FeeStatus.PAID, size = 22.dp)
            Badge(charge.statusText(), charge.status.badgeKind())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (charge.status == FeeStatus.PAID) {
                KButton(AppText.feesOdenmediYap(), onToggle, kind = ButtonKind.Neutral, small = true, enabled = !busy)
            } else {
                KButton(AppText.feesOdendi2(), onToggle, kind = ButtonKind.Secondary, icon = KI.Check, small = true, enabled = !busy)
            }
        }
    }
}

@Composable
private fun OneOffSheet(visible: Boolean, busy: Boolean, onDismiss: () -> Unit, onCreate: (CreateFeePeriodRequest) -> Unit) {
    KSheet(visible = visible, onDismiss = onDismiss, title = AppText.feesTekSeferlikBorc()) {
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
        Note(AppText.feesTekSeferlikAciklama())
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
