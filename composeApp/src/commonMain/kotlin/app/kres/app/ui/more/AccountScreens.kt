package app.kres.app.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.ClassroomRepository
import app.kres.app.data.storage.ThemeMode
import app.kres.app.session.Access
import app.kres.app.ui.classroom.ClassPickerRow
import app.kres.app.ui.classroom.rememberClassSelection
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.loadState
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KConfirmDialog
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KRadio
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Section
import app.kres.app.ui.design.Tile
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.main.AddChildRoute
import app.kres.app.ui.main.LanguageRoute
import app.kres.app.ui.main.PhoneChangeRoute
import app.kres.app.ui.main.EmailChangeRoute
import app.kres.app.ui.main.PrivacyRoute
import app.kres.app.ui.main.ThemeRoute
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText
import app.kres.shared.model.ParticipantDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Ayar sayfalarının ortak gövdesi: ortalanmış, kayan tek sütun. */
@Composable
private fun SettingsColumn(padding: PaddingValues, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
                .padding(start = KresDims.screen, end = KresDims.screen, top = KresDims.screen, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { content() }
    }
}

/** Profil: kendi fotoğrafı (yalnız kendisininkini değiştirir), adı, rolü, e-postası ve telefon numarası. */
@Composable
fun ProfileScreen(container: AppContainer, access: Access, onBack: () -> Unit, onNavigate: (Any) -> Unit) {
    val me = access.me
    val t = LocalSekerBulut.current
    var editingPhoto by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    Page(
        title = AppText.akisProfil(),
        onBack = onBack,
        headerColor = moduleColor(KI.User),
        message = message,
        onMessageShown = { message = null },
        header = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ProfileAvatarButton(access, onClick = { editingPhoto = true })
                Column {
                    Text(me.user.displayName, style = MaterialTheme.typography.titleSmall.copy(fontSize = 17.sp), color = t.ink)
                    Text(listOfNotNull(me.user.role.title, me.organization.name).joinToString(" · "), style = KresType.tileSub, color = t.muted)
                }
            }
        },
    ) { padding ->
        SettingsColumn(padding) {
            Tile(AppText.akisProfilFotografi(), icon = KI.Cam, onClick = { editingPhoto = true })
            Tile(AppText.moreEpostaAdresim(), icon = KI.Msg, subtitle = me.user.email, onClick = { onNavigate(EmailChangeRoute) })
            Tile(AppText.moreTelefonNumarami(), icon = KI.Phone, subtitle = me.user.phone, onClick = { onNavigate(PhoneChangeRoute) })
        }
    }
    ProfilePhotoSheet(container, access, visible = editingPhoto, onDismiss = { editingPhoto = false }, onMessage = { message = it })
}

/** Ayarlar: dil, tema (dilin hemen altında), KVKK ve gizlilik, çıkış. */
@Composable
fun SettingsScreen(container: AppContainer, onBack: () -> Unit, onNavigate: (Any) -> Unit, onSignOut: () -> Unit) {
    var confirmSignOut by remember { mutableStateOf(false) }
    val mode by container.themePreference.mode.collectAsStateWithLifecycle()
    val language = container.texts.languages().firstOrNull { it.code == container.texts.locale }?.name
    Page(title = AppText.akisAyarlar(), onBack = onBack, headerColor = moduleColor(KI.Gear)) { padding ->
        SettingsColumn(padding) {
            Tile(AppText.moreDil(), icon = KI.Gear, subtitle = language, onClick = { onNavigate(LanguageRoute) })
            Tile(AppText.akisTema(), icon = KI.Gear, subtitle = mode.label(), onClick = { onNavigate(ThemeRoute) })
            Tile(AppText.commonKvkkVeGizlilik(), icon = KI.Lock, onClick = { onNavigate(PrivacyRoute) })
            KButton(AppText.commonCikisYap(), { confirmSignOut = true }, kind = ButtonKind.Neutral, icon = KI.Out, fill = true)
        }
    }
    KConfirmDialog(
        visible = confirmSignOut,
        title = AppText.commonCikisYap(),
        message = AppText.moreCikisOnay(),
        confirmText = AppText.commonCikisYap(),
        onConfirm = { confirmSignOut = false; onSignOut() },
        onDismiss = { confirmSignOut = false },
        danger = true,
        icon = KI.Out,
    )
}

