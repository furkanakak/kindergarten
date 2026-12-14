package app.kres.app.ui.auth

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.repository.AuthRepository
import app.kres.app.session.SessionManager
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.userMessage
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/*
 * Her ekran iki parçadan oluşur:
 *  - ViewModel: ekranın durumu ve kullanıcı eylemleri. Compose'u bilmez; test edilebilir.
 *  - @Composable fonksiyon: durumu çizer, eylemleri ViewModel'e iletir. İş kuralı içermez.
 */

class LoginViewModel(
    private val auth: AuthRepository,
    private val session: SessionManager,
) : ViewModel() {
    data class UiState(
        val email: String = "",
        val password: String = "",
        val busy: Boolean = false,
        val error: String? = null,
    ) {
        val canSubmit: Boolean get() = !busy && email.contains('@') && password.isNotEmpty()
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun onEmailChange(value: String) = _state.update { it.copy(email = value, error = null) }
    fun onPasswordChange(value: String) = _state.update { it.copy(password = value, error = null) }

    fun submit() {
        val current = _state.value
        if (!current.canSubmit) return
        session.noticeShown()
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            attempt { auth.login(current.email, current.password) }
                .onSuccess { session.onAuthenticated(it) } // oturum durumu değişince App.kt ana ekrana geçer
                .onFailure { e -> _state.update { it.copy(busy = false, error = e.userMessage()) } }
        }
    }
}

@Composable
fun LoginScreen(
    container: AppContainer,
    title: String,
    logoUrl: String?,
    onInvite: () -> Unit,
) {
    val vm = viewModel { LoginViewModel(container.authRepository, container.session) }
    val state by vm.state.collectAsStateWithLifecycle()
    // Oturum sunucu tarafından bitirildiyse (ör. kurum askıya alındı) nedeni burada gösterilir.
    val notice by container.session.notice.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Column(Modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (logoUrl != null) {
                AsyncImage(model = logoUrl, contentDescription = title, modifier = Modifier.size(88.dp))
                Spacer(Modifier.height(16.dp))
            }
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(4.dp))
            Text(AppText.authVeliUygulamasiVeKurumPaneli(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(32.dp))

            OutlinedTextField(
                value = state.email,
                onValueChange = vm::onEmailChange,
                label = { Text(AppText.authEPosta()) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = state.password,
                onValueChange = vm::onPasswordChange,
                label = { Text(AppText.authSifre()) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { vm.submit() }),
                modifier = Modifier.fillMaxWidth(),
            )

            notice?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            }
            state.error?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            }

            Spacer(Modifier.height(20.dp))
            Button(onClick = vm::submit, enabled = state.canSubmit, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(AppText.authGirisYap())
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onInvite, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text(AppText.authDavetKodumVar())
            }

            if (container.config.isLocalServer) {
                Spacer(Modifier.height(24.dp))
                Text(
                    AppText.authGelistirmeSunucusu(container.config.apiBaseUrl),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
