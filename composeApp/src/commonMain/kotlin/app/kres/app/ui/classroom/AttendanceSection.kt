package app.kres.app.ui.classroom

import app.kres.shared.i18n.AppText
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.AttendanceSaver
import app.kres.app.data.repository.ClassroomRepository
import app.kres.app.data.repository.MarkKey
import app.kres.app.data.repository.MarkState
import app.kres.app.data.repository.RowMark
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.kres.app.session.Access
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KI
import androidx.compose.ui.semantics.heading
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.motion.CloudHop
import app.kres.app.ui.design.motion.CountUpText
import app.kres.app.ui.design.motion.TickPop
import app.kres.app.ui.design.motion.bounceOnce
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix
import app.kres.shared.api.Api
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.AttendanceMark
import app.kres.shared.model.AttendanceStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/**
 * Yoklama. Öğretmen her çocuğu "Geldi" / "Gelmedi" olarak işaretler; her dokunuş anında kaydedilir ([AttendanceSaver]:
 * çocuk başına sırayla, son seçim kazanır; bağlantı yoksa kuyruğa alınır). Velinin "gelmeyecek" bildirimi ve notu
 * satırda görünür. [groupId] null ise "Tüm öğrenciler": yetkili olunan bütün sınıfların çocukları tek listede
 * (sunucu süzer), sınıf başlıklarıyla; her işaret çocuğun kendi sınıfına yazılır.
 */
