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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import app.kres.app.ui.design.KresDims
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
import app.kres.app.ui.media.LocalPickedFilesOverride
import app.kres.app.ui.media.MediaPickerLauncher
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.model.MediaDto
import app.kres.shared.model.MediaKind
import app.kres.shared.model.ParticipantDto
import app.kres.shared.model.PostDto
import app.kres.shared.model.UploadRules
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch


/**
 * Gönderiler (sayfalı). Her gönderide bir ya da birden fazla fotoğraf / video vardır. Personel sınıfa göre süzebilir
 * ve gönderi paylaşabilir; veli yalnızca çocuğunun sınıfına ve tüm okula giden gönderileri görür (sunucu süzer).
 */
class MediaFeedViewModel(
    private val media: MediaRepository,
    private val classroom: ClassroomRepository,
) : ViewModel() {
    data class UiState(
        val groupId: String? = null,
        val items: List<PostDto> = emptyList(),
        val nextCursor: String? = null,
        val firstPageError: String? = null,
        val loading: Boolean = false,
        /** Yeni gönderi formu açık (Gönderiler'in düğmesi) ya da albüme ekleme formu açık ([composeToAlbum]). */
        val composing: Boolean = false,
        val composeToAlbum: Boolean = false,
        /** Formda seçilen dosyalar, seçildiği sırayla. */
        val draft: List<PickedFile> = emptyList(),
        /** Kitle: seçilen sınıflar ya da tüm okul. */
        val audience: Set<String> = emptySet(),
        val wholeSchool: Boolean = false,
        /** Sınıfların çocukları (fotoğraf izni uyarısı için), sınıf kimliğine göre. */
        val classChildren: Map<String, LoadState<List<ParticipantDto>>> = emptyMap(),
        val uploading: Boolean = false,
        /** Yükleme sürerken (biten, toplam). */
        val progress: Pair<Int, Int>? = null,
        val message: String? = null,
        /** Çekip yenile sürüyor: liste ekranda kalır. */
        val pullRefreshing: Boolean = false,
    ) {
        val hasMore: Boolean get() = nextCursor != null
        val canShare: Boolean get() = draft.isNotEmpty() && (wholeSchool || audience.isNotEmpty()) && !uploading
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

    /** Çekip yenile: liste görünür kalır; ilk sayfa gelince yerine konur (yeni gönderiler başta). */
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

    // ---- Yeni gönderi ----

    /** Yeni gönderi ya da albüme ekleme formunu açar; [initialGroup] seçili gelir (yoksa kitle boş). */
    fun openComposer(initialGroup: String?, toAlbum: Boolean) {
        _state.update {
            it.copy(
                composing = true, composeToAlbum = toAlbum, draft = emptyList(), progress = null,
                audience = setOfNotNull(initialGroup), wholeSchool = false,
            )
        }
        initialGroup?.let { loadClassChildren(listOf(it)) }
    }

    /**
     * Seçilen dosyaları sona ekler. Sınırı aşan video ve gönderi başına en çok dosya sayısını aşanlar eklenmez;
     * kişiye nedeni söylenir.
     */
    fun addFiles(files: List<PickedFile>, videoMaxBytes: Long = UploadRules.VIDEO_MAX_BYTES) {
        if (files.isEmpty()) return
        val (fit, tooLarge) = files.partition { it.kind != MediaKind.VIDEO || it.bytes.size <= videoMaxBytes }
        val current = _state.value.draft
        val room = UploadRules.MAX_ITEMS - current.size
        val added = fit.take(room.coerceAtLeast(0))
        val message = when {
            tooLarge.isNotEmpty() -> AppText.feedVideoCokBuyuk(tooLarge.joinToString { it.name }, videoMaxBytes / 1024 / 1024)
            fit.size > added.size -> AppText.feedEnFazlaDosya(UploadRules.MAX_ITEMS)
            else -> null
        }
        _state.update { it.copy(draft = it.draft + added, message = message ?: it.message) }
    }

    fun removeFile(index: Int) = _state.update { s -> s.copy(draft = s.draft.filterIndexed { i, _ -> i != index }) }

    /** "Tüm okul" çipi: açılınca bütün sınıflar seçili görünür; kapanınca seçim temizlenir. */
    fun toggleWholeSchool(allGroups: List<String>) {
        val on = !_state.value.wholeSchool
        _state.update { it.copy(wholeSchool = on, audience = emptySet()) }
        if (on) loadClassChildren(allGroups)
    }

    /** Sınıf çipi. Tüm okul seçiliyken bir sınıfa dokunmak, o sınıf dışındaki bütün sınıfları seçili bırakır. */
    fun toggleGroup(groupId: String, allGroups: List<String>) {
        val s = _state.value
        val next = when {
            s.wholeSchool -> allGroups.toSet() - groupId
            groupId in s.audience -> s.audience - groupId
            else -> s.audience + groupId
        }
        _state.update { it.copy(wholeSchool = false, audience = next) }
        loadClassChildren(next.toList())
    }

    private fun loadClassChildren(groupIds: List<String>) {
        val missing = groupIds.filter { id -> _state.value.classChildren[id].let { it == null || it is LoadState.Failed } }
        missing.forEach { id ->
            _state.update { it.copy(classChildren = it.classChildren + (id to LoadState.Loading)) }
            viewModelScope.launch {
                val result = loadState { classroom.participants(id) }
                _state.update { it.copy(classChildren = it.classChildren + (id to result)) }
            }
        }
    }

    fun cancelUpload() = _state.update { it.copy(composing = false, draft = emptyList(), progress = null) }

    fun upload(caption: String) {
        val s = _state.value
        if (!s.canShare) return
        _state.update { it.copy(uploading = true, progress = 0 to s.draft.size) }
        viewModelScope.launch {
            attempt {
                media.upload(s.audience.toList(), s.wholeSchool, s.draft, caption.trim().ifBlank { null }) { done, total ->
                    _state.update { it.copy(progress = done to total) }
                }
            }
                .onSuccess { created ->
                    _state.update {
                        it.copy(
                            items = listOf(created) + it.items, composing = false, draft = emptyList(), uploading = false,
                            progress = null, message = AppText.feedPaylasildiVelilereBildirimGitti(),
                        )
                    }
                }
                .onFailure { e -> _state.update { it.copy(uploading = false, progress = null, message = e.userMessage()) } }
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
    val platformPicker = rememberMediaPicker(onPicked = { vm.addFiles(it) }, onError = vm::showMessage)
    val pickOverride = LocalPickedFilesOverride.current
    val picker = if (pickOverride != null) MediaPickerLauncher { vm.addFiles(pickOverride()) } else platformPicker
    // Form, süzülen sınıfla ya da kişinin tek sınıfıyla açılır (öğretmenin kendi sınıfı).
    val composeGroup by rememberUpdatedState(state.groupId ?: access.pickerGroups.singleOrNull()?.id)

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }
    // Gönderiler: yeni gönderi formu; Albümler: albüme fotoğraf ekleme formu. Dosyalar formun içinden seçilir.
    DisposableEffect(access.canUploadMedia, albums) {
        val label = if (albums) AppText.feedAlbumeFotografEkle() else AppText.feedYeniGonderi()
        setFab(if (access.canUploadMedia && access.groups.isNotEmpty()) FeedFab(label) { vm.openComposer(composeGroup, toAlbum = albums) } else null)
        onDispose { setFab(null) }
    }

    // Açıkken gelen gönderi (paylaşım ya da yenileme) üstten yaylanarak girer; ilk sayfa yüklenirken hiçbiri yeni sayılmaz.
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
            // Albümler: gönderiler aya göre gruplanır (sunucuda albüm yok; kaydırdıkça eski aylar gelir).
            val zone = access.timeZone
            fun PostDto.monthKey() = createdAt.toLocalDateTime(zone).let { "${it.year}-${it.monthNumber.toString().padStart(2, '0')}" }
            if (albums && album == null) {
                val months = state.items.groupBy { it.monthKey() }
                items(months.keys.toList(), key = { "album/$it" }) { key ->
                    val list = months.getValue(key)
                    val (y, m) = key.split("-").map { it.toInt() }
                    Tile(
                        Format.month(y, m),
                        icon = KI.Gal,
                        subtitle = AppText.akisMedyaSayisi(list.sumOf { it.media.size }),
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
                items(shown, key = { it.id }) { post ->
                    val fresh = arrivals.rememberIsNew(post.id)
                    PostCard(post, access, onOpen = onOpenMedia, modifier = motionItem().springInFromTop(fresh))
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
                        if (access.isGuardian) AppText.feedSinifindaGonderiYok() else AppText.feedHenuzGonderiYok(),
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
        PostForm(access = access, state = state, onPick = picker::launch, vm = vm)
    }
}

/**
 * Gönderi kartı (`.card.post`): paylaşan, zaman ve kitle satırı, açıklama, 16:10 medya alanı. Birden fazla
 * fotoğraf / video yana kaydırılır (sağ üstte "2/5"); videoda ortada oynat düğmesi. Dokununca tam ekran açılır.
 */
@Composable
private fun PostCard(post: PostDto, access: Access, onOpen: (MediaDto) -> Unit, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    Card(modifier, padding = PaddingValues(0.dp), spacing = 0.dp) {
        Row(
            Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Avatar(post.uploadedByName, null, size = 40)
            Column(Modifier.weight(1f)) {
                Text(post.uploadedByName, style = MaterialTheme.typography.titleSmall, color = t.ink)
                val audience = if (post.wholeSchool) AppText.feedTumOkul() else post.groupNames.joinToString(", ")
                val time = Format.dateTime(post.createdAt, access.timeZone)
                Text(if (audience.isBlank()) time else "$time · $audience", style = MaterialTheme.typography.bodySmall, color = t.muted)
            }
        }
        post.caption?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, color = t.ink, modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp))
        }
        if (post.media.isNotEmpty()) {
            val pager = rememberPagerState(pageCount = { post.media.size })
            // `.media`: 16:10, açık zemin.
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).background(t.surface2)) {
                HorizontalPager(pager, Modifier.fillMaxSize(), key = { post.media[it].id }) { page ->
                    val item = post.media[page]
                    Box(Modifier.fillMaxSize().pressScale(0.99f, { onOpen(item) }), contentAlignment = Alignment.Center) {
                        val image = if (item.kind == MediaKind.PHOTO) item.url else item.thumbnailUrl
                        if (image != null) {
                            AsyncImage(model = image, contentDescription = item.caption, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            KIcon(KI.Video, size = 44.dp)
                        }
                        if (item.kind == MediaKind.VIDEO) PlayBadge()
                    }
                }
                if (post.media.size > 1) {
                    Text(
                        AppText.feedSayfa(pager.currentPage + 1, post.media.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
        // Eski paylaşımlar: etiketlenen çocuklar (veliye yalnızca kendi çocukları).
        val tagged = post.media.flatMap { it.taggedNames }.distinct()
        if (tagged.isNotEmpty()) {
            Row(
                Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KIcon(KI.Child, size = 24.dp)
                Text(tagged.joinToString(", "), style = KresType.link, color = t.muted)
            }
        }
    }
}

/**
 * Yeni gönderi formu (`postnew`): birden fazla fotoğraf / video (sırasıyla, kaldırılabilir), kitle çipleri (sınıflar ve
 * yetkisi olana "Tüm okul") ve açıklama. Albüme eklerken hangi albüme gideceği de yazılır (albümler aya göredir).
 * Seçilen sınıflarda velisi fotoğraf izni vermemiş çocuklar varsa adları uyarı olarak gösterilir.
 */
@Composable
private fun PostForm(access: Access, state: MediaFeedViewModel.UiState, onPick: () -> Unit, vm: MediaFeedViewModel) {
    var caption by remember { mutableStateOf("") }
    val t = LocalSekerBulut.current
    val allGroups = access.groups.map { it.id }

    if (state.composeToAlbum) {
        val now = Clock.System.now().toLocalDateTime(access.timeZone)
        Note(AppText.feedAlbumuneEklenir(Format.month(now.year, now.monthNumber)))
    }
    if (state.draft.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.draft.forEachIndexed { index, file -> DraftThumb(file, index, onRemove = { vm.removeFile(index) }) }
        }
        Text(
            AppText.feedSeciliSayisi(state.draft.count { it.kind == MediaKind.PHOTO }, state.draft.count { it.kind == MediaKind.VIDEO }),
            style = MaterialTheme.typography.bodySmall,
            color = t.muted,
        )
    }
    if (state.draft.size < UploadRules.MAX_ITEMS) {
        KButton(
            if (state.draft.isEmpty()) AppText.feedFotografVideoSec() else AppText.feedDahaEkle(),
            onClick = onPick, icon = KI.Cam, kind = ButtonKind.Neutral, fill = true, enabled = !state.uploading,
        )
    }

    FieldLabel(AppText.feedKimeGidecek())
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (access.canBroadcastToOrganization) {
            KChip(AppText.feedTumOkul(), selected = state.wholeSchool, onClick = { vm.toggleWholeSchool(allGroups) }, modifier = Modifier.testTag("audience-all"))
        }
        access.groups.forEach { group ->
            KChip(
                text = group.name,
                selected = state.wholeSchool || group.id in state.audience,
                onClick = { vm.toggleGroup(group.id, allGroups) },
                modifier = Modifier.testTag("audience-${group.id}"),
            )
        }
    }
    KField(caption, { caption = it }, label = AppText.commonAciklama(), lines = 3)

    // KVKK: kitle sınıf düzeyinde; velisi fotoğraf izni vermemiş çocuklar gönderide gösterilmemeli.
    val targets = if (state.wholeSchool) allGroups else state.audience.toList()
    val withoutConsent = targets.flatMap { state.classChildren[it]?.valueOrNull.orEmpty() }.filter { !it.mediaConsent }.map { it.firstName }
    if (withoutConsent.isNotEmpty()) {
        Card(tint = moduleColor(KI.Health), padding = PaddingValues(12.dp)) {
            Note(AppText.feedIzinsizCocuklar(withoutConsent.joinToString(", ")))
        }
    }
    // `.card.tint` + kilit: kimin göreceği.
    Card(tint = moduleColor(KI.Lock), padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KIcon(KI.Lock, size = 28.dp)
            Note(if (state.wholeSchool) AppText.feedTumOkulunVelileri() else AppText.feedSecilenSiniflarinVelileri(), Modifier.weight(1f))
        }
    }
    state.progress?.let { (done, total) -> Note(AppText.feedYukleniyorSayi(done, total)) }
    KButton(
        AppText.feedPaylas(),
        onClick = { vm.upload(caption) },
        icon = KI.Check,
        fill = true,
        loading = state.uploading,
        enabled = state.canShare,
    )
}

/** Formdaki seçili dosya: fotoğrafın kendisi ya da video işareti; sağ üstte kaldır düğmesi. */
@Composable
private fun DraftThumb(file: PickedFile, index: Int, onRemove: () -> Unit) {
    val t = LocalSekerBulut.current
    Box(
        Modifier.size(84.dp).clip(RoundedCornerShape(KresDims.tile)).background(t.surface2).testTag("draft-$index"),
        contentAlignment = Alignment.Center,
    ) {
        if (file.kind == MediaKind.PHOTO) {
            AsyncImage(model = file.bytes, contentDescription = file.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                KIcon(KI.Video, size = 30.dp, contentDescription = file.name)
                Text(AppText.feedKb("", file.bytes.size / 1024).removePrefix(" · "), style = MaterialTheme.typography.labelSmall, color = t.muted)
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(4.dp).size(26.dp)
                .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                .pressScale(0.9f, onRemove)
                .semantics { contentDescription = AppText.feedKaldir() + " " + file.name },
            contentAlignment = Alignment.Center,
        ) {
            KIcon(KI.X, size = 14.dp, tint = Color.White)
        }
    }
}
