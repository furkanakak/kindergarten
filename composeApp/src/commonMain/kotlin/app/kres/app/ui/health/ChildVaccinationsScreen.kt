package app.kres.app.ui.health

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.network.ApiException
import app.kres.app.data.repository.ChildRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.EmptyState
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.PageFab
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.ChipRow
import app.kres.app.ui.design.Illustration
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.KConfirmDialog
import app.kres.app.ui.design.KDateField
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.Loader
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.StateMessage
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix
import app.kres.shared.model.SaveVaccinationRequest
import app.kres.shared.model.VaccinationDto
import app.kres.shared.model.VaccinationStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Velinin aşı kartı: yapılan aşılar ve yaklaşan / geciken dozlar. Veli girer, çocuğun öğretmeni görür.
 * Sağlık verisi olduğu için kayıt eklemek velinin güncel sağlık açık rızasını ister; yoksa sunucu
 * `409 health_consent_missing` döner ve ekran "Gizlilik ve izinler"e yönlendirir.
 */
class ChildVaccinationsViewModel(
    private val children: ChildRepository,
    firstChildId: String,
) : ViewModel() {
    data class UiState(
        val childId: String,
        val vaccinations: LoadState<List<VaccinationDto>> = LoadState.Loading,
        val saving: Boolean = false,
        val message: String? = null,
        /** Sağlık rızası eksik: ekran izin sayfasına giden bir yol gösterir. */
        val needsHealthConsent: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState(childId = firstChildId))
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    /** Süren yükleme; yenisi başlarken iptal edilir, böylece eski yanıt yenisinin üstüne yazılamaz. */
    private var loading: Job? = null

    fun selectChild(id: String) {
        if (id == _state.value.childId) return
        _state.update { it.copy(childId = id, vaccinations = LoadState.Loading, needsHealthConsent = false) }
        load()
    }

    /**
     * Listeyi yükler. Liste zaten ekrandaysa (kayıttan, silmeden sonra) yükleme göstergesine geçilmez: liste yerinde
     * kalır, yanıt gelince güncellenir. Aksi hâlde liste kaybolup yeniden çizilir ve ekran titrer.
     */
    fun load() {
        val childId = _state.value.childId
        if (_state.value.vaccinations !is LoadState.Ready) _state.update { it.copy(vaccinations = LoadState.Loading) }
        loading?.cancel()
        loading = viewModelScope.launch {
            val result = loadState { children.vaccinations(childId) }
            // Yenileme hatası ekrandaki listeyi silmez; seçili çocuk bu arada değiştiyse yanıt atılır.
            if (_state.value.childId != childId) return@launch
            if (result is LoadState.Ready || _state.value.vaccinations !is LoadState.Ready) _state.update { it.copy(vaccinations = result) }
        }
    }

    /** [existing] null ise yeni kayıt, değilse düzeltme. */
    fun save(existing: VaccinationDto?, request: SaveVaccinationRequest, onDone: () -> Unit) {
        val childId = _state.value.childId
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            attempt {
                if (existing == null) children.createVaccination(childId, request) else children.updateVaccination(existing.id, request)
            }
                .onSuccess {
                    _state.update { it.copy(saving = false, message = if (existing == null) AppText.healthAsiKaydiEklendi() else AppText.healthAsiKaydiGuncellendi()) }
                    onDone()
                    load() // sıralama ve durum sunucuda hesaplanır
                }
                .onFailure { e -> fail(e) }
        }
    }

    fun delete(vaccination: VaccinationDto) {
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            attempt { children.deleteVaccination(vaccination.id) }
                .onSuccess {
                    _state.update { it.copy(saving = false, message = AppText.healthKaydiSilindi(vaccination.vaccine)) }
                    load()
                }
                .onFailure { e -> fail(e) }
        }
    }

    private fun fail(e: Throwable) {
        val consent = (e as? ApiException)?.code == ApiException.HEALTH_CONSENT_MISSING
        _state.update { it.copy(saving = false, message = e.userMessage(), needsHealthConsent = consent) }
    }

    fun messageShown() = _state.update { it.copy(message = null) }
}

/**
 * Şeker Bulut `health` › Aşılar: her aşı bir kart (aşı ikonu, ad ve doz, tarih, durum rozeti). Sağlık rızası
 * eksikse üstte izin sayfasına giden bir uyarı kartı çıkar. Kayıt alt sayfadaki formla eklenir ya da düzeltilir.
 */
