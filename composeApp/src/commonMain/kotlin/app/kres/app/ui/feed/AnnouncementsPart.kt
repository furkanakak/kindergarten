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
import app.kres.shared.model.AnnouncementReadReportDto
import app.kres.shared.model.AnnouncementReaderDto
import app.kres.app.data.network.ApiException
import app.kres.app.ui.design.Illustration
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KTabs
import app.kres.app.ui.design.Loader
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.StateMessage
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
        /** Okundu raporu açık olan duyuru (personel); null ise alt sayfa kapalı. */
        val readsFor: AnnouncementDto? = null,
        val reads: LoadState<AnnouncementReadReportDto> = LoadState.Loading,
    )

    /**
     * Gönderilmiş ya da gönderilmekte olan "gördü" bildirimleri. Gönderilemeyenler (çevrimdışı) [pendingSeen]'de
     * bekler; liste bir sonraki yüklenişinde ya da yenilenişinde yeniden gönderilir. Sunucu tekrarı yok sayar.
     */
    private val seenSent = mutableSetOf<String>()
    private val pendingSeen = mutableSetOf<String>()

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
            if (result is LoadState.Ready) retryPendingSeen()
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
            if (result is LoadState.Ready) retryPendingSeen()
        }
    }

    /**
     * Veli duyuruyu gördü: duyuru listesi metnin tamamını gösterdiği için kart ekrana gelince çağrılır. Her duyuru
     * için bir kez gönderilir; sunucu zaten gördü diyorsa ([AnnouncementDto.seenByMe]) hiç gönderilmez.
     */
    fun markSeen(item: AnnouncementDto) {
        if (item.seenByMe != false || !seenSent.add(item.id)) return
        send(item.id)
    }

    private fun send(id: String) {
        viewModelScope.launch {
            attempt { community.markAnnouncementSeen(id) }
                .onSuccess {
                    pendingSeen.remove(id)
                    _state.update { s ->
                        val list = s.items.valueOrNull ?: return@update s
                        s.copy(items = LoadState.Ready(list.map { if (it.id == id) it.copy(seenByMe = true) else it }))
                    }
                }
                .onFailure { e ->
                    // Sunucunun reddi (4xx: kitlede değil, duyuru silinmiş) kalıcıdır; ağ ve sunucu hatası yeniden denenir.
                    if (!(e is ApiException && e.status in 400..499)) pendingSeen.add(id)
                }
        }
    }

    private fun retryPendingSeen() = pendingSeen.toList().forEach(::send)

    /** Personel: duyurunun okundu raporunu açar (alt sayfa). */
    fun openReads(item: AnnouncementDto) {
        _state.update { it.copy(readsFor = item, reads = LoadState.Loading) }
        loadReads()
    }

    fun loadReads() {
        val item = _state.value.readsFor ?: return
        _state.update { it.copy(reads = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { community.announcementReads(item.id) }
            _state.update { s ->
                if (s.readsFor?.id != item.id) return@update s
                // Listedeki sayı da tazelenir.
                val report = result.valueOrNull
                val items = if (report == null) s.items else s.items.valueOrNull?.let { list ->
                    LoadState.Ready(list.map { if (it.id == item.id) it.copy(seenCount = report.seenCount, audienceCount = report.audienceCount) else it })
                } ?: s.items
                s.copy(reads = result, items = items)
            }
        }
    }

    fun closeReads() = _state.update { it.copy(readsFor = null) }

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
                // Liste duyurunun tamamını gösterir: kart velinin ekranına gelince "gördü" sayılır.
                if (access.isGuardian) LaunchedEffect(item.id) { vm.markSeen(item) }
                AnnouncementPost(item, access, fresh, motionItem().springInFromTop(fresh), onReads = { vm.openReads(item) })
            }
        }
    }

    KSheet(visible = state.readsFor != null, onDismiss = vm::closeReads, title = AppText.feedKimlerGordu()) {
        state.readsFor?.let { AnnouncementReadsContent(it, state.reads, access, onRetry = vm::loadReads) }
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
private fun AnnouncementPost(
    item: AnnouncementDto,
    access: Access,
    fresh: Boolean = false,
    modifier: Modifier = Modifier,
    onReads: () -> Unit = {},
) {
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
            // Personel: "12/20 gördü"; dokununca Gördü / Henüz görmedi listeleri.
            val seen = item.seenCount
            val audience = item.audienceCount
            if (!access.isGuardian && seen != null && audience != null) {
                val label = AppText.feedGorduAciklama(seen, audience)
                KChip(
                    AppText.feedGorduSayisi(seen, audience),
                    selected = false,
                    onClick = onReads,
                    icon = KI.Eye,
                    role = Role.Button,
                    modifier = Modifier.padding(top = 6.dp).testTag(AnnouncementTags.readsChip(item.id)).semantics { contentDescription = label },
                )
            }
        }
    }
}

