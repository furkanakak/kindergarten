package app.kres.app.ui.calendar

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.CommunityRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.DayChip
import app.kres.app.ui.design.Illustration
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Loader
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.StateMessage
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.model.MenuDayDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus

/**
 * Yemek listesi: seçili ayın hafta içi günleri ve seçili gün. Ekran bugünle açılır; önceki / sonraki gün düğmeleri
 * ay sınırını da geçer. Yemek listesi izni olan personel günün kartına dokunup menüyü düzenleyebilir.
 */
class MenuViewModel(
    private val community: CommunityRepository,
    today: LocalDate,
) : ViewModel() {
    data class UiState(
        val month: LocalDate, // ayın ilk günü
        val selected: LocalDate,
        val days: LoadState<List<MenuDayDto>> = LoadState.Loading,
        val saving: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(firstWeekdayFrom(today).let { UiState(month = it.firstOfMonth(), selected = it) })
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    /** Bir güne geçer; başka aydaysa o ayın listesi yüklenir. */
    fun select(date: LocalDate) {
        val month = date.firstOfMonth()
        val changed = month != _state.value.month
        _state.update { it.copy(month = month, selected = date) }
        if (changed) load()
    }

    /** Önceki (-1) ya da sonraki (+1) hafta içi güne geçer. */
    fun step(delta: Int) {
        var d = _state.value.selected
        do {
            d = d.plus(DatePeriod(days = delta))
        } while (d.isWeekend())
        select(d)
    }

    /** Ay değiştirici: yeni ayın ilk hafta içi gününe geçer. */
    fun changeMonth(delta: Int) {
        select(firstWeekdayFrom(_state.value.month.plus(DatePeriod(months = delta))))
    }

    fun load() {
        val month = _state.value.month
        _state.update { it.copy(days = LoadState.Loading) }
        viewModelScope.launch {
            val key = "${month.year}-${month.monthNumber.toString().padStart(2, '0')}"
            val result = loadState { community.menus(key) }
            // Bu arada ay değiştiyse eski ayın sonucu yazılmaz.
            if (_state.value.month == month) _state.update { it.copy(days = result) }
        }
    }

    fun save(day: MenuDayDto, onDone: () -> Unit) {
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            attempt { community.saveMenus(listOf(day)) }
                .onSuccess { saved ->
                    val merged = (_state.value.days.valueOrNull.orEmpty().filter { d -> saved.none { it.date == d.date } } + saved)
                        .sortedBy { it.date }
                    _state.update { it.copy(days = LoadState.Ready(merged), saving = false, message = AppText.calendarMenuKaydedildi()) }
                    onDone()
                }
                .onFailure { e -> _state.update { it.copy(saving = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    /** Ayın hafta içi günleri. */
    fun weekdays(month: LocalDate): List<LocalDate> = generateSequence(month) { it.plus(DatePeriod(days = 1)) }
        .takeWhile { it.month == month.month }
        .filter { !it.isWeekend() }
        .toList()

    private companion object {
        fun LocalDate.isWeekend() = dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY
        fun LocalDate.firstOfMonth() = LocalDate(year, month, 1)

        /** Hafta sonuysa sonraki pazartesi; kreşler hafta sonu kapalı. */
        fun firstWeekdayFrom(date: LocalDate): LocalDate {
            var d = date
            while (d.isWeekend()) d = d.plus(DatePeriod(days = 1))
            return d
        }
    }
}

/**
 * "Yemek listesi" ekranı (Menü'den ve ana sayfanın menü kartından açılır). Üstte ay değiştirici ve ayın gün çipleri
 * (dokununca o güne geçer), altında seçili günün tek kartı: önceki / sonraki gün düğmeleri ve yana kaydırma ile
 * günler arasında gezilir.
 */
@Composable
fun MealListScreen(container: AppContainer, access: Access, onBack: () -> Unit) {
    val vm = viewModel { MenuViewModel(container.communityRepository, access.today()) }
    val state by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<MenuDayDto?>(null) }
    val today = access.today()
    val weekdays = remember(state.month) { vm.weekdays(state.month) }
    val t = LocalSekerBulut.current

    Page(
        title = AppText.calendarYemekListesi(),
        subtitle = Format.month(state.month.year, state.month.monthNumber),
        headerColor = moduleColor(KI.Meal),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
                    .padding(start = KresDims.screen, end = KresDims.screen, top = KresDims.screen, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Ay değiştirici.
                Card(padding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KButton(null, { vm.changeMonth(-1) }, kind = ButtonKind.Text, icon = KI.Back, small = true, contentDescription = AppText.calendarOncekiAy())
                        Text(
                            Format.month(state.month.year, state.month.monthNumber),
                            style = MaterialTheme.typography.titleMedium,
                            color = t.ink,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                        KButton(null, { vm.changeMonth(1) }, kind = ButtonKind.Text, icon = KI.Chev, small = true, contentDescription = AppText.calendarSonrakiAy())
                    }
                }
                DayStrip(weekdays, state.selected, onSelect = vm::select)
                DayNav(state.selected, today, onStep = vm::step)
                when (val days = state.days) {
                    LoadState.Loading -> Loader(AppText.feedYukleniyor())
                    is LoadState.Failed -> StateMessage(Illustration.Error, AppText.designBirSorunOldu(), days.message) {
                        KButton(AppText.commonTekrarDene(), vm::load)
                    }
                    is LoadState.Ready -> {
                        val byDate = days.value.associateBy { it.date }
                        key(state.month) {
                            val pager = rememberPagerState(initialPage = weekdays.indexOf(state.selected).coerceAtLeast(0)) { weekdays.size }
                            // Çip ya da düğmeyle seçilen güne kay; elle kaydırılınca seçili gün güncellenir.
                            LaunchedEffect(state.selected) {
                                val index = weekdays.indexOf(state.selected)
                                if (index >= 0 && index != pager.currentPage) pager.animateScrollToPage(index)
                            }
                            LaunchedEffect(pager) {
                                snapshotFlow { pager.settledPage }.collect { page ->
                                    val current = vm.state.value
                                    weekdays.getOrNull(page)?.let { if (it != current.selected && it.month == current.month.month) vm.select(it) }
                                }
                            }
                            HorizontalPager(pager, pageSpacing = 12.dp, verticalAlignment = Alignment.Top) { page ->
                                val date = weekdays[page]
                                val menu = byDate[date]
                                MenuDayCard(
                                    date = date,
                                    menu = menu,
                                    isToday = date == today,
                                    editable = access.canEditMenu,
                                    onClick = { editing = menu ?: MenuDayDto(date, "", "", "") },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    var lastEditing by remember { mutableStateOf<MenuDayDto?>(null) }
    editing?.let { lastEditing = it }
    KSheet(visible = editing != null, onDismiss = { editing = null }, title = (editing ?: lastEditing)?.let { Format.dayWithName(it.date) }) {
        val day = editing ?: lastEditing ?: return@KSheet
        MenuDayForm(day, busy = state.saving, onSave = { vm.save(it, onDone = { editing = null }) })
    }
}

/** `.days`: ayın hafta içi günleri tek satırda yana kayar; seçili gün görünür alana getirilir. */
@Composable
private fun DayStrip(weekdays: List<LocalDate>, selected: LocalDate, onSelect: (LocalDate) -> Unit) {
    val names = AppText.calendarGunKisaltmalari().split(',')
    val listState = rememberLazyListState()
    LaunchedEffect(selected, weekdays) {
        val index = weekdays.indexOf(selected)
        if (index >= 0) listState.animateScrollToItem((index - 2).coerceAtLeast(0))
    }
    LazyRow(
        Modifier.fillMaxWidth(),
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 6.dp, horizontal = 2.dp),
    ) {
        itemsIndexed(weekdays, key = { _, it -> it.toString() }) { _, date ->
            DayChip(
                name = names.getOrNull(date.dayOfWeek.isoDayNumber - 1)?.trim().orEmpty(),
                number = "${date.dayOfMonth}",
                selected = date == selected,
                onClick = { onSelect(date) },
            )
        }
    }
}

/** "‹ Bugün · 14 Aralık 2026 ›": önceki / sonraki hafta içi gün. */
@Composable
private fun DayNav(date: LocalDate, today: LocalDate, onStep: (Int) -> Unit) {
    val t = LocalSekerBulut.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        KButton(null, { onStep(-1) }, kind = ButtonKind.Neutral, icon = KI.Larr, small = true, contentDescription = AppText.commonOncekiGun())
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (date == today) AppText.commonBugun() else Format.dayName(date.dayOfWeek),
                style = KresType.link,
                color = LocalBrand.current.ink,
            )
            Text(Format.date(date), style = MaterialTheme.typography.titleSmall, color = t.ink)
        }
        KButton(null, { onStep(1) }, kind = ButtonKind.Neutral, icon = KI.Rarr, small = true, contentDescription = AppText.commonSonrakiGun())
    }
}

/**
 * Günün menü kartı (`.mealc`): tek kart, içinde üç öğün kendi bölmesinde ([MealSections]). Bugünse rozet ve marka
 * çerçevesi; düzenleyebilen personelde kalem ikonu.
 */
@Composable
private fun MenuDayCard(date: LocalDate, menu: MenuDayDto?, isToday: Boolean, editable: Boolean, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    Card(
        modifier = if (isToday) Modifier.border(2.5.dp, b.brand, RoundedCornerShape(KresDims.card)) else Modifier,
        onClick = if (editable) onClick else null,
        spacing = 12.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Format.dayWithName(date), style = MaterialTheme.typography.titleMedium, color = t.ink, modifier = Modifier.weight(1f))
            if (isToday) Badge(AppText.commonBugun(), BadgeKind.Info)
            if (editable) KIcon(KI.Edit, size = 20.dp, tint = t.muted)
        }
        if (menu == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KIcon(KI.Meal, size = 28.dp)
                Note(AppText.todayBuGunIcinMenuGirilmemis())
            }
        } else {
            MealSections(menu)
        }
    }
}

/** Günün menüsünü düzenleme formu (`mealplan`): üç öğün ve kaydet. */
@Composable
private fun MenuDayForm(day: MenuDayDto, busy: Boolean, onSave: (MenuDayDto) -> Unit) {
    var breakfast by remember(day.date) { mutableStateOf(day.breakfast) }
    var lunch by remember(day.date) { mutableStateOf(day.lunch) }
    var snack by remember(day.date) { mutableStateOf(day.snack) }
    KField(breakfast, { breakfast = it }, label = AppText.commonKahvalti2())
    KField(lunch, { lunch = it }, label = AppText.commonOgleYemegi())
    KField(snack, { snack = it }, label = AppText.commonIkindi2())
    KButton(
        AppText.commonKaydet(),
        onClick = { onSave(MenuDayDto(day.date, breakfast.trim(), lunch.trim(), snack.trim())) },
        icon = KI.Check,
        fill = true,
        loading = busy,
        enabled = listOf(breakfast, lunch, snack).all { it.isNotBlank() },
    )
}
