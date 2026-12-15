package app.kres.app.ui.feed

import app.kres.app.ui.design.moduleColor
import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.Clock
import app.kres.app.ui.design.Tile
import app.kres.app.data.repository.ClassroomRepository
import app.kres.app.data.repository.MediaRepository
import app.kres.app.data.repository.PickedFile
import app.kres.app.session.Access
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.design.motion.motionItem
import app.kres.app.ui.design.motion.rememberArrivals
import app.kres.app.ui.design.motion.rememberIsNew
import app.kres.app.ui.design.motion.springInFromTop
import app.kres.app.ui.common.ErrorState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.ChipRow
import app.kres.app.ui.design.FieldLabel
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.Loader
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.pressScale
import app.kres.app.ui.media.PlayBadge
import app.kres.app.ui.media.rememberMediaPicker
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.model.MediaDto
import app.kres.shared.model.MediaKind
import app.kres.shared.model.ParticipantDto
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Fotoğraf ve video akışı (sayfalı). Personel sınıfa göre süzebilir ve yükleme yapabilir;
 * veli yalnızca kendi çocuğunun etiketli olduğu medyayı görür (sunucu süzer).
 */
class MediaFeedViewModel(
    private val media: MediaRepository,
    private val classroom: ClassroomRepository,
) : ViewModel() {
    data class UiState(
        val groupId: String? = null,
        val items: List<MediaDto> = emptyList(),
        val nextCursor: String? = null,
        val firstPageError: String? = null,
        val loading: Boolean = false,
        /** Yeni gönderi formu açık (Gönderiler'in düğmesi) ya da albüme ekleme formu açık ([composeToAlbum]). */
        val composing: Boolean = false,
        val composeToAlbum: Boolean = false,
        /** Formda seçilen dosya (henüz seçilmediyse null). */
        val draft: PickedFile? = null,
        val draftChildren: LoadState<List<ParticipantDto>> = LoadState.Loading,
        val uploading: Boolean = false,
        val message: String? = null,
        /** Çekip yenile sürüyor: liste ekranda kalır. */
        val pullRefreshing: Boolean = false,
    ) {
        val hasMore: Boolean get() = nextCursor != null
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun selectGroup(groupId: String?) {
        _state.update { it.copy(groupId = groupId) }
        refresh()
    }

    fun refresh() {
        _state.update { it.copy(items = emptyList(), nextCursor = null, firstPageError = null) }
        loadMore(first = true)
    }

    /** Çekip yenile: liste görünür kalır; ilk sayfa gelince yerine konur (yeni fotoğraflar başta). */
    fun pullRefresh() {
        val s = _state.value
        if (s.pullRefreshing || s.loading) return
        _state.update { it.copy(pullRefreshing = true) }
        viewModelScope.launch {
            attempt { media.page(s.groupId, null) }
                .onSuccess { page -> _state.update { it.copy(items = page.items, nextCursor = page.nextCursor, firstPageError = null, pullRefreshing = false) } }
                .onFailure { e -> _state.update { it.copy(pullRefreshing = false, message = e.userMessage()) } }
        }
    }

    /** Listenin sonuna gelindiğinde bir sonraki sayfayı ister. */
    fun loadMore(first: Boolean = false) {
        val s = _state.value
        if (s.loading || (!first && !s.hasMore)) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            attempt { media.page(s.groupId, if (first) null else s.nextCursor) }
                .onSuccess { page ->
                    _state.update { it.copy(items = it.items + page.items, nextCursor = page.nextCursor, loading = false) }
                }
                .onFailure { e ->
                    _state.update {
                        if (first) it.copy(loading = false, firstPageError = e.userMessage())
                        else it.copy(loading = false, message = e.userMessage())
                    }
                }
        }
    }

    // ---- Yükleme ----

    /** Yeni gönderi ya da albüme ekleme formunu açar; dosya formun içinden seçilir. */
    fun openComposer(groupId: String, toAlbum: Boolean) {
        _state.update { it.copy(composing = true, composeToAlbum = toAlbum, draft = null) }
        loadDraftChildren(groupId)
    }

    /** Formda seçilen dosya. */
    fun pickFile(file: PickedFile) = _state.update { it.copy(draft = file) }

    fun loadDraftChildren(groupId: String) {
        _state.update { it.copy(draftChildren = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { classroom.participants(groupId) }
            _state.update { it.copy(draftChildren = result) }
        }
    }

    fun cancelUpload() = _state.update { it.copy(composing = false, draft = null) }

    fun upload(groupId: String, caption: String, participantIds: List<String>) {
        val file = _state.value.draft ?: return
        _state.update { it.copy(uploading = true) }
        viewModelScope.launch {
            attempt { media.upload(groupId, file, caption.trim().ifBlank { null }, participantIds) }
                .onSuccess { created ->
                    _state.update {
                        it.copy(items = listOf(created) + it.items, composing = false, draft = null, uploading = false, message = AppText.feedPaylasildiVelilereBildirimGitti())
                    }
                }
                .onFailure { e -> _state.update { it.copy(uploading = false, message = e.userMessage()) } }
        }
    }

    fun showMessage(text: String) = _state.update { it.copy(message = text) }
    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
internal fun MediaPart(
    container: AppContainer,
    access: Access,
    padding: PaddingValues,
    onOpenMedia: (MediaDto) -> Unit,
    setFab: (FeedFab?) -> Unit,
    showMessage: (String) -> Unit,
    albums: Boolean = false,
    album: String? = null,
    onAlbum: (String?) -> Unit = {},
) {
    val vm = viewModel { MediaFeedViewModel(container.mediaRepository, container.classroomRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val picker = rememberMediaPicker(onPicked = vm::pickFile, onError = vm::showMessage)
    val composeGroup by rememberUpdatedState(state.groupId ?: access.groups.firstOrNull()?.id)

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }
    // Gönderiler: yeni gönderi formu; Albümler: albüme fotoğraf ekleme formu. Dosya formun içinden seçilir.
    DisposableEffect(access.canUploadMedia, albums) {
        val label = if (albums) AppText.feedAlbumeFotografEkle() else AppText.feedYeniGonderi()
        setFab(if (access.canUploadMedia) FeedFab(label) { composeGroup?.let { vm.openComposer(it, toAlbum = albums) } } else null)
        onDispose { setFab(null) }
    }

    // Açıkken gelen fotoğraf (yükleme ya da yenileme) üstten yaylanarak girer; ilk sayfa yüklenirken hiçbiri yeni sayılmaz.
    val arrivals = rememberArrivals(if (state.loading && state.items.isEmpty()) null else state.items.map { it.id })
    val error = state.firstPageError
    if (error != null) {
        ErrorState(error, onRetry = vm::refresh, modifier = Modifier.padding(top = padding.calculateTopPadding()))
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = feedListPadding(padding), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (!access.isGuardian && access.groups.size > 1) {
                item {
                    // `.chips`: sınıfa göre süzme.
                    val options = listOf<String?>(null) + access.groups.map { it.id }
                    ChipRow {
                        options.forEach { id ->
                            KChip(
                                text = access.groups.firstOrNull { it.id == id }?.name ?: AppText.commonTumu(),
                                selected = id == state.groupId,
                                onClick = { vm.selectGroup(id) },
                                role = androidx.compose.ui.semantics.Role.RadioButton,
                            )
                        }
                    }
                }
            }
            // Albümler: yüklenen gönderiler aya göre gruplanır (sunucuda albüm yok; kaydırdıkça eski aylar gelir).
            val zone = access.timeZone
            fun MediaDto.monthKey() = createdAt.toLocalDateTime(zone).let { "${it.year}-${it.monthNumber.toString().padStart(2, '0')}" }
            if (albums && album == null) {
                val months = state.items.groupBy { it.monthKey() }
                items(months.keys.toList(), key = { "album/$it" }) { key ->
                    val list = months.getValue(key)
                    val (y, m) = key.split("-").map { it.toInt() }
                    Tile(
                        Format.month(y, m),
                        icon = KI.Gal,
                        subtitle = AppText.akisMedyaSayisi(list.size),
                        onClick = { onAlbum(key) },
                    )
                }
            } else {
                if (album != null) {
                    item(key = "album-head") {
                        val (y, m) = album.split("-").map { it.toInt() }
                        ChipRow { KChip(Format.month(y, m), selected = true, icon = KI.Gal, onClick = { onAlbum(null) }) }
                    }
                }
                val shown = if (album == null) state.items else state.items.filter { it.monthKey() == album }
                items(shown, key = { it.id }) { item ->
                    val fresh = arrivals.rememberIsNew(item.id)
                    MediaPost(item, access, onOpen = { onOpenMedia(item) }, modifier = motionItem().springInFromTop(fresh))
                }
            }
            item {
                when {
                    state.loading -> Loader()
                    state.hasMore -> {
                        // Bu öğe ekrana girdiğinde sonraki sayfa istenir (sonsuz kaydırma).
                        LaunchedEffect(state.items.size) { vm.loadMore() }
                    }
                    state.items.isEmpty() -> EmptyState(
                        if (access.isGuardian) AppText.feedCocugunuzunEtiketlendigiFotografHenuzYok() else AppText.feedHenuzPaylasimYok(),
                    )
                }
            }
        }
    }

    KSheet(
        visible = state.composing,
        onDismiss = { if (!state.uploading) vm.cancelUpload() },
        title = if (state.composeToAlbum) AppText.feedAlbumeFotografEkle() else AppText.feedYeniGonderi(),
    ) {
        if (access.groups.isEmpty()) return@KSheet
        UploadForm(
            access = access,
            file = state.draft,
            toAlbum = state.composeToAlbum,
            onPick = picker::launch,
            initialGroupId = state.groupId ?: access.groups.first().id,
            children = state.draftChildren,
            uploading = state.uploading,
            onGroupChange = vm::loadDraftChildren,
            onUpload = vm::upload,
        )
    }
}

/**
 * Akıştaki gönderi (`.card.post`): paylaşan ve zaman satırı, açıklama, 16:10 görsel (videoda ortada oynat
 * düğmesi), altta etiketlenen çocuklar. Görsele dokununca tam ekran açılır.
 */
@Composable
private fun MediaPost(item: MediaDto, access: Access, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    Card(modifier, padding = PaddingValues(0.dp), spacing = 0.dp) {
        Row(
            Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Avatar(item.uploadedByName, null, size = 40)
            Column(Modifier.weight(1f)) {
                Text(item.uploadedByName, style = MaterialTheme.typography.titleSmall, color = t.ink)
                Text(Format.dateTime(item.createdAt, access.timeZone), style = MaterialTheme.typography.bodySmall, color = t.muted)
            }
        }
        item.caption?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, color = t.ink, modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp))
        }
        // `.media`: 16:10, açık zemin.
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 10f).background(t.surface2).pressScale(0.99f, onOpen),
            contentAlignment = Alignment.Center,
        ) {
            val image = if (item.kind == MediaKind.PHOTO) item.url else item.thumbnailUrl
            if (image != null) {
                AsyncImage(model = image, contentDescription = item.caption, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                KIcon(KI.Video, size = 44.dp)
            }
            if (item.kind == MediaKind.VIDEO) PlayBadge()
        }
        // `.post-a`: etiketlenen çocuklar.
        if (item.taggedNames.isNotEmpty()) {
            Row(
                Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KIcon(KI.Child, size = 24.dp)
                Text(item.taggedNames.joinToString(", "), style = KresType.link, color = t.muted)
            }
        }
    }
}