@Composable
fun ChildVaccinationsScreen(container: AppContainer, access: Access, onBack: () -> Unit, onOpenPrivacy: () -> Unit) {
    val vm = viewModel { ChildVaccinationsViewModel(container.childRepository, (access.selectedChild ?: access.children.first()).id) }
    // Seçili çocuk tek yerden gelir (üstteki seçici ya da bu ekrandaki seçim); ekran onu izler.
    val selectedId = access.selectedChild?.id
    LaunchedEffect(selectedId) { if (selectedId != null && selectedId != vm.state.value.childId) vm.selectChild(selectedId) }
    val state by vm.state.collectAsStateWithLifecycle()
    // Form alt sayfası: açık mı, açıksa hangi kayıt (null = yeni kayıt). Kayıt, sayfa kapanırken de içerik kaybolmasın
    // diye ayrı tutulur; değeri yalnızca dokunuşla değişir (çizim sırasında durum yazılmaz).
    var formOpen by remember { mutableStateOf(false) }
    var formFor by remember { mutableStateOf<VaccinationDto?>(null) }
    // Silme onayı ortadaki pencerede; kapanırken metin kaybolmasın diye son kayıt tutulur.
    var deleteOpen by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<VaccinationDto?>(null) }
    val child = access.children.firstOrNull { it.id == state.childId }

    Page(
        title = AppText.commonAsiKarti(),
        subtitle = child?.let { "${it.firstName} ${it.lastName}" },
        onBack = onBack,
        message = state.message,
        onMessageShown = vm::messageShown,
        headerColor = moduleColor(KI.Vac),
        floatingActionButton = {
            if (access.canEditVaccinations) PageFab(AppText.healthAsiEkle(), onClick = { formFor = null; formOpen = true })
        },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = padding.calculateTopPadding() + 18.dp, bottom = padding.calculateBottomPadding() + 120.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Sabit anahtarlar: liste yenilenince satırlar yer değiştirip yeniden çizilmez.
                if (access.children.size > 1) {
                    item(key = "children") {
                        ChipRow(Modifier.padding(bottom = 8.dp)) {
                            access.children.forEach { c ->
                                KChip(c.firstName, selected = c.id == state.childId, onClick = { container.session.selectChild(access.me.user.id, c.id) }, role = Role.RadioButton)
                            }
                        }
                    }
                }
                if (state.needsHealthConsent) {
                    item(key = "consent") {
                        Card(tint = LocalSekerBulut.current.danger, modifier = Modifier.padding(bottom = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                KIcon(KI.Health, size = 30.dp)
                                Text(AppText.healthAsiVeIlacKaydiIcin(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            }
                            KButton(AppText.healthGizlilikVeIzinler(), onOpenPrivacy, kind = ButtonKind.Secondary, icon = KI.Lock, small = true)
                        }
                    }
                }
                when (val s = state.vaccinations) {
                    LoadState.Loading -> item(key = "loading") { Loader(AppText.feedYukleniyor()) }
                    is LoadState.Failed -> item(key = "failed") {
                        StateMessage(Illustration.Error, AppText.designBirSorunOldu(), s.message) {
                            KButton(AppText.commonTekrarDene(), vm::load)
                        }
                    }
                    is LoadState.Ready -> {
                        if (s.value.isEmpty()) item(key = "empty") { EmptyState(AppText.healthAsiKaydiYokYapilanYa()) }
                        items(s.value, key = { it.id }) { v ->
                            VaccinationCard(
                                vaccination = v,
                                canEdit = access.canEditVaccinations,
                                busy = state.saving,
                                onEdit = { formFor = v; formOpen = true },
                                onDelete = { deleting = v; deleteOpen = true },
                            )
                        }
                    }
                }
            }
        }
    }

    KSheet(
        visible = formOpen,
        onDismiss = { formOpen = false },
        title = if (formFor == null) AppText.healthAsiKaydi() else AppText.healthAsiKaydiniDuzelt(),
    ) {
        // Her açılışta form o kaydın değerleriyle yeniden kurulur.
        key(formFor?.id) {
            val target = formFor
            VaccinationForm(
                existing = target,
                busy = state.saving,
                onDismiss = { formOpen = false },
                onSave = { request -> vm.save(target, request, onDone = { formOpen = false }) },
            )
        }
    }
    val toDelete = deleting
    KConfirmDialog(
        visible = deleteOpen && toDelete != null,
        title = AppText.healthKayitSilinsinMi(),
        message = toDelete?.let { v -> AppText.healthKaydiSilinecek(v.vaccine, v.doseLabel?.let { " ($it)" } ?: "") },
        confirmText = AppText.healthSil(),
        onConfirm = { toDelete?.let(vm::delete); deleteOpen = false },
        onDismiss = { deleteOpen = false },
        danger = true,
        icon = KI.Trash,
    )
}

