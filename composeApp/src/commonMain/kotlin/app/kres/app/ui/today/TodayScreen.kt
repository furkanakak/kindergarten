package app.kres.app.ui.today

import app.kres.app.ui.design.CloudPath
import app.kres.app.ui.design.PathStep
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.ChildRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.ChoiceRow
import app.kres.app.ui.common.ContentPadding
import app.kres.app.ui.common.DateSwitcher
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LabeledValue
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.SectionCard
import app.kres.app.ui.common.StatusPill
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.media.MediaThumbnail
import app.kres.app.ui.theme.StatusColors
import app.kres.shared.model.AttendanceStatus
import app.kres.shared.model.ChildTodayDto
import app.kres.shared.model.DailyReportFields
import app.kres.shared.model.Feature
import app.kres.shared.model.MediaDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/**
 * Velinin ana ekranı: seçili çocuğun seçili günü tek bakışta.
 * Yoklama, teslim/servis durumu, yemek ve uyku, ilaçlar, günün menüsü ve son fotoğraflar.
 * Kurumda kapalı olan modüllerin bölümleri gösterilmez.
 */
class TodayViewModel(
    private val children: ChildRepository,
    private val today: LocalDate,
    firstChildId: String,
) : ViewModel() {
    data class UiState(
        val childId: String,
        val date: LocalDate,
        val content: LoadState<ChildTodayDto> = LoadState.Loading,
        val reportingAbsence: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState(childId = firstChildId, date = today))
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var loadJob: Job? = null

    init {
        load()
    }

    fun selectChild(id: String) {
        _state.update { it.copy(childId = id) }
        load()
    }

    fun selectDate(date: LocalDate) {
        _state.update { it.copy(date = date) }
        load()
    }

    fun load() {
        val (childId, date) = _state.value.let { it.childId to it.date }
        _state.update { it.copy(content = LoadState.Loading) }
        loadJob?.cancel() // hızlı gün değiştirmede eski istek yeni sonucun üstüne yazmasın
        loadJob = viewModelScope.launch {
            val result = loadState { children.today(childId, date) }
            _state.update { it.copy(content = result) }
        }
    }

    fun reportAbsence(reason: String) {
        val s = _state.value
        _state.update { it.copy(reportingAbsence = true) }
        viewModelScope.launch {
            attempt { children.reportAbsence(s.childId, s.date, reason.trim().ifBlank { null }) }
                .onSuccess {
                    _state.update { it.copy(reportingAbsence = false, message = AppText.todayOgretmeneBildirildi()) }
                    load()
                }
                .onFailure { e -> _state.update { it.copy(reportingAbsence = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    /** Bugün ya da ileri bir gün için, henüz yoklama alınmamışsa devamsızlık bildirilebilir. */
    fun canReportAbsence(day: ChildTodayDto): Boolean =
        day.date >= today && day.attendance.status == AttendanceStatus.UNKNOWN
}

@Composable
fun TodayScreen(container: AppContainer, access: Access, onOpenMedia: (MediaDto) -> Unit) {
    val today = remember { access.today() }
    val vm = viewModel { TodayViewModel(container.childRepository, today, (access.selectedChild ?: access.children.first()).id) }
    // Seçili çocuk tek yerden gelir (üstteki seçici ya da bu ekrandaki seçim); ekran onu izler.
    val selectedId = access.selectedChild?.id
    LaunchedEffect(selectedId) { if (selectedId != null && selectedId != vm.state.value.childId) vm.selectChild(selectedId) }
    val state by vm.state.collectAsStateWithLifecycle()
    var absenceDialog by remember { mutableStateOf(false) }

    Page(
        title = access.me.organization.branding.displayName,
        message = state.message,
        onMessageShown = vm::messageShown,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            // Seçici üstte görünüyorsa kardeş seçimi oradadır.
            if (access.children.size > 1 && !access.showContextPicker) {
                ChoiceRow(
                    items = access.children.map { it.id },
                    selected = state.childId,
                    label = { id -> access.children.first { it.id == id }.firstName },
                    onSelect = { id -> container.session.selectChild(access.me.user.id, id) },
                )
            }
            DateSwitcher(state.date, today, onChange = vm::selectDate, allowFuture = true, modifier = Modifier.widthIn(max = 720.dp))
            LoadStateView(state.content, onRetry = vm::load) { day ->
                LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = ContentPadding,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item { ChildHeader(day) }
                    if (access.has(Feature.ATTENDANCE)) {
                        item {
                            AttendanceCard(
                                day = day,
                                zone = access.timeZone,
                                canReportAbsence = access.canReportAbsence && vm.canReportAbsence(day),
                                busy = state.reportingAbsence,
                                onReportAbsence = { absenceDialog = true },
                            )
                        }
                    }
                    if (access.has(Feature.ATTENDANCE) || access.has(Feature.HANDOVER)) {
                        item {
                            DayPathCard(
                                day = day,
                                zone = access.timeZone,
                                showHandovers = access.has(Feature.HANDOVER),
                                showMedications = access.has(Feature.MEDICATION),
                            )
                        }
                    }
                    if (access.has(Feature.DAILY_REPORT)) item { ReportCard(day) }
                    if (access.has(Feature.MEDICATION) && day.medications.isNotEmpty()) item { MedicationCard(day, access.timeZone) }
                    if (access.has(Feature.MENU)) item { MenuCard(day) }
                    if (access.has(Feature.MEDIA) && day.latestMedia.isNotEmpty()) item { MediaCard(day.latestMedia, onOpenMedia) }
                }
            }
        }
    }

    if (absenceDialog) {
        AbsenceDialog(
            date = state.date,
            onDismiss = { absenceDialog = false },
            onConfirm = { reason ->
                absenceDialog = false
                vm.reportAbsence(reason)
            },
        )
    }
}

@Composable
private fun ChildHeader(day: ChildTodayDto) {
    val child = day.participant
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Avatar("${child.firstName} ${child.lastName}", child.photoUrl, size = 52)
        Spacer(Modifier.width(12.dp))
        Column {
            Text("${child.firstName} ${child.lastName}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            child.allergies?.let {
                Text(AppText.todayAlerji(it), style = MaterialTheme.typography.bodySmall, color = StatusColors.negative)
            }
        }
    }
}

@Composable
private fun AttendanceCard(
    day: ChildTodayDto,
    zone: TimeZone,
    canReportAbsence: Boolean,
    busy: Boolean,
    onReportAbsence: () -> Unit,
) {
    val attendance = day.attendance
    SectionCard(
        title = AppText.todayYoklama(),
        trailing = { StatusPill(attendance.status.title, attendance.status.color()) },
    ) {
        attendance.checkInAt?.let { LabeledValue(AppText.todayGelisSaati(), Format.time(it, zone)) }
        attendance.guardianNote?.let { LabeledValue(AppText.todayNotunuz(), it) }
        attendance.note?.let { LabeledValue(AppText.todayOgretmenNotu(), it) }
        if (canReportAbsence) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onReportAbsence, enabled = !busy) { Text(AppText.todayBuGunGelmeyecek()) }
        }
    }
}

