package app.kres.app.ui.homework

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import app.kres.app.AppContainer
import app.kres.app.data.repository.HomeworkRepository
import app.kres.app.data.repository.PickedFile
import app.kres.app.session.Access
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.BarAction
import app.kres.app.ui.common.ConfirmDialog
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
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.FieldLabel
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KCheckbox
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KDateField
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.KTabs
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.design.motion.GrowBar
import app.kres.app.ui.design.pressScale
import app.kres.app.ui.main.MediaViewerRoute
import app.kres.app.ui.media.rememberMediaPicker
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.api.HomeworkApi
import app.kres.shared.i18n.AppText
import app.kres.shared.i18n.HomeworkText
import app.kres.shared.model.CreateHomeworkRequest
import app.kres.shared.model.HomeworkChildDto
import app.kres.shared.model.HomeworkDto
import app.kres.shared.model.ImageRules
import app.kres.shared.model.ParticipantDto
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/*
 * Ödev takibi ekranları.
 * - Personel: Menü › Planlama › Ödevler. Liste kartında "12/20 yaptı"; yeni ödev sayfanın kendi "+" düğmesiyle (FAB).
 *   Ödeve dokununca ayrıntı: fotoğraflar ve "Yaptı / Henüz yapmadı" sekmeleri.
 * - Veli: Menü › <çocuğun adı> › Ödevler; bildirime dokununca doğrudan ödev açılır. Ayrıntıda çocuk başına "Yaptık" /
 *   "Geri al" ve isteğe bağlı fotoğraf.
 */

/** Ödev listesi. */
@Serializable data object HomeworkRoute

/** Ödev ayrıntısı. Başlık, ekran yüklenirken üstte görünsün diye taşınır. */
@Serializable data class HomeworkDetailRoute(val homeworkId: String, val title: String)

/** Ödevler görünür mü: kurumda modül açık, personelde modül açık (veliye modül denetimi yok). */
val Access.showHomework: Boolean get() = can(HomeworkApi.list)
val Access.canCreateHomework: Boolean get() = !isGuardian && can(HomeworkApi.create) && groups.isNotEmpty()
val Access.canMarkHomework: Boolean get() = isGuardian && can(HomeworkApi.markDone)

/** Kabuğa tek satırla eklenen ekranlar (bkz. MainShell). */
fun NavGraphBuilder.homeworkScreens(container: AppContainer, access: Access, navController: NavHostController) {
    composable<HomeworkRoute> {
        HomeworkScreen(
            container, access,
            onBack = { navController.popBackStack() },
            onOpen = { navController.navigate(HomeworkDetailRoute(it.id, it.title)) },
        )
    }
    composable<HomeworkDetailRoute> { entry ->
        val route = entry.toRoute<HomeworkDetailRoute>()
        HomeworkDetailScreen(
            container, access, route.homeworkId, route.title,
            onBack = { navController.popBackStack() },
            onOpenPhoto = { url, caption, subtitle -> navController.navigate(MediaViewerRoute(url, false, caption, "", subtitle)) },
        )
    }
}

/** Sunucunun kabul ettiği görsel mi (bkz. [ImageRules]); değilse kullanıcıya gösterilecek metin. */
internal fun imageProblem(file: PickedFile): String? = when {
    file.contentType !in ImageRules.contentTypes -> AppText.v2peopleYalnizcaFotograf()
    file.bytes.size > ImageRules.MAX_BYTES -> AppText.v2peopleFotografCokBuyuk((ImageRules.MAX_BYTES / 1024 / 1024).toString())
    else -> null
}

// ---------------------------------------------------------------------------------------------------------- liste

