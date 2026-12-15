package app.kres.app.ui.calendar

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import app.kres.app.ui.design.motion.rememberReduceMotion
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.CommunityRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.AudiencePicker
import app.kres.app.ui.common.Avatar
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
import app.kres.app.ui.design.KTabs
import app.kres.app.ui.design.Illustration
import app.kres.app.ui.design.Loader
import app.kres.app.ui.design.StateMessage
import app.kres.app.ui.design.Note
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
        /** Personel: açık izin listesi (alt sayfa); null ise kapalı. */
        val consents: ConsentList? = null,
    )

    /** İzin listesi: hangi etkinlik, açılıştaki sekme (0 verdi, 1 vermedi, 2 bekliyor) ve sunucudan gelen liste. */
    data class ConsentList(val eventId: String, val tab: Int, val result: LoadState<List<ConsentDto>> = LoadState.Loading)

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

    /** Personel: etkinliğin izin listesini [tab] sekmesiyle açar. */
    fun openConsents(event: EventDto, tab: Int) {
        _state.update { it.copy(consents = ConsentList(event.id, tab)) }
        loadConsents()
    }

    fun loadConsents() {
        val current = _state.value.consents ?: return
        _state.update { it.copy(consents = current.copy(result = LoadState.Loading)) }
        viewModelScope.launch {
            val result = loadState { community.eventConsents(current.eventId) }
            _state.update { s ->
                val open = s.consents
                if (open?.eventId != current.eventId) return@update s
                // Ayrıntıdaki sayılar da listeyle aynı ana tazelenir.
                val list = result.valueOrNull
                val events = if (list == null) s.events else s.events.valueOrNull?.let { all ->
                    LoadState.Ready(all.map { e -> if (e.id == current.eventId) e.withCounts(list) else e })
                } ?: s.events
                s.copy(consents = open.copy(result = result), events = events)
            }
        }
    }

    fun closeConsents() = _state.update { it.copy(consents = null) }
}

