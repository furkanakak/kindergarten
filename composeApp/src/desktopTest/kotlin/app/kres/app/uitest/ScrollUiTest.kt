package app.kres.app.uitest

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ScrollWheel
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.session.ClassroomSection
import app.kres.app.ui.classroom.ClassTopicScreen
import app.kres.app.ui.design.CloudHeaderTags
import app.kres.app.ui.design.CloudPage
import app.kres.app.ui.feed.FeedScreen
import app.kres.app.ui.more.MoreScreen
import app.kres.app.ui.more.label
import app.kres.app.ui.more.menuGroupsFor
import app.kres.app.ui.notifications.NotificationsScreen
import app.kres.app.ui.today.StaffTodayScreen
import app.kres.app.ui.today.TodayScreen
import app.kres.shared.i18n.AppText
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.AttendanceStatus
import app.kres.shared.model.ChildTodayDto
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.MediaDto
import app.kres.shared.model.MediaKind
import app.kres.shared.model.PostDto
import app.kres.shared.model.PostPage
import app.kres.shared.model.NotificationDto
import app.kres.shared.model.ParticipantDto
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
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals

/**
 * Kaydırma: ana sekme ekranları fare tekerleğiyle sonuna kadar kayar (masaüstünde tekerlek büyük, kesikli adımlarla
 * gelir) ve bulutlu başlık kaydırmayla sürekli toplanır; toplanmış hâlde bulutlar yerinde kalır.
 * Sunucu yerine sahte HTTP motoru (MockEngine) uzun listeler döner.
 */