class HomeworkListViewModel(private val repo: HomeworkRepository) : ViewModel() {
    data class UiState(
        val items: LoadState<List<HomeworkDto>> = LoadState.Loading,
        val busy: Boolean = false,
        val message: String? = null,
        /** Yeni ödev formunda "seçili çocuklar" için sınıfın çocukları. */
        val children: LoadState<List<ParticipantDto>>? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Ekran her göründüğünde çağrılır (ayrıntıdan dönünce sayılar tazelensin); liste varsa yerinde yenilenir. */
    fun refresh() {
        if (_state.value.items !is LoadState.Ready) _state.update { it.copy(items = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { repo.list() }
            _state.update { current -> if (result is LoadState.Failed && current.items is LoadState.Ready) current else current.copy(items = result) }
        }
    }

    fun load() {
        _state.update { it.copy(items = LoadState.Loading) }
        refresh()
    }

    fun loadChildren(groupId: String) {
        _state.update { it.copy(children = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { repo.groupChildren(groupId).filter { it.active } }
            _state.update { it.copy(children = result) }
        }
    }

    fun create(request: CreateHomeworkRequest, photos: List<PickedFile>, onDone: () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            attempt { repo.create(request, photos) }
                .onSuccess { created ->
                    val list = listOf(created.copy(children = emptyList())) + _state.value.items.valueOrNull.orEmpty().filter { it.id != created.id }
                    _state.update { it.copy(items = LoadState.Ready(list), busy = false, message = HomeworkText.odevVerildi()) }
                    onDone()
                }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    fun showMessage(text: String) = _state.update { it.copy(message = text) }
    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
fun HomeworkScreen(container: AppContainer, access: Access, onBack: () -> Unit, onOpen: (HomeworkDto) -> Unit) {
    val vm = viewModel { HomeworkListViewModel(container.homeworkRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refresh() }

    Page(
        title = HomeworkText.odevler(),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        headerColor = moduleColor(KI.Form),
        floatingActionButton = {
            if (access.canCreateHomework) PageFab(HomeworkText.yeniOdev(), { creating = true })
        },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.items, onRetry = vm::load, modifier = Modifier.padding(padding)) { items ->
                LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = KresDims.screen,
                        end = KresDims.screen,
                        top = padding.calculateTopPadding() + KresDims.screen,
                        bottom = padding.calculateBottomPadding() + 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(KresDims.gap),
                ) {
                    if (items.isEmpty()) item { EmptyState(HomeworkText.henuzOdevYok()) }
                    items(items, key = { it.id }) { homework -> HomeworkCard(homework, access, onClick = { onOpen(homework) }) }
                }
            }
        }
    }

    if (access.canCreateHomework) {
        CreateHomeworkSheet(
            access,
            visible = creating,
            busy = state.busy,
            children = state.children,
            onLoadChildren = vm::loadChildren,
            onMessage = vm::showMessage,
            onDismiss = { creating = false },
            onCreate = { request, photos -> vm.create(request, photos, onDone = { creating = false }) },
        )
    }
}

/** Liste kartı: sınıf ve veren, başlık, teslim günü; personelde "12/20 yaptı" çubuğu, velide çocuk başına durum. */
@Composable
private fun HomeworkCard(homework: HomeworkDto, access: Access, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    Card(onClick = onClick, modifier = Modifier.testTag("homework-${homework.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                listOf(homework.groupName, homework.createdByName).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold),
                color = LocalBrand.current.ink,
                modifier = Modifier.weight(1f),
            )
            homework.dueDate?.let { Badge(HomeworkText.teslim(Format.date(it)), BadgeKind.Info) }
        }
        Text(
            homework.title,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
            color = t.ink,
            modifier = Modifier.semantics { heading() },
        )
        if (access.isGuardian) {
            homework.children.forEach { child ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(child.firstName, style = MaterialTheme.typography.bodyMedium, color = t.ink, modifier = Modifier.weight(1f))
                    StatusBadge(child.done)
                }
            }
        } else {
            CompletionBar(homework.doneCount, homework.targetCount)
        }
    }
}

@Composable
private fun StatusBadge(done: Boolean) {
    if (done) Badge(HomeworkText.yapildi(), BadgeKind.Ok) else Badge(HomeworkText.bekliyor(), BadgeKind.Warn)
}

/** "12/20 yaptı" ve dolan çubuk (hareket azaltılmışsa çubuk doğrudan yerinde). */
@Composable
private fun CompletionBar(done: Int, total: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            HomeworkText.yaptiSayisi(done, total),
            style = MaterialTheme.typography.labelLarge,
            color = LocalSekerBulut.current.ink,
        )
        GrowBar(if (total == 0) 0f else done.toFloat() / total, color = moduleColor(KI.Okay))
    }
}