/** Arayüz testlerinin bulduğu işaretler. */
object AnnouncementTags {
    fun readsChip(id: String) = "announcement-reads-$id"
    const val READER_ROW = "announcement-reader"
    const val SEARCH = "announcement-readers-search"
}

/**
 * Okundu raporu (alt sayfa): "Gördü" ve "Henüz görmedi" sekmeleri, arama, veli satırları (veli, çocuk, sınıf,
 * görme anı). Yüklenirken, hata verince ve liste boşken kendi hâli. Animasyonu yalnızca sekmelerin kayan hapı.
 */
@Composable
private fun AnnouncementReadsContent(
    item: AnnouncementDto,
    reads: LoadState<AnnouncementReadReportDto>,
    access: Access,
    onRetry: () -> Unit,
) {
    val t = LocalSekerBulut.current
    var tab by remember(item.id) { mutableStateOf(0) }
    var query by remember(item.id) { mutableStateOf("") }
    Text(item.title, style = MaterialTheme.typography.titleSmall, color = t.muted)
    when (reads) {
        LoadState.Loading -> Loader(AppText.feedYukleniyor(), Modifier.fillMaxWidth())
        is LoadState.Failed -> StateMessage(Illustration.Error, AppText.designBirSorunOldu(), reads.message) {
            KButton(AppText.commonTekrarDene(), onRetry, icon = null)
        }
        is LoadState.Ready -> {
            val report = reads.value
            if (report.audienceCount == 0) {
                Note(AppText.feedKitledeVeliYok())
                return
            }
            KTabs(
                listOf(AppText.feedGorduSekme(report.seen.size), AppText.feedHenuzGormediSekme(report.notSeen.size)),
                selected = tab,
                onSelect = { tab = it },
            )
            KField(query, { query = it }, label = AppText.feedOkurAra(), icon = KI.Search, modifier = Modifier.testTag(AnnouncementTags.SEARCH))
            val list = if (tab == 0) report.seen else report.notSeen
            val needle = query.trim().lowercase()
            val shown = if (needle.isEmpty()) list else list.filter { r ->
                (listOf(r.guardianName) + r.childNames + r.groupNames).any { it.lowercase().contains(needle) }
            }
            when {
                list.isEmpty() -> Note(if (tab == 0) AppText.feedHenuzKimseGormedi() else AppText.feedHerkesGordu(), center = true)
                shown.isEmpty() -> Note(AppText.feedAramaylaEslesenVeliYok(), center = true)
                else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    shown.forEach { ReaderRow(it, access) }
                }
            }
            Note(AppText.feedOkunduKurali())
        }
    }
}

@Composable
private fun ReaderRow(reader: AnnouncementReaderDto, access: Access) {
    val t = LocalSekerBulut.current
    Row(
        Modifier.fillMaxWidth().testTag(AnnouncementTags.READER_ROW).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Avatar(reader.guardianName, null, size = 36)
        Column(Modifier.weight(1f)) {
            Text(reader.guardianName, style = MaterialTheme.typography.titleSmall, color = t.ink)
            val details = (reader.childNames + reader.groupNames).joinToString(" · ")
            if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodySmall, color = t.muted)
        }
        reader.seenAt?.let {
            Text(AppText.feedGorduSaat(Format.dateTime(it, access.timeZone)), style = MaterialTheme.typography.bodySmall, color = t.muted)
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
