package app.kres.app.ui.feed

import app.kres.app.ui.design.KI
import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.CommunityRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.AudiencePicker
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.defaultAudience
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.motion.PulseDot
import app.kres.app.ui.design.motion.motionItem
import app.kres.app.ui.design.motion.rememberArrivals
import app.kres.app.ui.design.motion.rememberIsNew
import app.kres.app.ui.design.motion.springInFromTop
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.model.AnnouncementDto
import app.kres.shared.model.CreateAnnouncementRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AnnouncementsViewModel(private val community: CommunityRepository) : ViewModel() {
    data class UiState(
        val items: LoadState<List<AnnouncementDto>> = LoadState.Loading,
        val publishing: Boolean = false,
        val message: String? = null,
        /** Çekip yenile sürüyor: liste ekranda kalır. */
        val refreshing: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(items = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { community.announcements() }
            _state.update { it.copy(items = result) }
        }
    }

    /** Çekip yenile: liste görünür kalır, yeni gelenler başa eklenmiş olarak yerine konur. */
    fun refresh() {
        if (_state.value.refreshing) return
        _state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val result = loadState { community.announcements() }
            _state.update {
                val keep = result !is LoadState.Ready && it.items is LoadState.Ready
                it.copy(items = if (keep) it.items else result, refreshing = false)
            }
        }
    }

    /** Yayınlar; başarılıysa [onDone] çağrılır (form kapanır). */
    fun publish(request: CreateAnnouncementRequest, onDone: () -> Unit) {
        _state.update { it.copy(publishing = true) }
        viewModelScope.launch {
            attempt { community.createAnnouncement(request) }
                .onSuccess { created ->
                    val list = listOf(created) + _state.value.items.valueOrNull.orEmpty()
                    _state.update { it.copy(items = LoadState.Ready(list), publishing = false, message = AppText.feedDuyuruYayinlandi()) }
                    onDone()
                }
                .onFailure { e -> _state.update { it.copy(publishing = false, message = e.userMessage()) } }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
internal fun AnnouncementsPart(
    container: AppContainer,
    access: Access,
    padding: PaddingValues,
    setFab: (FeedFab?) -> Unit,
    showMessage: (String) -> Unit,
) {
    val vm = viewModel { AnnouncementsViewModel(container.communityRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    var composing by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }
    DisposableEffect(access.canPublish) {
        setFab(if (access.canPublish) FeedFab(AppText.feedDuyuru()) { composing = true } else null)
        onDispose { setFab(null) }
    }

    // Açıkken gelen duyuru (yayınlanan ya da yenilemeyle gelen) üstten yaylanarak girer, noktası bir kez nabız atar.
    val arrivals = rememberArrivals(state.items.valueOrNull?.map { it.id })
    LoadStateView(state.items, onRetry = vm::load, modifier = Modifier.padding(top = padding.calculateTopPadding())) { items ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = feedListPadding(padding), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (items.isEmpty()) item { EmptyState(AppText.feedHenuzDuyuruYok()) }
            items(items, key = { it.id }) { item ->
                val fresh = arrivals.rememberIsNew(item.id)
                AnnouncementPost(item, access, fresh, motionItem().springInFromTop(fresh))
            }
        }
    }

    KSheet(visible = composing, onDismiss = { composing = false }, title = AppText.feedYeniDuyuru()) {
        AnnouncementForm(
            access = access,
            busy = state.publishing,
            onPublish = { vm.publish(it, onDone = { composing = false }) },
        )
    }
}

/** Duyuru kartı (`.card.post`): yazan ve zaman satırı, başlık, metin, kime gittiği. */
@Composable
private fun AnnouncementPost(item: AnnouncementDto, access: Access, fresh: Boolean = false, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    Card(modifier, padding = PaddingValues(0.dp), spacing = 0.dp) {
        // `.post-h`: 40'lık yüz, ad (Baloo 15) ve soluk zaman.
        Row(
            Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Avatar(item.createdByName, null, size = 40)
            Column(Modifier.weight(1f)) {
                Text(item.createdByName, style = MaterialTheme.typography.titleSmall, color = t.ink)
                Text(Format.dateTime(item.createdAt, access.timeZone), style = MaterialTheme.typography.bodySmall, color = t.muted)
            }
            if (fresh) PulseDot()
            Badge(item.groupName ?: AppText.commonTumKurum(), BadgeKind.Info)
        }
        Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium, color = t.ink, modifier = Modifier.semantics { heading() })
            Text(item.body, style = MaterialTheme.typography.bodyLarge, color = t.ink)
        }
    }
}

/** Yeni duyuru formu (`annnew`): başlık, metin, kime; altta tam genişlik "Yayınla". */
@Composable
private fun AnnouncementForm(
    access: Access,
    busy: Boolean,
    onPublish: (CreateAnnouncementRequest) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var groupId by remember { mutableStateOf(access.defaultAudience()) }
    KField(title, { title = it }, label = AppText.commonBaslik())
    KField(body, { body = it }, label = AppText.feedMetin(), lines = 4)
    AudiencePicker(access, groupId, onChange = { groupId = it })
    KButton(
        AppText.commonYayinla(),
        onClick = { onPublish(CreateAnnouncementRequest(title.trim(), body.trim(), groupId)) },
        icon = KI.Check,
        fill = true,
        loading = busy,
        enabled = title.isNotBlank() && body.isNotBlank(),
    )
}