private fun EventDto.withCounts(list: List<ConsentDto>) = copy(
    approvedCount = list.count { it.decision == ConsentDecision.APPROVED },
    declinedCount = list.count { it.decision == ConsentDecision.DECLINED },
    pendingCount = list.count { it.decision == null },
)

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
    // Seçili gün: o günün bütün etkinlikleri takvimin altında saat sırasıyla listelenir. Açılışta bugün.
    var selected by remember { mutableStateOf(today) }
    val reduceMotion = rememberReduceMotion()

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }
    SideEffect { chrome.subtitle = Format.month(month.year, month.monthNumber) }
    // Etkinlik oluşturmak sağ alttaki yuvarlak düğmeyle (yalnız oluşturma izni olanlarda).
    DisposableEffect(access.canCreateEvent) {
        chrome.fab = if (access.canCreateEvent) FabSpec(AppText.calendarYeniEtkinlik()) { creating = true } else null
        onDispose { chrome.fab = null }
    }

    LoadStateView(state.events, onRetry = vm::load, modifier = Modifier.padding(top = padding.calculateTopPadding())) { events ->
        val zone = access.timeZone
        val byDay = events.groupBy { it.startsAt.toLocalDateTime(zone).date }.mapValues { (_, list) -> list.sortedBy { it.startsAt } }
        // Ana sayfadaki etkinlik kartından gelindiyse: o günü seçili, ayı görünür ve ayrıntısı açık.
        LaunchedEffect(initialEventId, events.isNotEmpty()) {
            val event = events.firstOrNull { it.id == initialEventId } ?: return@LaunchedEffect
            val day = event.startsAt.toLocalDateTime(zone).date
            selected = day
            month = day.firstOfMonth().coerceIn(firstMonth, lastMonth)
            openId = event.id
        }
        val dayEvents = byDay[selected].orEmpty()
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = calendarListPadding(padding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "month") {
                MonthCard(
                    month = month,
                    today = today,
                    counts = byDay.mapValues { it.value.size },
                    selected = selected,
                    reduceMotion = reduceMotion,
                    canPrev = month > firstMonth,
                    canNext = month < lastMonth,
                    onMonth = { step ->
                        val m = month.plus(DatePeriod(months = step))
                        month = m
                        // Ay değişince: o ayda bugün varsa bugün, yoksa ayın ilk etkinlikli günü, o da yoksa ayın 1'i.
                        selected = when {
                            today.firstOfMonth() == m -> today
                            else -> byDay.keys.filter { it.firstOfMonth() == m }.minOrNull() ?: m
                        }
                    },
                    onDay = { selected = it },
                )
            }
            item(key = "day-header") {
                val title = Format.dayWithName(selected)
                Text(
                    when (dayEvents.size) {
                        0 -> title
                        1 -> AppText.calendarGunTekEtkinlik(title)
                        else -> AppText.calendarGunEtkinlikSayisi(title, dayEvents.size)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = LocalSekerBulut.current.ink,
                    modifier = Modifier.padding(top = 8.dp, start = 4.dp).semantics { heading() }.testTag("day-header"),
                )
            }
            if (dayEvents.isEmpty()) {
                item(key = "day-empty") { EmptyState(AppText.calendarBuGunEtkinlikYok()) }
            }
            items(dayEvents, key = { it.id }) { event ->
                EventRow(
                    event, access,
                    onClick = { openId = event.id },
                    modifier = if (reduceMotion) Modifier else Modifier.animateItem(),
                )
            }
        }
    }

    // Etkinlik ayrıntısı (`evd`): kapak, açıklama, bilgiler, izin formu.
    val opened = state.events.valueOrNull?.firstOrNull { it.id == openId }
    var lastOpened by remember { mutableStateOf<EventDto?>(null) }
    if (opened != null) lastOpened = opened
    KSheet(visible = opened != null, onDismiss = { openId = null }, title = (opened ?: lastOpened)?.title) {
        val event = opened ?: lastOpened ?: return@KSheet
        EventDetail(
            event, access, busy = state.busy,
            onDecide = { consent, decision -> vm.decide(event, consent, decision) },
            onOpenConsents = { tab -> vm.openConsents(event, tab) },
        )
    }

    // İzin listesi (personel): ayrıntının üstünde ikinci alt sayfa.
    val consents = state.consents
    var lastConsents by remember { mutableStateOf<EventsViewModel.ConsentList?>(null) }
    if (consents != null) lastConsents = consents
    KSheet(visible = consents != null, onDismiss = vm::closeConsents, title = AppText.calendarIzinListesi()) {
        val view = consents ?: lastConsents ?: return@KSheet
        val event = state.events.valueOrNull?.firstOrNull { it.id == view.eventId } ?: return@KSheet
        EventConsentList(event, view, access, onRetry = vm::loadConsents)
    }

    KSheet(visible = creating, onDismiss = { creating = false }, title = AppText.calendarYeniEtkinlik()) {
        EventForm(
            access = access,
            initialDate = selected.takeIf { it >= today } ?: today,
            busy = state.busy,
            onCreate = { vm.create(it, onDone = { creating = false }) },
        )
    }
}

private fun LocalDate.firstOfMonth() = LocalDate(year, month, 1)

/** Bir günde en çok bu kadar nokta çizilir; fazlası "+N" ile yazılır. */
private const val MAX_DOTS = 3

/**
 * Ay takvimi kartı (`.card` + `.cal`): ay değiştirici, 7 sütunlu gün ızgarası. Bugün marka renginde dolu; seçili gün
 * marka çerçeveli. Her etkinlik bir nokta (en çok [MAX_DOTS]); daha fazlasında noktaların yanında "+N".
 * Her güne dokunulabilir; ekran okuyucu günü, etkinlik sayısını ve bugün olduğunu okur.
 */
