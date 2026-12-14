package app.kres.app.ui.polls

import app.kres.app.ui.design.motion.GrowBar
import app.kres.app.ui.design.motion.staggerDelay
import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.CommunityRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.AudiencePicker
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.PageFab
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
import app.kres.app.ui.design.KCheckbox
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KRadio
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.KDateField
import app.kres.app.ui.design.KTimeField
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.OptionBox
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.model.CreatePollRequest
import app.kres.shared.model.PollDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toInstant

/** Anketler. Veli oy verir (oyunu sonradan değiştirebilir), personel anket açar ve sonuçları görür. */
class PollsViewModel(private val community: CommunityRepository) : ViewModel() {
    data class UiState(
        val polls: LoadState<List<PollDto>> = LoadState.Loading,
        val busy: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(polls = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { community.polls() }
            _state.update { it.copy(polls = result) }
        }
    }

    fun vote(poll: PollDto, optionIds: List<String>) = mutate(AppText.pollsOyunuzKaydedildi()) { community.vote(poll.id, optionIds) }

    fun create(request: CreatePollRequest, onDone: () -> Unit) = mutate(AppText.pollsAnketYayinlandi(), onDone) { community.createPoll(request) }

    /** Bir anketi değiştiren işlem: sonuç listedeki eski kaydın yerine (ya da en başa) konur. */
    private fun mutate(successMessage: String, onDone: () -> Unit = {}, block: suspend () -> PollDto) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            attempt { block() }
                .onSuccess { updated ->
                    val current = _state.value.polls.valueOrNull.orEmpty()
                    val list = if (current.any { it.id == updated.id }) current.map { if (it.id == updated.id) updated else it } else listOf(updated) + current
                    _state.update { it.copy(polls = LoadState.Ready(list), busy = false, message = successMessage) }
                    onDone()
                }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
fun PollsScreen(container: AppContainer, access: Access, onBack: () -> Unit) {
    val vm = viewModel { PollsViewModel(container.communityRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }

    Page(
        title = AppText.commonAnketler(),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        headerColor = moduleColor(KI.Poll),
        floatingActionButton = {
            if (access.canCreatePoll) PageFab(AppText.pollsAnket(), { creating = true })
        },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.polls, onRetry = vm::load, modifier = Modifier.padding(padding)) { polls ->
                LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = KresDims.screen,
                        end = KresDims.screen,
                        top = padding.calculateTopPadding() + KresDims.screen,
                        bottom = padding.calculateBottomPadding() + 40.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(KresDims.gap),
                ) {
                    if (polls.isEmpty()) item { EmptyState(AppText.pollsHenuzAnketYok()) }
                    items(polls, key = { it.id }) { poll ->
                        PollCard(poll, access, busy = state.busy, onVote = { vm.vote(poll, it) })
                    }
                }
            }
        }
    }

    if (access.canCreatePoll) {
        PollSheet(access, visible = creating, busy = state.busy, onDismiss = { creating = false }, onCreate = { vm.create(it, onDone = { creating = false }) })
    }
}

/**
 * Soru kartı (`.card.q`): üstte küçük tür satırı (`.qn`), soru (17 başlık), seçenekler `.opt` kutularında
 * (tek seçimde yuvarlak, çok seçimde kare işaret). Sonuçlar görünürken her seçeneğin altında oy çubuğu.
 */
