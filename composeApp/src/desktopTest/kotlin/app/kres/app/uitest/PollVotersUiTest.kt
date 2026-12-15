package app.kres.app.uitest

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.semantics.Role
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.polls.PollTags
import app.kres.app.ui.polls.PollsScreen
import app.kres.shared.i18n.AppText
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.PollDto
import app.kres.shared.model.PollOptionDto
import app.kres.shared.model.PollOptionVotersDto
import app.kres.shared.model.PollVoterChildDto
import app.kres.shared.model.PollVoterDto
import app.kres.shared.model.PollVotersDto
import app.kres.shared.model.Role as UserRole
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.Clock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Anket sonuçlarında "kim neye oy verdi": personel bir seçeneğe dokununca o seçeneğe oy veren velileri ve
 * çocuklarını alt sayfada görür; anonim ankette seçenekler dokunulmaz ve anket herkese "anonim" diye gösterilir.
 * Sunucu yerine sahte HTTP motoru (MockEngine).
 */
@OptIn(ExperimentalTestApi::class)
class PollVotersUiTest {
    private val json = Json { encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob())
    private val now = Clock.System.now()

    @AfterTest
    fun tearDown() = scope.cancel()

    private val twoVoters = (1..17).map { i ->
        PollVoterDto("u$i", "Veli$i Soyad", listOf(PollVoterChildDto("c$i", "Çocuk$i Soyad", "Papatyalar", "Anne")), now)
    }

    private val christmas = PollDto(
        id = "p1", question = "Yılbaşı kutlamasına katılabilecek misiniz?", multipleChoice = false,
        options = listOf(PollOptionDto("o1", "Evet, 2 kişi", 17), PollOptionDto("o2", "Evet, 1 kişi", 0)),
        myOptionIds = emptyList(), totalVoters = 17, createdByName = "Selin Aydın", createdAt = now,
    )
    private val secret = PollDto(
        id = "p2", question = "Gizli soru?", multipleChoice = false,
        options = listOf(PollOptionDto("s1", "Evet", 3), PollOptionDto("s2", "Hayır", 1)),
        myOptionIds = emptyList(), totalVoters = 4, createdByName = "Selin Aydın", createdAt = now, anonymous = true,
    )

    /** Çağrılan yollar: anonim anketin oy verenleri hiç istenmemeli. */
    private val requested = mutableListOf<String>()

    private fun container(): AppContainer {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            synchronized(requested) { requested += path }
            val body: String? = when (path) {
                "/api/polls" -> json.encodeToString(ListSerializer(PollDto.serializer()), listOf(christmas, secret))
                "/api/polls/p1/voters" -> json.encodeToString(
                    PollVotersDto.serializer(),
                    PollVotersDto("p1", christmas.question, listOf(
                        PollOptionVotersDto("o1", "Evet, 2 kişi", 17, twoVoters),
                        PollOptionVotersDto("o2", "Evet, 1 kişi", 0, emptyList()),
                    )),
                )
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

    private val staff = Access(Fixtures.me(UserRole.ADMIN))
    private val guardian = Access(Fixtures.me(UserRole.GUARDIAN))

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun tappingAnOptionListsItsVotersWithChildrenAndSearch() = runDesktopComposeUiTest(420, 900) {
        val c = container()
        setContent { TestHost { PollsScreen(c, staff, onBack = {}) } }
        waitForText("Yılbaşı kutlamasına")

        // Seçenek satırı erişilebilir bir düğme: rolü ve okunacak etiketi var.
        val option = onNodeWithTag(PollTags.option("o1"))
        option.assertHasClickAction()
        val node = option.fetchSemanticsNode()
        assertEquals(Role.Button, node.config.getOrNull(SemanticsProperties.Role))
        assertEquals(listOf(AppText.pollsOyVerenleriGor("Evet, 2 kişi", 17)), node.config.getOrNull(SemanticsProperties.ContentDescription))
        option.performClick()

        waitForText(AppText.pollsSecenekOySayisi("Evet, 2 kişi", 17))
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag(PollTags.VOTERS)).fetchSemanticsNodes().size == 17 }
        waitForText("Çocuk1 Soyad (Papatyalar, Anne)")

        // 17 veli: arama alanı çıkar; çocuk adıyla da bulunur.
        onAllNodes(hasText(AppText.pollsVeliYaDaCocukAra())).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
        onAllNodes(SemanticsMatcher("arama alanı") { it.config.getOrNull(SemanticsProperties.EditableText) != null })[0].performTextInput("Çocuk12")
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag(PollTags.VOTERS)).fetchSemanticsNodes().size == 1 }
        waitForText("Veli12 Soyad")
        assertTrue("/api/polls/p1/voters" in synchronized(requested) { requested.toList() })
    }

    @Test
    fun optionWithNoVotesShowsEmptyState() = runDesktopComposeUiTest(420, 900) {
        val c = container()
        setContent { TestHost { PollsScreen(c, staff, onBack = {}) } }
        waitForText("Yılbaşı kutlamasına")
        onNodeWithTag(PollTags.option("o2")).performClick()
        waitForText(AppText.pollsBuSecenegeOyYok())
    }

    @Test
    fun anonymousPollShowsCountsOnlyForStaffAndALabelForGuardians() = runDesktopComposeUiTest(420, 900) {
        val c = container()
        val who = androidx.compose.runtime.mutableStateOf(staff)
        setContent { TestHost { PollsScreen(c, who.value, onBack = {}) } }
        waitForText("Gizli soru?")
        assertTrue(onAllNodes(hasTestTag(PollTags.ANONYMOUS)).fetchSemanticsNodes().isNotEmpty())
        waitForText(AppText.pollsAnonimYalnizcaSayilar())
        // Anonim ankette seçenekler dokunulabilir değil ve oy verenler hiç istenmez.
        assertTrue(onAllNodes(hasTestTag(PollTags.option("s1"))).fetchSemanticsNodes().isEmpty())
        assertTrue(synchronized(requested) { requested.none { it.startsWith("/api/polls/p2/") } })

        who.value = guardian
        waitForText(AppText.pollsAnonimVeliNotu())
        assertTrue(onAllNodes(hasText(AppText.pollsAnonimAnket())).fetchSemanticsNodes().isNotEmpty())
    }
}
