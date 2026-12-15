package app.kres.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText
import app.kres.shared.i18n.PasswordResetText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * "Şifremi unuttum": e-posta yazılır, sunucu hesap varsa tek kullanımlık sıfırlama linkini e-postayla gönderir.
 * Yanıt her durumda aynıdır ("hesap varsa e-posta gönderildi"): ekran hesabın olup olmadığını söylemez.
 */
class ForgotPasswordViewModel(private val send: suspend (email: String) -> Unit, email: String = "") : ViewModel() {
    data class UiState(
        val email: String = "",
        val busy: Boolean = false,
        val sent: Boolean = false,
        val error: String? = null,
    ) {
        val canSubmit: Boolean get() = !busy && email.trim().let { it.contains('@') && it.length >= 5 }
    }

    private val _state = MutableStateFlow(UiState(email = email))
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun onEmailChange(value: String) = _state.update { it.copy(email = value, error = null, sent = false) }

    fun submit() {
        val current = _state.value
        if (!current.canSubmit) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            attempt { send(current.email.trim()) }
                .onSuccess { _state.update { it.copy(busy = false, sent = true) } }
                .onFailure { e -> _state.update { it.copy(busy = false, error = e.userMessage()) } }
        }
    }
}

@Composable
fun ForgotPasswordScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = viewModel { ForgotPasswordViewModel(container.passwordResetRepository::forgotPassword) }
    val state by vm.state.collectAsStateWithLifecycle()
    val t = LocalSekerBulut.current
    val focus = LocalFocusManager.current
    val submit = {
        focus.clearFocus()
        vm.submit()
    }
    Page(title = PasswordResetText.sifremiUnuttum(), onBack = onBack) { padding ->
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
                Card(spacing = 14.dp) {
                    Text(PasswordResetText.aciklama(), style = MaterialTheme.typography.bodyMedium, color = t.muted)
                    KField(
                        value = state.email,
                        onValueChange = vm::onEmailChange,
                        label = AppText.authEPosta(),
                        icon = KI.User,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submit() }),
                    )
                    state.error?.let { FormError(it) }
                    if (state.sent) {
                        Text(PasswordResetText.gonderildi(), style = MaterialTheme.typography.bodyMedium, color = t.ink)
                    }
                    KButton(PasswordResetText.linkGonder(), onClick = submit, fill = true, enabled = state.canSubmit, loading = state.busy)
                    KButton(PasswordResetText.girisDon(), onClick = onBack, kind = ButtonKind.Text, fill = true)
                }
            }
        }
    }
}