@Composable
private fun VaccinationCard(vaccination: VaccinationDto, canEdit: Boolean, busy: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val t = LocalSekerBulut.current
    val kind = when (vaccination.status) {
        VaccinationStatus.DONE -> BadgeKind.Ok
        VaccinationStatus.PLANNED -> BadgeKind.Warn
        VaccinationStatus.OVERDUE -> BadgeKind.Bad
    }
    val date = vaccination.administeredOn?.let { AppText.healthYapildi(Format.date(it)) }
        ?: vaccination.dueOn?.let { AppText.healthSonTarih(Format.date(it)) }
    Card(padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(46.dp).background(mix(moduleColor(KI.Vac), 0.20f, t.surface), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) { KIcon(KI.Vac, size = 26.dp) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(vaccination.vaccine + (vaccination.doseLabel?.let { " · $it" } ?: ""), style = MaterialTheme.typography.titleSmall, color = t.ink)
                if (date != null) Text(date, style = KresType.tileSub, color = t.muted)
            }
            Badge(vaccination.status.title, kind)
        }
        vaccination.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = t.ink) }
        Note(AppText.commonGiren(vaccination.recordedByName))
        if (canEdit) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KButton(AppText.healthDuzelt(), onEdit, kind = ButtonKind.Secondary, icon = KI.Edit, small = true, enabled = !busy)
                KButton(AppText.healthSil(), onDelete, kind = ButtonKind.Neutral, icon = KI.Trash, small = true, enabled = !busy)
            }
        }
    }
}

@Composable
private fun VaccinationForm(existing: VaccinationDto?, busy: Boolean, onDismiss: () -> Unit, onSave: (SaveVaccinationRequest) -> Unit) {
    var vaccine by remember { mutableStateOf(existing?.vaccine.orEmpty()) }
    var dose by remember { mutableStateOf(existing?.doseLabel.orEmpty()) }
    var doneDate by remember { mutableStateOf(existing?.administeredOn) }
    var dueDate by remember { mutableStateOf(existing?.dueOn) }
    var note by remember { mutableStateOf(existing?.note.orEmpty()) }

    // Sunucu kuralı: yapıldığı tarih ya da son tarihten en az biri.
    val valid = vaccine.isNotBlank() && (doneDate != null || dueDate != null)

    KField(vaccine, { vaccine = it }, label = AppText.healthAsiOrKkk(), icon = KI.Vac)
    KField(dose, { dose = it }, label = AppText.healthDozOr2Doz())
    // İki tarih de isteğe bağlı: seçicideki "Temizle" ile boşaltılabilir.
    KDateField(doneDate, { doneDate = it }, label = AppText.healthYapildigiGun(), onClear = { doneDate = null })
    KDateField(dueDate, { dueDate = it }, label = AppText.healthSonTarih2(), onClear = { dueDate = null })
    KField(note, { note = it }, label = AppText.commonNotIstegeBagli(), lines = 3)
    Note(AppText.healthYapilanAsiIcinYapildigiGunu())
    KButton(
        AppText.commonKaydet(),
        onClick = {
            onSave(
                SaveVaccinationRequest(
                    vaccine = vaccine.trim(),
                    doseLabel = dose.trim().ifBlank { null },
                    administeredOn = doneDate,
                    dueOn = dueDate,
                    note = note.trim().ifBlank { null },
                ),
            )
        },
        fill = true,
        icon = KI.Check,
        loading = busy,
        enabled = valid,
    )
    KButton(AppText.commonVazgec(), onClick = onDismiss, kind = ButtonKind.Text, fill = true)
}
