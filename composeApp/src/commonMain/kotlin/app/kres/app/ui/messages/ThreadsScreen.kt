package app.kres.app.ui.messages

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.ClassroomRepository
import app.kres.app.data.repository.MessagesRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.ContentPadding
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.shared.model.GuardianLinkDto
import app.kres.shared.model.ParticipantDto
import app.kres.shared.model.ThreadDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Konuşma listesi ve yeni konuşma. Veli çocuğunu seçip öğretmenlere yazar; personel sınıfındaki bir çocuğu,
 * sonra o çocuğun velisini seçer. Konuşma zaten varsa yenisi açılmaz, var olan açılır.
 */
class ThreadsViewModel(
    private val messages: MessagesRepository,
    private val classroom: ClassroomRepository,
    private val access: Access,
) : ViewModel() {

    /** Yeni konuşma penceresinin adımları. */
    sealed interface Picker {
        data object Closed : Picker
        data class Child(val children: LoadState<List<ParticipantDto>>) : Picker
        data class Guardian(val child: ParticipantDto, val guardians: LoadState<List<GuardianLinkDto>>) : Picker
    }

    data class UiState(
        val threads: LoadState<List<ThreadDto>> = LoadState.Loading,
        val picker: Picker = Picker.Closed,
        val opened: ThreadDto? = null,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            val result = loadState { messages.threads() }
            _state.update { it.copy(threads = result) }
        }
    }

    fun startNew() {
        if (access.isGuardian) {
            _state.update { it.copy(picker = Picker.Child(LoadState.Ready(access.children))) }
            return
        }
        _state.update { it.copy(picker = Picker.Child(LoadState.Loading)) }
        viewModelScope.launch {
            val result = loadState { access.groups.flatMap { classroom.participants(it.id) }.sortedBy { it.firstName } }
            _state.update { it.copy(picker = Picker.Child(result)) }
        }
    }

    fun childChosen(child: ParticipantDto) {
        if (access.isGuardian) return open(child.id, guardianId = null)
        _state.update { it.copy(picker = Picker.Guardian(child, LoadState.Loading)) }
        viewModelScope.launch {
            val result = loadState { messages.guardiansOf(child.id) }
            _state.update { it.copy(picker = Picker.Guardian(child, result)) }
        }
    }

    fun guardianChosen(child: ParticipantDto, guardian: GuardianLinkDto) = open(child.id, guardian.userId)

    private fun open(participantId: String, guardianId: String?) {
        viewModelScope.launch {
            attempt { messages.open(participantId, guardianId) }
                .onSuccess { thread -> _state.update { it.copy(picker = Picker.Closed, opened = thread) } }
                .onFailure { e -> _state.update { it.copy(picker = Picker.Closed, message = e.userMessage()) } }
        }
    }

    fun closePicker() = _state.update { it.copy(picker = Picker.Closed) }
    fun openedHandled() = _state.update { it.copy(opened = null) }
    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
fun ThreadsScreen(container: AppContainer, access: Access, onBack: () -> Unit, onOpenThread: (ThreadDto) -> Unit) {
    val vm = viewModel { ThreadsViewModel(container.messagesRepository, container.classroomRepository, access) }
    val state by vm.state.collectAsStateWithLifecycle()
    // Konuşmadan dönünce okunmamış sayıları tazelemek için her açılışta yüklenir.
    LaunchedEffect(Unit) { vm.load() }
    state.opened?.let { thread ->
        LaunchedEffect(thread.id) {
            vm.openedHandled()
            onOpenThread(thread)
        }
    }

    Page(
        title = AppText.commonMesajlar(),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        floatingActionButton = {
            if (access.canStartThread) {
                ExtendedFloatingActionButton(
                    onClick = vm::startNew,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(if (access.isGuardian) AppText.messagesOgretmeneYaz() else AppText.messagesVeliyeYaz()) },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.threads, onRetry = vm::load) { threads ->
                LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = ContentPadding) {
                    if (threads.isEmpty()) item { EmptyState(AppText.messagesHenuzMesajYok()) }
                    items(threads, key = { it.id }) { thread ->
                        ThreadRow(thread, access) { onOpenThread(thread) }
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    when (val picker = state.picker) {
        ThreadsViewModel.Picker.Closed -> Unit
        is ThreadsViewModel.Picker.Child -> ChoiceDialog(
            title = AppText.messagesHangiCocukIcin(),
            options = picker.children,
            label = { "${it.firstName} ${it.lastName}" },
            onChoose = vm::childChosen,
            onDismiss = vm::closePicker,
        )
        is ThreadsViewModel.Picker.Guardian -> ChoiceDialog(
            title = AppText.messagesHangiVeli(picker.child.firstName),
            options = picker.guardians,
            label = { "${it.displayName} (${it.relation})" },
            empty = AppText.messagesBuCocugunKayitliVelisiYok(),
            onChoose = { vm.guardianChosen(picker.child, it) },
            onDismiss = vm::closePicker,
        )
    }
}

/** Başlık: veli için çocuğun adı, personel için "Veli · Çocuk". */
fun ThreadDto.titleFor(access: Access): String = if (access.isGuardian) participantName else "$guardianName · $participantName"

@Composable
private fun ThreadRow(thread: ThreadDto, access: Access, onClick: () -> Unit) {
    val unread = thread.unreadCount > 0
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(thread.participantName, photoUrl = null)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(thread.titleFor(access), fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal)
            thread.lastMessage?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            thread.lastMessageAt?.let {
                Text(Format.dateTime(it, access.timeZone), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (unread) Badge { Text("${thread.unreadCount}") }
    }
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: LoadState<List<T>>,
    label: (T) -> String,
    onChoose: (T) -> Unit,
    onDismiss: () -> Unit,
    empty: String = AppText.messagesSecilecekKimseYok(),
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Box(Modifier.heightIn(min = 80.dp, max = 420.dp)) {
                LoadStateView(options, onRetry = onDismiss) { items ->
                    if (items.isEmpty()) EmptyState(empty)
                    LazyColumn {
                        items(items) { item ->
                            Text(label(item), Modifier.fillMaxWidth().clickable { onChoose(item) }.padding(vertical = 12.dp))
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(AppText.commonVazgec()) } },
    )
}