class AttendanceViewModel(
    private val classroom: ClassroomRepository,
    private val saver: AttendanceSaver,
    private val groupId: String?,
    private val date: LocalDate,
) : ViewModel() {
    data class UiState(
        val entries: LoadState<List<AttendanceEntryDto>> = LoadState.Loading,
        /** Dokunulan satırların seçimi ve kayıt durumu. */
        val marks: Map<MarkKey, RowMark> = emptyMap(),
        /** Ada göre süzme (tüm liste boyunca). */
        val query: String = "",
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { saver.marks.collect { m -> _state.update { it.copy(marks = m) } } }
        viewModelScope.launch { saver.notices.collect { text -> _state.update { it.copy(message = text) } } }
        viewModelScope.launch { saver.reload.collect { key -> if (key.date == date) load() } }
        load()
    }

    fun load() {
        _state.update { it.copy(entries = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { if (groupId == null) classroom.allAttendance(date) else classroom.attendance(groupId, date) }
            saver.forgetSaved(groupId?.let(::setOf), date)
            _state.update { it.copy(entries = result) }
        }
    }

    fun keyOf(entry: AttendanceEntryDto) = MarkKey(entry.groupId ?: groupId.orEmpty(), date, entry.participantId)

    fun rowOf(entry: AttendanceEntryDto): RowMark? = _state.value.marks[keyOf(entry)]

    fun statusOf(entry: AttendanceEntryDto): AttendanceStatus = rowOf(entry)?.status ?: entry.status

    /** Arama süzgecinden geçen satırlar (toplu işlem de yalnızca bunlara uygulanır). */
    fun visible(entries: List<AttendanceEntryDto>, query: String = _state.value.query): List<AttendanceEntryDto> {
        val q = query.trim()
        return if (q.isEmpty()) entries else entries.filter { it.participantName.contains(q, ignoreCase = true) }
    }

    fun setQuery(text: String) = _state.update { it.copy(query = text) }

    /** Dokunuş: anında kaydedilir. Aynı duruma yeniden dokunmak bir şey göndermez. */
    fun mark(entry: AttendanceEntryDto, status: AttendanceStatus) {
        if (status == statusOf(entry) && rowOf(entry)?.state !is MarkState.Failed) return
        saver.submit(keyOf(entry), status)
    }

    fun retry(entry: AttendanceEntryDto) = saver.retry(keyOf(entry))

    /** Görünen listede henüz işaretlenmemiş herkesi "geldi" yapar (her satır anında kaydedilir); veli bildirimine dokunmaz. */
    fun markRestPresent() {
        val entries = _state.value.entries.valueOrNull ?: return
        visible(entries).filter { statusOf(it) == AttendanceStatus.UNKNOWN }.forEach { saver.submit(keyOf(it), AttendanceStatus.PRESENT) }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
internal fun AttendanceSection(
    container: AppContainer,
    access: Access,
    groupId: String?,
    date: LocalDate,
    dayEditable: Boolean,
    key: String,
    padding: PaddingValues,
    showMessage: (String) -> Unit,
    onBadges: (HeaderBadges) -> Unit,
) {
    val vm = viewModel(key = "attendance/$key") { AttendanceViewModel(container.classroomRepository, container.attendanceSaver, groupId, date) }
    val state by vm.state.collectAsStateWithLifecycle()
    val canMark = access.can(Api.saveAttendance) // servis görevlisi yalnızca görür
    // Geçmiş günde düğmeler görünür ama kapalıdır (gece yarısı geçince açık ekranda da kapanır).
    val editable = canMark && dayEditable

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }

    // Başlıktaki sayılar (artifact `att` › x): Geldi / Gelmedi / İzinli (veli bildirdi) / Bekleyen.
    val entries = state.entries.valueOrNull
    val counts = entries.orEmpty().groupingBy { vm.statusOf(it) }.eachCount()
    ReportBadges(
        if (entries == null) emptyList() else buildList {
            add("${AppText.classroomGeldi2()} ${counts[AttendanceStatus.PRESENT] ?: 0}" to BadgeKind.Ok)
            add("${AppText.classroomGelmedi()} ${counts[AttendanceStatus.ABSENT] ?: 0}" to BadgeKind.Bad)
            counts[AttendanceStatus.REPORTED_ABSENT]?.let { add("${AppText.classroomIzinli()} $it" to BadgeKind.Warn) }
            add("${AppText.classroomBekleniyor()} ${counts[AttendanceStatus.UNKNOWN] ?: 0}" to BadgeKind.Neutral)
        },
        onBadges,
    )

    LoadStateView(state.entries, onRetry = vm::load, modifier = belowHeader(padding)) { entries ->
        val shown = vm.visible(entries, state.query)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = listPadding(padding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!dayEditable) item { PastDayNote() }
            item {
                val present = entries.count { vm.statusOf(it) == AttendanceStatus.PRESENT }
                val allHere = entries.isNotEmpty() && present == entries.size
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Sayaç sayarak artar; herkes gelince bir kez seker ve yanında küçük bulut belirir.
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CountUpText(
                            present,
                            entries.size,
                            Modifier.bounceOnce(allHere),
                            style = MaterialTheme.typography.titleMedium,
                            color = LocalSekerBulut.current.ink,
                        ) { n, all -> AppText.classroomGeldi(n, all) }
                        CloudHop(allHere, size = 34.dp)
                    }
                    // Görünen (aramaya uyan) listede bekleyenleri "geldi" yapar; her satır anında kaydedilir.
                    if (canMark) {
                        KButton(AppText.classroomKalanlarGeldi(), vm::markRestPresent, kind = ButtonKind.Secondary, icon = KI.Check, small = true, enabled = editable)
                    }
                }
            }
            // Ada göre arama: "Tüm öğrenciler"de bütün sınıflar boyunca.
            if (entries.isNotEmpty()) item {
                KField(state.query, vm::setQuery, label = AppText.akisCocukAra(), icon = KI.Search)
            }
            if (entries.isEmpty()) item { EmptyState(AppText.classroomBuSiniftaKayitliCocukYok()) }
            else if (shown.isEmpty()) item { Note(AppText.classroomCocukBulunamadi()) }
            // "Tüm öğrenciler": sınıf başlıklarıyla bölümler (sunucu sınıf sırasıyla gönderir).
            val sections = if (groupId == null) shown.groupBy { it.groupId.orEmpty() } else mapOf("" to shown)
            sections.forEach { (sectionGroup, rows) ->
                if (groupId == null) item(key = "header/$sectionGroup") {
                    ClassHeader(access.groups.firstOrNull { it.id == sectionGroup }?.name ?: sectionGroup, rows.size)
                }
                classRows(rows, vm, state, canMark, editable, access)
            }
        }
    }
}

