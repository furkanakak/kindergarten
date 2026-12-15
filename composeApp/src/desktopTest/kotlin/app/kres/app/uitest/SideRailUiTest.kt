package app.kres.app.uitest

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.main.MainShell
import app.kres.app.ui.main.tabsFor
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.Role
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Geniş ekranın sol menüsü: her sekmenin etiketi kendi satırının içinde ve tam satır yüksekliğinde çizilir
 * (önceden sabit 60'lık satırda etiketin alt yarısı kesiliyordu). Masaüstü ve yatay tablet genişliklerinde denenir.
 */
@OptIn(ExperimentalTestApi::class)
class SideRailUiTest {
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun container(): AppContainer {
        val json = Json { encodeDefaults = true }
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            if (path.startsWith("/api/") && !path.contains("participants/p1/today")) {
                respond(if (path == "/api/media" || path == "/api/posts") """{"items":[]}""" else "[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            } else {
                respond(json.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı")), HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
    }

    private fun check(role: Role, width: Int, height: Int) = runDesktopComposeUiTest(width, height) {
        val access = Access(Fixtures.me(role))
        val c = container()
        setContent { TestHost { MainShell(c, access) } }
        waitForIdle()
        val minLine = with(density) { 14.dp.toPx() }
        tabsFor(access).forEach { tab ->
            val item = onNodeWithTag("rail-${tab.name}").fetchSemanticsNode().boundsInRoot
            val label = onNode(hasText(tab.title) and hasAnyAncestor(hasTestTag("rail-${tab.name}")), useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            assertTrue(label.top >= item.top && label.bottom <= item.bottom, "${tab.name}: etiket satırın dışında ($label / $item)")
            assertTrue(label.height >= minLine, "${tab.name}: etiket kesik (${label.height}px)")
        }
    }

    @Test
    fun desktopStaffLabelsAreFullyVisible() = check(Role.ADMIN, 1440, 900)

    @Test
    fun desktopGuardianLabelsAreFullyVisible() = check(Role.GUARDIAN, 1280, 800)

    @Test
    fun landscapeTabletLabelsAreFullyVisible() = check(Role.TEACHER, 1024, 768)

    @Test
    fun narrowestWideLayoutLabelsAreFullyVisible() = check(Role.ADMIN, 840, 600)
}
