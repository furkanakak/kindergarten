package app.kres.app.ui.feed

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import app.kres.app.data.repository.MediaRepository
import app.kres.app.data.repository.PickedFile
import app.kres.app.session.Access
import app.kres.app.ui.common.ChoiceRow
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.ErrorState
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.media.MediaThumbnail
import app.kres.app.ui.media.rememberMediaPicker
import app.kres.shared.model.MediaDto
import app.kres.shared.model.MediaKind
import app.kres.shared.model.ParticipantDto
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
        /** Yükleme formu açıkken seçilen dosya. */
        val draft: PickedFile? = null,
        val draftChildren: LoadState<List<ParticipantDto>> = LoadState.Loading,
        val uploading: Boolean = false,
        val message: String? = null,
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

    fun startUpload(file: PickedFile, groupId: String) {
        _state.update { it.copy(draft = file) }
        loadDraftChildren(groupId)
    }

    fun loadDraftChildren(groupId: String) {
        _state.update { it.copy(draftChildren = LoadState.Loading) }
        viewModelScope.launch {
            val result = loadState { classroom.participants(groupId) }
            _state.update { it.copy(draftChildren = result) }
        }
    }

    fun cancelUpload() = _state.update { it.copy(draft = null) }

    fun upload(groupId: String, caption: String, participantIds: List<String>) {
        val file = _state.value.draft ?: return
        _state.update { it.copy(uploading = true) }
        viewModelScope.launch {
            attempt { media.upload(groupId, file, caption.trim().ifBlank { null }, participantIds) }
                .onSuccess { created ->
                    _state.update {
                        it.copy(items = listOf(created) + it.items, draft = null, uploading = false, message = AppText.feedPaylasildiVelilereBildirimGitti())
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
    onOpenMedia: (MediaDto) -> Unit,
    showMessage: (String) -> Unit,
) {
    val vm = viewModel { MediaFeedViewModel(container.mediaRepository, container.classroomRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val picker = rememberMediaPicker(
        onPicked = { file -> access.groups.firstOrNull()?.let { vm.startUpload(file, state.groupId ?: it.id) } },
        onError = vm::showMessage,
    )

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }

    Box(Modifier.fillMaxSize()) {
        val error = state.firstPageError
        if (error != null) {
            ErrorState(error, onRetry = vm::refresh)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 110.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (!access.isGuardian && access.groups.size > 1) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        val options = listOf<String?>(null) + access.groups.map { it.id }
                        ChoiceRow(
                            options,
                            state.groupId,
                            label = { id -> access.groups.firstOrNull { it.id == id }?.name ?: AppText.commonTumu() },
                            onSelect = vm::selectGroup,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                }
                items(state.items, key = { it.id }) { item ->
                    MediaThumbnail(item, onClick = { onOpenMedia(item) })
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    when {
                        state.loading -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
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
        if (access.canUploadMedia) {
            ExtendedFloatingActionButton(
                onClick = picker::launch,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(AppText.feedFotografVideo()) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }

    state.draft?.let { file ->
        UploadDialog(
            access = access,
            file = file,
            initialGroupId = state.groupId ?: access.groups.first().id,
            children = state.draftChildren,
            uploading = state.uploading,
            onGroupChange = vm::loadDraftChildren,
            onDismiss = vm::cancelUpload,
            onUpload = vm::upload,
        )
    }
}

/**
 * Yükleme formu: sınıf, açıklama ve fotoğraftaki çocuklar. Velisi fotoğraf/video açık rızası vermemiş
 * çocuklar etiketlenemez (sunucu da reddeder); bu çocuklar seçilemez olarak gösterilir.
 */
@Composable
private fun UploadDialog(
    access: Access,
    file: PickedFile,
    initialGroupId: String,
    children: LoadState<List<ParticipantDto>>,
    uploading: Boolean,
    onGroupChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onUpload: (groupId: String, caption: String, participantIds: List<String>) -> Unit,
) {
    var groupId by remember { mutableStateOf(initialGroupId) }
    var caption by remember { mutableStateOf("") }
    var tagged by remember { mutableStateOf(setOf<String>()) }

    AlertDialog(
        onDismissRequest = { if (!uploading) onDismiss() },
        title = { Text(if (file.kind == MediaKind.VIDEO) AppText.feedVideoPaylas() else AppText.feedFotografPaylas()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(AppText.feedKb(file.name, file.bytes.size / 1024), style = MaterialTheme.typography.labelMedium)
                if (access.groups.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        access.groups.forEach { group ->
                            FilterChip(
                                selected = group.id == groupId,
                                onClick = {
                                    groupId = group.id
                                    tagged = emptySet()
                                    onGroupChange(group.id)
                                },
                                label = { Text(group.name) },
                            )
                        }
                    }
                }
                OutlinedTextField(caption, { caption = it }, label = { Text(AppText.commonAciklama()) }, modifier = Modifier.fillMaxWidth())
                Text(AppText.feedKimlerVar(), style = MaterialTheme.typography.labelLarge)
                when (children) {
                    LoadState.Loading -> CircularProgressIndicator()
                    is LoadState.Failed -> OutlinedButton(onClick = { onGroupChange(groupId) }) { Text(AppText.feedCocuklarYuklenemediTekrarDene()) }
                    is LoadState.Ready -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        children.value.forEach { child ->
                            FilterChip(
                                selected = child.id in tagged,
                                enabled = child.mediaConsent,
                                onClick = { tagged = if (child.id in tagged) tagged - child.id else tagged + child.id },
                                label = { Text(if (child.mediaConsent) child.firstName else AppText.feedIzinYok(child.firstName)) },
                            )
                        }
                    }
                }
                Text(
                    AppText.feedFotografYalnizcaEtiketlenenCocuklarinVelilerine(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onUpload(groupId, caption, tagged.toList()) },
                enabled = !uploading && tagged.isNotEmpty() && children.valueOrNull != null,
            ) { Text(if (uploading) AppText.feedYukleniyor() else AppText.feedPaylas()) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !uploading) { Text(AppText.commonVazgec()) } },
    )
}
