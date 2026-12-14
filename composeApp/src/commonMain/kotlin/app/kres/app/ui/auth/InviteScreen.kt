package app.kres.app.ui.auth

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.AuthRepository
import app.kres.app.session.SessionManager
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.PhoneCodeInput
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.model.InvitePreviewResponse
import app.kres.shared.model.InvitedChild
import app.kres.shared.model.RedeemInviteRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Davet koduyla çocuğa bağlanma. İki kullanım:
 *  - Oturum yokken (giriş ekranından): kod → önizleme → ad, e-posta, şifre → hesap açılır.
 *  - Oturum açıkken ("Daha" → "Davet koduyla çocuk ekle", [signedIn]): kod → önizleme → çocuk bu hesaba eklenir;
 *    başka kurumdaysa o kurumun bağlamına geçilir. Yeni hesap açılmaz.
 * Davet bir numaraya bağlıysa ([InvitePreviewResponse.phoneVerification]) o numaraya gelen kod da istenir.
 */
class InviteViewModel(
    private val auth: AuthRepository,
    private val session: SessionManager,
    private val signedIn: Boolean = false,
    private val onAccepted: () -> Unit = {},
) : ViewModel() {
    data class UiState(
        val code: String = "",
        val preview: InvitePreviewResponse? = null,
        val displayName: String = "",
        val email: String = "",
        val password: String = "",
        val phoneCode: String = "",
        /** Kodun gönderildiği numara (gizli); gönderilince dolar. */
        val codeSentTo: String? = null,
        val busy: Boolean = false,
        val error: String? = null,
        val signedIn: Boolean = false,
    ) {
        val needsPhoneCode: Boolean get() = preview?.phoneVerification == true
        private val phoneCodeReady: Boolean get() = !needsPhoneCode || phoneCode.length == 6
        val canCheckCode: Boolean get() = !busy && code.isNotBlank()
        val canRedeem: Boolean
            get() = !busy && preview != null && phoneCodeReady &&
                (signedIn || (displayName.isNotBlank() && email.contains('@') && password.length >= MIN_PASSWORD))
    }

    private val _state = MutableStateFlow(UiState(signedIn = signedIn))
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun onCodeChange(value: String) =
        _state.update { it.copy(code = value.uppercase(), preview = null, phoneCode = "", codeSentTo = null, error = null) }
    fun onNameChange(value: String) = _state.update { it.copy(displayName = value, error = null) }
    fun onEmailChange(value: String) = _state.update { it.copy(email = value, error = null) }
    fun onPasswordChange(value: String) = _state.update { it.copy(password = value, error = null) }
    fun onPhoneCodeChange(value: String) = _state.update { it.copy(phoneCode = value.filter(Char::isDigit).take(6), error = null) }

    fun sendPhoneCode() = run(_state.value.preview != null && !_state.value.busy) {
        val sent = auth.sendInvitePhoneCode(_state.value.code)
        _state.update { it.copy(busy = false, codeSentTo = sent.maskedPhone) }
    }

    fun checkCode() = run(_state.value.canCheckCode) {
        val preview = auth.previewInvite(_state.value.code)
        _state.update { it.copy(busy = false, preview = preview) }
    }

    fun redeem() = run(_state.value.canRedeem) {
        val s = _state.value
        val phoneCode = s.phoneCode.takeIf { s.needsPhoneCode }
        if (s.signedIn) {
            session.acceptInvite(s.code.trim(), phoneCode)
            _state.update { it.copy(busy = false) }
            onAccepted()
        } else {
            val response = auth.redeemInvite(RedeemInviteRequest(s.code.trim(), s.displayName.trim(), s.email.trim(), s.password, phoneCode))
            session.onAuthenticated(response)
        }
    }

    private fun run(allowed: Boolean, block: suspend () -> Unit) {
        if (!allowed) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            attempt { block() }.onFailure { e -> _state.update { it.copy(busy = false, error = e.userMessage()) } }
        }
    }

    companion object {
        const val MIN_PASSWORD = 8
    }
}