@Composable
private fun MonthCard(
    month: LocalDate,
    today: LocalDate,
    counts: Map<LocalDate, Int>,
    selected: LocalDate,
    reduceMotion: Boolean,
    canPrev: Boolean,
    canNext: Boolean,
    onMonth: (Int) -> Unit,
    onDay: (LocalDate) -> Unit,
) {
    val t = LocalSekerBulut.current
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
                // Haftanın günleri aynı yükseklikte: yazı büyütülünce satır uzar, hücreler kesilmez.
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (0 until 7).forEach { col ->
                        val day = week.getOrNull(col)
                        Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                            if (day != null) {
                                DayCell(day, today, counts[day] ?: 0, day == selected, reduceMotion, onDay)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(day: LocalDate, today: LocalDate, count: Int, picked: Boolean, reduceMotion: Boolean, onDay: (LocalDate) -> Unit) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val isToday = day == today
    val cell = RoundedCornerShape(12.dp)
    val spec = if (reduceMotion) snap<Color>() else tween(250)
    val bg by animateColorAsState(if (isToday) b.brand else if (picked) b.soft else Color.Transparent, spec)
    val ring by animateColorAsState(
        when {
            picked && isToday -> t.ink
            picked -> b.brand
            else -> Color.Transparent
        },
        spec,
    )
    val description = listOfNotNull(
        Format.dayWithName(day),
        when (count) {
            0 -> null
            1 -> AppText.calendarTekEtkinlik()
            else -> AppText.calendarEtkinlikSayisi(count)
        },
        if (isToday) AppText.commonBugun() else null,
    ).joinToString(", ")
    val dot = if (isToday) b.onBrand else t.c3
    Column(
        Modifier
            .fillMaxSize()
            .clip(cell)
            .background(bg)
            .border(2.dp, ring, cell)
            .pressScale(0.94f, { onDay(day) })
            .semantics {
                contentDescription = description
                selected = picked
            }
            .testTag("day-$day")
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        Text(
            "${day.dayOfMonth}",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.ExtraBold),
            color = if (isToday) b.onBrand else t.ink,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics { },
        )
        if (count > 0) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clearAndSetSemantics { },
            ) {
                repeat(minOf(count, MAX_DOTS)) {
                    Box(Modifier.size(5.dp).background(dot, CircleShape).testTag("dot-$day"))
                }
                if (count > MAX_DOTS) {
                    Text(
                        "+${count - MAX_DOTS}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 9.sp, fontWeight = FontWeight.ExtraBold),
                        color = dot,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 1.dp).testTag("more-$day"),
                    )
                }
            }
        }
    }
}

/**
 * Etkinlik satırı (`.evr`): solda 96'lık kapak, ad, saat, yer; izin formu varsa durum rozeti.
 * Tarih satırın üstündeki gün başlığındadır; dokununca ayrıntı açılır.
 */
@Composable
private fun EventRow(event: EventDto, access: Access, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    val zone = access.timeZone
    val shape = RoundedCornerShape(KresDims.card)
    Row(
        modifier
            .fillMaxWidth()
            .cardShadow(shape, t.shadow)
            .clip(shape)
            .background(t.surface)
            .pressScale(0.98f, onClick)
            .testTag("event-${event.id}")
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        EventCover(event, Modifier.width(96.dp).aspectRatio(16f / 11f).clip(RoundedCornerShape(16.dp)), iconSize = 34)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(event.title, style = MaterialTheme.typography.titleSmall, color = t.ink)
            Text(
                Format.time(event.startsAt, zone) + (event.endsAt?.let { " – ${Format.time(it, zone)}" } ?: ""),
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
private fun EventDetail(
    event: EventDto,
    access: Access,
    busy: Boolean,
    onDecide: (ConsentDto, ConsentDecision) -> Unit,
    onOpenConsents: (tab: Int) -> Unit,
) {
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
            // Sayılara dokununca o sekmeyle izin listesi açılır (liste yetkisi olan personelde).
            val canList = access.canSeeEventConsents
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    Triple(event.approvedCount, AppText.calendarIzinVerildi(), t.c1),
                    Triple(event.declinedCount, AppText.calendarIzinVerilmedi(), t.c5),
                    Triple(event.pendingCount, AppText.commonBekliyor(), t.c2),
                ).forEachIndexed { tab, (count, label, color) ->
                    Stat(
                        "$count", label,
                        Modifier.weight(1f).testTag(EventConsentTags.stat(tab)).then(
                            if (canList) Modifier.semantics { contentDescription = AppText.calendarIzinListesiniAc(label, count) } else Modifier,
                        ),
                        color = color,
                        onClick = if (canList) ({ onOpenConsents(tab) }) else null,
                    )
                }
            }
            if (canList) {
                KButton(
                    AppText.calendarIzinListesi(), { onOpenConsents(if (event.pendingCount > 0) 2 else 0) },
                    Modifier.testTag(EventConsentTags.OPEN), kind = ButtonKind.Secondary, icon = KI.Users, fill = true,
                )
            }
        }
    }
}

/** Arayüz testlerinin bulduğu işaretler. */
object EventConsentTags {
    /** Özet kutusu: 0 verdi, 1 vermedi, 2 bekliyor. */
    fun stat(tab: Int) = "event-consent-stat-$tab"
    const val OPEN = "event-consent-open"
    const val ROW = "event-consent-row"
    const val GROUP = "event-consent-group"
    const val SEARCH = "event-consent-search"
}

/**
 * Personelin izin listesi (alt sayfa): İzin verdi / Vermedi / Bekliyor sekmeleri, arama, çocuk satırları (ad, sınıf,
 * kimin ne zaman yanıtladığı). Kurum geneli etkinlikte satırlar sınıf başlıklarıyla gruplanır. Sunucu yalnızca
 * personelin kapsamındaki çocukları döndürür.
 */