/**
 * Yeni gönderi formu (`postnew`): fotoğraf/video seçimi, sınıf, açıklama ve fotoğraftaki çocuklar. Albüme eklerken
 * hangi albüme gideceği de yazılır (albümler aya göredir: yeni fotoğraf bu ayın albümüne girer). Velisi fotoğraf/video açık rızası
 * vermemiş çocuklar etiketlenemez (sunucu da reddeder); bu çocuklar seçilemez olarak gösterilir.
 */
@Composable
private fun UploadForm(
    access: Access,
    file: PickedFile?,
    toAlbum: Boolean,
    onPick: () -> Unit,
    initialGroupId: String,
    children: LoadState<List<ParticipantDto>>,
    uploading: Boolean,
    onGroupChange: (String) -> Unit,
    onUpload: (groupId: String, caption: String, participantIds: List<String>) -> Unit,
) {
    var groupId by remember { mutableStateOf(initialGroupId) }
    var caption by remember { mutableStateOf("") }
    var tagged by remember { mutableStateOf(setOf<String>()) }
    val t = LocalSekerBulut.current

    if (toAlbum) {
        val now = Clock.System.now().toLocalDateTime(access.timeZone)
        Note(AppText.feedAlbumuneEklenir(Format.month(now.year, now.monthNumber)))
    }
    if (file == null) {
        KButton(AppText.feedFotografVideoSec(), onClick = onPick, icon = KI.Cam, kind = ButtonKind.Neutral, fill = true)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KIcon(if (file.kind == MediaKind.VIDEO) KI.Video else KI.Cam, size = 28.dp)
            Text(
                AppText.feedKb(file.name, file.bytes.size / 1024),
                style = MaterialTheme.typography.bodyMedium,
                color = t.muted,
                modifier = Modifier.weight(1f),
            )
            KButton(AppText.akisDegistir(), onClick = onPick, kind = ButtonKind.Neutral, small = true)
        }
    }
    if (access.groups.size > 1) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            access.groups.forEach { group ->
                KChip(
                    text = group.name,
                    selected = group.id == groupId,
                    onClick = {
                        groupId = group.id
                        tagged = emptySet()
                        onGroupChange(group.id)
                    },
                    role = androidx.compose.ui.semantics.Role.RadioButton,
                )
            }
        }
    }
    KField(caption, { caption = it }, label = AppText.commonAciklama(), lines = 3)
    FieldLabel(AppText.feedKimlerVar())
    when (children) {
        LoadState.Loading -> Loader()
        is LoadState.Failed -> KButton(AppText.feedCocuklarYuklenemediTekrarDene(), { onGroupChange(groupId) }, kind = ButtonKind.Neutral, small = true)
        is LoadState.Ready -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            children.value.forEach { child ->
                KChip(
                    text = if (child.mediaConsent) child.firstName else AppText.feedIzinYok(child.firstName),
                    selected = child.id in tagged,
                    enabled = child.mediaConsent,
                    onClick = { tagged = if (child.id in tagged) tagged - child.id else tagged + child.id },
                )
            }
        }
    }
    // `.card.tint` + kilit: kimin göreceği.
    Card(tint = moduleColor(KI.Lock), padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KIcon(KI.Lock, size = 28.dp)
            Note(AppText.feedFotografYalnizcaEtiketlenenCocuklarinVelilerine(), Modifier.weight(1f))
        }
    }
    KButton(
        AppText.feedPaylas(),
        onClick = { onUpload(groupId, caption, tagged.toList()) },
        icon = KI.Check,
        fill = true,
        loading = uploading,
        enabled = file != null && tagged.isNotEmpty() && children.valueOrNull != null,
    )
}
