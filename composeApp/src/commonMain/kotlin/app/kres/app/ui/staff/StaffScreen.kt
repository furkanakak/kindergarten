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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.network.ApiException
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
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KConfirmDialog
import app.kres.app.ui.design.KDialog
import app.kres.app.ui.design.KeyValues
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Section
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.people.ContactButtons
import app.kres.app.ui.people.ContactController
import app.kres.app.ui.people.rememberContactController
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.model.AccessRules
import app.kres.shared.model.Role
import app.kres.shared.model.StaffAccessEventDto
import app.kres.shared.model.StaffMemberDto
import app.kres.shared.model.StaffModule
import app.kres.shared.model.StaffStatusRequest
import app.kres.shared.model.ThreadDto
import app.kres.shared.model.UpdateStaffRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Personel listesi, bilgileri düzenleme (ad, e-posta, telefon, sınıflar), sistemden çıkarma / geri açma ve
 * değişiklik kaydı. Rol ve paket düzenlemesi burada yoktur; kaydederken kişinin rolü ve izinleri olduğu gibi gönderilir.
 */
class StaffViewModel(private val repository: StaffRepository) : ViewModel() {

    data class Content(val staff: List<StaffMemberDto>, val log: List<StaffAccessEventDto>)

    data class UiState(
        val content: LoadState<Content> = LoadState.Loading,
        val busyUserId: String? = null,
        val message: String? = null,
        /** Düzenleme penceresinde e-posta alanının altında gösterilen sunucu hatası (adres kullanılıyor vb.). */
        val emailError: String? = null,
        /** Kaydetme başarılı oldu; pencere kapanır. Her başarılı kayıtta artar. */
        val savedCount: Int = 0,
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

    /**
     * Ad, e-posta, telefon ve sınıfları kaydeder. Rol ve izinler kişinin mevcut değerleriyle gönderilir. E-postayla
     * ilgili sunucu hatası (başka hesapta kullanılıyor, kişi başka kurumda da kayıtlı) alanın altında gösterilir.
     */
    fun save(member: StaffMemberDto, displayName: String, email: String, phone: String, groupIds: List<String>) {
        _state.update { it.copy(busyUserId = member.id, emailError = null) }
        viewModelScope.launch {
            val request = UpdateStaffRequest(
                displayName = displayName.trim(),
                role = member.role,
                phone = phone.trim().ifBlank { null },
                permissions = member.grantedPermissions,
                groupIds = if (member.role == Role.TEACHER) groupIds else emptyList(),
                email = email.trim().lowercase().ifBlank { null },
            )
            val outcome = attempt { repository.update(member.id, request) }
            val error = outcome.exceptionOrNull()
            val emailError = (error as? ApiException)?.let(::emailErrorText)
            val content = if (error == null) loadState { Content(repository.staff(), repository.accessLog()) } else null
            _state.update {
                it.copy(
                    busyUserId = null,
                    content = if (content is LoadState.Ready) content else it.content,
                    emailError = emailError,
                    savedCount = if (error == null) it.savedCount + 1 else it.savedCount,
                    message = when {
                        error == null -> AppText.staffKaydedildi(request.displayName)
                        emailError != null -> null
                        else -> error.userMessage()
                    },
                )
            }
        }
    }

    fun emailErrorShown() = _state.update { it.copy(emailError = null) }

    private fun emailErrorText(e: ApiException): String? = when (e.code) {
        "email_taken" -> AppText.staffEpostaKullaniliyor()
        "email_profile_only" -> AppText.staffEpostaProfilden()
        else -> null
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
fun StaffScreen(
    container: AppContainer,
    access: Access,
    onBack: () -> Unit,
    onOpen: (StaffMemberDto) -> Unit,
    onOpenThread: (ThreadDto) -> Unit = {},
) {
    val vm = viewModel { StaffViewModel(container.staffRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    val contacts = rememberContactController(container.messagesRepository, onOpenThread)

    Page(
        title = AppText.commonPersonel(),
        onBack = onBack,
        message = state.message ?: contacts.message,
        onMessageShown = { vm.messageShown(); contacts.messageShown() },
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
                        StaffRow(member = member, access = access, contacts = contacts, onClick = { onOpen(member) })
                    }
                    item { AccessLog(content.log, access, Modifier.padding(top = 8.dp)) }
                }
            }
        }
    }
}

/**
 * Personelin ayrıntı ekranı: yüz ve ad, rozetler, iletişim, sınıflar, son giriş, durum ve kişinin değişiklik kaydı;
 * en altta "Bilgileri düzenle" ve "Sistemden çıkar" (ya da "Geri aç"). Çıkarma ortada kısa bir onay penceresinde
 * sorulur; gerekçe isteğe bağlı. Düzenleme penceresi ad, e-posta, telefon ve (öğretmense) sınıfları değiştirir.
 */
@Composable
fun StaffDetailScreen(
    container: AppContainer,
    access: Access,
    userId: String,
    name: String,
    onBack: () -> Unit,
    onOpenThread: (ThreadDto) -> Unit = {},
) {
    val vm = viewModel(key = "staff/$userId") { StaffViewModel(container.staffRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    val contacts = rememberContactController(container.messagesRepository, onOpenThread)
    var deactivating by remember { mutableStateOf(false) }
    var reactivating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(state.savedCount) { if (state.savedCount > 0) editing = false }
    val member = (state.content as? LoadState.Ready)?.value?.staff?.firstOrNull { it.id == userId }
    val busy = state.busyUserId == userId

    Page(
        title = member?.displayName ?: name,
        onBack = onBack,
        message = state.message ?: contacts.message,
        onMessageShown = { vm.messageShown(); contacts.messageShown() },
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
                        item { StaffInfo(member, access, contacts) }
                        item { AccessLog(content.log.filter { it.userId == member.id }, access) }
                        item {
                            StaffActions(
                                member = member,
                                access = access,
                                busy = busy,
                                onEdit = { vm.emailErrorShown(); editing = true },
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
        EditStaffDialog(
            visible = editing,
            member = m,
            access = access,
            busy = busy,
            emailError = state.emailError,
            onEmailEdited = vm::emailErrorShown,
            onSave = { name, email, phone, groups -> vm.save(m, name, email, phone, groups) },
            onDismiss = { editing = false },
        )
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

/**
 * Personel arasında mesaj: yazan da karşıdaki de mesaj modülü açık, karşıdaki hesabı açık; kişi kendine yazmaz.
 * Sunucu aynı kuralı denetler (POST /api/threads/direct).
 */
private fun canMessageStaff(member: StaffMemberDto, access: Access): Boolean =
    access.canMessageStaff && member.id != access.me.user.id && member.active && StaffModule.MESSAGES in member.modules

/** "Ara" ve "Mesaj gönder" (kişinin kendi satırında yok). */
@Composable
private fun StaffContact(member: StaffMemberDto, access: Access, contacts: ContactController, compact: Boolean) {
    if (member.id == access.me.user.id) return
    ContactButtons(
        name = member.displayName,
        phone = member.phone,
        onCall = contacts::call,
        onMessage = if (canMessageStaff(member, access)) ({ contacts.messageStaff(member.id) }) else null,
        compact = compact,
        busy = contacts.opening,
    )
}

/** Liste satırı (`.card.row`): 48'lik yüz, ad, rol rozetleri, ara / mesaj, sağda ok; dokununca ayrıntı ekranı açılır. */
@Composable
private fun StaffRow(member: StaffMemberDto, access: Access, contacts: ContactController, onClick: () -> Unit) {
    val t = LocalSekerBulut.current
    val isSelf = member.id == access.me.user.id
    Card(padding = PaddingValues(12.dp), onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(member.displayName, if (isSelf) access.me.user.photoUrl else null, size = 48)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(member.displayName + if (isSelf) " ${AppText.v2peopleSiz()}" else "", style = MaterialTheme.typography.titleSmall, color = t.ink)
                StaffBadges(member)
            }
            StaffContact(member, access, contacts, compact = true)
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
private fun StaffInfo(member: StaffMemberDto, access: Access, contacts: ContactController) {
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
        StaffContact(member, access, contacts, compact = false)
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
private fun StaffActions(member: StaffMemberDto, access: Access, busy: Boolean, onEdit: () -> Unit, onDeactivate: () -> Unit, onReactivate: () -> Unit) {
    val isSelf = member.id == access.me.user.id
    val manageable = AccessRules.canManageStaff(access.role, member.role)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (manageable) {
            KButton(AppText.staffBilgileriDuzenle(), onEdit, kind = ButtonKind.Secondary, icon = KI.Edit, fill = true, enabled = !busy)
        }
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

/** Girişteki e-posta kuralıyla aynı (sunucu da denetler). */
private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

/**
 * Bilgileri düzenleme: ad, e-posta (giriş adresi), telefon ve öğretmense sınıflar. E-posta biçimi burada,
 * kullanılıyor mu / değiştirilebilir mi sunucuda denetlenir; sunucu hatası alanın altında görünür.
 */
@Composable
private fun EditStaffDialog(
    visible: Boolean,
    member: StaffMemberDto,
    access: Access,
    busy: Boolean,
    emailError: String?,
    onEmailEdited: () -> Unit,
    onSave: (name: String, email: String, phone: String, groupIds: List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val t = LocalSekerBulut.current
    var name by remember(visible, member) { mutableStateOf(member.displayName) }
    var email by remember(visible, member) { mutableStateOf(member.email.orEmpty()) }
    var phone by remember(visible, member) { mutableStateOf(member.phone.orEmpty()) }
    var groups by remember(visible, member) { mutableStateOf(member.groupIds.toSet()) }
    var tried by remember(visible) { mutableStateOf(false) }
    val nameError = if (tried && name.isBlank()) AppText.staffAdGerekli() else null
    // E-postası hiç olmayan eski kayıtta alan boş bırakılabilir (değişmez).
    val emailValid = EMAIL.matches(email.trim()) || (email.isBlank() && member.email == null)
    val formatError = if (tried && !emailValid) AppText.staffGecerliEposta() else null
    KDialog(visible, onDismiss, title = AppText.staffBilgileriDuzenle()) {
        // Telefonda klavye açıkken de sığsın diye alanlar kendi içinde kayar.
        Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            KField(value = name, onValueChange = { name = it }, label = AppText.staffAdSoyad(), error = nameError)
            KField(
                value = email,
                onValueChange = { email = it; onEmailEdited() },
                label = AppText.v2peopleEposta(),
                error = formatError ?: emailError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            )
            KField(
                value = phone,
                onValueChange = { phone = it },
                label = AppText.v2peopleTelefon(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            )
            if (member.role == Role.TEACHER && access.groups.isNotEmpty()) {
                Text(AppText.v2peopleSiniflari(), style = MaterialTheme.typography.labelLarge, color = t.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    access.groups.forEach { g ->
                        KChip(g.name, selected = g.id in groups, onClick = { groups = if (g.id in groups) groups - g.id else groups + g.id })
                    }
                }
            }
            Note(AppText.staffEpostaNotu())
        }
        Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            KButton(AppText.commonKaydet(), {
                tried = true
                if (name.isNotBlank() && emailValid) onSave(name, email, phone, access.groups.map { it.id }.filter { it in groups })
            }, fill = true, loading = busy)
            KButton(AppText.commonVazgec(), onDismiss, kind = ButtonKind.Text, fill = true, enabled = !busy)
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