/** Yeni ödev: sınıf, kimlere (tüm sınıf / seçili çocuklar), başlık, açıklama, teslim günü ve fotoğraflar. */
@Composable
private fun CreateHomeworkSheet(
    access: Access,
    visible: Boolean,
    busy: Boolean,
    children: LoadState<List<ParticipantDto>>?,
    onLoadChildren: (String) -> Unit,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit,
    onCreate: (CreateHomeworkRequest, List<PickedFile>) -> Unit,
) {
    val groups = access.pickerGroups
    var groupId by remember { mutableStateOf(groups.firstOrNull()?.id) }
    var wholeClass by remember { mutableStateOf(true) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var due by remember { mutableStateOf<LocalDate?>(null) }
    var photos by remember { mutableStateOf(listOf<PickedFile>()) }
    // Her açılışta boş formla başlar.
    LaunchedEffect(visible) {
        if (visible) {
            groupId = groups.firstOrNull()?.id
            wholeClass = true
            selected = emptySet()
            title = ""
            description = ""
            due = null
            photos = emptyList()
        }
    }
    LaunchedEffect(visible, groupId, wholeClass) {
        val id = groupId
        if (visible && !wholeClass && id != null) onLoadChildren(id)
    }
    val picker = rememberMediaPicker(
        onPicked = { files ->
            files.forEach { file ->
                val problem = imageProblem(file)
                if (problem != null) onMessage(problem) else photos = (photos + file).take(CreateHomeworkRequest.MAX_PHOTOS)
            }
        },
        onError = onMessage,
    )

    KSheet(visible = visible, onDismiss = onDismiss, title = HomeworkText.yeniOdev()) {
        if (groups.size > 1) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel(HomeworkText.sinif())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    groups.forEach { group ->
                        KChip(group.name, selected = groupId == group.id, onClick = { groupId = group.id; selected = emptySet() }, role = Role.RadioButton)
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldLabel(HomeworkText.kimlere())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KChip(HomeworkText.tumSinif(), selected = wholeClass, onClick = { wholeClass = true }, role = Role.RadioButton)
                KChip(HomeworkText.seciliCocuklar(), selected = !wholeClass, onClick = { wholeClass = false }, role = Role.RadioButton)
            }
        }
        if (!wholeClass) {
            when (children) {
                is LoadState.Ready -> Column {
                    children.value.forEach { child ->
                        KCheckbox(
                            "${child.firstName} ${child.lastName}",
                            child.id in selected,
                            onCheckedChange = { on -> selected = if (on) selected + child.id else selected - child.id },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (selected.isEmpty()) Note(HomeworkText.cocukSecin())
                }
                is LoadState.Failed -> Note(children.message)
                else -> Note(AppText.feedYukleniyor())
            }
        }
        KField(title, { title = it.take(CreateHomeworkRequest.MAX_TITLE) }, label = HomeworkText.baslik(), maxLength = CreateHomeworkRequest.MAX_TITLE, modifier = Modifier.testTag("homework-title"))
        KField(
            description, { description = it.take(CreateHomeworkRequest.MAX_DESCRIPTION) },
            label = HomeworkText.aciklama(), lines = 4, maxLength = CreateHomeworkRequest.MAX_DESCRIPTION,
        )
        KDateField(due, { due = it }, label = HomeworkText.teslimGunu(), min = access.today(), onClear = { due = null })
        FieldLabel(HomeworkText.fotograflar(photos.size, CreateHomeworkRequest.MAX_PHOTOS))
        photos.forEachIndexed { index, file ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(file.name, style = MaterialTheme.typography.bodyMedium, color = LocalSekerBulut.current.ink, maxLines = 1, modifier = Modifier.weight(1f))
                KButton(
                    null, { photos = photos.filterIndexed { i, _ -> i != index } },
                    kind = ButtonKind.Neutral, icon = KI.Trash, small = true,
                    contentDescription = HomeworkText.fotografiKaldir(file.name),
                )
            }
        }
        if (photos.size < CreateHomeworkRequest.MAX_PHOTOS) {
            KButton(HomeworkText.fotografEkle(), { picker.launch() }, kind = ButtonKind.Secondary, icon = KI.Cam, fill = true, enabled = !busy)
        }
        KButton(
            HomeworkText.odeviVer(),
            onClick = {
                val id = groupId ?: return@KButton
                onCreate(
                    CreateHomeworkRequest(
                        groupId = id,
                        title = title.trim(),
                        description = description.trim(),
                        dueDate = due,
                        participantIds = if (wholeClass) emptyList() else selected.toList(),
                    ),
                    photos,
                )
            },
            enabled = groupId != null && title.isNotBlank() && (wholeClass || selected.isNotEmpty()),
            loading = busy,
            fill = true,
        )
        KButton(AppText.commonVazgec(), onClick = onDismiss, kind = ButtonKind.Text, fill = true)
    }
}

// --------------------------------------------------------------------------------------------------------- ayrıntı

class HomeworkDetailViewModel(private val repo: HomeworkRepository, private val id: String) : ViewModel() {
    data class UiState(
        val item: LoadState<HomeworkDto> = LoadState.Loading,
        val busy: Boolean = false,
        val message: String? = null,
        val deleted: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(item = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { repo.detail(id) }
            _state.update { it.copy(item = result) }
        }
    }

    fun mark(participantId: String) = mutate(HomeworkText.isaretlendi()) { repo.markDone(id, participantId) }
    fun undo(participantId: String) = mutate(HomeworkText.geriAlindi()) { repo.undo(id, participantId) }
    fun attach(participantId: String, file: PickedFile) {
        val problem = imageProblem(file)
        if (problem != null) showMessage(problem) else mutate(HomeworkText.fotografEklendi()) { repo.attachProof(id, participantId, file) }
    }

    fun delete() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            attempt { repo.delete(id) }
                .onSuccess { _state.update { it.copy(busy = false, deleted = true) } }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    private fun mutate(success: String, block: suspend () -> HomeworkDto) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            attempt { block() }
                .onSuccess { updated -> _state.update { it.copy(item = LoadState.Ready(updated), busy = false, message = success) } }
                .onFailure { e -> _state.update { it.copy(busy = false, message = e.userMessage()) } }
        }
    }

    fun showMessage(text: String) = _state.update { it.copy(message = text) }
    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