@Composable
private fun PollCard(poll: PollDto, access: Access, busy: Boolean, onVote: (List<String>) -> Unit) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val closed = poll.closesAt?.let { it < Clock.System.now() } == true
    val canVote = access.canVote && !closed
    var selection by remember(poll.myOptionIds) { mutableStateOf(poll.myOptionIds.toSet()) }
    val showResults = !access.isGuardian || poll.myOptionIds.isNotEmpty() || closed
    val totalVotes = poll.options.sumOf { it.votes }.coerceAtLeast(1)
    // Sonuçlar bu kart açıkken ilk kez görünürse (veli oy verince) çubuklar 0'dan yüzdelerine uzar.
    val resultsHiddenAtStart = remember(poll.id) { !showResults }

    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                listOfNotNull(poll.createdByName, if (poll.multipleChoice) AppText.pollsBirdenCokSecilebilir() else null).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold),
                color = b.ink,
                modifier = Modifier.weight(1f),
            )
            if (closed) Badge(AppText.pollsKapandi(), BadgeKind.Neutral)
        }
        Text(
            poll.question,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
            color = t.ink,
            modifier = Modifier.semantics { heading() },
        )
        Note(
            listOfNotNull(
                poll.closesAt?.let { AppText.pollsSon(Format.dateTime(it, access.timeZone)) },
                AppText.pollsKisiOyVerdi(poll.totalVoters),
            ).joinToString(" · "),
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            poll.options.forEachIndexed { index, option ->
                val checked = option.id in selection
                val toggle = {
                    selection = when {
                        !poll.multipleChoice -> setOf(option.id)
                        checked -> selection - option.id
                        else -> selection + option.id
                    }
                }
                OptionBox(selected = checked) {
                    Column(Modifier.padding(vertical = if (showResults) 6.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                when {
                                    !canVote -> Text(
                                        option.text,
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                        color = t.ink,
                                        modifier = Modifier.heightIn(min = 40.dp).padding(vertical = 9.dp),
                                    )
                                    poll.multipleChoice -> KCheckbox(option.text, checked, onCheckedChange = { toggle() }, modifier = Modifier.fillMaxWidth())
                                    else -> KRadio(option.text, checked, onClick = toggle, modifier = Modifier.fillMaxWidth())
                                }
                            }
                            if (showResults) Text("${option.votes}", style = MaterialTheme.typography.labelLarge, color = t.ink)
                        }
                        if (showResults) {
                            GrowBar(
                                option.votes.toFloat() / totalVotes,
                                Modifier.padding(bottom = 6.dp),
                                delayMillis = staggerDelay(index),
                                animateOnAppear = resultsHiddenAtStart,
                            )
                        }
                    }
                }
            }
        }
        if (canVote) {
            KButton(
                if (poll.myOptionIds.isEmpty()) AppText.pollsOyVer() else AppText.pollsOyumuDegistir(),
                onClick = { onVote(selection.toList()) },
                enabled = !busy && selection.isNotEmpty() && selection != poll.myOptionIds.toSet(),
                fill = true,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Yeni anket: alt sayfada hedef, soru, seçenekler ve "birden çok seçilebilsin". */
@Composable
private fun PollSheet(access: Access, visible: Boolean, busy: Boolean, onDismiss: () -> Unit, onCreate: (CreatePollRequest) -> Unit) {
    var question by remember { mutableStateOf("") }
    var options by remember { mutableStateOf(listOf("", "")) }
    var multiple by remember { mutableStateOf(false) }
    var groupId by remember { mutableStateOf(access.defaultAudience()) }
    // İsteğe bağlı kapanış: gün seçilmezse anket elle kapatılana kadar açık kalır; saat seçilmezse gün sonunda kapanır.
    var closeDate by remember { mutableStateOf<LocalDate?>(null) }
    var closeTime by remember { mutableStateOf<LocalTime?>(null) }
    // Her açılışta boş formla başlar.
    LaunchedEffect(visible) {
        if (visible) {
            question = ""
            options = listOf("", "")
            multiple = false
            groupId = access.defaultAudience()
            closeDate = null
            closeTime = null
        }
    }
    val filled = options.map { it.trim() }.filter { it.isNotEmpty() }
    val closesAt = closeDate?.let { LocalDateTime(it, closeTime ?: LocalTime(23, 59)).toInstant(access.timeZone) }
    val closesValid = closesAt == null || closesAt > Clock.System.now()

    KSheet(visible = visible, onDismiss = onDismiss, title = AppText.pollsYeniAnket()) {
        AudiencePicker(access, groupId, onChange = { groupId = it })
        KField(question, { question = it }, label = AppText.pollsSoru())
        options.forEachIndexed { index, text ->
            KField(
                value = text,
                onValueChange = { value -> options = options.toMutableList().also { it[index] = value } },
                label = AppText.pollsSecenek(index + 1),
            )
        }
        KButton(AppText.pollsSecenekEkle(), onClick = { options = options + "" }, kind = ButtonKind.Secondary, icon = KI.Plus, fill = true)
        KCheckbox(AppText.pollsBirdenCokSecilebilsin(), multiple, onCheckedChange = { multiple = it })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KDateField(
                closeDate, { closeDate = it },
                label = AppText.v2formsKapanisIstegeBagli(),
                min = access.today(),
                onClear = { closeDate = null; closeTime = null },
                modifier = Modifier.weight(1f),
            )
            if (closeDate != null) {
                KTimeField(
                    closeTime, { closeTime = it },
                    label = AppText.v2formsSaat(),
                    optional = true,
                    error = if (closesValid) null else AppText.designGecersizDeger(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
        KButton(
            AppText.commonYayinla(),
            onClick = { onCreate(CreatePollRequest(question.trim(), filled, multiple, groupId, closesAt = closesAt)) },
            enabled = question.isNotBlank() && filled.size >= 2 && closesValid,
            loading = busy,
            fill = true,
        )
        KButton(AppText.commonVazgec(), onClick = onDismiss, kind = ButtonKind.Text, fill = true)
    }
}
