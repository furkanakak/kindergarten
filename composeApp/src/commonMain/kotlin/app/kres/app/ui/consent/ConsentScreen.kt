package app.kres.app.ui.consent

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.LegalRepository
import app.kres.app.session.SessionManager
import app.kres.app.ui.common.BarAction
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.design.Badge
import app.kres.app.ui.design.BadgeKind
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KLink
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.model.ConsentPurpose
import app.kres.shared.model.LegalDocumentDto
import app.kres.shared.model.LegalDocumentKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

/**
 * KVKK metinleri.
 *
 * - Aydınlatma metni (PRIVACY_NOTICE): bilgilendirmedir, "Okudum, anladım" ile onaylanır; reddedilemez.
 * - Açık rıza (EXPLICIT_CONSENT): kullanıcı verebilir ya da vermeyebilir. Vermemek de bir karardır;
 *   uygulama açılır, yalnızca o amaçla işlem yapılmaz (ör. fotoğraf rızası yoksa çocuk fotoğrafa etiketlenmez).
 *
 * [mandatory] true ise ekran girişten sonra zorunlu olarak açılmıştır: her metne karar verilmeden devam edilemez.
 * Aynı ekran "Daha › KVKK ve gizlilik" menüsünden kararları değiştirmek için de açılır.
 */
class ConsentViewModel(
    private val legal: LegalRepository,
    private val session: SessionManager,
) : ViewModel() {
    private val _documents = MutableStateFlow<LoadState<List<LegalDocumentDto>>>(LoadState.Loading)
    val documents: StateFlow<LoadState<List<LegalDocumentDto>>> = _documents.asStateFlow()

    private val _busyDocumentId = MutableStateFlow<String?>(null)
    val busyDocumentId: StateFlow<String?> = _busyDocumentId.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        load()
    }

    fun load() {
        _documents.value = LoadState.Loading
        viewModelScope.launch { _documents.value = loadState { legal.documents() } }
    }

    fun decide(document: LegalDocumentDto, accepted: Boolean) {
        _busyDocumentId.value = document.id
        viewModelScope.launch {
            attempt { legal.decide(document.id, accepted) }
                .onSuccess { updated ->
                    val list = _documents.value.valueOrNull ?: return@onSuccess
                    _documents.value = LoadState.Ready(list.map { if (it.id == updated.id) updated else it })
                }
                .onFailure { _message.value = it.userMessage() }
            _busyDocumentId.value = null
        }
    }

    /** Zorunlu modda: tüm kararlar verildiyse oturumu yeniler; App.kt ana ekrana geçer. */
    fun finish() {
        viewModelScope.launch { session.refresh() }
    }

    fun messageShown() {
        _message.value = null
    }

    companion object {
        /** Sunucunun `consentRequired` kuralının istemcideki karşılığı (bkz. server/core/Policy.kt). */
        fun isDecided(doc: LegalDocumentDto): Boolean = when (doc.kind) {
            LegalDocumentKind.PRIVACY_NOTICE -> doc.myDecision?.accepted == true
            LegalDocumentKind.EXPLICIT_CONSENT -> doc.myDecision != null
        }
    }
}

