package app.kres.app.uitest

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.people.ParentDetailScreen
import app.kres.shared.i18n.GuardianInviteText
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.GuardianChildDto
import app.kres.shared.model.GuardianSummaryDto
import app.kres.shared.model.InviteChildDto
import app.kres.shared.model.InviteDto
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
import kotlinx.datetime.Instant
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Veli profilinde "Davet linki gönder": hesabı kapalı veliye müdür yeni link açar, link pencerede kopyalanır; hesabı
 * açık velide düğme kapalıdır ve şifre sıfırlama önerilir; müdür olmayan personel düğmeyi görmez.
 */
@OptIn(ExperimentalTestApi::class)
class GuardianInviteUiTest {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private val child = GuardianChildDto("p1", "Defne", "Çelik", "Papatyalar", "Anne")
    private val closed = GuardianSummaryDto("gK", "Kapalı Veli", phone = "+905321112233", active = false, children = listOf(child))
    private val open = GuardianSummaryDto("gA", "Ayşe Çelik", phone = "+905321112244", active = true, children = listOf(child))
    private val link = "https://kres.test/davet/ABC123"

    /** Sunucuya giden davet istekleri (veli kimliği). */
    private val invites = CopyOnWriteArrayList<String>()

    private fun container(): AppContainer {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val (status, body) = when {
                request.method == HttpMethod.Post && path.endsWith("/invite") -> {
                    invites += path.removePrefix("/api/guardians/").removeSuffix("/invite")
                    HttpStatusCode.OK to json.encodeToString(
                        InviteDto.serializer(),
                        InviteDto(
                            code = "ABC123", children = listOf(InviteChildDto("p1", "Defne", "Anne")),
                            expiresAt = Instant.parse("2030-01-15T10:00:00Z"), link = link, phone = closed.phone, requiresPhoneCode = true,
                        ),
                    )
                }
                path.startsWith("/api/guardians/") ->
                    HttpStatusCode.OK to json.encodeToString(GuardianSummaryDto.serializer(), listOf(closed, open).first { it.userId == path.substringAfterLast('/') })
                else -> HttpStatusCode.NotFound to json.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı"))
            }
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
    }

    private val copied = CopyOnWriteArrayList<String>()
    private val clipboard = object : ClipboardManager {
        override fun getText(): AnnotatedString? = copied.lastOrNull()?.let(::AnnotatedString)
        override fun setText(annotatedString: AnnotatedString) { copied += annotatedString.text }
    }

    private fun ComposeUiTest.show(role: Role, guardian: GuardianSummaryDto) {
        val c = container()
        setContent {
            TestHost {
                CompositionLocalProvider(LocalClipboardManager provides clipboard) {
                    ParentDetailScreen(c, Access(Fixtures.me(role)), guardian.userId, guardian.displayName, onBack = {}, onOpenChild = {})
                }
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Defne Çelik").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun ComposeUiTest.button() = onNodeWithText(GuardianInviteText.davetLinkiGonder())

    @Test
    fun closedAccountGetsOneTimeLinkToCopy() = runComposeUiTest {
        show(Role.ADMIN, closed)
        onNodeWithText(GuardianInviteText.aciklama()).assertExists()
        button().performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(link).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("gK"), invites.toList())
        onNodeWithText(GuardianInviteText.linkHazir()).assertExists()

        onNode(hasText(GuardianInviteText.kopyala()) and hasClickAction()).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(GuardianInviteText.kopyalandi()).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf(link), copied.toList())
    }

    @Test
    fun activeAccountButtonDisabledWithResetHint() = runComposeUiTest {
        show(Role.ADMIN, open)
        onNodeWithText(GuardianInviteText.hesabiEtkin()).assertExists()
        onNode(hasText(GuardianInviteText.davetLinkiGonder()) and hasClickAction()).assertIsNotEnabled()
        button().performClick()
        waitForIdle()
        assertTrue(invites.isEmpty(), "Hesabı açık veliye davet linki açılmamalı")
    }

    @Test
    fun teacherDoesNotSeeTheButton() = runComposeUiTest {
        show(Role.TEACHER, closed)
        assertTrue(onAllNodesWithText(GuardianInviteText.davetLinkiGonder()).fetchSemanticsNodes().isEmpty())
    }
}
