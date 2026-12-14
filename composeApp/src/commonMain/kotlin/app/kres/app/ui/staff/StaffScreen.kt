package app.kres.app.ui.staff

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.StaffRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.ConfirmDialog
import app.kres.app.ui.common.ContentPadding
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.SectionCard
import app.kres.app.ui.common.StatusPill
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.theme.StatusColors
import app.kres.shared.model.AccessRules
import app.kres.shared.model.Role
import app.kres.shared.model.StaffAccessEventDto
import app.kres.shared.model.StaffMemberDto
import app.kres.shared.model.StaffStatusRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Personel listesi, sistemden çıkarma / geri açma ve değişiklik kaydı. Rol ve izin düzenleme web'deki
 * Kurum Paneli'ndedir; burada işten ayrılan birini hemen çıkarmak ya da geri açmak için gereken kısım vardır.
 */
class StaffViewModel(private val repository: StaffRepository) : ViewModel() {

    data class Content(val staff: List<StaffMemberDto>, val log: List<StaffAccessEventDto>)

    data class UiState(
        val content: LoadState<Content> = LoadState.Loading,
        val busyUserId: String? = null,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            val result = loadState { Content(repository.staff(), repository.accessLog()) }
            _state.update { it.copy(content = result) }
        }
    }

    fun deactivate(member: StaffMemberDto, reason: String?) = change(member) {
        repository.deactivate(member.id, reason)
        AppText.staffSistemdenCikarildi(member.displayName)
    }

    fun reactivate(member: StaffMemberDto) = change(member) {
        repository.reactivate(member.id)
        AppText.staffHesabiGeriAcildi(member.displayName)
    }

    private fun change(member: StaffMemberDto, block: suspend () -> String) {
        _state.update { it.copy(busyUserId = member.id) }
        viewModelScope.launch {
            val outcome = attempt { block() }
            val content = loadState { Content(repository.staff(), repository.accessLog()) }
            _state.update {
                it.copy(
                    busyUserId = null,
                    content = if (content is LoadState.Ready) content else it.content,
                    message = outcome.fold(onSuccess = { text -> text }, onFailure = { e -> e.userMessage() }),
                )
            }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

@Composable
fun StaffScreen(container: AppContainer, access: Access, onBack: () -> Unit) {
    val vm = viewModel { StaffViewModel(container.staffRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    var deactivating by remember { mutableStateOf<StaffMemberDto?>(null) }
    var reactivating by remember { mutableStateOf<StaffMemberDto?>(null) }

    Page(title = AppText.commonPersonel(), onBack = onBack, message = state.message, onMessageShown = vm::messageShown) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.content, onRetry = vm::load) { content ->
                LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = ContentPadding,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (content.staff.isEmpty()) item { EmptyState(AppText.staffHenuzPersonelYok()) }
                    items(content.staff, key = { it.id }) { member ->
                        StaffCard(
                            member = member,
                            access = access,
                            busy = state.busyUserId == member.id,
                            onDeactivate = { deactivating = member },
                            onReactivate = { reactivating = member },
                        )
                    }
                    item { AccessLogCard(content.log, access) }
                }
            }
        }
    }

    deactivating?.let { member ->
        DeactivateDialog(
            name = member.displayName,
            onConfirm = { reason ->
                deactivating = null
                vm.deactivate(member, reason)
            },
            onDismiss = { deactivating = null },
        )
    }
    reactivating?.let { member ->
        ConfirmDialog(
            title = AppText.staffHesapGeriAcilsinMi(),
            text = AppText.staffYenidenGirisYapabilir(member.displayName),
            confirm = AppText.staffGeriAc(),
            onConfirm = {
                reactivating = null
                vm.reactivate(member)
            },
            onDismiss = { reactivating = null },
        )
    }
}

@Composable
private fun StaffCard(member: StaffMemberDto, access: Access, busy: Boolean, onDeactivate: () -> Unit, onReactivate: () -> Unit) {
    val isSelf = member.id == access.me.user.id
    val manageable = AccessRules.canManageStaff(access.role, member.role)
    SectionCard {
        Text(member.displayName + if (isSelf) " (siz)" else "", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusPill(member.role.title, MaterialTheme.colorScheme.primary)
            if (!member.active) StatusPill(AppText.staffSistemdenCikarildi2(), StatusColors.negative)
            if (member.active && !member.passwordSet) StatusPill(AppText.staffSifreBelirlemedi(), StatusColors.warning)
            if (member.role != Role.ADMIN) member.grantedPermissions.forEach { StatusPill(it.title, StatusColors.neutral) }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            AppText.staffSonGiris() + (member.lastLoginAt?.let { Format.dateTime(it, access.timeZone) } ?: AppText.staffHicGirmedi()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        member.lastStatusChange?.let { change ->
            Text(
                (if (change.active) AppText.staffGeriAcildi() else AppText.staffSistemdenCikarildi3()) + "${change.by} · ${Format.dateTime(change.at, access.timeZone)}" +
                    (change.reason?.let { " — $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (manageable && !isSelf) {
            Spacer(Modifier.height(10.dp))
            Row {
                if (member.active) {
                    OutlinedButton(onClick = onDeactivate, enabled = !busy) {
                        Text(AppText.staffSistemdenCikar(), color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    OutlinedButton(onClick = onReactivate, enabled = !busy) { Text(AppText.staffGeriAc()) }
                }
            }
        } else if (!manageable) {
            Spacer(Modifier.height(6.dp))
            Text(AppText.staffYoneticiHesabiniYalnizcaYoneticiDegistirebilir(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DeactivateDialog(name: String, onConfirm: (String?) -> Unit, onDismiss: () -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(AppText.staffSistemdenCikarilsinMi()) },
        text = {
            Column {
                Text(AppText.staffHemenOturumdanDuserVeBir(name))
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = reason,
                    onValueChange = { if (it.length <= StaffStatusRequest.MAX_REASON_LENGTH) reason = it },
                    label = { Text(AppText.staffGerekceIstegeBagli()) },
                    placeholder = { Text(AppText.staffOrIstenAyrildi()) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(reason.trim().ifBlank { null }) }) {
                Text(AppText.staffSistemdenCikar(), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(AppText.commonVazgec()) } },
    )
}

@Composable
private fun AccessLogCard(events: List<StaffAccessEventDto>, access: Access) {
    SectionCard(title = AppText.staffDegisiklikKaydi()) {
        if (events.isEmpty()) Text(AppText.commonHenuzKayitYok(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        events.take(50).forEachIndexed { index, e ->
            if (index > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("${e.userName} · ${e.action.title}" + (e.detail?.let { ": $it" } ?: ""), style = MaterialTheme.typography.bodyMedium)
            Text(
                "${e.by} · ${Format.dateTime(e.at, access.timeZone)}" + (e.reason?.let { " — $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
