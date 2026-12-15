package app.kres.app.ui.classroom

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.ClassroomRepository
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.shortLabel
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.FieldLabel
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Tile
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.model.BulkDailyReportRequest
import app.kres.shared.model.DailyReportDto
import app.kres.shared.model.DailyReportFields
import app.kres.shared.model.MealAmount
import app.kres.shared.model.Mood
import app.kres.shared.model.ParticipantFieldsOverride
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/**
 * Günlük yemek ve uyku girişi. Kalabalık sınıfta tek tek giriş yorucu olduğu için iki adım var:
 *  1. "Herkese uygula": seçilen değerler o gün gelen tüm çocuklara yazılır.
 *  2. Farklı olan çocuk satırına dokunulup yalnızca onun değerleri düzeltilir.
 * Sunucu ikisini de aynı uç noktayla alır (defaults + overrides).
 */
class MealsViewModel(
    private val classroom: ClassroomRepository,
    private val groupId: String,
    private val date: LocalDate,
) : ViewModel() {
    data class UiState(
        val reports: LoadState<List<DailyReportDto>> = LoadState.Loading,
        val saving: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(reports = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { classroom.reports(groupId, date) }
            _state.update { it.copy(reports = result) }
        }
    }

    fun applyToAll(fields: DailyReportFields) =
        save(BulkDailyReportRequest(date = date, defaults = fields, onlyPresent = true), AppText.classroomBugunGelenHerkeseUygulandi())

    fun saveChild(participantId: String, fields: DailyReportFields) =
        save(BulkDailyReportRequest(date = date, overrides = listOf(ParticipantFieldsOverride(participantId, fields))), AppText.classroomKaydedildi())

    private fun save(request: BulkDailyReportRequest, successMessage: String) {
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            attempt { classroom.saveReports(groupId, request) }
                .onSuccess { saved -> _state.update { it.copy(reports = LoadState.Ready(saved), saving = false, message = successMessage) } }
                .onFailure { e -> _state.update { it.copy(saving = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
internal fun MealsSection(
    container: AppContainer,
    groupId: String,
    date: LocalDate,
    dayEditable: Boolean,
    key: String,
    padding: PaddingValues,
    showMessage: (String) -> Unit,
) {
    val vm = viewModel(key = "meals/$key") { MealsViewModel(container.classroomRepository, groupId, date) }
    val state by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<DailyReportDto?>(null) }
    // Alt sayfa kayarak kapanırken içeriği kaybolmasın diye son açılan çocuk tutulur.
    var sheetReport by remember { mutableStateOf<DailyReportDto?>(null) }
    var bulk by remember(key) { mutableStateOf(DailyReportFields()) }

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }

    LoadStateView(state.reports, onRetry = vm::load, modifier = belowHeader(padding)) { reports ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Geçmiş günde yemek değişmez (sunucu da reddeder); uyku, ruh hâli ve not düzeltilebilir.
            if (!dayEditable) item { PastDayNote() }
            // Hızlı kayıt kartı (artifact `log`): seçilen değerler bugün gelen herkese yazılır.
            item {
                // Alttaki boşlukla kartlar arası 18 olur (`.pad` gap).
                Card(Modifier.padding(bottom = 8.dp), spacing = 12.dp) {
                    Text(
                        AppText.classroomHerkeseUygula(),
                        style = MaterialTheme.typography.titleMedium,
                        color = LocalSekerBulut.current.ink,
                        modifier = Modifier.semantics { heading() },
                    )
                    Note(AppText.classroomYalnizcaBugunGeldiIsaretliCocuklara())
                    ReportFieldsEditor(bulk, onChange = { bulk = it }, showNote = false, mealsEditable = dayEditable)
                    KButton(
                        AppText.classroomHerkeseUygula(),
                        { vm.applyToAll(bulk) },
                        icon = KI.Check,
                        fill = true,
                        enabled = !state.saving && bulk != DailyReportFields(),
                    )
                }
            }
            items(reports, key = { it.participantId }) { report ->
                Tile(
                    title = report.participantName,
                    subtitle = report.fields.summary().ifBlank { AppText.classroomHenuzGirilmediDuzenlemekIcinDokunun() },
                    leading = { Avatar(report.participantName, null, size = 46) },
                    onClick = { editing = report; sheetReport = report },
                )
            }
        }
    }

    KSheet(visible = editing != null, onDismiss = { editing = null }, title = sheetReport?.participantName) {
        sheetReport?.let { report ->
            ChildReportForm(
                report = report,
                mealsEditable = dayEditable,
                onDismiss = { editing = null },
                onSave = {
                    editing = null
                    vm.saveChild(report.participantId, it)
                },
            )
        }
    }
}

/** Tek çocuğun kaydı: alt sayfada düzenleyici, altında Kaydet / Vazgeç. */
@Composable
private fun ChildReportForm(report: DailyReportDto, mealsEditable: Boolean, onDismiss: () -> Unit, onSave: (DailyReportFields) -> Unit) {
    var fields by remember(report) { mutableStateOf(report.fields) }
    if (!mealsEditable) PastDayNote()
    ReportFieldsEditor(fields, onChange = { fields = it }, showNote = true, mealsEditable = mealsEditable)
    KButton(AppText.commonKaydet(), { onSave(fields) }, icon = KI.Check, fill = true)
    KButton(AppText.commonVazgec(), onDismiss, kind = ButtonKind.Text, fill = true)
}

/**
 * Yemek miktarları, uyku süresi, ruh hâli ve not. Seçili seçeneğe tekrar basınca seçim kalkar.
 * [mealsEditable] `false` ise (geçmiş gün) yemek çipleri kapalıdır.
 */
@Composable
private fun ReportFieldsEditor(fields: DailyReportFields, onChange: (DailyReportFields) -> Unit, showNote: Boolean, mealsEditable: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MealRow(AppText.commonKahvalti2(), fields.breakfast, mealsEditable) { onChange(fields.copy(breakfast = it)) }
        MealRow(AppText.commonOgle2(), fields.lunch, mealsEditable) { onChange(fields.copy(lunch = it)) }
        MealRow(AppText.commonIkindi2(), fields.snack, mealsEditable) { onChange(fields.copy(snack = it)) }

        var napText by remember(fields.napMinutes) { mutableStateOf(fields.napMinutes?.toString() ?: "") }
        KField(
            value = napText,
            onValueChange = { text ->
                napText = text.filter(Char::isDigit).take(3)
                onChange(fields.copy(napMinutes = napText.toIntOrNull()))
            },
            label = AppText.classroomUykuDakika(),
            icon = KI.Sleep,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldLabel(AppText.commonRuhHali())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Mood.entries.forEach { mood ->
                    KChip(
                        mood.title,
                        selected = fields.mood == mood,
                        onClick = { onChange(fields.copy(mood = if (fields.mood == mood) null else mood)) },
                    )
                }
            }
        }
        if (showNote) {
            KField(
                value = fields.note ?: "",
                onValueChange = { onChange(fields.copy(note = it.ifBlank { null })) },
                label = AppText.classroomVeliyeNot(),
                lines = 3,
            )
        }
    }
}

/** Öğün adı (`.lbl`) ve "ne kadar yedi?" çipleri. */
@Composable
private fun MealRow(title: String, selected: MealAmount?, enabled: Boolean, onSelect: (MealAmount?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FieldLabel(title)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MealAmount.entries.forEach { amount ->
                KChip(
                    amount.shortLabel,
                    selected = selected == amount,
                    onClick = { onSelect(if (selected == amount) null else amount) },
                    enabled = enabled,
                    role = Role.RadioButton,
                )
            }
        }
    }
}

/** "Kahvaltı: Hepsi · Öğle: Yarısı · Uyku 1 saat · Mutlu" */
private fun DailyReportFields.summary(): String = listOfNotNull(
    breakfast?.let { AppText.commonKahvalti(it.shortLabel) },
    lunch?.let { AppText.commonOgle(it.shortLabel) },
    snack?.let { AppText.commonIkindi(it.shortLabel) },
    napMinutes?.let { AppText.classroomUyku(Format.napMinutes(it)) },
    mood?.title,
).joinToString(" · ")
