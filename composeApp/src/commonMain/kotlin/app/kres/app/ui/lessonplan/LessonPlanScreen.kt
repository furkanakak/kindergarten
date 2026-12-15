package app.kres.app.ui.lessonplan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.LessonPlanRepository
import app.kres.app.session.Access
import app.kres.app.ui.classroom.ClassPickerRow
import app.kres.app.ui.classroom.rememberClassSelection
import app.kres.app.ui.common.ConfirmDialog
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
import app.kres.app.ui.design.DayChip
import app.kres.app.ui.design.FieldLabel
import app.kres.app.ui.design.Illustration
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KLink
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.KTimeField
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Loader
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.StateMessage
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText
import app.kres.shared.i18n.LessonPlanText
import app.kres.shared.model.LessonArea
import app.kres.shared.model.LessonEntryDto
import app.kres.shared.model.LessonPlanRules
import app.kres.shared.model.LessonPlanStatus
import app.kres.shared.model.LessonPlanWeekDto
import app.kres.shared.model.SaveLessonEntryRequest
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus

/**
 * Ders programının durumu: seçili sınıf ve hafta, haftanın satırları ve seçili gün. Personelin düzenleme işlemleri
 * sunucunun döndürdüğü haftayla durumu yeniler (sunucu sıralar ve "bildirilmemiş değişiklik" işaretini koyar).
 */
