package app.kres.app.ui.feed

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import app.kres.app.data.repository.CommunityRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.AudiencePicker
import app.kres.app.ui.common.ContentPadding
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.SectionCard
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.defaultAudience
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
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
internal fun AnnouncementsPart(container: AppContainer, access: Access, showMessage: (String) -> Unit) {
    val vm = viewModel { AnnouncementsViewModel(container.communityRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    var composing by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let { showMessage(it); vm.messageShown() }
    }

    Box(Modifier.fillMaxSize()) {
        LoadStateView(state.items, onRetry = vm::load) { items ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = ContentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (items.isEmpty()) item { EmptyState(AppText.feedHenuzDuyuruYok()) }
                items(items, key = { it.id }) { item ->
                    SectionCard(title = item.title) {
                        Text(
                            listOfNotNull(item.groupName ?: AppText.commonTumKurum(), item.createdByName, Format.dateTime(item.createdAt, access.timeZone))
                                .joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(item.body, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (access.canPublish) {
            ExtendedFloatingActionButton(
                onClick = { composing = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(AppText.feedDuyuru()) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }

    if (composing) {
        AnnouncementDialog(
            access = access,
            busy = state.publishing,
            onDismiss = { composing = false },
            onPublish = { vm.publish(it, onDone = { composing = false }) },
        )
    }
}

@Composable
private fun AnnouncementDialog(
    access: Access,
    busy: Boolean,
    onDismiss: () -> Unit,
    onPublish: (CreateAnnouncementRequest) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var groupId by remember { mutableStateOf(access.defaultAudience()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(AppText.feedYeniDuyuru()) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AudiencePicker(access, groupId, onChange = { groupId = it })
                OutlinedTextField(title, { title = it }, label = { Text(AppText.commonBaslik()) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(body, { body = it }, label = { Text(AppText.feedMetin()) }, minLines = 4, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onPublish(CreateAnnouncementRequest(title.trim(), body.trim(), groupId)) },
                enabled = !busy && title.isNotBlank() && body.isNotBlank(),
            ) { Text(AppText.commonYayinla()) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(AppText.commonVazgec()) } },
    )
}