@Composable
private fun EventConsentList(event: EventDto, view: EventsViewModel.ConsentList, access: Access, onRetry: () -> Unit) {
    val t = LocalSekerBulut.current
    var tab by remember(view.eventId, view.tab) { mutableStateOf(view.tab) }
    var query by remember(view.eventId) { mutableStateOf("") }
    Text(event.title, style = MaterialTheme.typography.titleSmall, color = t.muted)
    when (val result = view.result) {
        LoadState.Loading -> Loader(AppText.feedYukleniyor(), Modifier.fillMaxWidth())
        is LoadState.Failed -> StateMessage(Illustration.Error, AppText.designBirSorunOldu(), result.message) {
            KButton(AppText.commonTekrarDene(), onRetry, icon = null)
        }
        is LoadState.Ready -> {
            val all = result.value
            if (all.isEmpty()) {
                Note(AppText.calendarEtkinlikteCocukYok(), center = true)
                return
            }
            val approved = all.filter { it.decision == ConsentDecision.APPROVED }
            val declined = all.filter { it.decision == ConsentDecision.DECLINED }
            val pending = all.filter { it.decision == null }
            KTabs(
                listOf(
                    AppText.calendarIzinVerdiSekme(approved.size),
                    AppText.calendarVermediSekme(declined.size),
                    AppText.calendarBekliyorSekme(pending.size),
                ),
                selected = tab,
                onSelect = { tab = it },
            )
            KField(query, { query = it }, label = AppText.calendarCocukYaDaSinifAra(), icon = KI.Search, modifier = Modifier.testTag(EventConsentTags.SEARCH))
            val list = when (tab) {
                0 -> approved.sortedByDescending { it.decidedAt }
                1 -> declined.sortedByDescending { it.decidedAt }
                else -> pending
            }
            val needle = query.trim().lowercase()
            val shown = if (needle.isEmpty()) list else list.filter { c ->
                c.participantName.lowercase().contains(needle) || c.groupName.orEmpty().lowercase().contains(needle)
            }
            // Kurum geneli etkinlik: sınıf sınıf; tek sınıfın etkinliğinde başlık yok, sınıf satırda yazar.
            val grouped = event.groupId == null
            when {
                list.isEmpty() -> Note(
                    when (tab) {
                        0 -> AppText.calendarHenuzIzinVerenYok()
                        1 -> AppText.calendarIzinVermeyenYok()
                        else -> AppText.calendarBekleyenYok()
                    },
                    center = true,
                )
                shown.isEmpty() -> Note(AppText.calendarAramaylaEslesenCocukYok(), center = true)
                grouped -> shown.groupBy { it.groupName.orEmpty() }.toSortedMap().forEach { (group, rows) ->
                    Text(
                        "$group (${rows.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = t.muted,
                        modifier = Modifier.padding(top = 4.dp).semantics { heading() }.testTag(EventConsentTags.GROUP),
                    )
                    rows.forEach { ConsentRow(it, access, showGroup = false) }
                }
                else -> shown.forEach { ConsentRow(it, access, showGroup = true) }
            }
            Note(AppText.calendarIzinListesiKurali())
        }
    }
}

@Composable
private fun ConsentRow(consent: ConsentDto, access: Access, showGroup: Boolean) {
    val t = LocalSekerBulut.current
    Card(flat = true, spacing = 4.dp, modifier = Modifier.testTag(EventConsentTags.ROW).semantics(mergeDescendants = true) {}) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Avatar(consent.participantName, null, size = 40)
            Column(Modifier.weight(1f)) {
                Text(consent.participantName, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), color = t.ink)
                val answer = consent.decidedAt?.let { at ->
                    AppText.calendarYanitlayan(consent.decidedByName ?: "—", Format.dateTime(at, access.timeZone))
                } ?: AppText.calendarVelininYanitiBekleniyor()
                Text(
                    listOfNotNull(consent.groupName?.takeIf { showGroup }, answer).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = t.muted,
                )
            }
            when (consent.decision) {
                ConsentDecision.APPROVED -> KIcon(KI.Check, size = 20.dp, color = t.c1)
                ConsentDecision.DECLINED -> KIcon(KI.X, size = 20.dp, color = t.c5)
                null -> Unit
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
private fun EventForm(access: Access, initialDate: LocalDate, busy: Boolean, onCreate: (CreateEventRequest) -> Unit) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var date by remember { mutableStateOf<LocalDate?>(initialDate) }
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
