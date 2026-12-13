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

/**
 * Oturum açılmamışken görünen ekranlar: e-posta ile giriş ve veli davet kodu.
 *
 * Kuruma özel derlemede (`kres.brandOrganizationId`) kurumun adı ve rengi sunucudan alınır ve
 * [onBrandColor] ile temaya iletilir. Ortak uygulamada bu adım atlanır.
 */
@Composable
fun AuthFlow(container: AppContainer, onBrandColor: (String?) -> Unit) {
    val navController = rememberNavController()
    var branding by remember { mutableStateOf<BrandingDto?>(null) }

    LaunchedEffect(container.config.brandOrganizationId) {
        val orgId = container.config.brandOrganizationId ?: return@LaunchedEffect
        // Marka alınamazsa giriş yine çalışır; yalnızca varsayılan renkle görünür.
        attempt { container.authRepository.branding(orgId) }.onSuccess {
            branding = it
            onBrandColor(it.primaryColor)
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
            )
        }
        composable<InviteRoute> {
            InviteScreen(container, onBack = { navController.popBackStack() })
        }
    }
}
