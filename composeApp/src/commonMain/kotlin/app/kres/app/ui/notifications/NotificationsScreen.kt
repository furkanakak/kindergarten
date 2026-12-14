package app.kres.app.ui.notifications

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.NotificationsRepository
import app.kres.app.session.Access
import app.kres.app.session.SessionManager
import app.kres.app.ui.common.ContentPadding
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.shared.model.NotificationDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

/**
 * Uygulama içi bildirimler. Okunanlar sunucuda işaretlenir ve "Daha" menüsündeki sayaç güncellenir.
 * Dokunulan bildirimin ilgili ekranı varsa ([notificationRoute]) oraya gidilir.
 */
class NotificationsViewModel(
    private val notifications: NotificationsRepository,
    private val session: SessionManager,
) : ViewModel() {
    data class UiState(
        val items: LoadState<List<NotificationDto>> = LoadState.Loading,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(items = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { notifications.list() }
            _state.update { it.copy(items = result) }
        }
    }

    fun markRead(item: NotificationDto) {
        if (item.readAt != null) return
        markLocally { if (it.id == item.id) it.copy(readAt = Clock.System.now()) else it }
        viewModelScope.launch { attempt { notifications.markRead(listOf(item.id)) } }
    }

    fun markAllRead() {
        viewModelScope.launch {
            attempt { notifications.markAllRead() }
                .onSuccess { markLocally { it.copy(readAt = it.readAt ?: Clock.System.now()) } }
                .onFailure { e -> _state.update { it.copy(message = e.userMessage()) } }
        }
    }

    private fun markLocally(transform: (NotificationDto) -> NotificationDto) {
        val list = _state.value.items.valueOrNull?.map(transform) ?: return
        _state.update { it.copy(items = LoadState.Ready(list)) }
        val unread = list.count { it.readAt == null }
        session.update { me -> me.copy(unreadNotifications = unread) }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
fun NotificationsScreen(container: AppContainer, access: Access, onBack: () -> Unit, onNavigate: (Any) -> Unit) {
    val vm = viewModel { NotificationsViewModel(container.notificationsRepository, container.session) }
    val state by vm.state.collectAsStateWithLifecycle()
    val zone = access.timeZone

    Page(
        title = AppText.commonBildirimler(),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        actions = { TextButton(onClick = vm::markAllRead) { Text(AppText.notificationsTumunuOkunduSay()) } },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.items, onRetry = vm::load) { items ->
                LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = ContentPadding) {
                    if (items.isEmpty()) item { EmptyState(AppText.notificationsBildirimYok()) }
                    items(items, key = { it.id }) { item ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                vm.markRead(item)
                                notificationRoute(item, access)?.let(onNavigate)
                            }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(
                                Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(
                                    if (item.readAt == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                ),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.title, fontWeight = if (item.readAt == null) FontWeight.SemiBold else FontWeight.Normal)
                                Text(item.body, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    Format.dateTime(item.createdAt, zone),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
