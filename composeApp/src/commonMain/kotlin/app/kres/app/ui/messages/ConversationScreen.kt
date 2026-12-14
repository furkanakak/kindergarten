package app.kres.app.ui.messages

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.cardShadow
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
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
    val t = LocalSekerBulut.current

    Page(
        title = title,
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        headerColor = moduleColor(KI.Msg),
    ) { padding ->
        // Liste başlığın altında kayar; yazma çubuğu listenin dışında, ekranın altına sabittir. Çubuk sistemin hareket
        // çubuğunun üstünde durur, klavye açılınca onunla birlikte yükselir (ikisinden büyük olanı kadar boşluk).
        val density = LocalDensity.current
        val keyboard = WindowInsets.ime.getBottom(density)
        Column(
            Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                LoadStateView(state.messages, onRetry = vm::refresh, modifier = Modifier.padding(top = padding.calculateTopPadding())) { items ->
                    val listState = rememberLazyListState()
                    // Yeni mesaj gelince ve klavye açılınca (liste kısalır) son mesaj görünür kalır.
                    LaunchedEffect(items.size) { if (items.isNotEmpty()) listState.animateScrollToItem(items.lastIndex) }
                    LaunchedEffect(keyboard) { if (keyboard > 0 && items.isNotEmpty()) listState.scrollToItem(items.lastIndex) }
                    LazyColumn(
                        Modifier.widthIn(max = 720.dp).fillMaxSize(),
                        state = listState,
                        contentPadding = PaddingValues(
                            start = KresDims.screen,
                            end = KresDims.screen,
                            top = padding.calculateTopPadding() + KresDims.screen,
                            bottom = 12.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (items.isEmpty()) item { EmptyState(AppText.messagesIlkMesajiYazin()) }
                        itemsIndexed(items, key = { _, m -> m.id }) { index, m ->
                            val day = m.createdAt.toLocalDateTime(access.timeZone).date
                            val previousDay = items.getOrNull(index - 1)?.createdAt?.toLocalDateTime(access.timeZone)?.date
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (day != previousDay) {
                                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        Text(
                                            Format.date(day),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = t.muted,
                                            modifier = Modifier.background(t.surface2, RoundedCornerShape(percent = 50)).padding(horizontal = 12.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                                Bubble(m, mine = m.senderId == myId, access = access)
                            }
                        }
                    }
                }
            }
            Composer(state.draft, state.sending, onChange = vm::draftChanged, onSend = vm::send)
        }
    }
}

/**
 * Mesaj balonu: kendi mesajı sağda marka renginde, karşı tarafınki solda yüzey renginde; ikisi de yumuşak gölgeli; köşelerden
 * biri (gönderenin tarafındaki alt köşe) daha az yuvarlak. En fazla satırın %82'si genişlikte.
 */
@Composable
private fun Bubble(message: MessageDto, mine: Boolean, access: Access) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val shape = if (mine) RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp) else RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp)
    val bg = if (mine) b.brand else t.surface
    val fg = if (mine) b.onBrand else t.ink
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier.widthIn(max = maxWidth * 0.82f)
                .cardShadow(shape, t.shadow)
                .clip(shape)
                .background(bg)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (!mine) Text(message.senderName, style = KresType.link, color = b.ink)
            Text(message.body, style = MaterialTheme.typography.bodyLarge, color = fg)
            Text(
                Format.time(message.createdAt, access.timeZone),
                Modifier.align(Alignment.End),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = fg.copy(alpha = 0.7f),
            )
        }
    }
}

/** Yazma çubuğu: alan ve yuvarlak gönder düğmesi; ekranın altına sabit. */
@Composable
private fun Composer(draft: String, sending: Boolean, onChange: (String) -> Unit, onSend: () -> Unit) {
    val t = LocalSekerBulut.current
    val canSend = draft.isNotBlank() && !sending
    Box(Modifier.fillMaxWidth().background(t.bg), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(start = KresDims.screen, end = KresDims.screen, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KField(
                value = draft,
                onValueChange = onChange,
                label = AppText.messagesMesajiniziYazin(),
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
            )
            KButton(
                text = null,
                onClick = onSend,
                // Düğmenin altındaki 6'lık "kalınlık" alanla ortalansın.
                modifier = Modifier.padding(top = 6.dp),
                icon = KI.Send,
                enabled = canSend,
                loading = sending,
                contentDescription = AppText.commonGonder(),
            )
        }
    }
}
