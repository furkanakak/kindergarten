package app.kres.app.ui.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import app.kres.app.data.repository.PeopleRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.loadState
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KeyValues
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Section
import app.kres.app.ui.design.Tile
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.fees.ChildFeeSection
import app.kres.app.ui.fees.GuardianChildFeeLine
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.api.Api
import app.kres.shared.i18n.AppText
import app.kres.shared.model.GuardianChildDto
import app.kres.shared.model.GuardianSummaryDto
import app.kres.shared.model.ParticipantDetailDto
import app.kres.shared.model.ThreadDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/*
 * Personelin kişi ekranları: veli listesi (aramalı), veli ayrıntısı ve çocuk ayrıntısı. Kim neyi görür sunucudadır
 * (GET /api/guardians, GET /api/participants/{id}): personel yalnızca kapsamındaki çocukları ve onların velilerini görür.
 */

/** Tek bir kaydı yükleyen basit ekran modeli. */
class LoadViewModel<T>(private val load: suspend () -> T) : ViewModel() {
    private val _state = MutableStateFlow<LoadState<T>>(LoadState.Loading)
    val state: StateFlow<LoadState<T>> = _state.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        _state.value = LoadState.Loading
        viewModelScope.launch { _state.value = loadState { load() } }
    }
}

/** Veli araması: velinin adı, telefonu ya da çocuklarından birinin adı (Türkçe büyük/küçük harf farkı gözetmez). */
fun filterGuardians(list: List<GuardianSummaryDto>, query: String): List<GuardianSummaryDto> {
    val words = fold(query).split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return list
    return list.filter { g ->
        val haystack = fold(
            buildString {
                append(g.displayName).append(' ')
                g.phone?.let { append(it.filter(Char::isDigit)).append(' ') }
                g.children.forEach { append(it.firstName).append(' ').append(it.lastName).append(' ') }
            },
        )
        words.all { haystack.contains(it) }
    }
}

/** Aramada "İ/ı", "Ş/ş" gibi harfler sadeleşir: "ayse" → "Ayşe" bulunur. */
private fun fold(text: String): String = text.lowercase()
    .replace("\u0307", "").replace('ı', 'i').replace('ş', 's').replace('ğ', 'g').replace('ü', 'u').replace('ö', 'o').replace('ç', 'c')

private fun GuardianChildDto.fullName() = "$firstName $lastName"

/** Personel veliye yazabilir mi: yetki, hesabı açık veli ve kayıtlı (ayrılmamış) en az bir çocuk. */
private fun canMessage(access: Access, active: Boolean, children: List<GuardianChildDto>) =
    access.canMessageGuardians && active && children.any { it.active }

@Composable
fun ParentsScreen(
    container: AppContainer,
    access: Access,
    onBack: () -> Unit,
    onOpen: (GuardianSummaryDto) -> Unit,
    onOpenThread: (ThreadDto) -> Unit = {},
) {
    val vm = viewModel { LoadViewModel { container.peopleRepository.guardians() } }
    val state by vm.state.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val contacts = rememberContactController(container.messagesRepository, onOpenThread)
    Page(
        title = AppText.v2peopleVeliler(),
        onBack = onBack,
        message = contacts.message,
        onMessageShown = contacts::messageShown,
        headerColor = moduleColor(KI.Users),
        header = { KField(query, { query = it }, label = AppText.v2peopleVeliAra(), icon = KI.Search) },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state, onRetry = vm::reload, modifier = Modifier.padding(padding)) { all ->
                val shown = filterGuardians(all, query)
                LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = KresDims.screen, end = KresDims.screen,
                        top = padding.calculateTopPadding() + KresDims.screen, bottom = padding.calculateBottomPadding() + 40.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (all.isEmpty()) item { EmptyState(AppText.v2peopleHenuzVeliYok()) }
                    else if (shown.isEmpty()) item { EmptyState(AppText.v2peopleSonucYok()) }
                    items(shown, key = { it.userId }) { g ->
                        Tile(
                            title = g.displayName,
                            subtitle = g.children.joinToString(" · ") { "${it.fullName()} (${it.relation})" },
                            leading = { Avatar(g.displayName, g.photoUrl, size = 46) },
                            end = {
                                if (!g.active) Badge(AppText.v2peopleHesapKapali(), BadgeKind.Bad)
                                ContactButtons(
                                    name = g.displayName,
                                    phone = g.phone,
                                    onCall = contacts::call,
                                    onMessage = if (canMessage(access, g.active, g.children)) ({ contacts.messageGuardian(g.userId, g.displayName, g.children) }) else null,
                                    compact = true,
                                    busy = contacts.opening,
                                )
                            },
                            onClick = { onOpen(g) },
                        )
                    }
                }
            }
        }
    }
    GuardianChoiceSheet(contacts)
}