@Composable
fun ConsentScreen(container: AppContainer, mandatory: Boolean, onBack: (() -> Unit)?) {
    val vm = viewModel { ConsentViewModel(container.legalRepository, container.session) }
    val documents by vm.documents.collectAsStateWithLifecycle()
    val busyId by vm.busyDocumentId.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val t = LocalSekerBulut.current

    Page(
        title = AppText.commonKvkkVeGizlilik(),
        onBack = onBack,
        message = message,
        onMessageShown = vm::messageShown,
        headerColor = moduleColor(KI.Okay),
        actions = {
            if (mandatory) BarAction(KI.Out, AppText.consentCikis(), container.session::signOut)
        },
    ) { padding ->
        LoadStateView(documents, onRetry = vm::load, modifier = Modifier.padding(padding)) { docs ->
            Column(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding()), horizontalAlignment = Alignment.CenterHorizontally) {
                LazyColumn(
                    Modifier.weight(1f).widthIn(max = 720.dp).fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = KresDims.screen,
                        end = KresDims.screen,
                        top = padding.calculateTopPadding() + KresDims.screen,
                        bottom = 40.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(KresDims.gap),
                ) {
                    item {
                        Text(
                            if (mandatory) {
                                AppText.consentDevamEtmedenOnceKisiselVerilerinizin() +
                                    AppText.consentAcikRizaMetinleriniOnaylamakZorunda()
                            } else {
                                AppText.consentAcikRizaKararlariniziIstediginizZaman()
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = t.muted,
                        )
                    }
                    items(docs, key = { it.id }) { doc ->
                        LegalDocumentCard(doc, busy = busyId == doc.id, onDecide = { vm.decide(doc, it) })
                    }
                }
                if (mandatory) {
                    // Zorunlu modda "Devam et" listenin dışında, ekranın altına sabittir.
                    val allDecided = docs.all(ConsentViewModel::isDecided)
                    Box(Modifier.fillMaxWidth().background(t.bg), contentAlignment = Alignment.Center) {
                        KButton(
                            if (allDecided) AppText.consentDevamEt() else AppText.consentDevamEtmekIcinHerMetne(),
                            onClick = vm::finish,
                            enabled = allDecided,
                            fill = true,
                            modifier = Modifier.widthIn(max = 720.dp).padding(horizontal = KresDims.screen, vertical = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Onay kartı (`.card` onaylar ekranı): solda 40'lık ikon, kalın başlık ve altında tür/sürüm satırı, sağda durum
 * rozeti; altında metin (uzunsa kısaltılmış, "Tamamını oku" ile açılır) ve karar düğmeleri.
 */
@Composable
private fun LegalDocumentCard(doc: LegalDocumentDto, busy: Boolean, onDecide: (Boolean) -> Unit) {
    val t = LocalSekerBulut.current
    var expanded by rememberSaveable(doc.id) { mutableStateOf(doc.myDecision == null) }
    val decision = doc.myDecision

    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KIcon(documentIcon(doc), size = 40.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    doc.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.5.sp),
                    color = t.ink,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    when (doc.kind) {
                        LegalDocumentKind.PRIVACY_NOTICE -> AppText.consentAydinlatmaMetniSurum(doc.version)
                        LegalDocumentKind.EXPLICIT_CONSENT -> AppText.consentAcikRizaSurum(doc.purpose.title, doc.version)
                    },
                    style = KresType.tileSub,
                    color = t.muted,
                )
            }
            when {
                decision == null -> Badge(AppText.consentKararBekleniyor(), BadgeKind.Warn)
                doc.kind == LegalDocumentKind.PRIVACY_NOTICE -> Badge(AppText.consentOkundu(), BadgeKind.Ok)
                decision.accepted -> Badge(AppText.consentOnaylandi(), BadgeKind.Ok)
                else -> Badge(AppText.consentOnaylanmadi(), BadgeKind.Neutral)
            }
        }
        Text(
            if (expanded) doc.body else doc.body.take(PREVIEW_LENGTH) + if (doc.body.length > PREVIEW_LENGTH) "…" else "",
            style = MaterialTheme.typography.bodyMedium,
            color = t.ink,
        )
        if (doc.body.length > PREVIEW_LENGTH) {
            KLink(if (expanded) AppText.consentDahaAzGoster() else AppText.consentTamaminiOku(), { expanded = !expanded })
        }
        decision?.let {
            Note(AppText.consentKararTarihi(Format.dateTime(it.decidedAt, TimeZone.currentSystemDefault())))
        }
        val showAccept = decision?.accepted != true
        val showReject = doc.kind == LegalDocumentKind.EXPLICIT_CONSENT && (decision == null || decision.accepted)
        if (showAccept || showReject) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (showAccept) {
                    KButton(
                        if (doc.kind == LegalDocumentKind.PRIVACY_NOTICE) AppText.consentOkudumAnladim() else AppText.consentOnayliyorum(),
                        onClick = { onDecide(true) },
                        icon = KI.Check,
                        enabled = !busy,
                    )
                }
                if (showReject) {
                    KButton(
                        if (decision == null) AppText.consentOnaylamiyorum() else AppText.consentRizamiGeriAl(),
                        onClick = { onDecide(false) },
                        kind = ButtonKind.Neutral,
                        enabled = !busy,
                    )
                }
            }
        }
    }
}

/** Metnin ikonu: aydınlatma metni kilit, açık rıza amacına göre (fotoğraf, sağlık, genel onay). */
private fun documentIcon(doc: LegalDocumentDto): KI = when (doc.kind) {
    LegalDocumentKind.PRIVACY_NOTICE -> KI.Lock
    LegalDocumentKind.EXPLICIT_CONSENT -> when (doc.purpose) {
        ConsentPurpose.MEDIA -> KI.Cam
        ConsentPurpose.HEALTH -> KI.Med
        ConsentPurpose.GENERAL -> KI.Okay
    }
}

private const val PREVIEW_LENGTH = 280
