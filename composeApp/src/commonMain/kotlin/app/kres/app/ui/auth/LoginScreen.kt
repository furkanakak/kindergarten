package app.kres.app.ui.auth

import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import app.kres.shared.i18n.AppText
import app.kres.shared.i18n.PasswordResetText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.app.AppContainer
import app.kres.app.data.network.ApiException
import app.kres.app.data.repository.AuthRepository
import app.kres.app.session.SessionManager
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KTabs
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.model.LoginAudience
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
        /** Personel girişi sekmesi seçili mi (değilse veli girişi). Sunucuya giriş kitlesi olarak gider. */
        val staffTab: Boolean = false,
        /** Hesap öbür sekmenin hesabı: hata satırının altında "… girişine geç" düğmesi görünür. */
        val wrongTab: Boolean = false,
    ) {
        val canSubmit: Boolean get() = !busy && email.contains('@') && password.isNotEmpty()
        val audience: LoginAudience get() = if (staffTab) LoginAudience.STAFF else LoginAudience.GUARDIAN
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun onEmailChange(value: String) = _state.update { it.copy(email = value, error = null, wrongTab = false) }
    fun onPasswordChange(value: String) = _state.update { it.copy(password = value, error = null, wrongTab = false) }

    /** Sekme değişince yazılan e-posta ve şifre korunur, eski hata silinir. */
    fun onSelectTab(staff: Boolean) = _state.update {
        if (it.staffTab == staff) it else it.copy(staffTab = staff, error = null, wrongTab = false)
    }

    /** "Personel / Veli girişine geç": öbür sekmeye geçer. */
    fun switchToOtherTab() = onSelectTab(!_state.value.staffTab)

    fun submit() {
        val current = _state.value
        if (!current.canSubmit) return
        session.noticeShown()
        _state.update { it.copy(busy = true, error = null, wrongTab = false) }
        viewModelScope.launch {
            attempt { auth.login(current.email, current.password, current.audience) }
                .onSuccess { session.onAuthenticated(it) } // oturum durumu değişince App.kt ana ekrana geçer
                .onFailure { e ->
                    // Şifre doğru ama hesap öbür sekmenin: mesaj seçili dilde, doğru sekme önerilir.
                    val wrongTab = e is ApiException && e.code == WRONG_LOGIN_TAB
                    val message = when {
                        !wrongTab -> e.userMessage()
                        current.staffTab -> AppText.authVeliHesabi()
                        else -> AppText.authPersonelHesabi()
                    }
                    _state.update { it.copy(busy = false, error = message, wrongTab = wrongTab) }
                }
        }
    }

    companion object {
        /** Sunucunun yanlış giriş sekmesi hata kodu (api/README.md). */
        const val WRONG_LOGIN_TAB = "wrong_login_tab"
    }
}

/**
 * Şeker Bulut `login`: bulutlu başlıkta "Giriş" ve kurumun adı (logo varsa altında), veli / personel sekmeleri,
 * e-posta ve şifre kartı; veli sekmesinde davet koduyla hesap açma kartı. İki sekme de aynı e-posta girişini
 * kullanır; sekme sunucuya giriş kitlesi olarak gider, öbür sekmenin hesabı girmeye çalışırsa doğru sekme önerilir.
 */
@Composable
fun LoginScreen(
    container: AppContainer,
    title: String,
    logoUrl: String?,
    onInvite: () -> Unit,
    onForgotPassword: () -> Unit = {},
) {
    val vm = viewModel { LoginViewModel(container.authRepository, container.session) }
    val state by vm.state.collectAsStateWithLifecycle()
    // Oturum sunucu tarafından bitirildiyse (ör. kurum askıya alındı) nedeni burada gösterilir.
    val notice by container.session.notice.collectAsStateWithLifecycle()
    val staffTab = state.staffTab
    val t = LocalSekerBulut.current
    // Gönderince klavye kapanır; yoksa giriş başarılı olunca ana ekran klavyenin altında açılır.
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val submit = {
        focus.clearFocus()
        keyboard?.hide()
        vm.submit()
    }

    Page(
        title = AppText.authGiris(),
        subtitle = title,
        header = logoUrl?.let { url ->
            @Composable {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(t.surface), contentAlignment = Alignment.Center) {
                    AsyncImage(model = url, contentDescription = title, modifier = Modifier.size(52.dp))
                }
            }
        },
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
                KTabs(
                    titles = listOf(AppText.authVeliGirisi(), AppText.authPersonelGirisi()),
                    selected = if (staffTab) 1 else 0,
                    onSelect = { vm.onSelectTab(it == 1) },
                )
                Card(spacing = 14.dp) {
                    Text(
                        if (staffTab) AppText.authOgretmenVePersonel() else AppText.authHosGeldiniz(),
                        style = MaterialTheme.typography.titleMedium,
                        color = t.ink,
                    )
                    Text(
                        if (staffTab) AppText.authPersonelGirisAciklama() else AppText.authVeliGirisAciklama(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = t.muted,
                    )
                    KField(
                        value = state.email,
                        onValueChange = vm::onEmailChange,
                        label = AppText.authEPosta(),
                        icon = KI.User,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    )
                    KField(
                        value = state.password,
                        onValueChange = vm::onPasswordChange,
                        label = AppText.authSifre(),
                        icon = KI.Lock,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                    )
                    notice?.let { FormError(it) }
                    state.error?.let { FormError(it) }
                    if (state.wrongTab) {
                        KButton(
                            if (staffTab) AppText.authVeliGirisineGec() else AppText.authPersonelGirisineGec(),
                            onClick = vm::switchToOtherTab,
                            kind = ButtonKind.Secondary,
                            small = true,
                            fill = true,
                        )
                    }
                    KButton(AppText.authGirisYap(), onClick = submit, fill = true, enabled = state.canSubmit, loading = state.busy)
                    KButton(PasswordResetText.sifremiUnuttum(), onClick = onForgotPassword, kind = ButtonKind.Text, small = true, fill = true)
                }
                if (container.config.isLocalServer) {
                    Note(AppText.authGelistirmeSunucusu(container.config.apiBaseUrl), Modifier.fillMaxWidth(), center = true)
                }
                if (!staffTab) {
                    Card(tint = moduleColor(KI.Form)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            KIcon(KI.Form, size = 36.dp)
                            Text(AppText.authKresinizinSizeGonderdigiDavetKodunu(), style = MaterialTheme.typography.bodyMedium, color = t.ink, modifier = Modifier.weight(1f))
                        }
                        KButton(AppText.authDavetKodumVar(), onClick = onInvite, kind = ButtonKind.Secondary, small = true, fill = true)
                    }
                }
            }
        }
    }
}

/** Formun altındaki hata satırı (`.fld-e`): kırmızı çarpı ve kalın kırmızı yazı. */
@Composable
internal fun FormError(text: String, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        KIcon(KI.X, size = 16.dp, tint = t.danger)
        Text(text, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = t.danger)
    }
}
