package app.kres.app.ui.staff

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.StaffRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.ConfirmDialog
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Section
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.LocalSekerBulut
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

/**
 * Şeker Bulut `staff`: her personel dokunulabilir bir satır (baş harf avatarı, ad, rol ve izin rozetleri, ok); ayrıntılar
 * ve çıkarma / geri açma dokununca açılan alt sayfada. Altında değişiklik kaydı. Çıkarma gerekçesi ayrı alt sayfada sorulur.
 */
@Composable
fun StaffScreen(container: AppContainer, access: Access, onBack: () -> Unit) {
    val vm = viewModel { StaffViewModel(container.staffRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    var selected by remember { mutableStateOf<StaffMemberDto?>(null) }
    var deactivating by remember { mutableStateOf<StaffMemberDto?>(null) }
    var reactivating by remember { mutableStateOf<StaffMemberDto?>(null) }

    Page(
        title = AppText.commonPersonel(),
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        headerColor = moduleColor(KI.Users),
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state.content, onRetry = vm::load, modifier = Modifier.padding(padding)) { content ->
                LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = padding.calculateTopPadding() + 18.dp, bottom = padding.calculateBottomPadding() + 40.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (content.staff.isEmpty()) item { EmptyState(AppText.staffHenuzPersonelYok()) }
                    items(content.staff, key = { it.id }) { member ->
                        StaffRow(member = member, access = access, onClick = { selected = member })
                    }
                    item { AccessLog(content.log, access, Modifier.padding(top = 8.dp)) }
                }
            }
        }
    }

    // Kişiye dokununca (`data-sheet="role"`): ayrıntılar ve işlemler alt sayfada. Kapanırken içerik kaybolmasın
    // diye son kişi tutulur; durum değişince listedeki güncel kaydı gösterir.
    var detailFor by remember { mutableStateOf<StaffMemberDto?>(null) }
    selected?.let { detailFor = it }
    val ready = (state.content as? LoadState.Ready)?.value?.staff
    KSheet(visible = selected != null, onDismiss = { selected = null }) {
        detailFor?.let { shown ->
            val member = ready?.firstOrNull { it.id == shown.id } ?: shown
            StaffDetail(
                member = member,
                access = access,
                busy = state.busyUserId == member.id,
                onDeactivate = {
                    selected = null
                    deactivating = member
                },
                onReactivate = {
                    selected = null
                    reactivating = member
                },
            )
        }
    }

    // Alt sayfa kapanırken ad kaybolmasın diye son kişi tutulur.
    var sheetFor by remember { mutableStateOf<StaffMemberDto?>(null) }
    deactivating?.let { sheetFor = it }
    KSheet(visible = deactivating != null, onDismiss = { deactivating = null }, title = AppText.staffSistemdenCikarilsinMi()) {
        sheetFor?.let { member ->
            DeactivateForm(
                name = member.displayName,
                onConfirm = { reason ->
                    deactivating = null
                    vm.deactivate(member, reason)
                },
                onDismiss = { deactivating = null },
            )
        }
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

/** Liste satırı (`.card.row`): 48'lik yüz, ad, rol rozetleri, sağda ok; dokununca ayrıntı alt sayfası açılır. */
@Composable
private fun StaffRow(member: StaffMemberDto, access: Access, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    val isSelf = member.id == access.me.user.id
    Card(padding = PaddingValues(12.dp), onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(member.displayName, null, size = 48)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(member.displayName + if (isSelf) " (siz)" else "", style = MaterialTheme.typography.titleSmall, color = t.ink)
                StaffBadges(member)
            }
            KIcon(KI.Chev, size = 20.dp)
        }
    }
}

