package app.kres.app.ui.calendar

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.CommunityRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.ClaimAddAction
import app.kres.app.ui.common.AudiencePicker
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.defaultAudience
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KDateField
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KTimeField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.KSwitch
import app.kres.app.ui.design.KeyValues
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Stat
import app.kres.app.ui.design.cardShadow
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.design.pressScale
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix
import app.kres.shared.model.ConsentDecision
import app.kres.shared.model.ConsentDto
import app.kres.shared.model.CreateEventRequest
import app.kres.shared.model.EventCoverPreset
import app.kres.shared.model.EventDto
import coil3.compose.AsyncImage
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
import kotlinx.datetime.isoDayNumber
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
internal fun EventsPart(
    container: AppContainer,
    access: Access,
    padding: PaddingValues,
    chrome: CalendarChrome,
    showMessage: (String) -> Unit,
    initialEventId: String? = null,
) {
    val vm = viewModel { EventsViewModel(container.communityRepository, access.today()) }
    val state by vm.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var openId by remember { mutableStateOf<String?>(null) }
    val today = access.today()
    // Yüklenen aralık: bir hafta öncesinden üç ay sonrasına; ay değiştirici bu aralıkta kalır.
    val firstMonth = today.minus(DatePeriod(days = 7)).firstOfMonth()
    val lastMonth = today.plus(DatePeriod(months = 3)).firstOfMonth()
    var month by remember { mutableStateOf(today.firstOfMonth()) }
    // Takvimde dokunulan gün ve seçili etkinlik: ikisi birlikte vurgulanır; ayrıntı "Etkinliği aç" ile açılır.
    var highlighted by remember { mutableStateOf<LocalDate?>(null) }
    var selectedId by remember { mutableStateOf(initialEventId) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }
    SideEffect { chrome.subtitle = Format.month(month.year, month.monthNumber) }
    DisposableEffect(access.canCreateEvent) {
        chrome.action = if (access.canCreateEvent) BarSpec(KI.Plus, AppText.calendarYeniEtkinlik()) { creating = true } else null
        onDispose { chrome.action = null }
    }
    // Başlıktaki "+" bu ekranın kendi ekleme düğmesi: alt menünün hızlı işlem düğmesi gizlenir.
    ClaimAddAction(access.canCreateEvent)

    LoadStateView(state.events, onRetry = vm::load, modifier = Modifier.padding(top = padding.calculateTopPadding())) { events ->
        val zone = access.timeZone
        val eventDays = events.map { it.startsAt.toLocalDateTime(zone).date }.toSet()
        // Ana sayfadaki etkinlik kartından gelindiyse: o etkinlik ve günü seçili, ayı ve satırı görünür.
        LaunchedEffect(initialEventId, events.isNotEmpty()) {
            val index = events.indexOfFirst { it.id == initialEventId }
            if (index >= 0) {
                val day = events[index].startsAt.toLocalDateTime(zone).date
                highlighted = day
                month = day.firstOfMonth().coerceIn(firstMonth, lastMonth)
                listState.scrollToItem(index + 1)
            }
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = calendarListPadding(padding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                MonthCard(
                    month = month,
                    today = today,
                    eventDays = eventDays,
                    highlighted = highlighted,
                    canPrev = month > firstMonth,
                    canNext = month < lastMonth,
                    onMonth = { month = month.plus(DatePeriod(months = it)) },
                    onDay = { day ->
                        highlighted = day
                        val index = events.indexOfFirst { it.startsAt.toLocalDateTime(zone).date == day }
                        selectedId = events.getOrNull(index)?.id
                        if (index >= 0) scope.launch { listState.animateScrollToItem(index + 1) }
                    },
                )
                Spacer(Modifier.size(8.dp))
            }
            if (events.isEmpty()) item { EmptyState(AppText.calendarYaklasanEtkinlikYok()) }
            itemsIndexed(events, key = { _, it -> it.id }) { _, event ->
                val day = event.startsAt.toLocalDateTime(zone).date
                val selected = event.id == selectedId
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EventRow(
                        event, access, highlighted = selected || (selectedId == null && day == highlighted),
                        onClick = {
                            highlighted = day
                            selectedId = event.id
                            if (day.firstOfMonth() in firstMonth..lastMonth) month = day.firstOfMonth()
                        },
                    )
                    if (selected) KButton(AppText.akisEtkinligiAc(), { openId = event.id }, icon = KI.Chev, fill = true)
                }
            }
            if (access.canCreateEvent) {
                item {
                    Spacer(Modifier.size(8.dp))
                    KButton(AppText.calendarYeniEtkinlik(), { creating = true }, icon = KI.Plus, fill = true)
                }
            }
        }
    }

    // Etkinlik ayrıntısı (`evd`): kapak, açıklama, bilgiler, izin formu.
    val opened = state.events.valueOrNull?.firstOrNull { it.id == openId }
    var lastOpened by remember { mutableStateOf<EventDto?>(null) }
    if (opened != null) lastOpened = opened
    KSheet(visible = opened != null, onDismiss = { openId = null }, title = (opened ?: lastOpened)?.title) {
        val event = opened ?: lastOpened ?: return@KSheet
        EventDetail(event, access, busy = state.busy, onDecide = { consent, decision -> vm.decide(event, consent, decision) })
    }

    KSheet(visible = creating, onDismiss = { creating = false }, title = AppText.calendarYeniEtkinlik()) {
        EventForm(
            access = access,
            busy = state.busy,
            onCreate = { vm.create(it, onDone = { creating = false }) },
        )
    }
}