fun HomeworkDetailScreen(
    container: AppContainer,
    access: Access,
    homeworkId: String,
    title: String,
    onBack: () -> Unit,
    onOpenPhoto: (url: String, caption: String, subtitle: String) -> Unit,
) {
    val vm = viewModel(key = "homework-$homeworkId") { HomeworkDetailViewModel(container.homeworkRepository, homeworkId) }
    val state by vm.state.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(state.deleted) { if (state.deleted) onBack() }
    val homework = state.item.valueOrNull

    Page(
        title = homework?.title ?: title,
        subtitle = homework?.groupName,
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        headerColor = moduleColor(KI.Form),
        actions = {
            if (homework != null && !access.isGuardian && access.can(HomeworkApi.delete)) {
                BarAction(KI.Trash, HomeworkText.sil(), { confirmDelete = true })
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.item, onRetry = vm::load, modifier = Modifier.padding(padding)) { item ->
                Column(
                    Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = KresDims.screen,
                            end = KresDims.screen,
                            top = padding.calculateTopPadding() + KresDims.screen,
                            bottom = padding.calculateBottomPadding() + 40.dp,
                        ),
                    verticalArrangement = Arrangement.spacedBy(KresDims.gap),
                ) {
                    InfoCard(item, onOpenPhoto)
                    if (access.isGuardian) {
                        item.children.forEach { child ->
                            GuardianChildCard(
                                child,
                                canMark = access.canMarkHomework,
                                busy = state.busy,
                                onMark = { vm.mark(child.participantId) },
                                onUndo = { vm.undo(child.participantId) },
                                onAttach = { vm.attach(child.participantId, it) },
                                onError = vm::showMessage,
                                onOpenPhoto = { url -> onOpenPhoto(url, item.title, "${child.firstName} ${child.lastName}") },
                            )
                        }
                    } else {
                        StaffCompletion(item, onOpenPhoto = { url, child -> onOpenPhoto(url, item.title, HomeworkText.veliFotografi(child)) })
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = HomeworkText.silinsinMi(),
            text = HomeworkText.silmeAciklama(),
            confirm = HomeworkText.sil(),
            onConfirm = { confirmDelete = false; vm.delete() },
            onDismiss = { confirmDelete = false },
        )
    }
}

/** Ödevin kendisi: kime verildiği, teslim günü, açıklama ve fotoğraflar (dokununca büyük görüntülenir). */
@Composable
private fun InfoCard(homework: HomeworkDto, onOpenPhoto: (String, String, String) -> Unit) {
    val t = LocalSekerBulut.current
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (homework.wholeClass) HomeworkText.tumSinif() else HomeworkText.cocukSayisi(homework.targetCount),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold),
                color = LocalBrand.current.ink,
                modifier = Modifier.weight(1f),
            )
            homework.dueDate?.let { Badge(HomeworkText.teslim(Format.date(it)), BadgeKind.Info) }
        }
        Text(homework.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp), color = t.ink, modifier = Modifier.semantics { heading() })
        if (homework.description.isNotBlank()) Text(homework.description, style = MaterialTheme.typography.bodyLarge, color = t.ink)
        if (homework.createdByName.isNotBlank()) Note(homework.createdByName)
        if (homework.photos.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                homework.photos.forEachIndexed { index, photo ->
                    PhotoThumb(photo.url, HomeworkText.odevFotografi(index + 1), size = 112) {
                        onOpenPhoto(photo.url, homework.title, homework.groupName)
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoThumb(url: String, description: String, size: Int, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(KresDims.tile))
            .background(LocalSekerBulut.current.surface2)
            .pressScale(0.96f, onClick),
    ) {
        AsyncImage(model = url, contentDescription = description, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** Personel: "12/20 yaptı" ve Yaptı / Henüz yapmadı sekmeleri (çocuk, sınıf, saat, velinin fotoğrafı). */
@Composable
private fun StaffCompletion(homework: HomeworkDto, onOpenPhoto: (url: String, childName: String) -> Unit) {
    val t = LocalSekerBulut.current
    val (done, notDone) = homework.children.partition { it.done }
    var tab by remember { mutableStateOf(0) }
    Card {
        CompletionBar(homework.doneCount, homework.targetCount)
    }
    KTabs(listOf(HomeworkText.yapti(done.size), HomeworkText.henuzYapmadi(notDone.size)), tab, { tab = it })
    val shown = if (tab == 0) done.sortedByDescending { it.doneAt } else notDone
    if (shown.isEmpty()) {
        Note(if (tab == 0) HomeworkText.henuzYapanYok() else HomeworkText.herkesYapti(), center = true)
    }
    shown.forEach { child ->
        val name = "${child.firstName} ${child.lastName}"
        Card(flat = true, spacing = 4.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(name, null, size = 40)
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), color = t.ink)
                    Text(
                        listOfNotNull(child.groupName, child.doneAt?.let { Format.dateTime(it, kotlinx.datetime.TimeZone.currentSystemDefault()) }, child.doneByName)
                            .filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = t.muted,
                    )
                }
                child.proofPhotoUrl?.let { url -> PhotoThumb(url, HomeworkText.veliFotografi(name), size = 52) { onOpenPhoto(url, name) } }
            }
        }
    }
}

