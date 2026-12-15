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
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.auth.ForgotPasswordScreen
import app.kres.app.ui.auth.LoginScreen
import app.kres.app.ui.people.ParentDetailScreen
import app.kres.shared.i18n.AppText
import app.kres.shared.i18n.PasswordResetText
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.ForgotPasswordRequest
import app.kres.shared.model.GuardianChildDto
import app.kres.shared.model.GuardianSummaryDto
import app.kres.shared.model.OkResponse
import app.kres.shared.model.PasswordResetSentResponse
import app.kres.shared.model.Role
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * "Şifremi unuttum" (giriş ekranının iki sekmesinde de bağlantı; e-posta yazılır, yanıt hesabı ele vermez) ve veli
 * profilindeki "Şifre sıfırlama linki" (yalnızca müdür; hesabı kapalı velide kapalı).
 */
@OptIn(ExperimentalTestApi::class)
class PasswordResetUiTest {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private val child = GuardianChildDto("p1", "Defne", "Çelik", "Papatyalar", "Anne")
    private val open = GuardianSummaryDto("gA", "Ayşe Çelik", phone = "+905321112244", active = true, children = listOf(child))
    private val closed = GuardianSummaryDto("gK", "Kapalı Veli", phone = "+905321112233", active = false, children = listOf(child))

    private val forgotRequests = CopyOnWriteArrayList<ForgotPasswordRequest>()
    private val resets = CopyOnWriteArrayList<String>()

    private fun container(): AppContainer {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val (status, body) = when {
                request.method == HttpMethod.Post && path == "/api/auth/password-reset" -> {
                    forgotRequests += json.decodeFromString(ForgotPasswordRequest.serializer(), (request.body as TextContent).text)
                    HttpStatusCode.OK to json.encodeToString(OkResponse.serializer(), OkResponse())
                }
                request.method == HttpMethod.Post && path.endsWith("/password-reset") -> {
                    resets += path.removePrefix("/api/guardians/").removeSuffix("/password-reset")
                    HttpStatusCode.OK to json.encodeToString(PasswordResetSentResponse.serializer(), PasswordResetSentResponse("a***@ornek.test", "Şifre yenileme bağlantısı velinin e-postasına gönderildi"))
                }
                path.startsWith("/api/guardians/") ->
                    HttpStatusCode.OK to json.encodeToString(GuardianSummaryDto.serializer(), listOf(open, closed).first { it.userId == path.substringAfterLast('/') })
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

    @Test
    fun loginHasForgotPasswordLinkOnBothTabs() = runComposeUiTest {
        val c = container()
        var opened = 0
        setContent { TestHost { LoginScreen(c, title = "Kreş", logoUrl = null, onInvite = {}, onForgotPassword = { opened++ }) } }
        onNodeWithText(PasswordResetText.sifremiUnuttum()).performClick()
        onNodeWithText(AppText.authPersonelGirisi()).performClick()
        waitForIdle()
        onNodeWithText(PasswordResetText.sifremiUnuttum()).performClick()
        assertEquals(2, opened)
    }

    @Test
    fun forgotPasswordSendsEmailAndShowsGenericAnswer() = runComposeUiTest {
        val c = container()
        setContent { TestHost { ForgotPasswordScreen(c, onBack = {}) } }
        onNode(hasText(PasswordResetText.linkGonder()) and hasClickAction()).assertIsNotEnabled()
        onNodeWithText(AppText.authEPosta()).performTextInput("Veli@Papatya.test ")
        onNode(hasText(PasswordResetText.linkGonder()) and hasClickAction()).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(PasswordResetText.gonderildi()).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf(ForgotPasswordRequest("veli@papatya.test")), forgotRequests.toList())
    }

    private fun ComposeUiTest.showParent(role: Role, guardian: GuardianSummaryDto) {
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

    @Test
    fun adminSendsResetLinkToGuardianEmailOnly() = runComposeUiTest {
        showParent(Role.ADMIN, open)
        onNode(hasText(PasswordResetText.sifirlamaLinki()) and hasClickAction()).performClick()
        // Önce onay; bağlantı ekranda hiç görünmez, yalnızca maskeli adresle "gönderildi" denir.
        onNode(hasText(PasswordResetText.gonder()) and hasClickAction()).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(PasswordResetText.veliyeGonderildi("a***@ornek.test")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("gA"), resets.toList())
        assertTrue(onAllNodesWithText("/sifre/", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(copied.isEmpty())
    }

    @Test
    fun closedAccountCannotBeReset() = runComposeUiTest {
        showParent(Role.ADMIN, closed)
        onNodeWithText(PasswordResetText.hesapKapali()).assertExists()
        onNode(hasText(PasswordResetText.sifirlamaLinki()) and hasClickAction()).assertIsNotEnabled()
    }

    @Test
    fun teacherDoesNotSeeResetButton() = runComposeUiTest {
        showParent(Role.TEACHER, open)
        assertTrue(onAllNodesWithText(PasswordResetText.sifirlamaLinki()).fetchSemanticsNodes().isEmpty())
    }
}
