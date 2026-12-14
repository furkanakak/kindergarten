package app.kres.app.ui.more

import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.LocalSekerBulut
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
import androidx.compose.foundation.verticalScroll
import app.kres.app.ui.design.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import app.kres.app.ui.common.PhoneNumberField
import app.kres.shared.model.PhoneNumbers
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
class PhoneChangeViewModel(
    private val auth: AuthRepository,
    private val session: SessionManager,
    defaultCountry: PhoneNumbers.Country = PhoneNumbers.default,
) : ViewModel() {
    /** [phone] yalnızca ulusal numaranın haneleridir; ülke kodu [country]'den gelir. */
    data class UiState(
        val country: PhoneNumbers.Country = PhoneNumbers.default,
        val phone: String = "",
        val code: String = "",
        val sentTo: String? = null,
        val busy: Boolean = false,
        val error: String? = null,
        val done: Boolean = false,
    ) {
        val phoneValid: Boolean get() = PhoneNumbers.isValid(country, phone)
        val canSend: Boolean get() = !busy && phoneValid
        val canConfirm: Boolean get() = !busy && sentTo != null && code.length == 6
    }

    private val _state = MutableStateFlow(UiState(country = defaultCountry))
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun onPhoneChange(value: String) = _state.update {
        it.copy(phone = PhoneNumbers.nationalDigits(it.country, value).take(it.country.maxDigits), sentTo = null, code = "", error = null)
    }

    fun onCountryChange(country: PhoneNumbers.Country) = _state.update { it.copy(country = country, sentTo = null, code = "", error = null) }
    fun onCodeChange(value: String) = _state.update { it.copy(code = value.filter(Char::isDigit).take(6), error = null) }

    fun send() = run(_state.value.canSend) {
        val s = _state.value
        val sent = auth.sendPhoneChangeCode(PhoneNumbers.international(s.country, s.phone) ?: s.phone)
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
fun PhoneChangeScreen(container: AppContainer, defaultCountry: PhoneNumbers.Country, onBack: () -> Unit) {
    val vm = viewModel { PhoneChangeViewModel(container.authRepository, container.session, defaultCountry) }
    val state by vm.state.collectAsStateWithLifecycle()
    Page(
        title = AppText.moreTelefonNumarami(),
        onBack = onBack,
        headerColor = moduleColor(KI.Phone),
        message = if (state.done) AppText.moreNumaraDegisti() else null,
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
                Note(AppText.moreNumaraAciklama())
                PhoneNumberField(
                    country = state.country,
                    onCountryChange = vm::onCountryChange,
                    digits = state.phone,
                    onDigitsChange = vm::onPhoneChange,
                    locale = container.texts.locale,
                    label = AppText.moreYeniNumara(),
                )
                PhoneCodeInput(
                    explanation = null,
                    code = state.code,
                    onCodeChange = vm::onCodeChange,
                    sentTo = state.sentTo,
                    busy = state.busy || !state.canSend,
                    onSend = vm::send,
                )
                KButton(AppText.moreNumarayiDegistir(), vm::confirm, enabled = state.canConfirm, loading = state.busy && state.sentTo != null, fill = true)
                state.error?.let { Text(it, color = LocalSekerBulut.current.danger, style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}
