package app.kres.app.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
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
import app.kres.shared.i18n.AppText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Telefon numarasını değiştirme: yeni numara yazılır, o numaraya kod gider, kod yazılınca hesap yeni numaraya geçer.
 * Hesap, çocuklar ve oturum aynı kalır; yalnızca iletişim numarası değişir.
 */
class PhoneChangeViewModel(private val auth: AuthRepository, private val session: SessionManager) : ViewModel() {
    data class UiState(
        val phone: String = "",
        val code: String = "",
        val sentTo: String? = null,
        val busy: Boolean = false,
        val error: String? = null,
        val done: Boolean = false,
    ) {
        val canSend: Boolean get() = !busy && phone.count(Char::isDigit) >= 10
        val canConfirm: Boolean get() = !busy && sentTo != null && code.length == 6
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun onPhoneChange(value: String) = _state.update { it.copy(phone = value, sentTo = null, code = "", error = null) }
    fun onCodeChange(value: String) = _state.update { it.copy(code = value.filter(Char::isDigit).take(6), error = null) }

    fun send() = run(_state.value.canSend) {
        val sent = auth.sendPhoneChangeCode(_state.value.phone)
        _state.update { it.copy(busy = false, sentTo = sent.maskedPhone) }
    }

    fun confirm() = run(_state.value.canConfirm) {
        auth.confirmPhoneChange(_state.value.code)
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
}

@Composable
fun PhoneChangeScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = viewModel { PhoneChangeViewModel(container.authRepository, container.session) }
    val state by vm.state.collectAsStateWithLifecycle()
    Page(title = AppText.moreTelefonNumarami(), onBack = onBack, message = if (state.done) AppText.moreNumaraDegisti() else null, onMessageShown = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(AppText.moreNumaraAciklama(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = state.phone,
                    onValueChange = vm::onPhoneChange,
                    label = { Text(AppText.moreYeniNumara()) },
                    placeholder = { Text("05xx xxx xx xx") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                )
                PhoneCodeInput(
                    explanation = null,
                    code = state.code,
                    onCodeChange = vm::onCodeChange,
                    sentTo = state.sentTo,
                    busy = state.busy || !state.canSend,
                    onSend = vm::send,
                )
                Button(onClick = vm::confirm, enabled = state.canConfirm, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text(AppText.moreNumarayiDegistir())
                }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
