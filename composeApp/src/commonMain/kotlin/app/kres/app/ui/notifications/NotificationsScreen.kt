package app.kres.app.ui.notifications

import app.kres.app.ui.design.motion.PulseDot
import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.NotificationsRepository
import app.kres.app.session.Access
import app.kres.app.session.SessionManager
import app.kres.app.ui.common.BarAction
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.design.ChipRow
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.cardShadow
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.design.pressScale
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix
import app.kres.shared.model.NotificationDto
import app.kres.shared.model.NotificationType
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
fun NotificationsScreen(container: AppContainer, access: Access, onBack: (() -> Unit)?, onNavigate: (Any) -> Unit) {
    val vm = viewModel { NotificationsViewModel(container.notificationsRepository, container.session) }
    val state by vm.state.collectAsStateWithLifecycle()
    val zone = access.timeZone
    val unread = state.items.valueOrNull?.count { it.readAt == null } ?: 0
    // 0 tümü, 1 yalnızca okunmamışlar (ekranda süzülür; sunucuya gitmez).
    var filter by rememberSaveable { mutableIntStateOf(0) }

    Page(
        title = AppText.commonBildirimler(),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        subtitle = if (unread > 0) AppText.notificationsOkunmamis(unread) else null,
        headerColor = moduleColor(KI.Bell),
        actions = { BarAction(KI.Check, AppText.notificationsTumunuOkunduSay(), vm::markAllRead) },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.items, onRetry = vm::load, modifier = Modifier.padding(padding)) { items ->
                val shown = if (filter == 1) items.filter { it.readAt == null } else items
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
                    if (items.isNotEmpty()) {
                        item(key = "filter") {
                            ChipRow(Modifier.padding(bottom = 8.dp)) {
                                KChip(AppText.commonTumu(), selected = filter == 0, onClick = { filter = 0 }, role = androidx.compose.ui.semantics.Role.RadioButton)
                                KChip(AppText.notificationsOkunmamisFiltre(), selected = filter == 1, onClick = { filter = 1 }, role = androidx.compose.ui.semantics.Role.RadioButton)
                            }
                        }
                    }
                    if (shown.isEmpty()) item { EmptyState(AppText.notificationsBildirimYok()) }
                    items(shown, key = { it.id }) { item ->
                        NotificationTile(item, Format.dateTime(item.createdAt, zone)) {
                            vm.markRead(item)
                            notificationRoute(item, access)?.let(onNavigate)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Bildirim satırı (`.tile` + `.unread`): modül renginde ikon kutusu, üstte küçük tür satırı (bildirim başlığı,
 * marka koyusu), altında kalın metin; sağ üstte zaman. Okunmamışsa solda marka renginde nokta.
 */
@Composable
private fun NotificationTile(item: NotificationDto, time: String, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    val b = LocalBrand.current
    val unread = item.readAt == null
    val icon = notificationIcon(item)
    val cx = moduleColor(icon)
    val shape = RoundedCornerShape(KresDims.tile)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .cardShadow(shape, t.shadow)
            .clip(shape)
            .background(t.surface)
            .pressScale(0.98f, onClick),
    ) {
        if (unread) {
            // Okunmamış noktası çizildiğinde bir kez nabız atar (kutu halka için noktanın 2.4 katı; merkez yine 9 dp'de).
            PulseDot(Modifier.align(Alignment.CenterStart).offset(x = (-0.6).dp), size = 8.dp, color = b.brand)
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(46.dp).background(mix(cx, 0.20f, t.surface), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                KIcon(icon, size = 26.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(item.title, style = KresType.tileSub.copy(fontWeight = FontWeight.ExtraBold), color = b.ink)
                Text(
                    item.body,
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp, fontWeight = if (unread) FontWeight.ExtraBold else FontWeight.Bold),
                    color = t.ink,
                )
            }
            Text(time, style = KresType.tileSub, color = t.muted, modifier = Modifier.align(Alignment.Top))
        }
    }
}

/** Bildirim türünün ikonu (ve dolayısıyla modül rengi). */
private fun notificationIcon(item: NotificationDto): KI = when (NotificationType.fromWire(item.type)) {
    NotificationType.ANNOUNCEMENT -> KI.Ann
    NotificationType.EVENT -> KI.Event
    NotificationType.POLL -> KI.Poll
    NotificationType.ABSENCE -> KI.Cal
    NotificationType.MEDICATION_ADDED, NotificationType.MEDICATION_GIVEN -> KI.Med
    NotificationType.VACCINATION_ADDED -> KI.Vac
    NotificationType.HANDOVER -> KI.Pick
    NotificationType.MEDIA -> KI.Cam
    NotificationType.MESSAGE, NotificationType.CLASS_MESSAGE -> KI.Msg
    NotificationType.FEE_REMINDER -> KI.Fee
    NotificationType.INSTITUTION_NOTICE -> KI.Ann
    NotificationType.PRE_REGISTRATION -> KI.Form
    NotificationType.HEALTH_CARD -> KI.Health
    NotificationType.BULLETIN -> KI.News
    NotificationType.DOCUMENT -> KI.Doc
    NotificationType.APPROVAL -> KI.Okay
    NotificationType.CHILD_INVITE -> KI.Child
    null -> KI.Bell
}
