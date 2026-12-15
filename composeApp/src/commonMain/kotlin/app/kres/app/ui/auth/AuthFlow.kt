package app.kres.app.ui.auth

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.kres.app.AppContainer
import app.kres.app.ui.common.attempt
import app.kres.shared.model.BrandingDto
import kotlinx.serialization.Serializable

@Serializable internal data object LoginRoute
@Serializable internal data object InviteRoute
@Serializable internal data object ForgotPasswordRoute

/**
 * Oturum açılmamışken görünen ekranlar: e-posta ile giriş ve veli davet kodu.
 *
 * Kuruma özel derlemede (`kres.brandOrganizationId`) kurumun adı ve logosu her açılışta sunucudan alınır
 * ve [onBranding] ile iletilir (renk kuruma göre değişmez). Ortak uygulamada cihazdaki son kurumun markası ([cached]) gösterilir.
 */
@Composable
fun AuthFlow(container: AppContainer, cached: BrandingDto?, onBranding: (BrandingDto) -> Unit) {
    val navController = rememberNavController()
    var branding by remember { mutableStateOf(cached) }

    LaunchedEffect(container.config.brandOrganizationId) {
        val orgId = container.config.brandOrganizationId ?: return@LaunchedEffect
        // Marka alınamazsa giriş yine çalışır; son bilinen ya da varsayılan markayla görünür.
        attempt { container.authRepository.branding(orgId) }.onSuccess {
            branding = it
            container.brandingCache.write(it)
            onBranding(it)
        }
    }

    val title = branding?.displayName ?: container.config.appDisplayName

    NavHost(navController, startDestination = LoginRoute) {
        composable<LoginRoute> {
            LoginScreen(
                container = container,
                title = title,
                logoUrl = branding?.logoUrl,
                onInvite = { navController.navigate(InviteRoute) },
                onForgotPassword = { navController.navigate(ForgotPasswordRoute) },
            )
        }
        composable<ForgotPasswordRoute> {
            ForgotPasswordScreen(container, onBack = { navController.popBackStack() })
        }
        composable<InviteRoute> {
            InviteScreen(container, onBack = { navController.popBackStack() })
        }
    }
}