/**
 * Şeker Bulut `prereg` düzeninde davet kodu: bulutlu başlık, kod kartı; kod doğrulanınca kurumun adı ve davet
 * edilen çocuklar renkli bir kartta, ardından (gerekirse) telefon kodu ve hesap bilgileri.
 */
@Composable
fun InviteScreen(container: AppContainer, onBack: () -> Unit, signedIn: Boolean = false, onAccepted: () -> Unit = {}) {
    val vm = viewModel { InviteViewModel(container.authRepository, container.session, signedIn, onAccepted) }
    val state by vm.state.collectAsStateWithLifecycle()
    val t = LocalSekerBulut.current

    Page(
        title = if (signedIn) AppText.moreDavetKoduylaCocukEkle() else AppText.authDavetKodu(),
        onBack = onBack,
        headerColor = moduleColor(KI.Form),
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, top = padding.calculateTopPadding() + 18.dp, bottom = padding.calculateBottomPadding() + 40.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                val preview = state.preview
                Card(spacing = 14.dp) {
                    Text(
                        if (signedIn) AppText.moreDavetKoduAciklama() else AppText.authKresinizinSizeGonderdigiDavetKodunu(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = t.muted,
                    )
                    KField(
                        value = state.code,
                        onValueChange = vm::onCodeChange,
                        label = AppText.authDavetKodu(),
                        icon = KI.Form,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    )
                    if (preview == null) {
                        state.error?.let { FormError(it) }
                        KButton(AppText.authKoduKontrolEt(), onClick = vm::checkCode, fill = true, icon = KI.Search, enabled = state.canCheckCode, loading = state.busy)
                    }
                }

                if (preview != null) {
                    Card(tint = moduleColor(KI.Okay)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            KIcon(KI.Okay, size = 36.dp)
                            Text(preview.organizationName, style = MaterialTheme.typography.titleMedium, color = t.ink, modifier = Modifier.weight(1f))
                        }
                        Text(AppText.authDavetCocuklari(preview.organizationName, invitedChildren(preview.children)), style = MaterialTheme.typography.bodyLarge, color = t.ink)
                    }
                    Card(spacing = 14.dp) {
                        if (state.needsPhoneCode) {
                            PhoneCodeInput(
                                explanation = AppText.authDavetNumarayaBagli(preview.maskedPhone.orEmpty()),
                                code = state.phoneCode,
                                onCodeChange = vm::onPhoneCodeChange,
                                sentTo = state.codeSentTo,
                                busy = state.busy,
                                onSend = vm::sendPhoneCode,
                            )
                        }
                        if (!signedIn) {
                            KField(
                                value = state.displayName,
                                onValueChange = vm::onNameChange,
                                label = AppText.authAdinizSoyadiniz(),
                                icon = KI.User,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                            )
                            KField(
                                value = state.email,
                                onValueChange = vm::onEmailChange,
                                label = AppText.authEPosta(),
                                icon = KI.Msg,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            )
                            KField(
                                value = state.password,
                                onValueChange = vm::onPasswordChange,
                                label = AppText.authSifreEnAzKarakter(InviteViewModel.MIN_PASSWORD),
                                icon = KI.Lock,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            )
                        }
                        state.error?.let { FormError(it) }
                        KButton(
                            if (signedIn) AppText.authCocuguEkle() else AppText.authHesabimiAc(),
                            onClick = vm::redeem,
                            fill = true,
                            icon = KI.Check,
                            enabled = state.canRedeem,
                            loading = state.busy,
                        )
                    }
                }
            }
        }
    }
}

/** "Defne (anne)", "Defne (anne) ve Can (anne)"; davet velinin kurumdaki tüm çocuklarını kapsar. */
internal fun invitedChildren(children: List<InvitedChild>): String {
    val parts = children.map { "${it.firstName} (${it.relation.lowercase()})" }
    return if (parts.size <= 1) parts.firstOrNull().orEmpty()
    else parts.dropLast(1).joinToString(", ") + " ${AppText.mainVe()} " + parts.last()
}