/**
 * Günün bulut yolu: geliş, servis ve teslim kayıtları ve verilen ilaçlar saat sırasıyla tek bir zaman çizelgesinde.
 */
@Composable
private fun DayPathCard(day: ChildTodayDto, zone: TimeZone, showHandovers: Boolean, showMedications: Boolean) {
    val tokens = LocalSekerBulut.current
    val steps = buildList {
        day.attendance.checkInAt?.let { add(it to PathStep(Format.time(it, zone), AppText.todayKreseGeldi(), day.attendance.guardianNote, tokens.c1)) }
        if (showHandovers) {
            day.handovers.forEach { h ->
                val who = listOfNotNull(h.personName, h.relation?.let { "($it)" }).joinToString(" ")
                val detail = listOfNotNull(who.ifBlank { null }, AppText.todayKaydeden(h.recordedByName), h.note).joinToString(" · ")
                add(h.at to PathStep(Format.time(h.at, zone), h.type.title, detail, tokens.c4))
            }
        }
        if (showMedications) {
            day.medications.forEach { dose ->
                dose.givenAt?.let { add(it to PathStep(Format.time(it, zone), dose.medication.name, dose.medication.dosage, tokens.c5)) }
            }
        }
    }.sortedBy { it.first }.map { it.second }
    SectionCard(title = AppText.todayBulutYolu()) {
        if (steps.isEmpty()) {
            Text(AppText.commonHenuzKayitYok(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            CloudPath(steps)
        }
    }
}

@Composable
private fun ReportCard(day: ChildTodayDto) {
    val fields = day.report?.fields
    SectionCard(title = AppText.todayYemekVeUyku()) {
        if (fields == null || fields == DailyReportFields()) {
            Text(AppText.todayOgretmenHenuzGirmedi(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@SectionCard
        }
        fields.breakfast?.let { LabeledValue(AppText.commonKahvalti2(), it.title) }
        fields.lunch?.let { LabeledValue(AppText.commonOgleYemegi(), it.title) }
        fields.snack?.let { LabeledValue(AppText.commonIkindi2(), it.title) }
        fields.napMinutes?.let { LabeledValue(AppText.todayUyku(), Format.napMinutes(it)) }
        fields.mood?.let { LabeledValue(AppText.commonRuhHali(), it.title) }
        fields.note?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
        day.report?.updatedBy?.let {
            Spacer(Modifier.height(6.dp))
            Text(AppText.commonGiren(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MedicationCard(day: ChildTodayDto, zone: TimeZone) {
    SectionCard(title = AppText.todayIlaclar()) {
        day.medications.forEach { dose ->
            val med = dose.medication
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${med.timeOfDay} · ${med.name}", fontWeight = FontWeight.Medium)
                    Text(med.dosage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val given = dose.givenAt
                if (given != null) {
                    StatusPill(AppText.todayVerildi(Format.time(given, zone)), StatusColors.positive)
                } else {
                    StatusPill(AppText.commonBekliyor(), StatusColors.warning)
                }
            }
        }
    }
}

@Composable
private fun MenuCard(day: ChildTodayDto) {
    SectionCard(title = AppText.todayGununMenusu()) {
        val menu = day.menu
        if (menu == null) {
            Text(AppText.todayBuGunIcinMenuGirilmemis(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LabeledValue(AppText.commonKahvalti2(), menu.breakfast)
            LabeledValue(AppText.commonOgle2(), menu.lunch)
            LabeledValue(AppText.commonIkindi2(), menu.snack)
        }
    }
}

@Composable
private fun MediaCard(media: List<MediaDto>, onOpen: (MediaDto) -> Unit) {
    SectionCard(title = AppText.todaySonFotograflar()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(media, key = { it.id }) { item ->
                MediaThumbnail(item, onClick = { onOpen(item) }, modifier = Modifier.size(96.dp))
            }
        }
    }
}

@Composable
private fun AbsenceDialog(date: LocalDate, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(AppText.todayGelmeyecek(Format.dayWithName(date))) },
        text = {
            Column {
                Text(AppText.todayOgretmeneBildirilecekIstersenizKisaBir())
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(reason, { reason = it }, label = { Text(AppText.commonNotIstegeBagli()) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(reason) }) { Text(AppText.todayBildir()) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(AppText.commonVazgec()) } },
    )
}

private fun AttendanceStatus.color() = when (this) {
    AttendanceStatus.PRESENT -> StatusColors.positive
    AttendanceStatus.ABSENT -> StatusColors.negative
    AttendanceStatus.REPORTED_ABSENT -> StatusColors.warning
    AttendanceStatus.UNKNOWN -> StatusColors.neutral
}
