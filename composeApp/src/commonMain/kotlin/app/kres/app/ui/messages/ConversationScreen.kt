package app.kres.app.ui.messages

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.MessagesRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.shared.model.MessageDto
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.seconds

/**
 * Bir konuşmanın mesajları ve yazma alanı. Anlık bildirim (FCM) kurulana kadar ekran açıkken
 * [REFRESH] aralığıyla yenilenir; okumak konuşmayı sunucuda okundu işaretler.
 */
class ConversationViewModel(
    private val messages: MessagesRepository,
    private val threadId: String,
) : ViewModel() {
    data class UiState(
        val messages: LoadState<List<MessageDto>> = LoadState.Loading,
        val draft: String = "",
        val sending: Boolean = false,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            while (isActive) {
                refresh()
                delay(REFRESH)
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val result = loadState { messages.messages(threadId) }
            // Yenileme hatası, ekrandaki mesajları silmesin.
            if (result is LoadState.Ready || _state.value.messages !is LoadState.Ready) _state.update { it.copy(messages = result) }
        }
    }

    fun draftChanged(text: String) = _state.update { it.copy(draft = text.take(MAX_LENGTH)) }

    fun send() {
        val text = _state.value.draft.trim()
        if (text.isEmpty() || _state.value.sending) return
        _state.update { it.copy(sending = true) }
        viewModelScope.launch {
            attempt { messages.send(threadId, text) }
                .onSuccess { sent ->
                    val list = _state.value.messages.valueOrNull.orEmpty() + sent
                    _state.update { it.copy(messages = LoadState.Ready(list), draft = "", sending = false) }
                }
                .onFailure { e -> _state.update { it.copy(sending = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    companion object {
        val REFRESH = 15.seconds
        const val MAX_LENGTH = 4000
    }
}

@Composable
fun ConversationScreen(container: AppContainer, access: Access, threadId: String, title: String, onBack: () -> Unit) {
    val vm = viewModel(key = threadId) { ConversationViewModel(container.messagesRepository, threadId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val myId = access.me.user.id

    Page(title = title, onBack = onBack, message = state.message, onMessageShown = vm::messageShown) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    LoadStateView(state.messages, onRetry = vm::refresh) { items ->
                        val listState = rememberLazyListState()
                        LaunchedEffect(items.size) { if (items.isNotEmpty()) listState.animateScrollToItem(items.lastIndex) }
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            state = listState,
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (items.isEmpty()) item { EmptyState(AppText.messagesIlkMesajiYazin()) }
                            itemsIndexed(items, key = { _, m -> m.id }) { index, m ->
                                val day = m.createdAt.toLocalDateTime(access.timeZone).date
                                val previousDay = items.getOrNull(index - 1)?.createdAt?.toLocalDateTime(access.timeZone)?.date
                                if (day != previousDay) {
                                    Text(
                                        Format.date(day),
                                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                        textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Bubble(m, mine = m.senderId == myId, access = access)
                            }
                        }
                    }
                }
                Composer(state.draft, state.sending, onChange = vm::draftChanged, onSend = vm::send)
            }
        }
    }
}

@Composable
private fun Bubble(message: MessageDto, mine: Boolean, access: Access) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier.widthIn(max = 480.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (mine) colors.primary else colors.surfaceVariant)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            val onColor = if (mine) colors.onPrimary else colors.onSurfaceVariant
            if (!mine) Text(message.senderName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = onColor)
            Text(message.body, style = MaterialTheme.typography.bodyLarge, color = onColor)
            Text(
                Format.time(message.createdAt, access.timeZone),
                Modifier.align(Alignment.End),
                style = MaterialTheme.typography.labelSmall,
                color = onColor.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
private fun Composer(draft: String, sending: Boolean, onChange: (String) -> Unit, onSend: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Bottom) {
        OutlinedTextField(
            value = draft,
            onValueChange = onChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text(AppText.messagesMesajiniziYazin()) },
            maxLines = 5,
        )
        Spacer(Modifier.width(8.dp))
        FilledIconButton(onClick = onSend, enabled = draft.isNotBlank() && !sending) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = AppText.commonGonder())
        }
    }
}
