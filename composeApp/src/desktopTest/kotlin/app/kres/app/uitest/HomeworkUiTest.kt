package app.kres.app.uitest

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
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
import app.kres.app.ui.homework.HomeworkDetailScreen
import app.kres.app.ui.homework.HomeworkScreen
import kotlinx.serialization.json.Json
import app.kres.shared.model.CreateHomeworkRequest
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.HomeworkChildDto
import app.kres.shared.model.HomeworkDto
import app.kres.shared.model.Role
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.Instant
import kotlinx.serialization.builtins.ListSerializer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Ödev takibi ekranları, sahte bir sunucuyla: personel listesi ve "+" ile yeni ödev, "1/2 yaptı" sayısı ve
 * Yaptı / Henüz yapmadı listeleri, velinin "Yaptık" işaretleyip geri alması.
 */
@OptIn(ExperimentalTestApi::class)
class HomeworkUiTest {
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private val ApiJson = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    private val created = Instant.parse("2026-12-14T08:00:00Z")

    /** Bellekteki ödevler; sahte sunucu bunları değiştirir. */
    private inner class FakeHomework(private val guardian: Boolean) {
        val creates = mutableListOf<CreateHomeworkRequest>()
        var children = listOf(
            HomeworkChildDto("p1", "Defne", "Çelik", "Papatyalar", done = true, doneAt = created, doneByName = "Ayşe Çelik"),
            HomeworkChildDto("p2", "Ali", "Kaya", "Papatyalar", done = false),
        )
        val items = mutableListOf(homework("h1", "Sonbahar yaprakları"))

        fun homework(id: String, title: String) = HomeworkDto(
            id = id, groupId = "g1", groupName = "Papatyalar", title = title, description = "Üç yaprak toplayın",
            photos = emptyList(), createdAt = created, createdByName = "Elif Öğretmen",
        )

        /** Personel bütün çocukları, veli yalnızca kendi çocuğunu (p1 Defne) görür. */
        fun view(dto: HomeworkDto, detail: Boolean): HomeworkDto {
            val shown = if (guardian) children.filter { it.participantId == "p1" } else children
            return dto.copy(
                targetCount = shown.size,
                doneCount = shown.count { it.done },
                children = if (detail || guardian) shown else emptyList(),
            )
        }

        fun container(): AppContainer {
            val engine = MockEngine { request ->
                val path = request.url.encodedPath
                val json = headersOf(HttpHeaders.ContentType, "application/json")
                fun ok(body: String) = respond(body, HttpStatusCode.OK, json)
                fun detail(id: String) = ok(ApiJson.encodeToString(HomeworkDto.serializer(), view(items.first { it.id == id }, detail = true)))
                when {
                    path == "/api/homework" && request.method == HttpMethod.Get ->
                        ok(ApiJson.encodeToString(ListSerializer(HomeworkDto.serializer()), items.map { view(it, detail = false) }))
                    path == "/api/homework" && request.method == HttpMethod.Post -> {
                        val body = request.body.toByteArray().decodeToString()
                        val req = ApiJson.decodeFromString(CreateHomeworkRequest.serializer(), body)
                        creates += req
                        val dto = homework("h${items.size + 1}", req.title).copy(description = req.description, wholeClass = req.participantIds.isEmpty())
                        items.add(0, dto)
                        ok(ApiJson.encodeToString(HomeworkDto.serializer(), view(dto, detail = true)))
                    }
                    path.matches(Regex("/api/homework/h\\d+/children/p\\d/done")) -> {
                        val id = path.split('/')[3]
                        val child = path.split('/')[5]
                        val done = request.method == HttpMethod.Put
                        children = children.map {
                            if (it.participantId != child) it
                            else it.copy(done = done, doneAt = if (done) created else null, doneByName = if (done) "Ayşe Çelik" else null)
                        }
                        detail(id)
                    }
                    path.matches(Regex("/api/homework/h\\d+")) -> detail(path.substringAfterLast('/'))
                    else -> respond(
                        ApiJson.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı")),
                        HttpStatusCode.NotFound, json,
                    )
                }
            }
            val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
            return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
        }
    }