@Composable
private fun StaffBadges(member: StaffMemberDto) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Badge(
            member.role.title,
            when (member.role) {
                Role.ADMIN -> BadgeKind.Ok
                Role.TEACHER -> BadgeKind.Info
                else -> BadgeKind.Warn
            },
        )
        if (!member.active) Badge(AppText.staffSistemdenCikarildi2(), BadgeKind.Bad)
        if (member.active && !member.passwordSet) Badge(AppText.staffSifreBelirlemedi(), BadgeKind.Warn)
        if (member.role != Role.ADMIN) member.grantedPermissions.forEach { Badge(it.title, BadgeKind.Neutral) }
    }
}

/** Ayrıntı alt sayfası (`role`): yüz ve ad, rozetler, son giriş, durum geçmişi ve çıkarma / geri açma. */
@Composable
private fun StaffDetail(member: StaffMemberDto, access: Access, busy: Boolean, onDeactivate: () -> Unit, onReactivate: () -> Unit) {
    val t = LocalSekerBulut.current
    val isSelf = member.id == access.me.user.id
    val manageable = AccessRules.canManageStaff(access.role, member.role)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(member.displayName, null, size = 52)
        Text(member.displayName + if (isSelf) " (siz)" else "", style = MaterialTheme.typography.headlineSmall, color = t.ink)
    }
    StaffBadges(member)
    Note(AppText.staffSonGiris() + (member.lastLoginAt?.let { Format.dateTime(it, access.timeZone) } ?: AppText.staffHicGirmedi()))
    member.lastStatusChange?.let { change ->
        Note(
            (if (change.active) AppText.staffGeriAcildi() else AppText.staffSistemdenCikarildi3()) + "${change.by} · ${Format.dateTime(change.at, access.timeZone)}" +
                (change.reason?.let { " — $it" } ?: ""),
        )
    }
    if (manageable && !isSelf) {
        if (member.active) {
            KButton(AppText.staffSistemdenCikar(), onDeactivate, kind = ButtonKind.Danger, icon = KI.Out, fill = true, enabled = !busy)
        } else {
            KButton(AppText.staffGeriAc(), onReactivate, kind = ButtonKind.Secondary, icon = KI.Lock, fill = true, enabled = !busy)
        }
    } else if (!manageable) {
        Note(AppText.staffYoneticiHesabiniYalnizcaYoneticiDegistirebilir())
    }
}

@Composable
private fun DeactivateForm(name: String, onConfirm: (String?) -> Unit, onDismiss: () -> Unit) {
    var reason by remember { mutableStateOf("") }
    Text(AppText.staffHemenOturumdanDuserVeBir(name), style = MaterialTheme.typography.bodyMedium, color = LocalSekerBulut.current.ink)
    KField(
        value = reason,
        onValueChange = { reason = it },
        label = AppText.staffGerekceIstegeBagli(),
        lines = 3,
        maxLength = StaffStatusRequest.MAX_REASON_LENGTH,
    )
    Note(AppText.staffOrIstenAyrildi())
    KButton(AppText.staffSistemdenCikar(), onClick = { onConfirm(reason.trim().ifBlank { null }) }, kind = ButtonKind.Danger, icon = KI.Out, fill = true)
    KButton(AppText.commonVazgec(), onClick = onDismiss, kind = ButtonKind.Text, fill = true)
}

@Composable
private fun AccessLog(events: List<StaffAccessEventDto>, access: Access, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    Section(AppText.staffDegisiklikKaydi(), modifier) {
        Card {
            if (events.isEmpty()) Text(AppText.commonHenuzKayitYok(), style = MaterialTheme.typography.bodyMedium, color = t.muted)
            events.take(50).forEachIndexed { index, e ->
                if (index > 0) Box(Modifier.fillMaxWidth().height(1.5.dp).background(t.line))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "${e.userName} · ${e.action.title}" + (e.detail?.let { ": $it" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = t.ink,
                    )
                    Note("${e.by} · ${Format.dateTime(e.at, access.timeZone)}" + (e.reason?.let { " — $it" } ?: ""))
                }
            }
        }
    }
}
