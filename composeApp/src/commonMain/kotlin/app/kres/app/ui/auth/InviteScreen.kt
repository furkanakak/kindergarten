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
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.userMessage
import app.kres.shared.model.InvitePreviewResponse
import app.kres.shared.model.RedeemInviteRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Velinin davet koduyla hesap açması. İki adım:
 *  1. Kod girilir, sunucudan önizleme alınır ("Papatya Çocuk Evi · Defne için Anne daveti").
 *  2. Ad, e-posta ve şifre girilir; hesap açılır ve oturum başlar.
 */
class InviteViewModel(
    private val auth: AuthRepository,
    private val session: SessionManager,
) : ViewModel() {
    data class UiState(
        val code: String = "",
        val preview: InvitePreviewResponse? = null,
        val displayName: String = "",
        val email: String = "",
        val password: String = "",
        val busy: Boolean = false,
        val error: String? = null,
    ) {
        val canCheckCode: Boolean get() = !busy && code.isNotBlank()
        val canRedeem: Boolean
            get() = !busy && preview != null && displayName.isNotBlank() && email.contains('@') && password.length >= MIN_PASSWORD
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun onCodeChange(value: String) = _state.update { it.copy(code = value.uppercase(), preview = null, error = null) }
    fun onNameChange(value: String) = _state.update { it.copy(displayName = value, error = null) }
    fun onEmailChange(value: String) = _state.update { it.copy(email = value, error = null) }
    fun onPasswordChange(value: String) = _state.update { it.copy(password = value, error = null) }

    fun checkCode() = run(_state.value.canCheckCode) {
        val preview = auth.previewInvite(_state.value.code)
        _state.update { it.copy(busy = false, preview = preview) }
    }

    fun redeem() = run(_state.value.canRedeem) {
        val s = _state.value
        val response = auth.redeemInvite(RedeemInviteRequest(s.code.trim(), s.displayName.trim(), s.email.trim(), s.password))
        session.onAuthenticated(response)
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
fun InviteScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = viewModel { InviteViewModel(container.authRepository, container.session) }
    val state by vm.state.collectAsStateWithLifecycle()

    Page(title = AppText.authDavetKodu(), onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 420.dp)) {
                Text(
                    AppText.authKresinizinSizeGonderdigiDavetKodunu(),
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
                        Text(AppText.authIcinDaveti(preview.participantFirstName, preview.relation.lowercase()), style = MaterialTheme.typography.bodyLarge)
                    }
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
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = vm::redeem, enabled = state.canRedeem, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(AppText.authHesabimiAc())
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
