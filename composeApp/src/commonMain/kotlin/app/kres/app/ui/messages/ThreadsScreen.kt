package app.kres.app.ui.messages

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.PageFab
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Illustration
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Loader
import app.kres.app.ui.design.StateMessage
import app.kres.app.ui.design.Tile
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.KIcon
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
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
            // Mesajlar modülü kapalıysa yöneticiye yalnızca Platform Yönetimi konuşmaları gelir.
            val result = loadState { if (access.showMessages) messages.threads() else messages.platformThreads() }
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
    val unread = state.threads.valueOrNull?.sumOf { it.unreadCount } ?: 0

    Page(
        title = AppText.commonMesajlar(),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        subtitle = if (unread > 0) AppText.notificationsOkunmamis(unread) else null,
        headerColor = moduleColor(KI.Msg),
        floatingActionButton = {
            if (access.canStartThread) {
                PageFab(if (access.isGuardian) AppText.messagesOgretmeneYaz() else AppText.messagesVeliyeYaz(), vm::startNew)
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.threads, onRetry = vm::load, modifier = Modifier.padding(padding)) { threads ->
                LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = KresDims.screen,
                        end = KresDims.screen,
                        top = padding.calculateTopPadding() + KresDims.screen,
                        bottom = padding.calculateBottomPadding() + 40.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (threads.isEmpty()) item { EmptyState(AppText.messagesHenuzMesajYok()) }
                    items(threads, key = { it.id }) { thread ->
                        ThreadRow(thread, access) { onOpenThread(thread) }
                    }
                }
            }
        }
    }

    // Kapanırken içerik kaybolmasın diye son seçici hatırlanır.
    var lastPicker by remember { mutableStateOf<ThreadsViewModel.Picker>(ThreadsViewModel.Picker.Closed) }
    if (state.picker != ThreadsViewModel.Picker.Closed) lastPicker = state.picker
    when (val picker = lastPicker) {
        ThreadsViewModel.Picker.Closed -> Unit
        is ThreadsViewModel.Picker.Child -> ChoiceSheet(
            visible = state.picker != ThreadsViewModel.Picker.Closed,
            title = AppText.messagesHangiCocukIcin(),
            options = picker.children,
            label = { "${it.firstName} ${it.lastName}" },
            leading = { Avatar("${it.firstName} ${it.lastName}", it.photoUrl, size = 46) },
            onChoose = vm::childChosen,
            onDismiss = vm::closePicker,
        )
        is ThreadsViewModel.Picker.Guardian -> ChoiceSheet(
            visible = state.picker != ThreadsViewModel.Picker.Closed,
            title = AppText.messagesHangiVeli(picker.child.firstName),
            options = picker.guardians,
            label = { "${it.displayName} (${it.relation})" },
            leading = { Avatar(it.displayName, photoUrl = null, size = 46) },
            empty = AppText.messagesBuCocugunKayitliVelisiYok(),
            onChoose = { vm.guardianChosen(picker.child, it) },
            onDismiss = vm::closePicker,
        )
    }
}

/**
 * Başlık: veli için çocuğun adı, personel için "Veli · Çocuk"; personel ↔ personel konuşmasında karşıdaki kişi;
 * Platform Yönetimi'nin konuşmasında "Platform · Sistem mesajı" (kurum duyurularıyla karışmasın).
 */
fun ThreadDto.titleFor(access: Access): String = when {
    platform -> AppText.messagesPlatformBaslik()
    direct -> peerName.orEmpty()
    access.isGuardian -> participantName
    else -> "$guardianName · $participantName"
}

/**
 * Konuşma satırı (`.tile`): yüz, başlık, son mesaj; sağda saat ve okunmamış sayısı. Platform konuşmasında yüz yerine
 * sistem simgesi ve "Sistem mesajı" rozeti.
 */
@Composable
private fun ThreadRow(thread: ThreadDto, access: Access, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val unread = thread.unreadCount > 0
    Tile(
        title = thread.titleFor(access),
        subtitle = thread.lastMessage?.let { preview(it) },
        leading = {
            if (thread.platform) PlatformMark()
            else Avatar(if (thread.direct) thread.peerName.orEmpty() else thread.participantName, photoUrl = null, size = 46)
        },
        end = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (thread.platform) Badge(AppText.messagesSistemMesaji(), BadgeKind.Info)
                thread.lastMessageAt?.let {
                    Text(Format.dateTime(it, access.timeZone), style = MaterialTheme.typography.bodySmall, color = t.muted)
                }
                if (unread) {
                    Text(
                        "${thread.unreadCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = b.onBrand,
                        modifier = Modifier.background(b.brand, RoundedCornerShape(percent = 50)).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        },
        showChevron = false,
        onClick = onClick,
    )
}

/** Platform Yönetimi'nin işareti: kişi yüzü yerine sistem (dişli) simgesi, marka renginde yumuşak kutuda. */
@Composable
internal fun PlatformMark(size: Int = 46) {
    val b = LocalBrand.current
    Box(
        Modifier.size(size.dp).background(b.soft, RoundedCornerShape((size / 3).dp)).semantics { contentDescription = AppText.messagesSistemMesaji() },
        contentAlignment = Alignment.Center,
    ) { KIcon(KI.Gear, size = (size * 0.56f).dp, color = b.ink) }
}

/** Satır alt metni tek satıra sığsın: ilk satır, en çok [PREVIEW] karakter. */
private fun preview(text: String): String {
    val line = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: text.trim()
    return if (line.length > PREVIEW) line.take(PREVIEW).trimEnd() + "…" else line
}

private const val PREVIEW = 60

/** Yeni konuşmada çocuk / veli seçimi: alt sayfada satırlar. */
@Composable
private fun <T> ChoiceSheet(
    visible: Boolean,
    title: String,
    options: LoadState<List<T>>,
    label: (T) -> String,
    leading: @Composable (T) -> Unit,
    onChoose: (T) -> Unit,
    onDismiss: () -> Unit,
    empty: String = AppText.messagesSecilecekKimseYok(),
) {
    KSheet(visible = visible, onDismiss = onDismiss, title = title) {
        // Alt sayfa kendisi kayar; içine kayan liste (LoadStateView'in hata görünümü dahil) konmaz.
        when (options) {
            LoadState.Loading -> Loader()
            is LoadState.Failed -> StateMessage(Illustration.Error, AppText.designBirSorunOldu(), options.message)
            is LoadState.Ready -> {
                if (options.value.isEmpty()) EmptyState(empty)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    options.value.forEach { item ->
                        Tile(title = label(item), leading = { leading(item) }, onClick = { onChoose(item) })
                    }
                }
            }
        }
        KButton(AppText.commonVazgec(), onDismiss, kind = ButtonKind.Neutral, fill = true)
    }
}
