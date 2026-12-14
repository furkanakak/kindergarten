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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.StaffRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.Avatar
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
import app.kres.app.ui.design.KConfirmDialog
import app.kres.app.ui.design.KDialog
import app.kres.app.ui.design.KeyValues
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
 * Şeker Bulut `staff`: her personel dokunulabilir bir satır (yüz, ad, rol ve izin rozetleri, ok). Listede işlem
 * düğmesi yoktur; dokununca kişinin ayrıntı ekranı ([StaffDetailScreen]) açılır. Altında değişiklik kaydı.
 */
@Composable
fun StaffScreen(container: AppContainer, access: Access, onBack: () -> Unit, onOpen: (StaffMemberDto) -> Unit) {
    val vm = viewModel { StaffViewModel(container.staffRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }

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
                        StaffRow(member = member, access = access, onClick = { onOpen(member) })
                    }
                    item { AccessLog(content.log, access, Modifier.padding(top = 8.dp)) }
                }
            }
        }
    }
}

/**
 * Personelin ayrıntı ekranı: yüz ve ad, rozetler, iletişim, sınıflar, son giriş, durum ve kişinin değişiklik kaydı;
 * en altta "Sistemden çıkar" (ya da "Geri aç"). Çıkarma ortada kısa bir onay penceresinde sorulur; gerekçe isteğe bağlı.
 * Rol ve izin düzenleme web'deki Kurum Paneli'ndedir.
 */
@Composable
fun StaffDetailScreen(container: AppContainer, access: Access, userId: String, name: String, onBack: () -> Unit) {
    val vm = viewModel(key = "staff/$userId") { StaffViewModel(container.staffRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    var deactivating by remember { mutableStateOf(false) }
    var reactivating by remember { mutableStateOf(false) }
    val member = (state.content as? LoadState.Ready)?.value?.staff?.firstOrNull { it.id == userId }
    val busy = state.busyUserId == userId

    Page(
        title = member?.displayName ?: name,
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
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (member == null) {
                        item { EmptyState(AppText.v2peopleKisiBulunamadi()) }
                    } else {
                        item { StaffInfo(member, access) }
                        item { AccessLog(content.log.filter { it.userId == member.id }, access) }
                        item {
                            StaffActions(
                                member = member,
                                access = access,
                                busy = busy,
                                onDeactivate = { deactivating = true },
                                onReactivate = { reactivating = true },
                            )
                        }
                    }
                }
            }
        }
    }

    member?.let { m ->
        DeactivateDialog(
            visible = deactivating,
            name = m.displayName,
            busy = busy,
            onConfirm = { reason ->
                deactivating = false
                vm.deactivate(m, reason)
            },
            onDismiss = { deactivating = false },
        )
        KConfirmDialog(
            visible = reactivating,
            title = AppText.staffHesapGeriAcilsinMi(),
            message = AppText.staffYenidenGirisYapabilir(m.displayName),
            confirmText = AppText.staffGeriAc(),
            icon = KI.Lock,
            busy = busy,
            onConfirm = {
                reactivating = false
                vm.reactivate(m)
            },
            onDismiss = { reactivating = false },
        )
    }
}

/** Liste satırı (`.card.row`): 48'lik yüz, ad, rol rozetleri, sağda ok; dokununca ayrıntı ekranı açılır. */
@Composable
private fun StaffRow(member: StaffMemberDto, access: Access, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    val isSelf = member.id == access.me.user.id
    Card(padding = PaddingValues(12.dp), onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(member.displayName, if (isSelf) access.me.user.photoUrl else null, size = 48)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(member.displayName + if (isSelf) " ${AppText.v2peopleSiz()}" else "", style = MaterialTheme.typography.titleSmall, color = t.ink)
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

/** Kişinin kartı: yüz ve ad, rozetler, e-posta, telefon, sınıflar, son giriş ve son durum değişikliği. */
@Composable
private fun StaffInfo(member: StaffMemberDto, access: Access) {
    val t = LocalSekerBulut.current
    val isSelf = member.id == access.me.user.id
    val groupNames = access.groups.filter { it.id in member.groupIds }.joinToString(", ") { it.name }
    Card {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(member.displayName, if (isSelf) access.me.user.photoUrl else null, size = 64)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(member.displayName + if (isSelf) " ${AppText.v2peopleSiz()}" else "", style = MaterialTheme.typography.titleLarge, color = t.ink)
                StaffBadges(member)
            }
        }
        KeyValues(
            buildList {
                member.email?.let { add(AppText.v2peopleEposta() to it) }
                member.phone?.let { add(AppText.v2peopleTelefon() to it) }
                if (groupNames.isNotEmpty()) add(AppText.v2peopleSiniflari() to groupNames)
            },
        )
        Note(AppText.staffSonGiris() + (member.lastLoginAt?.let { Format.dateTime(it, access.timeZone) } ?: AppText.staffHicGirmedi()))
        member.lastStatusChange?.let { change ->
            Note(
                (if (change.active) AppText.staffGeriAcildi() else AppText.staffSistemdenCikarildi3()) + "${change.by} · ${Format.dateTime(change.at, access.timeZone)}" +
                    (change.reason?.let { " — $it" } ?: ""),
            )
        }
    }
}

/** Ekranın en altındaki işlem: çıkar ya da geri aç. Yönetici hesabına yalnızca yönetici dokunur; kimse kendini çıkaramaz. */
@Composable
private fun StaffActions(member: StaffMemberDto, access: Access, busy: Boolean, onDeactivate: () -> Unit, onReactivate: () -> Unit) {
    val isSelf = member.id == access.me.user.id
    val manageable = AccessRules.canManageStaff(access.role, member.role)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (manageable && !isSelf) {
            if (member.active) {
                KButton(AppText.staffSistemdenCikar(), onDeactivate, kind = ButtonKind.Danger, icon = KI.Out, fill = true, enabled = !busy, loading = busy)
            } else {
                KButton(AppText.staffGeriAc(), onReactivate, kind = ButtonKind.Secondary, icon = KI.Lock, fill = true, enabled = !busy, loading = busy)
            }
        } else if (!manageable) {
            Note(AppText.staffYoneticiHesabiniYalnizcaYoneticiDegistirebilir())
        }
    }
}

/** Ortada kısa onay: ne olacağı tek cümle, isteğe bağlı gerekçe, kırmızı onay ve vazgeç. */
@Composable
private fun DeactivateDialog(visible: Boolean, name: String, busy: Boolean, onConfirm: (String?) -> Unit, onDismiss: () -> Unit) {
    val t = LocalSekerBulut.current
    var reason by remember(visible) { mutableStateOf("") }
    KDialog(visible, onDismiss, title = AppText.staffSistemdenCikarilsinMi(), icon = KI.Out, iconColor = t.danger) {
        Text(AppText.v2peopleCikarmaOnayMetni(name), style = MaterialTheme.typography.bodyMedium, color = t.muted, textAlign = TextAlign.Center)
        KField(
            value = reason,
            onValueChange = { reason = it },
            label = AppText.staffGerekceIstegeBagli(),
            maxLength = StaffStatusRequest.MAX_REASON_LENGTH,
        )
        Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            KButton(AppText.staffSistemdenCikar(), { onConfirm(reason.trim().ifBlank { null }) }, kind = ButtonKind.Danger, fill = true, loading = busy)
            KButton(AppText.commonVazgec(), onDismiss, kind = ButtonKind.Text, fill = true, enabled = !busy)
        }
    }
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
