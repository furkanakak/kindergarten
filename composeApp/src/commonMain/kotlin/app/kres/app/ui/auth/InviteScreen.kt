package app.kres.app.ui.auth

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import app.kres.app.ui.common.SectionCard
import app.kres.app.ui.common.PhoneCodeInput
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.userMessage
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

@Composable
fun InviteScreen(container: AppContainer, onBack: () -> Unit, signedIn: Boolean = false, onAccepted: () -> Unit = {}) {
    val vm = viewModel { InviteViewModel(container.authRepository, container.session, signedIn, onAccepted) }
    val state by vm.state.collectAsStateWithLifecycle()

    Page(title = if (signedIn) AppText.moreDavetKoduylaCocukEkle() else AppText.authDavetKodu(), onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 420.dp)) {
                Text(
                    if (signedIn) AppText.moreDavetKoduAciklama() else AppText.authKresinizinSizeGonderdigiDavetKodunu(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = state.code,
                    onValueChange = vm::onCodeChange,
                    label = { Text(AppText.authDavetKodu()) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.fillMaxWidth(),
                )

                val preview = state.preview
                if (preview == null) {
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = vm::checkCode, enabled = state.canCheckCode, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(AppText.authKoduKontrolEt())
                    }
                } else {
                    Spacer(Modifier.height(16.dp))
                    SectionCard(title = preview.organizationName) {
                        Text(AppText.authDavetCocuklari(preview.organizationName, invitedChildren(preview.children)), style = MaterialTheme.typography.bodyLarge)
                    }
                    if (state.needsPhoneCode) {
                        Spacer(Modifier.height(16.dp))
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
                        Spacer(Modifier.height(16.dp))
                        OutlinedTextField(
                            value = state.displayName,
                            onValueChange = vm::onNameChange,
                            label = { Text(AppText.authAdinizSoyadiniz()) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = state.email,
                            onValueChange = vm::onEmailChange,
                            label = { Text(AppText.authEPosta()) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = state.password,
                            onValueChange = vm::onPasswordChange,
                            label = { Text(AppText.authSifreEnAzKarakter(InviteViewModel.MIN_PASSWORD)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = vm::redeem, enabled = state.canRedeem, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Text(if (signedIn) AppText.authCocuguEkle() else AppText.authHesabimiAc())
                    }
                }

                state.error?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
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