class LessonPlanViewModel(
    private val repo: LessonPlanRepository,
    private val today: LocalDate,
    groupId: String?,
    week: LocalDate,
) : ViewModel() {
    data class UiState(
        val groupId: String?,
        val weekStart: LocalDate,
        val selectedDay: LocalDate,
        val week: LoadState<LessonPlanWeekDto> = LoadState.Loading,
        val busy: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(initial(groupId, LessonPlanRules.weekStart(week)))
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var loadJob: Job? = null

    val thisWeek: LocalDate = LessonPlanRules.weekStart(today)

    init {
        load()
    }

    private fun initial(groupId: String?, weekStart: LocalDate) = UiState(groupId, weekStart, defaultDay(weekStart))

    /** Bu hafta açılırsa bugün (hafta içiyse), değilse pazartesi. */
    private fun defaultDay(weekStart: LocalDate): LocalDate =
        today.takeIf { LessonPlanRules.weekStart(it) == weekStart && LessonPlanRules.isSchoolDay(it) } ?: weekStart

    fun selectGroup(id: String?) {
        if (id == _state.value.groupId) return
        _state.update { it.copy(groupId = id) }
        load()
    }

    /** Önceki (-1) ya da sonraki (+1) hafta. */
    fun shiftWeek(delta: Int) = openWeek(_state.value.weekStart.plus(DatePeriod(days = 7 * delta)))

    fun openWeek(weekStart: LocalDate) {
        val start = LessonPlanRules.weekStart(weekStart)
        _state.update { it.copy(weekStart = start, selectedDay = defaultDay(start)) }
        load()
    }

    fun selectDay(day: LocalDate) = _state.update { it.copy(selectedDay = day) }

    fun load() {
        val s = _state.value
        val groupId = s.groupId ?: return
        _state.update { it.copy(week = LoadState.Loading) }
        loadJob?.cancel() // hızlı hafta / sınıf değişiminde eski sonuç yenisinin üstüne yazılmasın
        loadJob = viewModelScope.launch {
            val result = loadState { repo.week(groupId, s.weekStart) }
            _state.update { it.copy(week = result) }
        }
    }

    private fun run(success: String?, block: suspend () -> LessonPlanWeekDto?, onDone: () -> Unit = {}) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            attempt { block() }
                .onSuccess { week ->
                    _state.update { s ->
                        // Yanıt başka bir haftaya (ya da sınıfa) aitse ekrandaki hafta değişmez.
                        val keep = week == null || week.weekStart != s.weekStart || week.groupId != s.groupId
                        s.copy(week = if (keep) s.week else LoadState.Ready(week!!), busy = false, message = success)
                    }
                    onDone()
                    if (week == null) load()
                }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    fun save(entryId: String?, request: SaveLessonEntryRequest, onDone: () -> Unit) {
        val groupId = _state.value.groupId ?: return
        _state.update { it.copy(selectedDay = request.day) }
        if (entryId == null) {
            run(LessonPlanText.dersEklendi(), { repo.add(groupId, request) }, onDone)
        } else {
            run(LessonPlanText.kaydedildi(), { repo.update(entryId, request) }, onDone)
        }
    }

    fun delete(entryId: String, onDone: () -> Unit = {}) = run(LessonPlanText.silindi(), { repo.delete(entryId); null }, onDone)

    fun copyPrevious() {
        val s = _state.value
        val groupId = s.groupId ?: return
        run(LessonPlanText.kopyalandi(), { repo.copyPrevious(groupId, s.weekStart) })
    }

    fun publish() {
        val s = _state.value
        val groupId = s.groupId ?: return
        val first = s.week.valueOrNull?.status != LessonPlanStatus.PUBLISHED
        run(if (first) LessonPlanText.yayinlandi() else LessonPlanText.bildirildi(), { repo.publish(groupId, s.weekStart) })
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

/** Sayfa adresi: [week] "YYYY-AA-GG" (bildirimden açılınca o hafta), yoksa bu hafta. */
@kotlinx.serialization.Serializable
data class LessonPlanRoute(val week: String? = null)

/** Düzenleme formunun açılış değeri: yeni satırda [entry] null. */
private data class Editing(val entry: LessonEntryDto?, val day: LocalDate, val start: String)

/**
 * "Ders programı" (Menü › Planlama). Üstte sınıf seçici (birden çok sınıfı olan personel) ve hafta değiştirici
 * (önceki / sonraki, "Bu hafta"), altında günler ve seçili günün dersleri. Düzenleyebilen personel ders ekler (sağ
 * alttaki düğme ya da günün içindeki "Ders ekle"), satıra dokunup düzeltir ya da siler, boş haftayı önceki haftadan
 * başlatır ve yayınlar. Veli çocuğunun sınıfının yalnız yayındaki haftasını görür.
 */
@Composable
fun LessonPlanScreen(container: AppContainer, access: Access, week: String?, onBack: () -> Unit) {
    val today = remember { access.today() }
    val (selectedGroup, setGroup) = rememberClassSelection(access, allowAll = false)
    val groupId = if (access.isGuardian) access.selectedChild?.groupId else selectedGroup
    val startWeek = remember(week) { week?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today }
    val vm = viewModel(key = "lesson-plan") { LessonPlanViewModel(container.lessonPlanRepository, today, groupId, startWeek) }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(groupId) { vm.selectGroup(groupId) }
    LaunchedEffect(week) { if (week != null) vm.openWeek(startWeek) }

    val loaded = state.week.valueOrNull?.takeIf { it.groupId == state.groupId }
    val canEdit = !access.isGuardian && loaded?.canEdit == true
    var editing by remember { mutableStateOf<Editing?>(null) }
    var deleting by remember { mutableStateOf<LessonEntryDto?>(null) }
    val newEntry = { day: LocalDate ->
        val last = loaded?.entries?.filter { it.day == day }?.maxByOrNull { it.startTime }
        editing = Editing(null, day, last?.endTime ?: last?.startTime ?: "09:00")
    }
    val subtitle = if (access.isGuardian) {
        access.selectedChild?.let { c -> access.groups.firstOrNull { it.id == c.groupId }?.name ?: c.firstName }
    } else {
        access.groups.firstOrNull { it.id == state.groupId }?.name
    }

    Page(
        title = LessonPlanText.baslik(),
        subtitle = subtitle,
        headerColor = moduleColor(KI.Book),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        floatingActionButton = { if (canEdit) PageFab(LessonPlanText.dersEkle(), { newEntry(state.selectedDay) }) },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
                    .padding(start = KresDims.screen, end = KresDims.screen, top = KresDims.screen, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!access.isGuardian && access.pickerGroups.size > 1) {
                    ClassPickerRow(access, state.groupId, allowAll = false, onSelect = setGroup)
                }
                WeekBar(state.weekStart, isThisWeek = state.weekStart == vm.thisWeek, onShift = vm::shiftWeek, onThisWeek = { vm.openWeek(today) })
                if (groupId == null) {
                    EmptyState(LessonPlanText.sinifYok())
                    return@Column
                }
                when (val w = state.week) {
                    LoadState.Loading -> Loader(AppText.feedYukleniyor())
                    is LoadState.Failed -> StateMessage(Illustration.Error, AppText.designBirSorunOldu(), w.message) {
                        KButton(AppText.commonTekrarDene(), vm::load)
                    }
                    is LoadState.Ready -> {
                        val dto = w.value
                        if (!access.isGuardian) StatusCard(dto, busy = state.busy, onPublish = vm::publish, onCopy = vm::copyPrevious)
                        if (access.isGuardian && dto.status == null) {
                            EmptyState(LessonPlanText.haftaBos())
                        } else {
                            DayStrip(state.weekStart, state.selectedDay, today, dto.entries, onSelect = vm::selectDay)
                            DayLessons(
                                day = state.selectedDay,
                                entries = dto.entries.filter { it.day == state.selectedDay },
                                canEdit = dto.canEdit && !access.isGuardian,
                                onOpen = { e -> editing = Editing(e, e.day, e.startTime) },
                                onAdd = { newEntry(state.selectedDay) },
                            )
                        }
                    }
                }
            }
        }
    }

    var lastEditing by remember { mutableStateOf<Editing?>(null) }
    editing?.let { lastEditing = it }
    val shown = editing ?: lastEditing
    KSheet(
        visible = editing != null,
        onDismiss = { editing = null },
        title = if (shown?.entry == null) LessonPlanText.dersEkle() else LessonPlanText.dersiDuzenle(),
    ) {
        val e = shown ?: return@KSheet
        LessonForm(
            editing = e,
            weekStart = state.weekStart,
            busy = state.busy,
            onSave = { request -> vm.save(e.entry?.id, request, onDone = { editing = null }) },
            onDelete = e.entry?.let { entry -> { deleting = entry } },
        )
    }
    deleting?.let { entry ->
        ConfirmDialog(
            title = LessonPlanText.dersiSil(),
            text = LessonPlanText.silinsinMi(entry.title),
            confirm = LessonPlanText.dersiSil(),
            onConfirm = {
                deleting = null
                editing = null
                vm.delete(entry.id)
            },
            onDismiss = { deleting = null },
        )
    }
}

/** "‹ 21 Aralık – 25 Aralık ›" ve bu hafta değilse "Bu hafta" bağlantısı. */
@Composable
private fun WeekBar(weekStart: LocalDate, isThisWeek: Boolean, onShift: (Int) -> Unit, onThisWeek: () -> Unit) {
    val t = LocalSekerBulut.current
    val end = weekStart.plus(DatePeriod(days = LessonPlanRules.DAYS - 1))
    val range = LessonPlanText.haftaAraligi(
        "${weekStart.dayOfMonth} ${Format.monthName(weekStart.monthNumber)}",
        "${end.dayOfMonth} ${Format.monthName(end.monthNumber)} ${end.year}",
    )
    Card(padding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KButton(null, { onShift(-1) }, kind = ButtonKind.Text, icon = KI.Back, small = true, contentDescription = LessonPlanText.oncekiHafta())
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (isThisWeek) {
                    Text(LessonPlanText.buHafta(), style = KresType.link, color = LocalBrand.current.ink)
                } else {
                    KLink(LessonPlanText.buHafta(), onThisWeek)
                }
                Text(range, style = MaterialTheme.typography.titleSmall, color = t.ink, textAlign = TextAlign.Center)
            }
            KButton(null, { onShift(1) }, kind = ButtonKind.Text, icon = KI.Chev, small = true, contentDescription = LessonPlanText.sonrakiHafta())
        }
    }
}

