package app.kres.app.uitest

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runDesktopComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.calendar.CalendarScreen
import app.kres.app.ui.calendar.EventConsentTags
import app.kres.app.ui.design.motion.LocalReduceMotion
import app.kres.shared.i18n.AppText
import app.kres.shared.model.ConsentDecision
import app.kres.shared.model.ConsentDto
import app.kres.shared.model.EventDto
import app.kres.shared.model.Role
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toInstant
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

/**
 * Etkinlik izin listesi (personel): ayrıntıdaki sayı kutularına ya da "İzin listesi" düğmesine dokununca alt sayfada
 * İzin verdi / Vermedi / Bekliyor sekmeleri, kurum geneli etkinlikte sınıf başlıkları, kim ne zaman yanıtladı, arama.
 * Veli listeyi görmez. Sunucu yerine sahte HTTP motoru.
 */
@OptIn(ExperimentalTestApi::class)
class EventConsentsUiTest {
    private val json = Json { encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob())
    private val requests = CopyOnWriteArrayList<String>()
    private val now = Clock.System.now()

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun consent(id: String, name: String, group: String, decision: ConsentDecision?) = ConsentDto(
        participantId = id, participantName = name, decision = decision,
        decidedByName = decision?.let { "Veli $name" }, decidedAt = decision?.let { now - 2.hours },
        groupId = "g-$group", groupName = group,
    )

    private val consents = listOf(
        consent("c1", "Ada Kaya", "Papatyalar", ConsentDecision.APPROVED),
        consent("c2", "Can Demir", "Papatyalar", null),
        consent("c3", "Ela Şahin", "Papatyalar", ConsentDecision.DECLINED),
        consent("c4", "Deniz Ak", "Gelincikler", ConsentDecision.APPROVED),
        consent("c5", "Efe Tan", "Gelincikler", null),
        consent("c6", "Mert Er", "Gelincikler", null),
        consent("c7", "Nil Ay", "Laleler", ConsentDecision.APPROVED),
    )

    private fun container(access: Access): AppContainer {
        val today = access.today()
        // Listedeki sayılar bayat: liste açılınca sunucudaki hâle (3 / 1 / 3) tazelenir.
        val event = EventDto(
            id = "ev1", title = "Bilim merkezi gezisi", description = "Servisle gideceğiz.",
            startsAt = LocalDateTime(today.year, today.month, today.dayOfMonth, 10, 0).toInstant(access.timeZone),
            requiresConsent = true, approvedCount = 2, declinedCount = 1, pendingCount = 4,
        )
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            requests += path
            val body = when (path) {
                "/api/events" -> json.encodeToString(ListSerializer(EventDto.serializer()), listOf(event))
                "/api/events/ev1/consents" -> json.encodeToString(ListSerializer(ConsentDto.serializer()), consents)
                else -> "[]"
            }
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
    }

    private fun DesktopComposeUiTest.openEvent(role: Role): Access {
        val access = Access(Fixtures.me(role))
        val c = container(access)
        setContent { TestHost { CompositionLocalProvider(LocalReduceMotion provides true) { CalendarScreen(c, access, onBack = {}) } } }
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("event-ev1")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("event-ev1").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Servisle gideceğiz.")).fetchSemanticsNodes().isNotEmpty() }
        return access
    }

    private fun DesktopComposeUiTest.rows() = onAllNodes(hasTestTag(EventConsentTags.ROW)).fetchSemanticsNodes().size
    private fun DesktopComposeUiTest.groups() = onAllNodes(hasTestTag(EventConsentTags.GROUP), useUnmergedTree = true)
        .fetchSemanticsNodes().size

    @Test
    fun staffOpensListFromPendingTileThenSwitchesTabsAndSearches() = runDesktopComposeUiTest(420, 1600) {
        openEvent(Role.TEACHER)
        onNodeWithTag(EventConsentTags.stat(2)).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Can Demir")).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(requests.contains("/api/events/ev1/consents"))

        // Sekme başlıklarında sayılar; bekleyenler sekmesi açık, kurum geneli etkinlik sınıf başlıklarıyla.
        onNodeWithText(AppText.calendarIzinVerdiSekme(3)).assertExists()
        onNodeWithText(AppText.calendarVermediSekme(1)).assertExists()
        onNodeWithText(AppText.calendarBekliyorSekme(3)).assertExists()
        assertEquals(3, rows())
        assertEquals(2, groups(), "Papatyalar ve Gelincikler başlıkları")
        onNodeWithText("Gelincikler (2)").assertExists()
        onAllNodes(hasText(AppText.calendarVelininYanitiBekleniyor())).fetchSemanticsNodes().let { assertEquals(3, it.size) }
        // Ayrıntıdaki özet sayılar listeyle tazelenir.
        onNode(hasTestTag(EventConsentTags.stat(0)) and (hasText("3") or hasAnyDescendant(hasText("3")))).assertExists()
        onNode(hasTestTag(EventConsentTags.stat(2)) and (hasText("3") or hasAnyDescendant(hasText("3")))).assertExists()

        onNodeWithText(AppText.calendarIzinVerdiSekme(3)).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Ada Kaya")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(3, rows())
        assertEquals(3, groups())
        assertTrue(onAllNodes(hasText("Veli Ada Kaya", substring = true)).fetchSemanticsNodes().isNotEmpty(), "Kim yanıtladı")
        assertTrue(onAllNodes(hasText("Can Demir")).fetchSemanticsNodes().isEmpty())

        onNodeWithText(AppText.calendarVermediSekme(1)).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Ela Şahin")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, rows())

        // Arama: çocuk ya da sınıf adı.
        onNodeWithText(AppText.calendarIzinVerdiSekme(3)).performClick()
        onNode(hasSetTextAction()).performTextInput("lale")
        waitUntil(timeoutMillis = 5_000) { rows() == 1 }
        onNodeWithText("Nil Ay").assertIsDisplayed()
        onNode(hasSetTextAction()).performTextReplacement("deniz")
        waitUntil(timeoutMillis = 5_000) { rows() == 1 && onAllNodes(hasText("Deniz Ak")).fetchSemanticsNodes().isNotEmpty() }
        onNode(hasSetTextAction()).performTextReplacement("zzz")
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(AppText.calendarAramaylaEslesenCocukYok())).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, rows())
    }

    @Test
    fun listButtonOpensPendingTabWhenSomeonePending() = runDesktopComposeUiTest(420, 1600) {
        openEvent(Role.ADMIN)
        onNodeWithTag(EventConsentTags.OPEN).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Mert Er")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(3, rows())
    }

    @Test
    fun guardianSeesNoConsentList() = runDesktopComposeUiTest(420, 1600) {
        openEvent(Role.GUARDIAN)
        assertTrue(onAllNodes(hasTestTag(EventConsentTags.OPEN)).fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodes(hasTestTag(EventConsentTags.stat(0))).fetchSemanticsNodes().isEmpty())
        assertTrue(requests.none { it.endsWith("/consents") })
    }
}
