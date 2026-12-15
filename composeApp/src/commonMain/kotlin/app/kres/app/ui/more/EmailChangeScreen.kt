package app.kres.app.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Giriş e-postasını değiştirme (veli, öğretmen, müdür): yeni adres ve mevcut şifre yazılır, yeni adrese 6 haneli kod
 * gider, kod uygulamada yazılınca giriş adresi değişir (eski adrese bilgi gider). Oturum ve hesap aynı kalır.
 */
class EmailChangeViewModel(
    private val auth: AuthRepository,
    private val session: SessionManager,
) : ViewModel() {
    data class UiState(
        val email: String = "",
        val password: String = "",
        val code: String = "",
        val sentTo: String? = null,
        val busy: Boolean = false,
        val error: String? = null,
        val done: Boolean = false,
    ) {
        val emailValid: Boolean get() = EMAIL.matches(email.trim())
        val canSend: Boolean get() = !busy && emailValid && password.isNotEmpty()
        val canConfirm: Boolean get() = !busy && sentTo != null && code.length == 6
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Adres değişince gönderilmiş kod geçersiz sayılır: yeni adres için yeniden istenir. */
    fun onEmailChange(value: String) = _state.update { it.copy(email = value, sentTo = null, code = "", error = null) }
    fun onPasswordChange(value: String) = _state.update { it.copy(password = value, error = null) }
    fun onCodeChange(value: String) = _state.update { it.copy(code = value.filter(Char::isDigit).take(6), error = null) }

    fun send() = run(_state.value.canSend) {
        val s = _state.value
        val sent = auth.sendEmailChangeCode(s.email, s.password)
        _state.update { it.copy(busy = false, sentTo = sent.maskedEmail) }
    }

    fun confirm() = run(_state.value.canConfirm) {
        auth.confirmEmailChange(_state.value.code)
        session.refresh()
        _state.update { it.copy(busy = false, done = true) }
    }

    private fun run(allowed: Boolean, block: suspend () -> Unit) {
        if (!allowed) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            attempt { block() }.onFailure { e -> _state.update { it.copy(busy = false, error = e.userMessage()) } }
        }
    }

    private companion object {
        /** Girişteki e-posta kuralıyla aynı (sunucu da denetler). */
        val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}

@Composable
fun EmailChangeScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = viewModel { EmailChangeViewModel(container.authRepository, container.session) }
    val state by vm.state.collectAsStateWithLifecycle()
    Page(
        title = AppText.moreEpostaAdresim(),
        onBack = onBack,
        headerColor = moduleColor(KI.Msg),
        message = if (state.done) AppText.moreEpostaDegisti() else null,
        onMessageShown = onBack,
    ) { padding ->
        Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Note(AppText.moreEpostaAciklama())
                KField(
                    value = state.email,
                    onValueChange = vm::onEmailChange,
                    label = AppText.moreYeniEposta(),
                    icon = KI.Msg,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                )
                KField(
                    value = state.password,
                    onValueChange = vm::onPasswordChange,
                    label = AppText.moreMevcutSifre(),
                    icon = KI.Lock,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                )
                PhoneCodeInput(
                    explanation = null,
                    code = state.code,
                    onCodeChange = vm::onCodeChange,
                    sentTo = state.sentTo,
                    busy = state.busy || !state.canSend,
                    onSend = vm::send,
                    sentNote = { AppText.moreEpostaKodGonderildi(it) },
                )
                KButton(AppText.moreEpostayiDegistir(), vm::confirm, enabled = state.canConfirm, loading = state.busy && state.sentTo != null, fill = true)
                state.error?.let { Text(it, color = LocalSekerBulut.current.danger, style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}
