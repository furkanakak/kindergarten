package app.kres.app.ui.calendar

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import app.kres.app.ui.common.ContentPadding
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.shared.model.MenuDayDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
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
internal fun MenuPart(container: AppContainer, access: Access, showMessage: (String) -> Unit) {
    val vm = viewModel { MenuViewModel(container.communityRepository, access.today()) }
    val state by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<MenuDayDto?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.changeMonth(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = AppText.calendarOncekiAy()) }
            Text(
                Format.month(state.month.year, state.month.monthNumber),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { vm.changeMonth(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = AppText.calendarSonrakiAy()) }
        }
        LoadStateView(state.days, onRetry = vm::load) { days ->
            val byDate = days.associateBy { it.date }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = ContentPadding) {
                items(vm.weekdays(state.month), key = { it.toString() }) { date ->
                    val menu = byDate[date]
                    Column(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = access.canEditMenu) { editing = menu ?: MenuDayDto(date, "", "", "") }
                            .padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(Format.dayWithName(date), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        if (menu == null) {
                            Text(AppText.calendarGirilmedi(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Text(AppText.commonKahvalti(menu.breakfast), style = MaterialTheme.typography.bodyMedium)
                            Text(AppText.commonOgle(menu.lunch), style = MaterialTheme.typography.bodyMedium)
                            Text(AppText.commonIkindi(menu.snack), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    editing?.let { day ->
        MenuDayDialog(day, busy = state.saving, onDismiss = { editing = null }, onSave = { vm.save(it, onDone = { editing = null }) })
    }
}

@Composable
private fun MenuDayDialog(day: MenuDayDto, busy: Boolean, onDismiss: () -> Unit, onSave: (MenuDayDto) -> Unit) {
    var breakfast by remember { mutableStateOf(day.breakfast) }
    var lunch by remember { mutableStateOf(day.lunch) }
    var snack by remember { mutableStateOf(day.snack) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Format.dayWithName(day.date)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(breakfast, { breakfast = it }, label = { Text(AppText.commonKahvalti2()) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(lunch, { lunch = it }, label = { Text(AppText.commonOgleYemegi()) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(snack, { snack = it }, label = { Text(AppText.commonIkindi2()) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(MenuDayDto(day.date, breakfast.trim(), lunch.trim(), snack.trim())) },
                enabled = !busy && listOf(breakfast, lunch, snack).all { it.isNotBlank() },
            ) { Text(AppText.commonKaydet()) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(AppText.commonVazgec()) } },
    )
}
