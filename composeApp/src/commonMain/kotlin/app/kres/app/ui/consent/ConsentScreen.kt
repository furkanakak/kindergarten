package app.kres.app.ui.consent

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.LegalRepository
import app.kres.app.session.SessionManager
import app.kres.app.ui.common.ContentPadding
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.LoadStateView
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.SectionCard
import app.kres.app.ui.common.StatusPill
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.loadState
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.common.valueOrNull
import app.kres.app.ui.theme.StatusColors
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

    Page(
        title = AppText.commonKvkkVeGizlilik(),
        onBack = onBack,
        message = message,
        onMessageShown = vm::messageShown,
        actions = {
            if (mandatory) TextButton(onClick = container.session::signOut) { Text(AppText.consentCikis()) }
        },
    ) { padding ->
        LoadStateView(documents, onRetry = vm::load, modifier = Modifier.padding(padding)) { docs ->
            Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
                LazyColumn(
                    Modifier.weight(1f).widthIn(max = 720.dp),
                    contentPadding = ContentPadding,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(docs, key = { it.id }) { doc ->
                        LegalDocumentCard(doc, busy = busyId == doc.id, onDecide = { vm.decide(doc, it) })
                    }
                }
                if (mandatory) {
                    val allDecided = docs.all(ConsentViewModel::isDecided)
                    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = vm::finish,
                            enabled = allDecided,
                            modifier = Modifier.fillMaxWidth().padding(16.dp).height(48.dp),
                        ) {
                            Text(if (allDecided) AppText.consentDevamEt() else AppText.consentDevamEtmekIcinHerMetne())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegalDocumentCard(doc: LegalDocumentDto, busy: Boolean, onDecide: (Boolean) -> Unit) {
    var expanded by rememberSaveable(doc.id) { mutableStateOf(doc.myDecision == null) }
    val decision = doc.myDecision

    SectionCard(
        title = doc.title,
        trailing = {
            when {
                decision == null -> StatusPill(AppText.consentKararBekleniyor(), StatusColors.warning)
                doc.kind == LegalDocumentKind.PRIVACY_NOTICE -> StatusPill(AppText.consentOkundu(), StatusColors.positive)
                decision.accepted -> StatusPill(AppText.consentOnaylandi(), StatusColors.positive)
                else -> StatusPill(AppText.consentOnaylanmadi(), StatusColors.neutral)
            }
        },
    ) {
        Text(
            when (doc.kind) {
                LegalDocumentKind.PRIVACY_NOTICE -> AppText.consentAydinlatmaMetniSurum(doc.version)
                LegalDocumentKind.EXPLICIT_CONSENT -> AppText.consentAcikRizaSurum(doc.purpose.title, doc.version)
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (expanded) doc.body else doc.body.take(PREVIEW_LENGTH) + if (doc.body.length > PREVIEW_LENGTH) "…" else "",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (doc.body.length > PREVIEW_LENGTH) {
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) AppText.consentDahaAzGoster() else AppText.consentTamaminiOku()) }
        }
        decision?.let {
            Text(
                AppText.consentKararTarihi(Format.dateTime(it.decidedAt, TimeZone.currentSystemDefault())),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (doc.kind) {
                LegalDocumentKind.PRIVACY_NOTICE ->
                    if (decision?.accepted != true) {
                        Button(onClick = { onDecide(true) }, enabled = !busy) { Text(AppText.consentOkudumAnladim()) }
                    }
                LegalDocumentKind.EXPLICIT_CONSENT -> {
                    if (decision?.accepted != true) {
                        Button(onClick = { onDecide(true) }, enabled = !busy) { Text(AppText.consentOnayliyorum()) }
                    }
                    if (decision == null || decision.accepted) {
                        OutlinedButton(onClick = { onDecide(false) }, enabled = !busy) {
                            Text(if (decision == null) AppText.consentOnaylamiyorum() else AppText.consentRizamiGeriAl())
                        }
                    }
                }
            }
        }
    }
}

private const val PREVIEW_LENGTH = 280