    @Test
    fun staffSeesCountsAndCreatesHomeworkFromFab() = runDesktopComposeUiTest(1000, 1400) {
        val fake = FakeHomework(guardian = false)
        val container = fake.container()
        val access = Access(Fixtures.me(Role.TEACHER))
        setContent { TestHost { HomeworkScreen(container, access, onBack = {}, onOpen = {}) } }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Sonbahar yaprakları").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("1/2 yaptı").assertExists()

        // Yeni ödev, sayfanın kendi "+" düğmesiyle.
        onNode(hasContentDescription("Yeni ödev") and hasClickAction()).performClick()
        waitForIdle()
        onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("homework-title")), useUnmergedTree = true).performTextInput("Renk avı")
        onNodeWithText("Ödevi ver").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Renk avı").fetchSemanticsNodes().isNotEmpty() }

        assertEquals(1, fake.creates.size)
        val request = fake.creates.single()
        assertEquals("g1", request.groupId)
        assertEquals("Renk avı", request.title)
        assertTrue(request.participantIds.isEmpty(), "Varsayılan: tüm sınıf")
        // Yeni ödev listenin başında, sayacıyla (sahte sunucuda çocukların durumu ortak).
        assertEquals(2, onAllNodesWithText("1/2 yaptı").fetchSemanticsNodes().size)
    }

    @Test
    fun staffDetailListsDoneAndNotYetChildren() = runDesktopComposeUiTest(1000, 1400) {
        val fake = FakeHomework(guardian = false)
        val container = fake.container()
        val access = Access(Fixtures.me(Role.TEACHER))
        setContent { TestHost { HomeworkDetailScreen(container, access, "h1", "Sonbahar yaprakları", onBack = {}, onOpenPhoto = { _, _, _ -> }) } }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Yaptı (1)").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("1/2 yaptı").assertExists()
        onNodeWithText("Henüz yapmadı (1)").assertExists()
        // Yaptı sekmesi: çocuk, sınıf, saat ve işaretleyen.
        onNodeWithText("Defne Çelik").assertExists()
        assertTrue(onAllNodesWithText("Ali Kaya").fetchSemanticsNodes().isEmpty())
        onNode(hasText("Papatyalar", substring = true) and hasText("Ayşe Çelik", substring = true)).assertExists()

        onNodeWithText("Henüz yapmadı (1)").performClick()
        waitForIdle()
        onNodeWithText("Ali Kaya").assertExists()
        assertTrue(onAllNodesWithText("Defne Çelik").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun guardianSeesOwnChildAndMarksAndUndoes() = runDesktopComposeUiTest(1000, 1400) {
        val fake = FakeHomework(guardian = true)
        fake.children = fake.children.map { it.copy(done = false, doneAt = null, doneByName = null) }
        val container = fake.container()
        val access = Access(Fixtures.me(Role.GUARDIAN))

        // Liste: yalnızca kendi çocuğu, durumu "Bekliyor"; personelin sayacı yok.
        setContent { TestHost { HomeworkScreen(container, access, onBack = {}, onOpen = {}) } }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Sonbahar yaprakları").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Bekliyor").assertExists()
        assertTrue(onAllNodesWithText("Ali", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodesWithText("yaptı", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodes(hasContentDescription("Yeni ödev")).fetchSemanticsNodes().isEmpty(), "Veli ödev vermez")
    }

    @Test
    fun guardianMarksDoneAndUndoesOnDetail() = runDesktopComposeUiTest(1000, 1400) {
        val fake = FakeHomework(guardian = true)
        fake.children = fake.children.map { it.copy(done = false, doneAt = null, doneByName = null) }
        val container = fake.container()
        val access = Access(Fixtures.me(Role.GUARDIAN))
        setContent { TestHost { HomeworkDetailScreen(container, access, "h1", "Sonbahar yaprakları", onBack = {}, onOpenPhoto = { _, _, _ -> }) } }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Yaptık").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Bekliyor").assertExists()

        onNodeWithText("Yaptık").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Geri al").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Yapıldı").assertExists()
        onNodeWithText("Ayşe Çelik işaretledi").assertExists()
        assertTrue(fake.children.first { it.participantId == "p1" }.done)

        onNodeWithText("Geri al").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Yaptık").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(!fake.children.first { it.participantId == "p1" }.done)
    }
}