/** Personelin durum kartı: taslak / yayında, bildirilmemiş değişiklik; kopyala ve yayınla düğmeleri. */
@Composable
private fun StatusCard(week: LessonPlanWeekDto, busy: Boolean, onPublish: () -> Unit, onCopy: () -> Unit) {
    val published = week.status == LessonPlanStatus.PUBLISHED
    Card(spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (published) Badge(LessonPlanText.yayinda(), BadgeKind.Ok) else Badge(LessonPlanText.taslak(), BadgeKind.Neutral)
            if (published && week.hasUnpublishedChanges) Badge(LessonPlanText.degisiklikVar(), BadgeKind.Warn)
        }
        when {
            !week.canEdit -> Note(LessonPlanText.yalnizGoruntuleme())
            week.entries.isEmpty() -> Note(LessonPlanText.haftaBosPersonel())
            published -> Note(LessonPlanText.yayinNotu())
            else -> Note(LessonPlanText.taslakNotu())
        }
        if (week.canEdit) {
            if (week.entries.isEmpty()) {
                KButton(LessonPlanText.oncekiHaftayiKopyala(), onCopy, kind = ButtonKind.Secondary, icon = KI.Tmpl, fill = true, loading = busy)
            } else if (!published) {
                KButton(LessonPlanText.yayinla(), onPublish, icon = KI.Send, fill = true, loading = busy)
            } else if (week.hasUnpublishedChanges) {
                KButton(LessonPlanText.degisiklikleriBildir(), onPublish, icon = KI.Bell, fill = true, loading = busy)
            }
        }
    }
}

