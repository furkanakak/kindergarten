package app.kres.app.uitest

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.design.motion.LocalReduceMotion
import app.kres.app.ui.feed.AnnouncementTags
import app.kres.app.ui.feed.AnnouncementsScreen
import app.kres.shared.i18n.AppText
import app.kres.shared.model.AnnouncementDto
import app.kres.shared.model.AnnouncementReadReportDto
import app.kres.shared.model.AnnouncementReaderDto
import app.kres.shared.model.Role
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.Clock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Duyuru okundu: personel kartında "12/20 gördü" çipi, dokununca alt sayfada Gördü / Henüz görmedi listeleri ve
 * arama; veli duyuruyu görünce sunucuya bir kez "gördü" gider. Sunucu yerine sahte HTTP motoru.
 */
@OptIn(ExperimentalTestApi::class)
class AnnouncementReadsUiTest {
    private val json = Json { encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob())
    private val now = Clock.System.now()
    private val requests = CopyOnWriteArrayList<String>()

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun announcement(seenByMe: Boolean?, staff: Boolean) = AnnouncementDto(
        id = "a1", groupId = null, groupName = null, title = "Yılbaşı kutlaması", body = "Sınıflarda kutlama yapacağız.",
        createdAt = now, createdByName = "Selin Aydın",
        seenCount = if (staff) 12 else null, audienceCount = if (staff) 20 else null, seenByMe = seenByMe,
    )

    private val report = AnnouncementReadReportDto(
        announcementId = "a1", audienceCount = 20, seenCount = 12,
        seen = (1..12).map { AnnouncementReaderDto("s$it", "Gören Veli $it", listOf("Çocuk G$it"), listOf("Papatyalar"), now) },
        notSeen = (1..8).map { AnnouncementReaderDto("n$it", "Bekleyen Veli $it", listOf("Çocuk B$it"), listOf(if (it == 3) "Laleler" else "Gelincikler")) },
    )

    private fun container(staff: Boolean, failReads: Boolean = false): AppContainer {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            requests += "${request.method.value} $path"
            val body: String? = when {
                path == "/api/announcements" && request.method == HttpMethod.Get ->
                    json.encodeToString(ListSerializer(AnnouncementDto.serializer()), listOf(announcement(if (staff) null else false, staff)))
                path == "/api/announcements/a1/seen" -> """{"ok":true}"""
                path == "/api/announcements/a1/reads" && !failReads -> json.encodeToString(AnnouncementReadReportDto.serializer(), report)
                else -> null
            }
            if (body != null) respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            else respond("""{"code":"server_error","message":"Sunucu hatası"}""", HttpStatusCode.InternalServerError, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
    }

    private val staff = Access(Fixtures.me(Role.ADMIN))
    private val guardian = Access(Fixtures.me(Role.GUARDIAN))

    @Test
    fun staffSeesCountChipAndBothLists() = runDesktopComposeUiTest(420, 900) {
        val c = container(staff = true)
        // Hareket azaltılmış: alt sayfa ve sekmeler animasyonsuz da çalışır.
        setContent { TestHost { CompositionLocalProvider(LocalReduceMotion provides true) { AnnouncementsScreen(c, staff, onBack = {}) } } }
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag(AnnouncementTags.readsChip("a1"))).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(AppText.feedGorduSayisi(12, 20)).assertIsDisplayed()

        onNodeWithTag(AnnouncementTags.readsChip("a1")).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Gören Veli 1")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(AppText.feedGorduSekme(12)).assertIsDisplayed()
        assertEquals(12, onAllNodes(hasTestTag(AnnouncementTags.READER_ROW)).fetchSemanticsNodes().size)
        assertTrue(onAllNodes(hasText("Bekleyen Veli 1")).fetchSemanticsNodes().isEmpty())

        onNodeWithText(AppText.feedHenuzGormediSekme(8)).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Bekleyen Veli 1")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(8, onAllNodes(hasTestTag(AnnouncementTags.READER_ROW)).fetchSemanticsNodes().size)

        // Arama: veli, çocuk ya da sınıf adında geçen.
        onNode(hasSetTextAction()).performTextInput("lale")
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag(AnnouncementTags.READER_ROW)).fetchSemanticsNodes().size == 1 }
        onNodeWithText("Bekleyen Veli 3").assertIsDisplayed()
        onNode(hasSetTextAction()).performTextInput("zzz")
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(AppText.feedAramaylaEslesenVeliYok())).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(requests.none { it.endsWith("/seen") }, "Personel 'gördü' göndermez")
    }

    @Test
    fun staffReadsErrorCanBeRetried() = runDesktopComposeUiTest(420, 900) {
        val c = container(staff = true, failReads = true)
        setContent { TestHost { AnnouncementsScreen(c, staff, onBack = {}) } }
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag(AnnouncementTags.readsChip("a1"))).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag(AnnouncementTags.readsChip("a1")).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(AppText.commonTekrarDene())).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Sunucu hatası").assertIsDisplayed()
    }

    @Test
    fun guardianMarksAnnouncementSeenOnceAndSeesNoChip() = runDesktopComposeUiTest(420, 900) {
        val c = container(staff = false)
        setContent { TestHost { AnnouncementsScreen(c, guardian, onBack = {}) } }
        waitUntil(timeoutMillis = 5_000) { requests.any { it == "POST /api/announcements/a1/seen" } }
        onNodeWithText("Yılbaşı kutlaması").assertIsDisplayed()
        assertTrue(onAllNodes(hasTestTag(AnnouncementTags.readsChip("a1"))).fetchSemanticsNodes().isEmpty())
        waitForIdle()
        assertEquals(1, requests.count { it == "POST /api/announcements/a1/seen" })
    }
}
