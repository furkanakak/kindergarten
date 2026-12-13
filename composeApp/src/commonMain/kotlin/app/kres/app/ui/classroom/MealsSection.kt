package app.kres.app.ui.classroom

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.ClassroomRepository
import app.kres.app.ui.common.ContentPadding
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.SectionCard
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.label
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.shortLabel
import app.kres.app.ui.common.userMessage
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
        save(BulkDailyReportRequest(date = date, defaults = fields, onlyPresent = true), "Bugün gelen herkese uygulandı")

    fun saveChild(participantId: String, fields: DailyReportFields) =
        save(BulkDailyReportRequest(date = date, overrides = listOf(ParticipantFieldsOverride(participantId, fields))), "Kaydedildi")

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
    key: String,
    showMessage: (String) -> Unit,
) {
    val vm = viewModel(key = "meals/$key") { MealsViewModel(container.classroomRepository, groupId, date) }
    val state by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<DailyReportDto?>(null) }
    var bulk by remember(key) { mutableStateOf(DailyReportFields()) }

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }

    LoadStateView(state.reports, onRetry = vm::load) { reports ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = ContentPadding) {
            item {
                SectionCard(title = "Herkese uygula") {
                    Text(
                        "Yalnızca bugün \"geldi\" işaretli çocuklara yazılır. Boş bıraktığınız alanlar değişmez.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    ReportFieldsEditor(bulk, onChange = { bulk = it }, showNote = false)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { vm.applyToAll(bulk) }, enabled = !state.saving && bulk != DailyReportFields()) {
                        Text("Herkese uygula")
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            items(reports, key = { it.participantId }) { report ->
                Column(Modifier.fillMaxWidth().clickable { editing = report }.padding(vertical = 10.dp)) {
                    Text(report.participantName, fontWeight = FontWeight.Medium)
                    Text(
                        report.fields.summary().ifBlank { "Henüz girilmedi · düzenlemek için dokunun" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
            }
        }
    }

    editing?.let { report ->
        ChildReportDialog(
            report = report,
            onDismiss = { editing = null },
            onSave = {
                editing = null
                vm.saveChild(report.participantId, it)
            },
        )
    }
}

@Composable
private fun ChildReportDialog(report: DailyReportDto, onDismiss: () -> Unit, onSave: (DailyReportFields) -> Unit) {
    var fields by remember { mutableStateOf(report.fields) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(report.participantName) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ReportFieldsEditor(fields, onChange = { fields = it }, showNote = true)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(fields) }) { Text("Kaydet") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}

/** Yemek miktarları, uyku süresi, ruh hâli ve not. Seçili seçeneğe tekrar basınca seçim kalkar. */
@Composable
private fun ReportFieldsEditor(fields: DailyReportFields, onChange: (DailyReportFields) -> Unit, showNote: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MealRow("Kahvaltı", fields.breakfast) { onChange(fields.copy(breakfast = it)) }
        MealRow("Öğle", fields.lunch) { onChange(fields.copy(lunch = it)) }
        MealRow("İkindi", fields.snack) { onChange(fields.copy(snack = it)) }

        var napText by remember(fields.napMinutes) { mutableStateOf(fields.napMinutes?.toString() ?: "") }
        OutlinedTextField(
            value = napText,
            onValueChange = { text ->
                napText = text.filter(Char::isDigit).take(3)
                onChange(fields.copy(napMinutes = napText.toIntOrNull()))
            },
            label = { Text("Uyku (dakika)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )

        Text("Ruh hâli", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Mood.entries.forEach { mood ->
                FilterChip(
                    selected = fields.mood == mood,
                    onClick = { onChange(fields.copy(mood = if (fields.mood == mood) null else mood)) },
                    label = { Text(mood.label) },
                )
            }
        }
        if (showNote) {
            OutlinedTextField(
                value = fields.note ?: "",
                onValueChange = { onChange(fields.copy(note = it.ifBlank { null })) },
                label = { Text("Veliye not") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun MealRow(title: String, selected: MealAmount?, onSelect: (MealAmount?) -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MealAmount.entries.forEach { amount ->
                FilterChip(
                    selected = selected == amount,
                    onClick = { onSelect(if (selected == amount) null else amount) },
                    label = { Text(amount.shortLabel) },
                )
            }
        }
    }
}

/** "Kahvaltı: Hepsi · Öğle: Yarısı · Uyku 1 saat · Mutlu" */
private fun DailyReportFields.summary(): String = listOfNotNull(
    breakfast?.let { "Kahvaltı: ${it.shortLabel}" },
    lunch?.let { "Öğle: ${it.shortLabel}" },
    snack?.let { "İkindi: ${it.shortLabel}" },
    napMinutes?.let { "Uyku: ${Format.napMinutes(it)}" },
    mood?.label,
).joinToString(" · ")
