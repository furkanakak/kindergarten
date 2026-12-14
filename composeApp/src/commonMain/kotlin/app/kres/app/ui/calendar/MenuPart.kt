package app.kres.app.ui.calendar

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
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
 * Aylık yemek listesi. Hafta içi günlerin hepsi listelenir; menüsü girilmemiş gün boş görünür.
 * Yemek listesi izni olan personel bir güne dokunup o günün menüsünü düzenleyebilir.
 */
class MenuViewModel(
    private val community: CommunityRepository,
    today: LocalDate,
) : ViewModel() {
    data class UiState(
        val month: LocalDate, // ayın ilk günü
        val days: LoadState<List<MenuDayDto>> = LoadState.Loading,
        val saving: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState(month = LocalDate(today.year, today.month, 1)))
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun changeMonth(delta: Int) {
        _state.update { it.copy(month = it.month.plus(DatePeriod(months = delta))) }
        load()
    }

    fun load() {
        val month = _state.value.month
        _state.update { it.copy(days = LoadState.Loading) }
        viewModelScope.launch {
            val key = "${month.year}-${month.monthNumber.toString().padStart(2, '0')}"
            val result = loadState { community.menus(key) }
            _state.update { it.copy(days = result) }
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
        .filter { it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY }
        .toList()
}

@Composable
internal fun MenuPart(container: AppContainer, access: Access, padding: PaddingValues, chrome: CalendarChrome, showMessage: (String) -> Unit) {
    val vm = viewModel { MenuViewModel(container.communityRepository, access.today()) }
    val state by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<MenuDayDto?>(null) }
    val today = access.today()
    val weekdays = remember(state.month) { vm.weekdays(state.month) }
    var selectedDay by remember(state.month) { mutableStateOf(if (today in weekdays) today else weekdays.firstOrNull()) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val t = LocalSekerBulut.current

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }
    SideEffect { chrome.subtitle = Format.month(state.month.year, state.month.monthNumber) }

    LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        contentPadding = calendarListPadding(padding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Ay değiştirici.
        item {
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
        }
        // `.days`: ayın hafta içi günleri; dokununca o günün kartına kayar.
        item {
            val names = AppText.calendarGunKisaltmalari().split(',')
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                weekdays.forEachIndexed { index, date ->
                    DayChip(
                        name = names.getOrNull(date.dayOfWeek.isoDayNumber - 1)?.trim().orEmpty(),
                        number = "${date.dayOfMonth}",
                        selected = date == selectedDay,
                        onClick = {
                            selectedDay = date
                            scope.launch { listState.animateScrollToItem(index + 2) }
                        },
                    )
                }
            }
        }
        when (val days = state.days) {
            LoadState.Loading -> item { Loader(AppText.feedYukleniyor()) }
            is LoadState.Failed -> item {
                StateMessage(Illustration.Error, AppText.designBirSorunOldu(), days.message) {
                    KButton(AppText.commonTekrarDene(), vm::load)
                }
            }
            is LoadState.Ready -> {
                val byDate = days.value.associateBy { it.date }
                items(weekdays, key = { it.toString() }) { date ->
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

    var lastEditing by remember { mutableStateOf<MenuDayDto?>(null) }
    editing?.let { lastEditing = it }
    KSheet(visible = editing != null, onDismiss = { editing = null }, title = (editing ?: lastEditing)?.let { Format.dayWithName(it.date) }) {
        val day = editing ?: lastEditing ?: return@KSheet
        MenuDayForm(day, busy = state.saving, onSave = { vm.save(it, onDone = { editing = null }) })
    }
}

/** Günün menü kartı (`.mealc`): gün başlığı, bugünse rozet ve marka çerçevesi; öğün satırları (`.ml`). */
@Composable
private fun MenuDayCard(date: LocalDate, menu: MenuDayDto?, isToday: Boolean, editable: Boolean, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    Card(
        modifier = if (isToday) Modifier.border(2.5.dp, b.brand, RoundedCornerShape(KresDims.card)) else Modifier,
        onClick = if (editable) onClick else null,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Format.dayWithName(date), style = MaterialTheme.typography.titleMedium, color = t.ink, modifier = Modifier.weight(1f))
            if (isToday) Badge(AppText.commonBugun(), BadgeKind.Info)
            if (editable) KIcon(KI.Edit, size = 20.dp, tint = t.muted)
        }
        if (menu == null) {
            Note(AppText.calendarGirilmedi())
        } else {
            Column {
                MealLine(AppText.commonKahvalti2(), menu.breakfast)
                MealLine(AppText.commonOgle2(), menu.lunch)
                MealLine(AppText.commonIkindi2(), menu.snack)
            }
        }
    }
}

/** Öğün satırı (`.ml`): üstte ince çizgi, solda 70'lik soluk öğün adı, sağda yemekler. */
@Composable
private fun MealLine(label: String, value: String) {
    val t = LocalSekerBulut.current
    Column {
        Box(Modifier.fillMaxWidth().height(1.5.dp).background(t.line))
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.ExtraBold), color = t.muted, modifier = Modifier.width(70.dp))
            Text(value, style = MaterialTheme.typography.bodyMedium, color = t.ink, modifier = Modifier.weight(1f))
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