/** "Tüm öğrenciler" bölüm başlığı: sınıf adı ve çocuk sayısı. */
@Composable
private fun ClassHeader(name: String, count: Int) {
    Text(
        "$name · ${AppText.akisCocukSayisi(count)}",
        style = MaterialTheme.typography.titleSmall,
        color = LocalSekerBulut.current.ink,
        modifier = Modifier.padding(top = 8.dp, start = 4.dp).semantics { heading() },
    )
}

private fun androidx.compose.foundation.lazy.LazyListScope.classRows(
    shown: List<AttendanceEntryDto>,
    vm: AttendanceViewModel,
    state: AttendanceViewModel.UiState,
    canMark: Boolean,
    editable: Boolean,
    access: Access,
) {
    items(shown, key = { "${it.groupId}/${it.participantId}" }) { entry ->
        val row = state.marks[vm.keyOf(entry)]
        AttendanceRow(
            entry = row?.entry ?: entry,
            status = row?.status ?: entry.status,
            saveState = row?.state,
            canMark = canMark,
            editable = editable,
            zone = access.timeZone,
            onMark = { vm.mark(entry, it) },
            onRetry = { vm.retry(entry) },
        )
    }
}

/** Çocuk kartı (`.card.kid`): 46'lık yüz, ad ve durum satırı, sağda durum düğmeleri (`.st`). */
@Composable
private fun AttendanceRow(
    entry: AttendanceEntryDto,
    status: AttendanceStatus,
    saveState: MarkState?,
    canMark: Boolean,
    editable: Boolean,
    zone: TimeZone,
    onMark: (AttendanceStatus) -> Unit,
    onRetry: () -> Unit,
) {
    val t = LocalSekerBulut.current
    Card(
        Modifier.testTag("attendance-row-${entry.participantId}"),
        padding = PaddingValues(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        spacing = 8.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // "Geldi" işaretlenince yüzün köşesinde tik patlar.
            Box {
                Avatar(entry.participantName, null, size = 46)
                TickPop(status == AttendanceStatus.PRESENT, Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp), size = 20.dp)
            }
            Column(Modifier.weight(1f).heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
                Text(
                    entry.participantName,
                    style = MaterialTheme.typography.titleSmall,
                    color = t.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when (status) {
                        AttendanceStatus.PRESENT -> entry.checkInAt?.let { AppText.classroomGelis(Format.time(it, zone)) } ?: AppText.classroomGeldi2()
                        AttendanceStatus.ABSENT -> AppText.classroomGelmedi()
                        AttendanceStatus.REPORTED_ABSENT -> AppText.classroomIzinli()
                        AttendanceStatus.UNKNOWN -> AppText.classroomBekleniyor()
                    },
                    style = KresType.tileSub,
                    color = t.muted,
                    maxLines = 1,
                )
            }
            if (canMark) {
                // Veli "gelmeyecek" bildirdiyse üçüncü seçenek "İzinli"dir; seçmek veli bildirimine geri döndürür.
                val options = buildList {
                    add(AttendanceStatus.PRESENT)
                    add(AttendanceStatus.ABSENT)
                    if (entry.status == AttendanceStatus.REPORTED_ABSENT) add(AttendanceStatus.REPORTED_ABSENT)
                }
                StatusSegments(options, status, enabled = editable, onSelect = onMark)
            } else {
                Badge(
                    when (status) {
                        AttendanceStatus.PRESENT -> AppText.classroomGeldi2()
                        AttendanceStatus.ABSENT -> AppText.classroomGelmedi()
                        AttendanceStatus.REPORTED_ABSENT -> AppText.classroomIzinli()
                        AttendanceStatus.UNKNOWN -> AppText.classroomBekleniyor()
                    },
                    when (status) {
                        AttendanceStatus.PRESENT -> BadgeKind.Ok
                        AttendanceStatus.ABSENT -> BadgeKind.Bad
                        AttendanceStatus.REPORTED_ABSENT -> BadgeKind.Warn
                        AttendanceStatus.UNKNOWN -> BadgeKind.Neutral
                    },
                )
            }
        }
        if (entry.status == AttendanceStatus.REPORTED_ABSENT || entry.guardianNote != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                KIcon(KI.Cal, size = 18.dp)
                Text(
                    AppText.classroomVeliBildirdiGelmeyecek() + (entry.guardianNote?.let { " · $it" } ?: ""),
                    style = KresType.note,
                    color = mix(t.c2, 0.35f, t.ink),
                )
            }
        }
        if (saveState != null) SaveIndicator(saveState, onRetry)
    }
}

