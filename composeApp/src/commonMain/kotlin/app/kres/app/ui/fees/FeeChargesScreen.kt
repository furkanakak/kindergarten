package app.kres.app.ui.fees

import app.kres.app.ui.design.motion.MotionProgress
import app.kres.app.ui.design.motion.TickPop
import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.FeesRepository
import app.kres.app.ui.common.Avatar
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
import app.kres.app.ui.design.ChipRow
import app.kres.app.ui.design.Illustration
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.Loader
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.StateMessage
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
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

/**
 * Şeker Bulut `feesT`: başlıkta ödendi / ödenmedi / gecikmiş rozetleri, altında durum çipleri ve her çocuk için
 * bir kart (ad, tutar, durum rozeti, işlem düğmeleri). Ödeme kaydı ve hatırlatma alt sayfada açılır.
 */
@Composable
fun FeeChargesScreen(container: AppContainer, periodId: String, periodName: String, onBack: () -> Unit) {
    val vm = viewModel { FeeChargesViewModel(container.feesRepository, periodId) }
    val state by vm.state.collectAsStateWithLifecycle()
    var payFor by remember { mutableStateOf<FeeChargeDto?>(null) }
    /** Hatırlatma gönderilecek borçlar; null ise form kapalı. */
    var remindFor by remember { mutableStateOf<List<FeeChargeDto>?>(null) }
    val zone = remember { TimeZone.currentSystemDefault() }
    val charges = state.charges.valueOrNull
    val unpaid = charges.orEmpty().filter { it.status != FeeStatus.PAID }

    Page(
        title = periodName,
        subtitle = AppText.commonAidatYonetimi(),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        headerColor = moduleColor(KI.Fee),
        // Sayılar yalnızca süzgeçsiz listede dönemin tamamını gösterir.
        header = if (state.status == null && !charges.isNullOrEmpty()) {
            @Composable {
                val paidCount = charges.count { it.status == FeeStatus.PAID }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Badge(AppText.feesOdendi4(paidCount), BadgeKind.Ok)
                        Badge(AppText.feesOdenmedi(charges.count { it.status == FeeStatus.UNPAID }), BadgeKind.Warn)
                        val overdue = charges.count { it.status == FeeStatus.OVERDUE }
                        if (overdue > 0) Badge(AppText.feesGecikmis(overdue), BadgeKind.Bad)
                    }
                    // Ödenen oranı: açılışta dolar, "Ödendi" işaretlendikçe uzar.
                    MotionProgress(paidCount.toFloat() / charges.size, color = LocalSekerBulut.current.ok)
                }
            }
        } else null,
        floatingActionButton = {
            if (unpaid.isNotEmpty()) PageFab(AppText.feesHatirlat(unpaid.size), onClick = { remindFor = unpaid }, icon = KI.Bell)
        },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = padding.calculateTopPadding() + 18.dp, bottom = padding.calculateBottomPadding() + 120.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    ChipRow(Modifier.padding(bottom = 8.dp)) {
                        listOf(null, FeeStatus.OVERDUE, FeeStatus.UNPAID, FeeStatus.PAID).forEach { status ->
                            KChip(status?.title ?: AppText.commonTumu(), selected = state.status == status, onClick = { vm.selectStatus(status) }, role = Role.RadioButton)
                        }
                    }
                }
                when (val s = state.charges) {
                    LoadState.Loading -> item { Loader(AppText.feedYukleniyor()) }
                    is LoadState.Failed -> item {
                        StateMessage(Illustration.Error, AppText.designBirSorunOldu(), s.message) {
                            KButton(AppText.commonTekrarDene(), vm::load)
                        }
                    }
                    is LoadState.Ready -> {
                        if (s.value.isEmpty()) item { EmptyState(AppText.feesBuSuzgecteBorcYok()) }
                        items(s.value, key = { it.id }) { charge ->
                            ChargeCard(
                                charge = charge,
                                zone = zone,
                                busy = state.busy,
                                onMarkPaid = { payFor = charge },
                                onMarkUnpaid = { vm.setPaid(charge, paid = false, note = null) },
                                onRemind = { remindFor = listOf(charge) },
                            )
                        }
                    }
                }
            }
        }
    }

    val payShown = rememberLast(payFor)
    KSheet(visible = payFor != null, onDismiss = { payFor = null }, title = payShown?.let { AppText.feesOdendi3(it.participantName) }) {
        payShown?.let { charge ->
            PaymentForm(onDismiss = { payFor = null }, onConfirm = { note ->
                payFor = null
                vm.setPaid(charge, paid = true, note = note)
            })
        }
    }
    val remindShown = rememberLast(remindFor)
    KSheet(
        visible = remindFor != null,
        onDismiss = { remindFor = null },
        title = remindShown?.let { targets ->
            if (targets.size == 1) AppText.feesVelisineHatirlatma(targets.first().participantName) else AppText.feesBorcIcinHatirlatma(targets.size)
        },
    ) {
        remindShown?.let { targets ->
            ReminderForm(
                templates = state.templates,
                busy = state.busy,
                onDismiss = { remindFor = null },
                onSend = { title, body -> vm.sendReminder(targets.map { it.id }, title, body, onDone = { remindFor = null }) },
            )
        }
    }
}