private fun LocalDate.firstOfMonth() = LocalDate(year, month, 1)

/** Ay takvimi kartı (`.card` + `.cal`): ay değiştirici, 7 sütunlu gün ızgarası; bugün marka renginde, etkinlikli günlerde nokta. */
@Composable
private fun MonthCard(
    month: LocalDate,
    today: LocalDate,
    eventDays: Set<LocalDate>,
    highlighted: LocalDate?,
    canPrev: Boolean,
    canNext: Boolean,
    onMonth: (Int) -> Unit,
    onDay: (LocalDate) -> Unit,
) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KButton(null, { onMonth(-1) }, kind = ButtonKind.Text, icon = KI.Back, small = true, enabled = canPrev, contentDescription = AppText.calendarOncekiAy())
            Text(
                Format.month(month.year, month.monthNumber),
                style = MaterialTheme.typography.titleMedium,
                color = t.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            KButton(null, { onMonth(1) }, kind = ButtonKind.Text, icon = KI.Chev, small = true, enabled = canNext, contentDescription = AppText.calendarSonrakiAy())
        }
        val names = AppText.calendarGunKisaltmalari().split(',')
        val lead = month.dayOfWeek.isoDayNumber - 1
        val days = generateSequence(month) { it.plus(DatePeriod(days = 1)) }.takeWhile { it.month == month.month }.toList()
        val cells: List<LocalDate?> = List(lead) { null } + days
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                names.forEach { n ->
                    Text(
                        n.trim(),
                        style = MaterialTheme.typography.labelSmall,
                        color = t.muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                    )
                }
            }
            cells.chunked(7).forEach { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (0 until 7).forEach { col ->
                        val day = week.getOrNull(col)
                        Box(Modifier.weight(1f).heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
                            if (day != null) {
                                val on = day == today
                                val ev = day in eventDays
                                val picked = day == highlighted && !on
                                val cell = RoundedCornerShape(12.dp)
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 40.dp)
                                        .clip(cell)
                                        .background(if (on) b.brand else if (picked) b.soft else Color.Transparent)
                                        .then(if (picked) Modifier.border(2.dp, b.brand, cell) else Modifier)
                                        .then(if (ev) Modifier.pressScale(0.94f, { onDay(day) }) else Modifier),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "${day.dayOfMonth}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = if (on) b.onBrand else t.ink,
                                    )
                                    if (ev) {
                                        Box(
                                            Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(6.dp)
                                                .background(if (on) b.onBrand else t.c3, CircleShape),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Etkinlik satırı (`.evr`): solda 96'lık kapak, ad, tarih-saat, yer; izin formu varsa durum rozeti.
 * Takvimde günü seçilen etkinlik [highlighted]: marka çerçevesi ve açık marka zemini.
 */
@Composable
private fun EventRow(event: EventDto, access: Access, highlighted: Boolean, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val zone = access.timeZone
    val start = event.startsAt.toLocalDateTime(zone)
    val shape = RoundedCornerShape(KresDims.card)
    Row(
        Modifier
            .fillMaxWidth()
            .cardShadow(shape, t.shadow)
            .clip(shape)
            .background(if (highlighted) b.soft else t.surface)
            .then(if (highlighted) Modifier.border(2.5.dp, b.brand, shape) else Modifier)
            .pressScale(0.98f, onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        EventCover(event, Modifier.width(96.dp).aspectRatio(16f / 11f).clip(RoundedCornerShape(16.dp)), iconSize = 34)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(event.title, style = MaterialTheme.typography.titleSmall, color = t.ink)
            Text(
                "${Format.dayWithName(start.date)} ${Format.time(event.startsAt, zone)}",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = t.ink,
            )
            Text(
                listOfNotNull(event.location, event.groupName ?: AppText.commonTumKurum()).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = t.muted,
            )
            if (event.requiresConsent) {
                Box(Modifier.padding(top = 4.dp)) { ConsentBadge(event, access) }
            }
        }
        KIcon(KI.Chev, size = 18.dp, tint = t.muted)
    }
}

/** Listede izin formunun durumu: velide kendi kararı, personelde bekleyen sayısı. */
@Composable
private fun ConsentBadge(event: EventDto, access: Access) {
    if (access.isGuardian) {
        val decisions = event.myConsents.map { it.decision }
        when {
            decisions.isEmpty() -> Unit
            decisions.any { it == null } -> Badge(AppText.commonBekliyor(), BadgeKind.Warn)
            decisions.all { it == ConsentDecision.APPROVED } -> Badge(AppText.calendarIzinVerildi(), BadgeKind.Ok)
            else -> Badge(AppText.calendarIzinVerilmedi(), BadgeKind.Bad)
        }
    } else {
        Badge(
            AppText.calendarIzinFormuOnayRetBekleyen(event.approvedCount, event.declinedCount, event.pendingCount),
            if (event.pendingCount > 0) BadgeKind.Warn else BadgeKind.Ok,
        )
    }
}

/** Kapak: yüklenen görsel; yoksa hazır setin ikonu modül renginde açık zeminde. */
@Composable
private fun EventCover(event: EventDto, modifier: Modifier, iconSize: Int) {
    val t = LocalSekerBulut.current
    val icon = event.coverPreset.icon()
    val color = moduleColor(icon)
    Box(modifier.background(mix(color, 0.22f, t.surface)), contentAlignment = Alignment.Center) {
        if (event.coverUrl != null) {
            AsyncImage(model = event.coverUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            KIcon(icon, size = iconSize.dp)
        }
    }
}

private fun EventCoverPreset?.icon(): KI = when (this) {
    EventCoverPreset.CELEBRATION -> KI.Star
    EventCoverPreset.BIRTHDAY -> KI.Heart
    EventCoverPreset.TRIP -> KI.Bus
    EventCoverPreset.NATURE -> KI.Gal
    EventCoverPreset.SPORTS -> KI.Child
    EventCoverPreset.ART -> KI.Tmpl
    EventCoverPreset.MUSIC -> KI.Video
    EventCoverPreset.THEATER -> KI.Event
    EventCoverPreset.SCIENCE -> KI.Health
    EventCoverPreset.MEETING -> KI.Users
    EventCoverPreset.HOLIDAY -> KI.Cal
    null -> KI.Event
}

/** Etkinlik ayrıntısı (`evd`): kapak kartı, açıklama ve bilgiler; altta izin formu. */
@Composable
private fun EventDetail(event: EventDto, access: Access, busy: Boolean, onDecide: (ConsentDto, ConsentDecision) -> Unit) {
    val t = LocalSekerBulut.current
    val zone = access.timeZone
    val start = event.startsAt.toLocalDateTime(zone)
    EventCover(event, Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(RoundedCornerShape(KresDims.tile)), iconSize = 64)
    Text(event.description, style = MaterialTheme.typography.bodyLarge, color = t.ink)
    KeyValues(
        listOfNotNull(
            AppText.calendarTarih() to Format.dayWithName(start.date),
            AppText.calendarSaat() to Format.time(event.startsAt, zone) + (event.endsAt?.let { " – ${Format.time(it, zone)}" } ?: ""),
            event.location?.let { AppText.calendarYer() to it },
            AppText.commonKime() to (event.groupName ?: AppText.commonTumKurum()),
        ),
    )
    if (event.requiresConsent) {
        if (access.isGuardian) {
            event.myConsents.forEach { consent -> GuardianConsentRow(consent, busy, enabled = access.canGiveEventConsent, onDecide) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("${event.approvedCount}", AppText.calendarIzinVerildi(), Modifier.weight(1f), color = t.c1)
                Stat("${event.declinedCount}", AppText.calendarIzinVerilmedi(), Modifier.weight(1f), color = t.c5)
                Stat("${event.pendingCount}", AppText.commonBekliyor(), Modifier.weight(1f), color = t.c2)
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
    val t = LocalSekerBulut.current
    Card(flat = true, tint = moduleColor(KI.Okay)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KIcon(KI.Okay, size = 28.dp)
            Text(AppText.calendarIcinIzin(consent.participantName), style = MaterialTheme.typography.titleSmall, color = t.ink, modifier = Modifier.weight(1f))
            when (consent.decision) {
                ConsentDecision.APPROVED -> Badge(AppText.calendarIzinVerildi(), BadgeKind.Ok)
                ConsentDecision.DECLINED -> Badge(AppText.calendarIzinVerilmedi(), BadgeKind.Bad)
                null -> Badge(AppText.commonBekliyor(), BadgeKind.Warn)
            }
        }
        if (enabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (consent.decision != ConsentDecision.APPROVED) {
                    KButton(AppText.calendarIzinVeriyorum(), { onDecide(consent, ConsentDecision.APPROVED) }, Modifier.weight(1f), icon = KI.Check, small = true, fill = true, enabled = !busy)
                }
                if (consent.decision != ConsentDecision.DECLINED) {
                    KButton(AppText.calendarIzinVermiyorum(), { onDecide(consent, ConsentDecision.DECLINED) }, Modifier.weight(1f), kind = ButtonKind.Neutral, small = true, fill = true, enabled = !busy)
                }
            }
        }
    }
}

/** Yeni etkinlik formu (`eventnew`). Tarih ve saat seçicilerle girilir; saat kurumun saat dilimindedir. */
@Composable
private fun EventForm(access: Access, busy: Boolean, onCreate: (CreateEventRequest) -> Unit) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var date by remember { mutableStateOf<LocalDate?>(access.today()) }
    var start by remember { mutableStateOf<LocalTime?>(LocalTime(10, 0)) }
    var end by remember { mutableStateOf<LocalTime?>(null) }
    var location by remember { mutableStateOf("") }
    var groupId by remember { mutableStateOf(access.defaultAudience()) }
    var requiresConsent by remember { mutableStateOf(false) }

    val endValid = end == null || start == null || end!! > start!!
    val valid = title.isNotBlank() && description.isNotBlank() && date != null && start != null && endValid

    KField(title, { title = it }, label = AppText.commonBaslik())
    KDateField(date, { date = it }, label = AppText.calendarTarih(), min = access.today())
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        KTimeField(start, { start = it }, label = AppText.commonBaslangic(), modifier = Modifier.weight(1f))
        KTimeField(end, { end = it }, label = AppText.commonBitis(), optional = true, error = if (!endValid) AppText.designGecersizDeger() else null, modifier = Modifier.weight(1f))
    }
    KField(location, { location = it }, label = AppText.calendarYerIstegeBagli())
    KField(description, { description = it }, label = AppText.commonAciklama(), lines = 3)
    AudiencePicker(access, groupId, onChange = { groupId = it })
    KSwitch(AppText.calendarVelidenIzinFormuIste(), requiresConsent, { requiresConsent = it })
    KButton(
        AppText.calendarEkle(),
        onClick = {
            val day = date ?: return@KButton
            onCreate(
                CreateEventRequest(
                    title = title.trim(),
                    description = description.trim(),
                    startsAt = day.at(start ?: return@KButton, access.timeZone),
                    endsAt = end?.let { day.at(it, access.timeZone) },
                    location = location.trim().ifBlank { null },
                    groupId = groupId,
                    requiresConsent = requiresConsent,
                ),
            )
        },
        icon = KI.Check,
        fill = true,
        loading = busy,
        enabled = valid,
    )
}

/** "09:30" saatini kurumun saat diliminde o günün anına çevirir. */
private fun LocalDate.at(time: LocalTime, zone: TimeZone) =
    LocalDateTime(this, time).toInstant(zone)
