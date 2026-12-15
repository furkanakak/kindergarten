package app.kres.app.uitest

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.main.MainShell
import app.kres.app.ui.theme.BrandColors
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.SekerBulut
import app.kres.app.ui.theme.SekerBulutTokens
import app.kres.shared.model.BrandingDto
import app.kres.shared.model.Role
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * Renk kuruma göre değişmez: farklı ad ve logolu iki kurumda uygulama aynı sabit Şeker Bulut paletiyle (yeşil ana
 * renk) çizilir; açık ve koyu temada da kurumdan bağımsızdır.
 */
@OptIn(ExperimentalTestApi::class)
class FixedThemeUiTest {
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun container(): AppContainer {
        val engine = MockEngine { request ->
            val body = if (request.url.encodedPath == "/api/media" || request.url.encodedPath == "/api/posts") """{"items":[]}""" else "[]"
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
    }

    private fun accessFor(orgId: String, name: String, logo: String): Access {
        val me = Fixtures.me(Role.ADMIN)
        return Access(me.copy(organization = me.organization.copy(id = orgId, name = name, branding = BrandingDto(displayName = name, logoUrl = logo, version = 7))))
    }

    /** ColorScheme `equals` yazmaz; karşılaştırma için bütün rollerini içeren metni tutulur. */
    private data class Theme(val scheme: String, val primary: androidx.compose.ui.graphics.Color, val brand: BrandColors, val tokens: SekerBulutTokens)

    private fun themeOf(access: Access, dark: Boolean): Theme {
        var captured: Theme? = null
        runDesktopComposeUiTest(1024, 768) {
            val c = container()
            setContent {
                TestHost(dark = dark) {
                    captured = MaterialTheme.colorScheme.let { Theme(it.toString(), it.primary, LocalBrand.current, LocalSekerBulut.current) }
                    MainShell(c, access)
                }
            }
            waitForIdle()
        }
        return captured!!
    }

    @Test
    fun twoOrganizationsWithDifferentLogosGetTheSameTheme() {
        val papatya = accessFor("o-papatya", "Papatya", "https://cdn.test/papatya-mavi.png")
        val lale = accessFor("o-lale", "Lale", "https://cdn.test/lale-pembe.png")
        assertNotEquals(papatya.me.organization.branding, lale.me.organization.branding)

        for (dark in listOf(false, true)) {
            val a = themeOf(papatya, dark)
            val b = themeOf(lale, dark)
            assertEquals(a, b, "dark=$dark")
            assertEquals(SekerBulut.brand, a.primary)
            assertEquals(SekerBulut.colors(dark), a.brand)
            assertEquals(SekerBulut.tokens(dark), a.tokens)
        }
    }
}
