package app.kres.app.ui.polls

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.session.Access
import app.kres.app.ui.common.AudiencePicker
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.defaultAudience
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KCheckbox
import app.kres.app.ui.design.KConfirmDialog
import app.kres.app.ui.design.KDateField
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KTimeField
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.moduleColor
import app.kres.shared.i18n.AppText
import app.kres.shared.model.CreatePollRequest
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toInstant

/** Yeni anket sayfasının test etiketleri. */
object PollCreateTags {
    const val QUESTION = "poll-create-question"
    const val PUBLISH = "poll-create-publish"
    fun option(index: Int) = "poll-create-option-$index"
}

/**
 * Yeni anket sayfası (anketlerin "+" düğmesinden açılır). Anket listesiyle aynı ViewModel'i kullanır ([listOwner]:
 * anket listesinin yığın kaydı); yayınlanınca liste güncellenir, sayfa kapanır ve listede "yayınlandı" notu çıkar.
 */
@Composable
fun PollCreateScreen(
    container: AppContainer,
    access: Access,
    onBack: () -> Unit,
    listOwner: ViewModelStoreOwner = checkNotNull(LocalViewModelStoreOwner.current),
) {
    val vm = viewModel(viewModelStoreOwner = listOwner) { PollsViewModel(container.communityRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    PollCreatePage(
        access,
        busy = state.busy,
        onBack = onBack,
        onCreate = { vm.create(it, onDone = onBack) },
        // Hata burada gösterilir; "yayınlandı" notu sayfa kapanınca listede çıkar.
        message = state.message?.takeIf { it != AppText.pollsAnketYayinlandi() },
        onMessageShown = vm::messageShown,
    )
}

/**
 * Yeni anket formu: hedef, soru, seçenekler, "birden çok seçilebilsin", "anonim anket", isteğe bağlı kapanış.
 * Yazılmış bir şey varken geri gidilirse (başlıktaki geri, sistem geri hareketi, masaüstünde Esc) önce sorulur.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PollCreatePage(
    access: Access,
    busy: Boolean,
    onBack: () -> Unit,
    onCreate: (CreatePollRequest) -> Unit,
    message: String? = null,
    onMessageShown: () -> Unit = {},
) {
    val defaultGroup = remember(access) { access.defaultAudience() }
    var question by remember { mutableStateOf("") }
    var options by remember { mutableStateOf(listOf("", "")) }
    var multiple by remember { mutableStateOf(false) }
    var anonymous by remember { mutableStateOf(false) }
    var groupId by remember { mutableStateOf(defaultGroup) }
    // İsteğe bağlı kapanış: gün seçilmezse anket elle kapatılana kadar açık kalır; saat seçilmezse gün sonunda kapanır.
    var closeDate by remember { mutableStateOf<LocalDate?>(null) }
    var closeTime by remember { mutableStateOf<LocalTime?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }

    val filled = options.map { it.trim() }.filter { it.isNotEmpty() }
    val closesAt = closeDate?.let { LocalDateTime(it, closeTime ?: LocalTime(23, 59)).toInstant(access.timeZone) }
    val closesValid = closesAt == null || closesAt > Clock.System.now()
    val dirty = question.isNotBlank() || options.any { it.isNotBlank() } || options.size != 2 ||
        multiple || anonymous || groupId != defaultGroup || closeDate != null
    val tryBack = { if (dirty && !busy) confirmDiscard = true else onBack() }

    // Sistem geri hareketi: değişiklik varsa önce sorulur. Soru penceresi açıkken geri, pencerenin kendisini kapatır.
    BackHandler(enabled = dirty && !confirmDiscard) { tryBack() }

    Page(
        title = AppText.pollsYeniAnket(),
        onBack = tryBack,
        headerColor = moduleColor(KI.Poll),
        message = message,
        onMessageShown = onMessageShown,
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .imePadding()
                // Masaüstünde Esc (odak sayfadayken) başlıktaki geri ile aynıdır; BackHandler masaüstünde Esc dinlemez.
                .onKeyEvent { e ->
                    (e.type == KeyEventType.KeyDown && e.key == Key.Escape).also { if (it) tryBack() }
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AudiencePicker(access, groupId, onChange = { groupId = it })
                KField(question, { question = it }, label = AppText.pollsSoru(), modifier = Modifier.testTag(PollCreateTags.QUESTION))
                options.forEachIndexed { index, text ->
                    KField(
                        value = text,
                        onValueChange = { value -> options = options.toMutableList().also { it[index] = value } },
                        label = AppText.pollsSecenek(index + 1),
                        modifier = Modifier.testTag(PollCreateTags.option(index)),
                    )
                }
                KButton(AppText.pollsSecenekEkle(), onClick = { options = options + "" }, kind = ButtonKind.Secondary, icon = KI.Plus, fill = true)
                KCheckbox(AppText.pollsBirdenCokSecilebilsin(), multiple, onCheckedChange = { multiple = it })
                KCheckbox(AppText.pollsAnonimAnket(), anonymous, onCheckedChange = { anonymous = it }, modifier = Modifier.testTag(PollTags.ANONYMOUS_CHECK))
                if (anonymous) Note(AppText.pollsAnonimAciklama())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KDateField(
                        closeDate, { closeDate = it },
                        label = AppText.v2formsKapanisIstegeBagli(),
                        min = access.today(),
                        onClear = { closeDate = null; closeTime = null },
                        modifier = Modifier.weight(1f),
                    )
                    if (closeDate != null) {
                        KTimeField(
                            closeTime, { closeTime = it },
                            label = AppText.v2formsSaat(),
                            optional = true,
                            error = if (closesValid) null else AppText.designGecersizDeger(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                KButton(
                    AppText.commonYayinla(),
                    onClick = { onCreate(CreatePollRequest(question.trim(), filled, multiple, groupId, closesAt = closesAt, anonymous = anonymous)) },
                    enabled = question.isNotBlank() && filled.size >= 2 && closesValid,
                    loading = busy,
                    fill = true,
                    modifier = Modifier.padding(top = 6.dp).testTag(PollCreateTags.PUBLISH),
                )
            }
        }
    }

    KConfirmDialog(
        visible = confirmDiscard,
        title = AppText.dialogDegisikliklerSilinsinMi(),
        message = AppText.dialogKaydedilmemisDegisiklikler(),
        confirmText = AppText.dialogKaydetmedenCik(),
        onConfirm = { confirmDiscard = false; onBack() },
        onDismiss = { confirmDiscard = false },
        danger = true,
        dismissText = AppText.dialogDuzenlemeyeDevamEt(),
    )
}