/** Veli ayrıntısı: yüz, ad, telefon ("Ara" ve "Mesaj gönder" düğmeleriyle) ve personelin görebildiği çocukları. */
@Composable
fun ParentDetailScreen(
    container: AppContainer,
    access: Access,
    userId: String,
    name: String,
    onBack: () -> Unit,
    onOpenChild: (GuardianChildDto) -> Unit,
    onOpenThread: (ThreadDto) -> Unit = {},
) {
    val vm = viewModel(key = "parent/$userId") { LoadViewModel { container.peopleRepository.guardian(userId) } }
    val state by vm.state.collectAsStateWithLifecycle()
    val t = LocalSekerBulut.current
    val contacts = rememberContactController(container.messagesRepository, onOpenThread)
    Page(
        title = name,
        onBack = onBack,
        message = contacts.message,
        onMessageShown = contacts::messageShown,
        headerColor = moduleColor(KI.Users),
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state, onRetry = vm::reload, modifier = Modifier.padding(padding)) { g ->
                DetailColumn(padding) {
                    Card {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(g.displayName, g.photoUrl, size = 64)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(g.displayName, style = MaterialTheme.typography.titleLarge, color = t.ink)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Badge(AppText.v2peopleVeli(), BadgeKind.Info)
                                    if (!g.active) Badge(AppText.v2peopleHesapKapali(), BadgeKind.Bad)
                                }
                            }
                        }
                        g.phone?.let { phone -> KeyValues(listOf(AppText.v2peopleTelefon() to phone)) }
                        ContactButtons(
                            name = g.displayName,
                            phone = g.phone,
                            onCall = contacts::call,
                            onMessage = if (canMessage(access, g.active, g.children)) ({ contacts.messageGuardian(g.userId, g.displayName, g.children) }) else null,
                            busy = contacts.opening,
                        )
                        GuardianInviteAction(container.peopleRepository, access, g)
                    }
                    Section(AppText.v2peopleCocuklari()) {
                        g.children.forEach { c ->
                            Tile(
                                title = c.fullName(),
                                subtitle = "${c.relation} · ${c.groupName}",
                                leading = { Avatar(c.fullName(), c.photoUrl, size = 46) },
                                end = if (c.active) null else ({ Badge(AppText.v2peopleAyrildi(), BadgeKind.Neutral) }),
                                onClick = if (access.canOpenChild) ({ onOpenChild(c) }) else null,
                            )
                            c.fee?.let { fee -> GuardianChildFeeLine(container, c.participantId, c.fullName(), fee) }
                        }
                    }
                    GuardianPasswordResetAction(container.passwordResetRepository, access, g)
                }
            }
        }
    }
    GuardianChoiceSheet(contacts)
}

/**
 * Çocuk ayrıntısı (personel): sınıf, doğum tarihi, alerji (görebilene) ve velileri; veliye dokununca veli ayrıntısı.
 * Velilerin telefonu yalnızca personele gelir; çocuğun ayrıntılı kaydı (davet, sağlık kartı) Kurum Paneli'ndedir.
 * Veli satırında "Ara" ve "Mesaj gönder": mesaj bu çocuğun o veliyle konuşmasını açar.
 */
@Composable
fun ChildDetailScreen(
    container: AppContainer,
    access: Access,
    participantId: String,
    name: String,
    onBack: () -> Unit,
    onOpenParent: (userId: String, name: String) -> Unit,
    onOpenThread: (ThreadDto) -> Unit = {},
) {
    val vm = viewModel(key = "child/$participantId") { LoadViewModel { container.peopleRepository.child(participantId) } }
    val state by vm.state.collectAsStateWithLifecycle()
    val t = LocalSekerBulut.current
    val contacts = rememberContactController(container.messagesRepository, onOpenThread)
    Page(
        title = name,
        onBack = onBack,
        message = contacts.message,
        onMessageShown = contacts::messageShown,
        headerColor = moduleColor(KI.Child),
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state, onRetry = vm::reload, modifier = Modifier.padding(padding)) { detail: ParticipantDetailDto ->
                val p = detail.participant
                val fullName = "${p.firstName} ${p.lastName}"
                DetailColumn(padding) {
                    Card {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(fullName, p.photoUrl, size = 64)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(fullName, style = MaterialTheme.typography.titleLarge, color = t.ink)
                                if (!p.active) Badge(AppText.v2peopleAyrildi(), BadgeKind.Neutral)
                            }
                        }
                        KeyValues(
                            buildList {
                                add(AppText.v2peopleSinif() to detail.groupName)
                                p.birthDate?.let { add(AppText.v2peopleDogumTarihi() to Format.date(it)) }
                                p.allergies?.takeIf { it.isNotBlank() }?.let { add(AppText.v2peopleAlerjiler() to it) }
                            },
                        )
                    }
                    detail.fee?.let { fee ->
                        ChildFeeSection(container, participantId, fullName, fee, canEdit = access.can(Api.saveFeePlan), onChanged = vm::reload)
                    }
                    Section(AppText.v2peopleVeliler()) {
                        if (detail.guardians.isEmpty()) Note(AppText.v2peopleVelisiYok())
                        detail.guardians.forEach { g ->
                            Tile(
                                title = g.displayName,
                                subtitle = listOfNotNull(g.relation, g.phone).joinToString(" · "),
                                leading = { Avatar(g.displayName, null, size = 46) },
                                end = {
                                    if (!g.active) Badge(AppText.v2peopleHesapKapali(), BadgeKind.Bad)
                                    ContactButtons(
                                        name = g.displayName,
                                        phone = g.phone,
                                        onCall = contacts::call,
                                        onMessage = if (access.canMessageGuardians && g.active && p.active) ({ contacts.messageGuardianAbout(p.id, g.userId) }) else null,
                                        compact = true,
                                        busy = contacts.opening,
                                    )
                                },
                                onClick = if (access.showParents) ({ onOpenParent(g.userId, g.displayName) }) else null,
                            )
                        }
                    }
                    app.kres.app.ui.meetings.ChildMeetingsSection(container, access, participantId)
                }
            }
        }
    }
}

@Composable
private fun DetailColumn(padding: PaddingValues, content: @Composable () -> Unit) {
    LazyColumn(
        Modifier.widthIn(max = 720.dp).fillMaxWidth().fillMaxSize(),
        contentPadding = PaddingValues(
            start = KresDims.screen, end = KresDims.screen,
            top = padding.calculateTopPadding() + KresDims.screen, bottom = padding.calculateBottomPadding() + 40.dp,
        ),
    ) {
        item { Column(verticalArrangement = Arrangement.spacedBy(KresDims.gap)) { content() } }
    }
}
