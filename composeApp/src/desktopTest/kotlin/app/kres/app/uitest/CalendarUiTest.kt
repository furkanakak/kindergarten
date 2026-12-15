package app.kres.app.uitest

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.calendar.CalendarScreen
import app.kres.app.ui.common.Format
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.navFabTag
import app.kres.shared.i18n.AppText
import app.kres.shared.model.ErrorResponse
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
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Etkinlik takvimi: günde en çok 3 nokta ve fazlası için "+N", güne dokununca o günün etkinlikleri saat sırasıyla,
 * etkinliğe dokununca ayrıntı; oluşturma yalnız yuvarlak düğmeyle ve yalnız oluşturabilenlerde (başlıkta "+" yok).
 */
@OptIn(ExperimentalTestApi::class)
class CalendarUiTest {
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private val zone = TimeZone.of("Europe/Istanbul")

    private fun event(id: String, day: LocalDate, hour: Int, minute: Int = 0) = EventDto(
        id = id,
        title = "Etkinlik $id",
        description = "Açıklama $id",
        startsAt = LocalDateTime(day.year, day.month, day.dayOfMonth, hour, minute).toInstant(zone),
        requiresConsent = false,
    )

    /** Bugün 5 etkinlik (saatler karışık sırada), aynı ayda başka bir günde 1 etkinlik. */
    private fun fixture(today: LocalDate): Pair<List<EventDto>, LocalDate> {
        val other = if (today.dayOfMonth < 20) today.plus(DatePeriod(days = 3)) else today.minus(DatePeriod(days = 3))
        val events = listOf(
            event("e14", today, 14),
            event("e09", today, 9),
            event("e11", today, 11, 30),
            event("e16", today, 16),
            event("e10", today, 10, 15),
            event("o1", other, 13),
        )
        return events to other
    }

    private fun container(events: List<EventDto>): AppContainer {
        val json = Json { encodeDefaults = true }
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            when {
                path == "/api/events" -> respond(json.encodeToString(ListSerializer(EventDto.serializer()), events), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                path.startsWith("/api/") -> respond("[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                else -> respond(json.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı")), HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
    }

    private fun DesktopComposeUiTest.show(role: Role, fontScale: Float = 1f): Triple<Access, LocalDate, LocalDate> {
        val access = Access(Fixtures.me(role))
        val today = access.today()
        val (events, other) = fixture(today)
        val c = container(events)
        setContent {
            TestHost {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                    CalendarScreen(c, access, onBack = {})
                }
            }
        }
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("event-e09")).fetchSemanticsNodes().isNotEmpty() }
        return Triple(access, today, other)
    }

    private val anyFab = SemanticsMatcher("yuvarlak düğme") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("fab-") == true }

    @Test
    fun dayCellShowsAtMostThreeDotsAndPlusCountAt360dpLargeFont() = runDesktopComposeUiTest(360, 900) {
        val (_, today, other) = show(Role.ADMIN, fontScale = 1.5f)
        assertEquals(3, onAllNodes(hasTestTag("dot-$today"), useUnmergedTree = true).fetchSemanticsNodes().size)
        val more = onNode(hasTestTag("more-$today"), useUnmergedTree = true).fetchSemanticsNode()
        assertEquals("+2", more.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text })
        val cell = onNodeWithTag("day-$today").fetchSemanticsNode().boundsInRoot
        val m = more.boundsInRoot
        assertTrue(m.left >= cell.left && m.right <= cell.right && m.top >= cell.top && m.bottom <= cell.bottom, "+N hücreye sığmalı ($m / $cell)")
        // Tek etkinlikli günde tek nokta, "+N" yok.
        assertEquals(1, onAllNodes(hasTestTag("dot-$other"), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertTrue(onAllNodes(hasTestTag("more-$other"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        // Ekran okuyucu: gün, etkinlik sayısı ve bugün.
        val desc = onNodeWithTag("day-$today").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
        assertTrue(AppText.calendarEtkinlikSayisi(5) in desc && AppText.commonBugun() in desc, desc)
    }

    @Test
    fun todayIsSelectedAndItsEventsAreListedInTimeOrder() = runDesktopComposeUiTest(400, 1800) {
        val (_, today, _) = show(Role.ADMIN)
        onNodeWithTag("day-$today").assertIsSelected()
        onNode(hasTestTag("day-header") and hasText(AppText.calendarGunEtkinlikSayisi(Format.dayWithName(today), 5))).assertExists()
        val ids = listOf("e09", "e10", "e11", "e14", "e16")
        val tops = ids.map { id -> onNodeWithTag("event-$id").fetchSemanticsNode().positionInRoot.y }
        assertEquals(tops.sorted(), tops, "Etkinlikler saat sırasıyla listelenmeli ($ids: $tops)")
        onNode(hasText(AppText.akisEtkinligiAc())).assertDoesNotExist()
    }

    @Test
    fun tappingAnotherDayListsItsEventsAndTappingEventOpensDetail() = runDesktopComposeUiTest(400, 1800) {
        val (_, today, other) = show(Role.ADMIN)
        onNodeWithTag("day-$other").performClick()
        waitForIdle()
        onNodeWithTag("day-$other").assertIsSelected()
        onNodeWithTag("day-$today").assertIsNotSelected()
        onNode(hasTestTag("day-header") and hasText(AppText.calendarGunTekEtkinlik(Format.dayWithName(other)))).assertExists()
        onNodeWithTag("event-o1").assertExists()
        onNode(hasTestTag("event-e09")).assertDoesNotExist()
        onNodeWithTag("event-o1").performClick()
        waitForIdle()
        onNode(hasText("Açıklama o1")).assertExists()
    }

    @Test
    fun emptyDayShowsFriendlyEmptyState() = runDesktopComposeUiTest(400, 1800) {
        val (_, today, other) = show(Role.ADMIN)
        val empty = generateSequence(LocalDate(today.year, today.month, 1)) { it.plus(DatePeriod(days = 1)) }
            .first { it != today && it != other }
        onNodeWithTag("day-$empty").performClick()
        waitForIdle()
        onNode(hasText(AppText.calendarBuGunEtkinlikYok())).assertExists()
    }

    @Test
    fun creatorGetsSingleFabAndNoPlusInAppBar() = runDesktopComposeUiTest(400, 900) {
        show(Role.ADMIN)
        val fabs = onAllNodes(anyFab).fetchSemanticsNodes()
        assertEquals(1, fabs.size)
        assertEquals(navFabTag(KI.Plus), fabs.single().config.getOrNull(SemanticsProperties.TestTag))
        // "Yeni etkinlik" yalnız yuvarlak düğmede: başlık çubuğunda ya da listenin altında ikinci bir yol yok.
        assertEquals(1, onAllNodes(hasContentDescription(AppText.calendarYeniEtkinlik())).fetchSemanticsNodes().size)
        assertTrue(onAllNodes(hasText(AppText.calendarYeniEtkinlik())).fetchSemanticsNodes().isEmpty())
        onNode(anyFab).performClick()
        waitForIdle()
        onNode(hasText(AppText.calendarVelidenIzinFormuIste())).assertExists()
    }

    @Test
    fun guardianHasNoCreateFab() = runDesktopComposeUiTest(400, 900) {
        show(Role.GUARDIAN)
        assertTrue(onAllNodes(anyFab).fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodes(hasContentDescription(AppText.calendarYeniEtkinlik())).fetchSemanticsNodes().isEmpty())
    }
}