/** Satırın kayıt göstergesi: kaydediliyor, kaydedildi, bağlantı bekleniyor ya da hata ve "Tekrar dene". */
@Composable
private fun SaveIndicator(state: MarkState, onRetry: () -> Unit) {
    val t = LocalSekerBulut.current
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = false) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when (state) {
            MarkState.Saving -> Text(AppText.classroomKaydediliyor(), style = KresType.note, color = t.muted)
            MarkState.Saved -> {
                KIcon(KI.Check, size = 16.dp, tint = t.ok)
                Text(AppText.classroomKaydedildi(), style = KresType.note, color = t.ok)
            }
            MarkState.Queued -> {
                KIcon(KI.Cal, size = 16.dp, tint = t.muted)
                Text(AppText.classroomBaglantiGelinceGonderilecek(), style = KresType.note, color = t.muted)
            }
            is MarkState.Failed -> {
                Text(state.message, style = KresType.note, color = t.danger, modifier = Modifier.weight(1f))
                if (state.retryable) KButton(AppText.commonTekrarDene(), onRetry, kind = ButtonKind.Text, small = true)
            }
        }
    }
}

/**
 * Durum düğmeleri (`.st`): açık zeminli 12 köşeli kutuda yan yana küçük düğmeler; seçili olan kendi renginde dolar
 * (Geldi yeşil, Gelmedi kırmızı, İzinli sarı).
 */
@Composable
private fun StatusSegments(options: List<AttendanceStatus>, selected: AttendanceStatus, enabled: Boolean, onSelect: (AttendanceStatus) -> Unit) {
    val t = LocalSekerBulut.current
    // Kap beyaz ve ince kenarlı; seçili düğme dolu durum renginde ve tikli. Önceden kap da açık renkliydi, seçili
    // düğmeyle aynı tona karışıp hangisinin seçili olduğu seçilemiyordu.
    Row(
        Modifier.alpha(if (enabled) 1f else 0.5f)
            .background(t.surface, RoundedCornerShape(12.dp)).border(1.5.dp, t.line, RoundedCornerShape(12.dp)).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { option ->
            val on = option == selected
            val (fill, ink) = when (option) {
                AttendanceStatus.PRESENT -> t.ok to Color.White
                AttendanceStatus.ABSENT -> t.danger to Color.White
                else -> t.c2 to Color(0xFF2A2200)
            }
            val bg by animateColorAsState(if (on) fill else Color.Transparent, tween(300))
            val fg by animateColorAsState(if (on) ink else t.muted, tween(300))
            Box(
                Modifier
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(bg)
                    .selectable(on, enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.RadioButton) { onSelect(option) }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (on) KIcon(KI.Check, size = 14.dp, tint = fg)
                    Text(
                        when (option) {
                            AttendanceStatus.PRESENT -> AppText.classroomGeldi2()
                            AttendanceStatus.ABSENT -> AppText.classroomGelmedi()
                            else -> AppText.classroomIzinli()
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = fg,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