@OptIn(ExperimentalTestApi::class)
class ScrollUiTest {
    private val json = Json { encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private val now = Clock.System.now()
    private val today = now.toLocalDateTime(TimeZone.of("Europe/Istanbul")).date
    private val kids = (1..30).map { ParticipantDto(id = "p$it", groupId = "g1", firstName = "Çocuk$it", lastName = "Soyad") }

    /** Velinin sunucudaki bugünkü planı (teslim sayfasında kaydedilmiş gibi değiştirilir). */
    @Volatile private var plan: app.kres.shared.model.PickupPlanDto? = null

    private fun container(): AppContainer {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val body: String? = when {
                path == "/api/groups/g1/participants" -> json.encodeToString(ListSerializer(ParticipantDto.serializer()), kids)
                path == "/api/groups/g1/attendance" -> json.encodeToString(
                    ListSerializer(AttendanceEntryDto.serializer()),
                    kids.map { AttendanceEntryDto(it.id, "${it.firstName} ${it.lastName}", today, AttendanceStatus.UNKNOWN) },
                )
                path.startsWith("/api/groups/g1/") -> "[]"
                path == "/api/posts" -> json.encodeToString(
                    PostPage.serializer(),
                    PostPage(
                        (1..12).map {
                            PostDto(
                                id = "post$it", caption = "Gönderi$it", createdAt = now, uploadedByName = "Öğretmen",
                                groupIds = listOf("g1"), groupNames = listOf("Papatyalar"),
                                media = listOf(
                                    MediaDto(
                                        id = "m$it", groupId = "g1", kind = MediaKind.PHOTO, caption = "Gönderi$it", url = "http://test/none.jpg",
                                        contentType = "image/jpeg", createdAt = now, uploadedByName = "Öğretmen",
                                    ),
                                ),
                            )
                        },
                    ),
                )
                path == "/api/notifications" -> json.encodeToString(
                    ListSerializer(NotificationDto.serializer()),
                    (1..30).map { NotificationDto("n$it", "INFO", "Bildirim$it", "Metin", now) },
                )
                path == "/api/participants/p1/today" -> json.encodeToString(
                    ChildTodayDto.serializer(),
                    ChildTodayDto(
                        participant = Fixtures.child,
                        date = today,
                        attendance = AttendanceEntryDto("p1", "Defne Çelik", today, AttendanceStatus.PRESENT, checkInAt = now),
                        handovers = emptyList(),
                        medications = emptyList(),
                        pickupPlan = plan,
                        latestMedia = (1..3).map {
                            MediaDto("x$it", "g1", MediaKind.PHOTO, null, "http://test/none.jpg", "image/jpeg", now, "Öğretmen", listOf("p1"), listOf("Defne"))
                        },
                    ),
                )
                path == "/api/events" || path == "/api/announcements" || path == "/api/polls" || path == "/api/threads" -> "[]"
                else -> null
            }
            if (body != null) respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            else respond(
                json.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı")),
                HttpStatusCode.NotFound,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
    }

    private val staff = Access(Fixtures.me(Role.ADMIN).let { it.copy(groups = listOf(Fixtures.group.copy(participantCount = 30))) })
    private val guardian = Access(Fixtures.me(Role.GUARDIAN))

    /** Fare tekerleğiyle hedef görünene kadar kaydırır (en çok [max] adım). */
    private fun DesktopComposeUiTest.wheelUntilVisible(target: () -> SemanticsNodeInteraction, max: Int = 80) {
        repeat(max) {
            if (runCatching { target().assertIsDisplayed() }.isSuccess) return
            onNode(isRoot()).performMouseInput {
                moveTo(Offset(width / 2f, height * 0.75f))
                scroll(3f, ScrollWheel.Vertical)
            }
            waitForIdle()
        }
        target().assertIsDisplayed()
    }

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.lastByText(text: String) = { onAllNodes(hasText(text, substring = true)).let { all -> all[all.fetchSemanticsNodes().size - 1] } }

    /**
     * Personelin Bugün sayfası kartlarla biter: "Bekleyenler" bölümü (yoklamada işaretlenmemiş çocuklar, bekleyen
     * dozlar, okunmamış mesajlar) yoktur. 30 çocuğun hiçbiri işaretlenmemiş olsa da adları listelenmez.
     */
    @Test
    fun staffTodayHasNoWaitingSection() = runDesktopComposeUiTest(400, 720) {
        val c = container()
        setContent { TestHost { StaffTodayScreen(c, staff, onNavigate = {}) } }
        waitForText(AppText.akisYoklamayiAc())
        repeat(20) {
            onNode(isRoot()).performMouseInput {
                moveTo(Offset(width / 2f, height * 0.75f))
                scroll(3f, ScrollWheel.Vertical)
            }
            waitForIdle()
        }
        for (gone in listOf("Bekleyenler", "Bekleyen bir şey yok", "henüz gelmedi", "Yoklamada işaretlenmedi", "Bekleniyor", "Çocuk")) {
            assertTrue(onAllNodes(hasText(gone, substring = true)).fetchSemanticsNodes().isEmpty(), "Bugün sayfasında \"$gone\" kaldı")
        }
    }

    @Test
    fun attendanceTabScrollsToTheLastChild() = runDesktopComposeUiTest(400, 720) {
        val c = container()
        setContent { TestHost { ClassTopicScreen(c, staff, ClassroomSection.ATTENDANCE, onBack = null) } }
        waitForText("Çocuk1 ")
        wheelUntilVisible(lastByText("Çocuk30"))
    }

    @Test
    fun feedScrollsToTheLastPost() = runDesktopComposeUiTest(400, 720) {
        val c = container()
        setContent { TestHost { FeedScreen(c, staff, onOpenMedia = {}) } }
        waitForText("Gönderi1")
        wheelUntilVisible(lastByText("Gönderi12"), max = 200)
    }

    @Test
    fun staffMenuScrollsToSettings() = runDesktopComposeUiTest(400, 560) {
        val c = container()
        setContent { TestHost { MoreScreen(c, staff, onNavigate = {}) } }
        val last = menuGroupsFor(staff).last().items.last().label()
        wheelUntilVisible({ onNodeWithText(last) })
    }

    @Test
    fun guardianHomeScrollsToTheNewSection() = runDesktopComposeUiTest(400, 600) {
        val c = container()
        setContent { TestHost { TodayScreen(c, guardian) } }
        waitForText(AppText.akisYeniFotograflar())
        wheelUntilVisible({ onNodeWithText(AppText.akisYeniFotograflar()) })
    }

    @Test
    fun guardianFeedNotificationsAndMenuScroll() = runDesktopComposeUiTest(400, 560) {
        val c = container()
        var screen by androidx.compose.runtime.mutableStateOf(0)
        setContent {
            TestHost {
                when (screen) {
                    0 -> FeedScreen(c, guardian, onOpenMedia = {})
                    1 -> NotificationsScreen(c, guardian, onBack = null, onNavigate = {})
                    else -> MoreScreen(c, guardian, onNavigate = {})
                }
            }
        }
        waitForText("Gönderi1")
        wheelUntilVisible(lastByText("Gönderi12"), max = 200)
        screen = 1
        waitForText("Bildirim1")
        wheelUntilVisible(lastByText("Bildirim30"))
        screen = 2
        waitForIdle()
        wheelUntilVisible({ onNodeWithText(menuGroupsFor(guardian).last().items.last().label()) })
    }

    /** Başlık yüksekliği kaydırmayla tekdüze değişir; toplanmış hâlde çubuğun bulutları durur. */
    @Test
    fun headerCollapsesMonotonicallyAndKeepsCloudsWhenCollapsed() = runDesktopComposeUiTest(400, 720) {
        setContent {
            TestHost {
                CloudPage(title = "Başlık", subtitle = "Alt satır") { padding ->
                    LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp)) {
                        items((1..60).toList()) { Box(Modifier.padding(8.dp)) { Text("Satır$it") } }
                    }
                }
            }
        }
        waitForIdle()
        fun headerBottom() = onNodeWithTag(CloudHeaderTags.HEADER).fetchSemanticsNode().boundsInRoot.bottom
        val start = headerBottom()
        val seen = mutableListOf(start)
        // Tekerlek: her adımda başlığın altı ya aynı kalır ya yukarı çıkar (geri sıçrama yok).
        repeat(12) {
            onNode(isRoot()).performMouseInput {
                moveTo(Offset(width / 2f, height * 0.75f))
                scroll(1f, ScrollWheel.Vertical)
            }
            waitForIdle()
            seen += headerBottom()
        }
        assertTrue(seen.zipWithNext().all { (a, b) -> b <= a + 0.5f }, "başlık tekdüze toplanmadı: $seen")
        assertTrue(seen.last() < start, "başlık toplanmadı: $seen")
        // Toplanmış başlık: küçük çubuk ve bulutları ağaçta ve görünür.
        onNodeWithTag(CloudHeaderTags.BAR_CLOUDS).assertIsDisplayed()
        onNodeWithTag(CloudHeaderTags.HEADER_CLOUDS).assertExists()
        // Geri: yukarı kaydırınca başlık yeniden açılır.
        repeat(20) {
            onNode(isRoot()).performMouseInput {
                moveTo(Offset(width / 2f, height * 0.75f))
                scroll(-3f, ScrollWheel.Vertical)
            }
            waitForIdle()
        }
        assertTrue(headerBottom() >= start - 0.5f, "başlık yeniden açılmadı: ${headerBottom()} / $start")
        // Dokunmatik sürükleme de başlığı toplar.
        onNode(isRoot()).performTouchInput { swipeUp() }
        waitForIdle()
        assertTrue(headerBottom() < start)
    }

