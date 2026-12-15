package app.kres.app

import app.kres.app.ui.common.Format
import app.kres.shared.model.OrganizationClosureDto
import kotlinx.datetime.TimeZone
import app.kres.shared.model.BrandingDto
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import app.kres.app.ui.design.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kres.app.session.SessionState
import app.kres.app.ui.auth.AuthFlow
import app.kres.app.ui.consent.ConsentScreen
import app.kres.app.ui.main.MainShell
import app.kres.app.ui.theme.KresTheme
import kotlinx.coroutines.launch

/**
 * Uygulamanın kökü. Üç platform da (Android, iOS, masaüstü) yalnızca bu fonksiyonu çağırır.
 *
 * Hangi ekran ağacının gösterileceğine oturum durumu karar verir:
 *  - oturum yok          → giriş / davet kodu
 *  - KVKK onayı bekleniyor → onay ekranı (sunucu da onaysız isteklere 403 döner)
 *  - oturum hazır          → ana kabuk (sekmeler rol, izin ve açık modüllere göre)
 */
@Composable
fun KresApp(container: AppContainer) {
    val state by container.session.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // Giriş ekranının markası: kuruma özel derlemede sunucudan, yoksa cihazdaki son kurumun markası.
    var loginBranding by remember { mutableStateOf(container.brandingCache.read()) }

    LaunchedEffect(Unit) { container.session.restore() }

    val signedInBranding = (state as? SessionState.SignedIn)?.access?.me?.organization?.branding
    LaunchedEffect(signedInBranding) {
        signedInBranding?.let {
            container.brandingCache.write(it)
            loginBranding = it
        }
    }
    // Dil paketi değişince (sunucudan yeni sürüm ya da kullanıcının dil seçimi) ekranlar yeniden kurulur;
    // Android'in dil değişince ekranı yeniden oluşturması gibi. Sağdan sola dillerde yerleşim de çevrilir.
    val textRevision by container.texts.revision.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { container.texts.refresh() }
    val rtl = container.texts.languages().firstOrNull { it.code == container.texts.locale }?.rtl == true

    // Cihazdaki tema seçimi (Ayarlar › Tema): sistem, açık ya da koyu; değişince hemen uygulanır.
    val themeMode by container.themePreference.mode.collectAsStateWithLifecycle()
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val dark = app.kres.app.ui.theme.ForcedDarkTheme ?: when (themeMode) {
        app.kres.app.data.storage.ThemeMode.SYSTEM -> systemDark
        app.kres.app.data.storage.ThemeMode.LIGHT -> false
        app.kres.app.data.storage.ThemeMode.DARK -> true
    }

    app.kres.app.ui.theme.SystemBarAppearance(
        dark,
        followSystem = app.kres.app.ui.theme.ForcedDarkTheme == null && themeMode == app.kres.app.data.storage.ThemeMode.SYSTEM,
    )
    // Renkler her kurumda aynıdır (sabit Şeker Bulut paleti); kurumdan yalnız ad ve logo gelir.
    KresTheme(dark = dark) {
        key(textRevision) {
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Screens(container, state, loginBranding, onLoginBranding = { loginBranding = it }, onRetry = {
                        scope.launch { container.session.restore() }
                    })
                }
            }
        }
    }
}

@Composable
private fun Screens(
    container: AppContainer,
    state: SessionState,
    loginBranding: BrandingDto?,
    onLoginBranding: (BrandingDto) -> Unit,
    onRetry: () -> Unit,
) {
    when (state) {
        SessionState.Starting -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }

        SessionState.SignedOut -> AuthFlow(container, cached = loginBranding, onBranding = onLoginBranding)

        is SessionState.Unreachable -> Unreachable(
            message = state.message,
            onRetry = onRetry,
            onSignOut = container.session::signOut,
        )

        is SessionState.SignedIn -> {
            val closure = state.closure
            when {
                closure != null -> Closed(closure, state.access.timeZone, onSignOut = container.session::signOut)
                state.needsConsent -> ConsentScreen(container, mandatory = true, onBack = null)
                // Bağlam (kurum üyeliği) değişince gezinme yığını ana sayfadan yeniden kurulur: önceki kurumun ekranı açık kalmaz.
                else -> key(state.access.me.user.id) { MainShell(container, state.access) }
            }
        }
    }
}

/**
 * Kapatılan kurumda yalnızca kurum yöneticisi girebilir; dışa aktarma Kurum Paneli'nde (web) olduğu için uygulama
 * silme tarihini ve ne yapılacağını söyler.
 */
@Composable
private fun Closed(closure: OrganizationClosureDto, zone: TimeZone, onSignOut: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(AppText.closureBaslik(), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        Text(AppText.closureAciklama(Format.dateTime(closure.deletionDueAt, zone)), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        Text(AppText.closureDestek(), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        TextButton(onClick = onSignOut) { Text(AppText.commonCikisYap()) }
    }
}

@Composable
private fun Unreachable(message: String, onRetry: () -> Unit, onSignOut: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRetry) { Text(AppText.commonTekrarDene()) }
        TextButton(onClick = onSignOut) { Text(AppText.commonCikisYap()) }
    }
}