/** Haftanın beş günü; seçili gün marka renginde. Dersi olan günün adı ekran okuyucuya ders sayısıyla okunur. */
@Composable
private fun DayStrip(weekStart: LocalDate, selected: LocalDate, today: LocalDate, entries: List<LessonEntryDto>, onSelect: (LocalDate) -> Unit) {
    val names = AppText.calendarGunKisaltmalari().split(',')
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        LessonPlanRules.days(weekStart).forEach { day ->
            val count = entries.count { it.day == day }
            val description = listOfNotNull(
                Format.dayWithName(day),
                AppText.commonBugun().takeIf { day == today },
                count.takeIf { it > 0 }?.let { "$it" },
            ).joinToString(", ")
            DayChip(
                name = names.getOrNull(day.dayOfWeek.isoDayNumber - 1)?.trim().orEmpty(),
                number = "${day.dayOfMonth}",
                selected = day == selected,
                onClick = { onSelect(day) },
                modifier = Modifier.semantics { contentDescription = description },
            )
        }
    }
}

/** Seçili günün dersleri, saat sırasıyla. */
@Composable
private fun DayLessons(day: LocalDate, entries: List<LessonEntryDto>, canEdit: Boolean, onOpen: (LessonEntryDto) -> Unit, onAdd: () -> Unit) {
    Text(
        Format.dayWithName(day),
        style = MaterialTheme.typography.titleMedium,
        color = LocalSekerBulut.current.ink,
        modifier = Modifier.padding(top = 4.dp).semantics { heading() },
    )
    if (entries.isEmpty()) {
        Card(flat = true) {
            Note(LessonPlanText.gunBos())
            if (canEdit) KButton(LessonPlanText.dersEkle(), onAdd, kind = ButtonKind.Secondary, icon = KI.Plus, small = true)
        }
        return
    }
    entries.forEach { e -> LessonRow(e, onClick = if (canEdit) ({ onOpen(e) }) else null) }
    if (canEdit) KButton(LessonPlanText.dersEkle(), onAdd, kind = ButtonKind.Text, icon = KI.Plus, small = true)
}

/** Saat aralığı: "09:30–10:00" ya da yalnız "09:30". */
fun LessonEntryDto.timeText(): String = endTime?.let { LessonPlanText.saatAraligi(startTime, it) } ?: startTime

