package app.kres.app.uitest

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.navFabTag
import app.kres.app.ui.main.MainShell
import app.kres.app.ui.main.Tab
import app.kres.shared.i18n.AppText
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.Role as UserRole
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
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Personelin sekme başına yuvarlak düğmesi (telefonda sayfanın sağ altında, geniş ekranda sol menüde):
 * Bugün'de hızlı işlemler (şimşek), Yoklama'da ve Menü'de düğme yok, Akış › Gönderiler'de yeni gönderi formu,
 * Akış › Albümler'de albüme fotoğraf ekleme formu. Hızlı işlemler yalnız Bugün'den açılır.
 */
@OptIn(ExperimentalTestApi::class)
class StaffFabUiTest {
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun container(): AppContainer {
        val json = Json { encodeDefaults = true }
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            if (path.startsWith("/api/")) {
                respond(if (path == "/api/media" || path == "/api/posts") """{"items":[]}""" else "[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            } else {
                respond(json.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı")), HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
    }

    /**
     * Sekme değiştirmek gezinme yığınının yaşam döngüsünü değiştirir; bu da ana (Swing) iş parçacığında olmalıdır.
     * Test bu yüzden baştan sona o iş parçacığında koşar (sunucu yanıtları beklenmez; düğmeler yüklemeden bağımsızdır).
     */
    private fun onUiThread(width: Int, height: Int, block: DesktopComposeUiTest.() -> Unit) {
        var failure: Throwable? = null
        javax.swing.SwingUtilities.invokeAndWait {
            failure = runCatching { runDesktopComposeUiTest(width, height) { block() } }.exceptionOrNull()
        }
        failure?.let { throw it }
    }

    private val anyFab = SemanticsMatcher("yuvarlak düğme") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("fab-") == true }

    private fun DesktopComposeUiTest.fabs() = onAllNodes(anyFab).fetchSemanticsNodes()

    private fun DesktopComposeUiTest.start(wide: Boolean) {
        val access = Access(Fixtures.me(UserRole.ADMIN))
        val c = container()
        setContent { TestHost { MainShell(c, access) } }
        waitForIdle()
    }

    private fun DesktopComposeUiTest.openTab(tab: Tab, wide: Boolean) {
        if (wide) {
            onNodeWithTag("rail-${tab.name}").performClick()
        } else {
            onNode(hasContentDescription(tab.title) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        }
        waitForIdle()
    }

    /** Ekranda tek yuvarlak düğme var, ikonu [icon], adı [label]; geniş ekranda sol menüde durur. */
    private fun DesktopComposeUiTest.assertSingleFab(icon: KI, label: String, wide: Boolean) {
        val nodes = fabs()
        assertEquals(1, nodes.size, "Tek yuvarlak düğme beklenirdi: ${nodes.map { it.config.getOrNull(SemanticsProperties.TestTag) }}")
        val node = nodes.single()
        assertEquals(navFabTag(icon), node.config.getOrNull(SemanticsProperties.TestTag))
        assertEquals(listOf(label), node.config.getOrNull(SemanticsProperties.ContentDescription))
        if (wide) assertTrue(node.boundsInRoot.right < with(density) { 140.dp.toPx() }, "Geniş ekranda düğme sol menüde olmalı (${node.boundsInRoot})")
    }

    private fun DesktopComposeUiTest.assertNoFab(where: String) = assertTrue(fabs().isEmpty(), "$where: yuvarlak düğme olmamalı")

    private fun perTab(wide: Boolean, width: Int, height: Int) = onUiThread(width, height) {
        start(wide)
        assertSingleFab(KI.Quick, AppText.designHizliIslemler(), wide)

        openTab(Tab.ATTENDANCE, wide)
        assertNoFab("Yoklama")

        openTab(Tab.FEED, wide)
        assertSingleFab(KI.Plus, AppText.feedYeniGonderi(), wide)
        onNode(hasText(AppText.akisAlbumler())).performClick()
        waitForIdle()
        assertSingleFab(KI.Plus, AppText.feedAlbumeFotografEkle(), wide)

        openTab(Tab.MORE, wide)
        assertNoFab("Menü")

        openTab(Tab.TODAY, wide)
        assertSingleFab(KI.Quick, AppText.designHizliIslemler(), wide)
    }

    private fun quickOnlyOnToday(wide: Boolean, width: Int, height: Int) = onUiThread(width, height) {
        start(wide)
        onNode(anyFab).performClick()
        waitForIdle()
        onNode(hasText(AppText.designHizliIslemNotu())).assertExists("Bugün'ün düğmesi hızlı işlemleri açmalı")
    }

    private fun feedOpensComposer(wide: Boolean, width: Int, height: Int, albums: Boolean) = onUiThread(width, height) {
        start(wide)
        openTab(Tab.FEED, wide)
        if (albums) {
            onNode(hasText(AppText.akisAlbumler())).performClick()
            waitForIdle()
        }
        onNode(hasText(AppText.feedFotografVideoSec())).assertDoesNotExist()
        onNode(anyFab).performClick()
        waitForIdle()
        // Galeri doğrudan açılmaz: önce form gelir, dosya formun içinden seçilir.
        onNode(hasText(AppText.feedFotografVideoSec())).assertExists()
        onNode(hasText(AppText.designHizliIslemNotu())).assertDoesNotExist()
        val title = if (albums) AppText.feedAlbumeFotografEkle() else AppText.feedYeniGonderi()
        onNode(hasText(title)).assertExists()
        val albumNote = hasText(AppText.feedAlbumuneEklenir(""), substring = true)
        if (albums) onNode(albumNote).assertExists() else onNode(albumNote).assertDoesNotExist()
    }

    @Test fun phonePerTabFabs() = perTab(wide = false, width = 400, height = 860)

    @Test fun widePerTabFabsLiveInSideRail() = perTab(wide = true, width = 1280, height = 800)

    @Test fun phoneQuickActionsOpenFromToday() = quickOnlyOnToday(wide = false, width = 400, height = 860)

    @Test fun wideQuickActionsOpenFromToday() = quickOnlyOnToday(wide = true, width = 1280, height = 800)

    @Test fun phonePostsFabOpensComposer() = feedOpensComposer(wide = false, width = 400, height = 860, albums = false)

    @Test fun phoneAlbumsFabOpensAddToAlbum() = feedOpensComposer(wide = false, width = 400, height = 860, albums = true)

    @Test fun widePostsFabOpensComposer() = feedOpensComposer(wide = true, width = 1280, height = 800, albums = false)

    @Test fun wideAlbumsFabOpensAddToAlbum() = feedOpensComposer(wide = true, width = 1280, height = 800, albums = true)
}