/** Veli: çocuk başına durum, "Yaptık" / "Geri al" ve isteğe bağlı fotoğraf. */
@Composable
private fun GuardianChildCard(
    child: HomeworkChildDto,
    canMark: Boolean,
    busy: Boolean,
    onMark: () -> Unit,
    onUndo: () -> Unit,
    onAttach: (PickedFile) -> Unit,
    onError: (String) -> Unit,
    onOpenPhoto: (String) -> Unit,
) {
    val t = LocalSekerBulut.current
    val name = "${child.firstName} ${child.lastName}"
    val picker = rememberMediaPicker(onPicked = { it.firstOrNull()?.let(onAttach) }, onError = onError)
    Card(modifier = Modifier.testTag("homework-child-${child.participantId}")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Avatar(name, null, size = 40)
            Text(name, style = MaterialTheme.typography.titleMedium, color = t.ink, modifier = Modifier.weight(1f).semantics { heading() })
            StatusBadge(child.done)
        }
        child.doneByName?.let { Note(HomeworkText.isaretleyen(it)) }
        child.proofPhotoUrl?.let { url -> PhotoThumb(url, HomeworkText.veliFotografi(name), size = 112) { onOpenPhoto(url) } }
        if (canMark) {
            if (!child.done) {
                KButton(HomeworkText.yaptik(), onMark, icon = KI.Okay, fill = true, loading = busy)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KButton(
                        if (child.proofPhotoUrl == null) HomeworkText.fotografEkle() else HomeworkText.fotografiDegistir(),
                        { picker.launch() }, kind = ButtonKind.Secondary, icon = KI.Cam, enabled = !busy, modifier = Modifier.weight(1f),
                    )
                    KButton(HomeworkText.geriAl(), onUndo, kind = ButtonKind.Neutral, enabled = !busy, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