/** Tema seçeneğinin adı. */
internal fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> AppText.akisTemaSistem()
    ThemeMode.LIGHT -> AppText.akisTemaAcik()
    ThemeMode.DARK -> AppText.akisTemaKoyu()
}

/** Tema seçimi (dil seçimi gibi): seçilince hemen uygulanır, cihazda saklanır. */
@Composable
fun ThemeScreen(container: AppContainer, onBack: () -> Unit) {
    val mode by container.themePreference.mode.collectAsStateWithLifecycle()
    Page(title = AppText.akisTema(), onBack = onBack, headerColor = moduleColor(KI.Gear)) { padding ->
        SettingsColumn(padding) {
            ThemeMode.entries.forEach { option ->
                KRadio(label = option.label(), selected = option == mode, onClick = { container.themePreference.choose(option) })
            }
            Note(AppText.akisTemaNotu())
        }
    }
}

/** Hesaptaki çocuklar ve kurumlar (her kurum bir grup); davet koduyla yeni çocuk eklenir. */
@Composable
fun MyChildrenScreen(access: Access, onBack: () -> Unit, onNavigate: (Any) -> Unit) {
    Page(title = AppText.akisCocuklarimVeKurumlarim(), onBack = onBack, headerColor = moduleColor(KI.Child)) { padding ->
        SettingsColumn(padding) {
            access.me.contexts.ifEmpty { null }?.forEach { ctx ->
                Section(ctx.organization.name) {
                    if (ctx.children.isEmpty()) Note(ctx.role.title)
                    ctx.children.forEach { c ->
                        Tile("${c.firstName} ${c.lastName}", leading = { Avatar(c.firstName, c.photoUrl) }, showChevron = false)
                    }
                }
            } ?: Section(access.me.organization.name) {
                access.children.forEach { c -> Tile("${c.firstName} ${c.lastName}", leading = { Avatar(c.firstName, c.photoUrl) }, showChevron = false) }
            }
            Tile(AppText.moreDavetKoduylaCocukEkle(), icon = KI.Plus, onClick = { onNavigate(AddChildRoute) })
        }
    }
}

// ---------------------------------------------------------------------------------------------------- çocuklar

/** Personelin çocuk listesi: sınıf seçici ve arama; satır çocuğun ayrıntısını açar. */
class GroupChildrenViewModel(private val classroom: ClassroomRepository, private val groupId: String) : ViewModel() {
    private val _state = MutableStateFlow<LoadState<List<ParticipantDto>>>(LoadState.Loading)
    val state: StateFlow<LoadState<List<ParticipantDto>>> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = LoadState.Loading
        viewModelScope.launch { _state.value = loadState { classroom.participants(groupId).sortedBy { it.firstName } } }
    }
}

@Composable
fun ChildrenScreen(container: AppContainer, access: Access, onBack: () -> Unit, onOpen: (ParticipantDto) -> Unit) {
    val (selected, select) = rememberClassSelection(access, allowAll = false)
    val groupId = selected ?: access.pickerGroups.first().id
    val vm = viewModel(key = "children/$groupId") { GroupChildrenViewModel(container.classroomRepository, groupId) }
    val state by vm.state.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    Page(
        title = AppText.akisCocuklar(),
        onBack = onBack,
        headerColor = moduleColor(KI.Child),
        header = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ClassPickerRow(access, groupId, allowAll = false, onSelect = { select(it) })
                KField(query, { query = it }, label = AppText.akisCocukAra(), icon = KI.Search)
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LoadStateView(state, onRetry = vm::load, modifier = Modifier.padding(top = padding.calculateTopPadding())) { children ->
                val q = query.trim().lowercase()
                val shown = children.filter { q.isEmpty() || "${it.firstName} ${it.lastName}".lowercase().contains(q) }
                LazyColumn(
                    Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = KresDims.screen,
                        end = KresDims.screen,
                        top = padding.calculateTopPadding() + KresDims.screen,
                        bottom = padding.calculateBottomPadding() + 40.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (shown.isEmpty()) item { EmptyState(AppText.v2peopleSonucYok()) }
                    items(shown, key = { it.id }) { c ->
                        Tile(
                            "${c.firstName} ${c.lastName}",
                            leading = { Avatar(c.firstName, c.photoUrl) },
                            subtitle = c.allergies?.let { AppText.akisAlerji(it) },
                            onClick = { onOpen(c) },
                        )
                    }
                }
            }
        }
    }
}
