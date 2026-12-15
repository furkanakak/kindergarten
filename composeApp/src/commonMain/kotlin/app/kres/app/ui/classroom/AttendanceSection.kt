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
import app.kres.app.data.repository.ClassroomRepository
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
 * Yoklama. Öğretmen her çocuğu "Geldi" / "Gelmedi" olarak işaretler; değişiklikler yerelde tutulur ve
 * "Kaydet" ile tek istekte gönderilir. Velinin "gelmeyecek" bildirimi ve notu satırda görünür.
 */
class AttendanceViewModel(
    private val classroom: ClassroomRepository,
    private val groupId: String,
    private val date: LocalDate,
) : ViewModel() {
    data class UiState(
        val entries: LoadState<List<AttendanceEntryDto>> = LoadState.Loading,
        /** Kaydedilmemiş değişiklikler: çocuk → yeni durum. */
        val pending: Map<String, AttendanceStatus> = emptyMap(),
        val saving: Boolean = false,
        val message: String? = null,
    ) {
        fun statusOf(entry: AttendanceEntryDto): AttendanceStatus = pending[entry.participantId] ?: entry.status
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(entries = LoadState.Loading, pending = emptyMap()) }
        viewModelScope.launch {
            val result = loadState { classroom.attendance(groupId, date) }
            _state.update { it.copy(entries = result) }
        }
    }

    fun mark(entry: AttendanceEntryDto, status: AttendanceStatus) = _state.update { s ->
        val pending = if (status == entry.status) s.pending - entry.participantId else s.pending + (entry.participantId to status)
        s.copy(pending = pending)
    }

    /** Henüz işaretlenmemiş herkesi "geldi" yapar; veli bildirimi olanlara dokunmaz. */
    fun markRestPresent() {
        val entries = _state.value.entries.valueOrNull ?: return
        entries.filter { _state.value.statusOf(it) == AttendanceStatus.UNKNOWN }
            .forEach { mark(it, AttendanceStatus.PRESENT) }
    }

    fun save() {
        val pending = _state.value.pending
        if (pending.isEmpty()) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            attempt { classroom.saveAttendance(groupId, date, pending.map { (id, status) -> AttendanceMark(id, status) }) }
                .onSuccess { saved -> _state.update { it.copy(entries = LoadState.Ready(saved), pending = emptyMap(), saving = false, message = AppText.classroomYoklamaKaydedildi()) } }
                .onFailure { e -> _state.update { it.copy(saving = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
internal fun AttendanceSection(
    container: AppContainer,
    access: Access,
    groupId: String,
    date: LocalDate,
    dayEditable: Boolean,
    key: String,
    padding: PaddingValues,
    showMessage: (String) -> Unit,
    onBadges: (HeaderBadges) -> Unit,
) {
    val vm = viewModel(key = "attendance/$key") { AttendanceViewModel(container.classroomRepository, groupId, date) }
    val state by vm.state.collectAsStateWithLifecycle()
    val canMark = access.can(Api.saveAttendance) // servis görevlisi yalnızca görür
    // Geçmiş günde düğmeler görünür ama kapalıdır (gece yarısı geçince açık ekranda da kapanır).
    val editable = canMark && dayEditable

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }

    // Başlıktaki sayılar (artifact `att` › x): Geldi / Gelmedi / İzinli (veli bildirdi) / Bekleyen.
    val entries = state.entries.valueOrNull
    val counts = entries.orEmpty().groupingBy { state.statusOf(it) }.eachCount()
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
        val saveShown = editable && state.pending.isNotEmpty()
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = listPadding(padding, extraBottom = if (saveShown) 64.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!dayEditable) item { PastDayNote() }
                item {
                    val present = entries.count { state.statusOf(it) == AttendanceStatus.PRESENT }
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
                        if (canMark) {
                            KButton(AppText.classroomKalanlarGeldi(), vm::markRestPresent, kind = ButtonKind.Secondary, icon = KI.Check, small = true, enabled = editable)
                        }
                    }
                }
                if (entries.isEmpty()) item { EmptyState(AppText.classroomBuSiniftaKayitliCocukYok()) }
                items(entries, key = { it.participantId }) { entry ->
                    AttendanceRow(entry, state.statusOf(entry), canMark, editable, access.timeZone, onMark = { vm.mark(entry, it) })
                }
            }
            if (saveShown) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, bottom = padding.calculateBottomPadding() + 12.dp),
                ) {
                    KButton(
                        if (state.saving) AppText.classroomKaydediliyor() else AppText.classroomKaydet(state.pending.size),
                        vm::save,
                        icon = KI.Check,
                        fill = true,
                    )
                }
            }
        }
    }
}

/** Çocuk kartı (`.card.kid`): 46'lık yüz, ad ve durum satırı, sağda durum düğmeleri (`.st`). */
@Composable
private fun AttendanceRow(
    entry: AttendanceEntryDto,
    status: AttendanceStatus,
    canMark: Boolean,
    editable: Boolean,
    zone: TimeZone,
    onMark: (AttendanceStatus) -> Unit,
) {
    val t = LocalSekerBulut.current
    Card(padding = PaddingValues(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), spacing = 8.dp) {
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
