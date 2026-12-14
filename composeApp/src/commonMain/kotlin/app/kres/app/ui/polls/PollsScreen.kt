package app.kres.app.ui.polls

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.CommunityRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.AudiencePicker
import app.kres.app.ui.common.ContentPadding
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.SectionCard
import app.kres.app.ui.common.StatusPill
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.defaultAudience
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.theme.StatusColors
import app.kres.shared.model.CreatePollRequest
import app.kres.shared.model.PollDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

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
        floatingActionButton = {
            if (access.canCreatePoll) {
                ExtendedFloatingActionButton(
                    onClick = { creating = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(AppText.pollsAnket()) },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.polls, onRetry = vm::load) { polls ->
                LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = ContentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (polls.isEmpty()) item { EmptyState(AppText.pollsHenuzAnketYok()) }
                    items(polls, key = { it.id }) { poll ->
                        PollCard(poll, access, busy = state.busy, onVote = { vm.vote(poll, it) })
                    }
                }
            }
        }
    }

    if (creating) {
        PollDialog(access, busy = state.busy, onDismiss = { creating = false }, onCreate = { vm.create(it, onDone = { creating = false }) })
    }
}

@Composable
private fun PollCard(poll: PollDto, access: Access, busy: Boolean, onVote: (List<String>) -> Unit) {
    val closed = poll.closesAt?.let { it < Clock.System.now() } == true
    val canVote = access.canVote && !closed
    var selection by remember(poll.myOptionIds) { mutableStateOf(poll.myOptionIds.toSet()) }
    val showResults = !access.isGuardian || poll.myOptionIds.isNotEmpty() || closed
    val totalVotes = poll.options.sumOf { it.votes }.coerceAtLeast(1)

    SectionCard(
        title = poll.question,
        trailing = { if (closed) StatusPill(AppText.pollsKapandi(), StatusColors.neutral) },
    ) {
        Text(
            listOfNotNull(
                poll.createdByName,
                if (poll.multipleChoice) AppText.pollsBirdenCokSecilebilir() else null,
                poll.closesAt?.let { AppText.pollsSon(Format.dateTime(it, access.timeZone)) },
                AppText.pollsKisiOyVerdi(poll.totalVoters),
            ).joinToString(" · "),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        poll.options.forEach { option ->
            val checked = option.id in selection
            val toggle = {
                selection = when {
                    !poll.multipleChoice -> setOf(option.id)
                    checked -> selection - option.id
                    else -> selection + option.id
                }
            }
            Column(Modifier.fillMaxWidth().clickable(enabled = canVote, onClick = toggle).padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canVote) {
                        if (poll.multipleChoice) Checkbox(checked, onCheckedChange = { toggle() })
                        else RadioButton(checked, onClick = toggle)
                    }
                    Text(option.text, modifier = Modifier.weight(1f))
                    if (showResults) Text("${option.votes}", style = MaterialTheme.typography.labelLarge)
                }
                if (showResults) {
                    LinearProgressIndicator(
                        progress = { option.votes.toFloat() / totalVotes },
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    )
                }
            }
        }
        if (canVote) {
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { onVote(selection.toList()) },
                enabled = !busy && selection.isNotEmpty() && selection != poll.myOptionIds.toSet(),
            ) { Text(if (poll.myOptionIds.isEmpty()) AppText.pollsOyVer() else AppText.pollsOyumuDegistir()) }
        }
    }
}

@Composable
private fun PollDialog(access: Access, busy: Boolean, onDismiss: () -> Unit, onCreate: (CreatePollRequest) -> Unit) {
    var question by remember { mutableStateOf("") }
    var options by remember { mutableStateOf(listOf("", "")) }
    var multiple by remember { mutableStateOf(false) }
    var groupId by remember { mutableStateOf(access.defaultAudience()) }
    val filled = options.map { it.trim() }.filter { it.isNotEmpty() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(AppText.pollsYeniAnket()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AudiencePicker(access, groupId, onChange = { groupId = it })
                OutlinedTextField(question, { question = it }, label = { Text(AppText.pollsSoru()) }, modifier = Modifier.fillMaxWidth())
                options.forEachIndexed { index, text ->
                    OutlinedTextField(
                        value = text,
                        onValueChange = { value -> options = options.toMutableList().also { it[index] = value } },
                        label = { Text(AppText.pollsSecenek(index + 1)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TextButton(onClick = { options = options + "" }) { Text(AppText.pollsSecenekEkle()) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(multiple, onCheckedChange = { multiple = it })
                    Text(AppText.pollsBirdenCokSecilebilsin())
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(CreatePollRequest(question.trim(), filled, multiple, groupId)) },
                enabled = !busy && question.isNotBlank() && filled.size >= 2,
            ) { Text(AppText.commonYayinla()) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(AppText.commonVazgec()) } },
    )
}