/** Ders satırı: alan ikonu, saat · alan, başlık ve açıklama. Düzenleyebilen personelde dokununca düzenleme açılır. */
@Composable
private fun LessonRow(entry: LessonEntryDto, onClick: (() -> Unit)?) {
    val t = LocalSekerBulut.current
    Card(onClick = onClick, padding = PaddingValues(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            LessonAreaBadge(entry.area)
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${entry.timeText()} · ${entry.area.label}", style = KresType.tileSub, color = t.muted)
                Text(entry.title, style = MaterialTheme.typography.titleSmall, color = t.ink)
                entry.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = t.muted) }
            }
            if (onClick != null) app.kres.app.ui.design.KIcon(KI.Edit, size = 20.dp, tint = t.muted)
        }
    }
}

private fun String.toLocalTime(): LocalTime? = runCatching { LocalTime.parse(this) }.getOrNull()

private fun LocalTime.text(): String = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

/** Ders formu: gün, başlangıç / bitiş saati, alan, başlık ve kısa açıklama. */
@Composable
private fun LessonForm(
    editing: Editing,
    weekStart: LocalDate,
    busy: Boolean,
    onSave: (SaveLessonEntryRequest) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val key = editing.entry?.id ?: "new-${editing.day}-${editing.start}"
    var day by remember(key) { mutableStateOf(editing.day) }
    var start by remember(key) { mutableStateOf(editing.start.toLocalTime()) }
    var end by remember(key) { mutableStateOf(editing.entry?.endTime?.toLocalTime()) }
    var area by remember(key) { mutableStateOf(editing.entry?.area ?: LessonArea.PLAY) }
    var title by remember(key) { mutableStateOf(editing.entry?.title.orEmpty()) }
    var description by remember(key) { mutableStateOf(editing.entry?.description.orEmpty()) }
    val endError = end?.let { e -> start?.let { s -> if (e <= s) LessonPlanText.bitisSonraOlmali() else null } }
    val names = AppText.calendarGunKisaltmalari().split(',')

    FieldLabel(LessonPlanText.gun())
    ChipRow {
        LessonPlanRules.days(weekStart).forEach { d ->
            KChip(
                text = "${names.getOrNull(d.dayOfWeek.isoDayNumber - 1)?.trim().orEmpty()} ${d.dayOfMonth}",
                selected = d == day,
                onClick = { day = d },
                role = androidx.compose.ui.semantics.Role.RadioButton,
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        KTimeField(start, { start = it }, label = LessonPlanText.baslangic(), modifier = Modifier.weight(1f))
        KTimeField(end, { end = it }, label = LessonPlanText.bitisIstegeBagli(), modifier = Modifier.weight(1f), optional = true, error = endError)
    }
    FieldLabel(LessonPlanText.alan())
    ChipRow {
        LessonArea.entries.forEach { a ->
            KChip(
                text = a.label,
                selected = a == area,
                onClick = { area = a },
                leading = { LessonAreaIcon(a, size = 18.dp) },
                role = androidx.compose.ui.semantics.Role.RadioButton,
            )
        }
    }
    KField(title, { title = it.take(LessonPlanRules.MAX_TITLE) }, label = LessonPlanText.dersBasligi(), maxLength = LessonPlanRules.MAX_TITLE)
    KField(
        description, { description = it.take(LessonPlanRules.MAX_DESCRIPTION) }, label = LessonPlanText.kisaAciklama(),
        lines = 3, maxLength = LessonPlanRules.MAX_DESCRIPTION,
    )
    KButton(
        AppText.commonKaydet(),
        onClick = {
            val s = start ?: return@KButton
            onSave(SaveLessonEntryRequest(day, s.text(), end?.text(), area, title.trim(), description.trim().ifBlank { null }))
        },
        icon = KI.Check,
        fill = true,
        loading = busy,
        enabled = title.isNotBlank() && start != null && endError == null,
    )
    if (onDelete != null) {
        KButton(LessonPlanText.dersiSil(), onDelete, kind = ButtonKind.Danger, icon = KI.Trash, fill = true, enabled = !busy)
    }
}
