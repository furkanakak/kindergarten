package app.kres.app.uitest

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.runDesktopComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.main.MainShell
import app.kres.app.ui.main.Tab
import app.kres.app.ui.more.MoreScreen
import app.kres.shared.i18n.AppText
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
import kotlin.test.assertTrue

/**
 * Bildirim tek yönlüdür: kurum gönderir, veli alır. Kurum tarafında (müdür, öğretmen, bütün personel) zil/bildirim
 * sekmesi ve menüde "Bildirimler" yoktur; velinin bildirim sekmesi yerindedir.
 */
@OptIn(ExperimentalTestApi::class)
class NotificationsVisibilityUiTest {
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

    private fun staffHasNoNotifications(role: Role) = runDesktopComposeUiTest(1440, 900) {
        val access = Access(Fixtures.me(role))
        val c = container()
        var more by androidx.compose.runtime.mutableStateOf(false)
        setContent { TestHost { if (more) MoreScreen(c, access, onNavigate = {}) else MainShell(c, access) } }
        waitForIdle()
        // Yan menüde zil (bildirim sekmesi) yok.
        assertTrue(onAllNodes(hasTestTag("rail-${Tab.NOTIFICATIONS.name}"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty(), "$role: zil")
        assertTrue(onAllNodes(hasText(Tab.NOTIFICATIONS.title), useUnmergedTree = true).fetchSemanticsNodes().isEmpty(), "$role: sekme")
        // Menüde "Bildirimler" yok.
        more = true
        waitForIdle()
        assertTrue(onAllNodes(hasText(AppText.commonBildirimler()), useUnmergedTree = true).fetchSemanticsNodes().isEmpty(), "$role: menü")
    }

    @Test
    fun adminHasNoBellOrNotificationsMenu() = staffHasNoNotifications(Role.ADMIN)

    @Test
    fun teacherHasNoBellOrNotificationsMenu() = staffHasNoNotifications(Role.TEACHER)

    @Test
    fun otherStaffHaveNoBellOrNotificationsMenu() {
        staffHasNoNotifications(Role.STAFF)
        staffHasNoNotifications(Role.DRIVER)
    }

    @Test
    fun guardianKeepsNotificationsTab() = runDesktopComposeUiTest(1440, 900) {
        val access = Access(Fixtures.me(Role.GUARDIAN))
        val c = container()
        setContent { TestHost { MainShell(c, access) } }
        waitForIdle()
        assertEquals(1, onAllNodes(hasTestTag("rail-${Tab.NOTIFICATIONS.name}"), useUnmergedTree = true).fetchSemanticsNodes().size)
    }
}