/** Alt sayfa kapanırken içeriği kaybolmasın diye son dolu değeri tutar. */
@Composable
private fun <T> rememberLast(value: T?): T? {
    var last by remember { mutableStateOf(value) }
    if (value != null) last = value
    return last
}

@Composable
private fun ChargeCard(
    charge: FeeChargeDto,
    zone: TimeZone,
    busy: Boolean,
    onMarkPaid: () -> Unit,
    onMarkUnpaid: () -> Unit,
    onRemind: () -> Unit,
) {
    val t = LocalSekerBulut.current
    Card(padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Avatar(charge.participantName, null, size = 44)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(charge.participantName, style = MaterialTheme.typography.titleSmall, color = t.ink)
                Text("${charge.groupName} · ${Format.money(charge.amountKurus)}", style = KresType.tileSub, color = t.muted)
            }
            // "Ödendi" işaretlenince rozetin yanında tik yaylanır.
            TickPop(charge.status == FeeStatus.PAID, size = 22.dp)
            Badge(charge.status.title, charge.status.badgeKind())
        }
        val details = listOfNotNull(
            charge.paidAt?.let { AppText.feesOdendi(Format.dateTime(it, zone)) },
            charge.paymentNote,
            charge.lastReminderAt?.let { AppText.feesSonHatirlatma(Format.dateTime(it, zone)) },
        )
        if (details.isNotEmpty()) Note(details.joinToString(" · "))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (charge.status == FeeStatus.PAID) {
                KButton(AppText.feesOdenmediYap(), onMarkUnpaid, kind = ButtonKind.Neutral, small = true, enabled = !busy)
            } else {
                KButton(AppText.feesOdendi2(), onMarkPaid, kind = ButtonKind.Secondary, icon = KI.Check, small = true, enabled = !busy)
                KButton(AppText.feesHatirlat2(), onRemind, kind = ButtonKind.Secondary, icon = KI.Bell, small = true, enabled = !busy)
            }
        }
    }
}

@Composable
private fun PaymentForm(onDismiss: () -> Unit, onConfirm: (String?) -> Unit) {
    var note by remember { mutableStateOf("") }
    KField(note, { note = it }, label = AppText.feesNotOrHavaleNakit(), icon = KI.Fee)
    KButton(AppText.commonKaydet(), onClick = { onConfirm(note.trim().ifBlank { null }) }, fill = true, icon = KI.Check)
    KButton(AppText.commonVazgec(), onClick = onDismiss, kind = ButtonKind.Text, fill = true)
}

/**
 * Hatırlatma formu. Hazır şablon seçilebilir ya da metin elle yazılır. Metindeki {veli}, {cocuk}, {donem},
 * {tutar}, {sonOdeme} yer tutucularını sunucu her veli için doldurur.
 */
@Composable
private fun ReminderForm(
    templates: List<MessageTemplateDto>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSend: (title: String, body: String) -> Unit,
) {
    var title by remember { mutableStateOf(AppText.feesAidatHatirlatmasi()) }
    var body by remember { mutableStateOf(templates.firstOrNull()?.body ?: "") }
    if (templates.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            templates.forEach { template ->
                KChip(template.title, selected = body == template.body, onClick = { body = template.body; title = template.title }, icon = KI.Tmpl)
            }
        }
    }
    KField(title, { title = it }, label = AppText.commonBaslik())
    KField(body, { body = it }, label = AppText.feesMesaj(), lines = 4)
    Note(AppText.feesYerTutucularVeliCocukDonem())
    KButton(AppText.commonGonder(), onClick = { onSend(title.trim(), body.trim()) }, fill = true, icon = KI.Send, loading = busy, enabled = title.isNotBlank() && body.isNotBlank())
    KButton(AppText.commonVazgec(), onClick = onDismiss, kind = ButtonKind.Text, fill = true)
}