    /**
     * Dokunmatik: başlık tamamen toplanır, sonra aşağı sürükleme ve savurmayla başa dönülür; başlık her seferinde ilk
     * hâline (aynı yükseklik, aynı yerde ve ölçekte başlık yazısı: tam görünür) varır. Sayfa, ana sayfadaki gibi
     * çekip yenile kabının içindedir.
     */
    @Test
    fun touchExpandAlwaysReturnsToTheInitialHeader() = runDesktopComposeUiTest(400, 800) {
        setContent {
            TestHost {
                app.kres.app.ui.design.motion.CloudRefreshBox(isRefreshing = false, onRefresh = {}) {
                    CloudPage(title = "Başlık", subtitle = "Alt satır", header = { Text("Çocuk kartı") }) { padding ->
                        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp)) {
                            items((1..80).toList()) { Box(Modifier.padding(8.dp)) { Text("Satır$it") } }
                        }
                    }
                }
            }
        }
        waitForIdle()
        fun header() = onNodeWithTag(CloudHeaderTags.HEADER).fetchSemanticsNode().boundsInRoot
        fun title() = onNodeWithTag(CloudHeaderTags.TITLE).fetchSemanticsNode().boundsInRoot
        val header0 = header()
        val title0 = title()
        repeat(2) { round ->
            // Tamamen topla.
            repeat(3) { onNode(isRoot()).performTouchInput { swipeUp(startY = height * 0.85f, endY = height * 0.15f, durationMillis = 300) } }
            mainClock.advanceTimeBy(2_000)
            waitForIdle()
            assertTrue(header().bottom < header0.bottom - 50f, "tur $round: başlık toplanmadı")
            // Geri: önce yavaş sürüklemeler (savurmasız), sonra hızlı savurma.
            repeat(6) { onNode(isRoot()).performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.6f, durationMillis = 1_200) } }
            onNode(isRoot()).performTouchInput { swipeDown(startY = height * 0.2f, endY = height * 0.9f, durationMillis = 120) }
            mainClock.advanceTimeBy(3_000)
            waitForIdle()
            assertEquals(header0, header(), "tur $round: başlık ilk yüksekliğine dönmedi")
            assertEquals(title0, title(), "tur $round: başlık yazısı ilk hâline dönmedi")
        }
        // Yarıda bırakılan açılış da tamamlanır: biraz topla, kısa sürükleyip bırak.
        onNode(isRoot()).performTouchInput { swipeUp(startY = height * 0.6f, endY = height * 0.5f, durationMillis = 600) }
        mainClock.advanceTimeBy(1_000)
        onNode(isRoot()).performTouchInput { swipeDown(startY = height * 0.5f, endY = height * 0.53f, durationMillis = 600) }
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        assertEquals(header0, header())
        assertEquals(title0, title())
    }

    /** Teslim sayfasında plan kaydedilip geri dönülünce ana sayfanın Teslim kartı yeni planı gösterir. */
    @Test
    fun guardianHomeRefreshesWhenReturningFromAPage() = runDesktopComposeUiTest(400, 900) {
        val c = container()
        var onHome by androidx.compose.runtime.mutableStateOf(true)
        setContent {
            TestHost {
                // Gezinme yığını gibi: ekran kompozisyondan çıkar, kayıtlı durumu saklanır, geri gelince yeniden kurulur.
                val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                if (onHome) holder.SaveableStateProvider("home") { TodayScreen(c, guardian) } else Text("Teslim sayfası")
            }
        }
        waitForText(AppText.akisKimAlacakSec())
        onHome = false
        waitForIdle()
        plan = app.kres.shared.model.PickupPlanDto("p1", today, app.kres.shared.model.PickupPlanWho.FATHER, setByName = "Anne", setAt = now)
        onHome = true
        waitForText(AppText.akisAlacak(AppText.classroomBaba()))
    }

    /** Sekme kökünde (alt menü + "+" düğmesi) en çok kaydırınca Menü'nün son satırı ikisinin de üstünde kalır. */
    @Test
    fun staffMenuLastRowClearsNavBarAndFab() = runDesktopComposeUiTest(400, 640) {
        val c = container()
        val barInset = 86.dp
        setContent {
            TestHost {
                androidx.compose.runtime.CompositionLocalProvider(app.kres.app.ui.design.LocalBottomBarInset provides barInset) {
                    MoreScreen(c, staff, onNavigate = {})
                }
            }
        }
        val last = menuGroupsFor(staff).last().items.last().label()
        repeat(40) {
            onNode(isRoot()).performMouseInput { moveTo(Offset(width / 2f, height * 0.5f)); scroll(3f, ScrollWheel.Vertical) }
            waitForIdle()
        }
        val bottom = onNodeWithText(last).fetchSemanticsNode().boundsInRoot.bottom
        val limit = with(density) { 640.dp.toPx() - (barInset + 54.dp + 12.dp).toPx() }
        assertTrue(bottom <= limit, "son satır alt menünün ya da düğmenin altında: $bottom > $limit")
    }
}
