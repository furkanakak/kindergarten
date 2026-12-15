package app.kres.app.uitest

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.ui.more.EmailChangeScreen
import app.kres.app.ui.more.PhoneChangeScreen
import app.kres.shared.i18n.AppText
import app.kres.shared.model.ConfirmEmailChangeRequest
import app.kres.shared.model.ConfirmPhoneChangeRequest
import app.kres.shared.model.EmailCodeSentResponse
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.MeResponse
import app.kres.shared.model.OkResponse
import app.kres.shared.model.PhoneCodeSentResponse
import app.kres.shared.model.PhoneNumbers
import app.kres.shared.model.Role
import app.kres.shared.model.StartEmailChangeRequest
import app.kres.shared.model.StartPhoneChangeRequest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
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
 * Profil'den e-posta ve telefon değiştirme uçtan uca, sahte HTTP motoruyla: gerçek ViewModel, repository ve ApiClient;
 * istek gövdeleri ve ekranda görünen sonuç denetlenir.
 */
@OptIn(ExperimentalTestApi::class)
class ProfileChangeUiTest {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob())
    private val bodies = CopyOnWriteArrayList<Pair<String, String>>()
    private val expires = Instant.parse("2027-01-01T00:00:00Z")

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun container(handler: (path: String, body: String) -> Pair<HttpStatusCode, String>?): AppContainer {
        val engine = MockEngine { request ->
            val body = (request.body as? TextContent)?.text.orEmpty()
            val path = "${request.method.value} ${request.url.encodedPath}"
            bodies += path to body
            val (status, text) = handler(path, body) ?: default(request)
            respond(text, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
    }

    private fun default(request: HttpRequestData): Pair<HttpStatusCode, String> = when (request.url.encodedPath) {
        "/api/me" -> HttpStatusCode.OK to json.encodeToString(MeResponse.serializer(), Fixtures.me(Role.TEACHER))
        else -> HttpStatusCode.NotFound to json.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı"))
    }

    private fun ok() = HttpStatusCode.OK to json.encodeToString(OkResponse.serializer(), OkResponse())

    private fun bodyOf(path: String) = bodies.last { it.first == path }.second

    @Test
    fun emailChangeSendsCodeThenConfirms() = runComposeUiTest {
        var wrongPassword = true
        val container = container { path, _ ->
            when (path) {
                "POST /api/me/email/code" ->
                    if (wrongPassword) HttpStatusCode.BadRequest to json.encodeToString(ErrorResponse.serializer(), ErrorResponse("wrong_password", "Mevcut şifreniz hatalı"))
                    else HttpStatusCode.OK to json.encodeToString(EmailCodeSentResponse.serializer(), EmailCodeSentResponse("y***@ornek.test", expires))
                "PUT /api/me/email" -> ok()
                else -> null
            }
        }
        var closed = false
        setContent { TestHost { EmailChangeScreen(container, onBack = { closed = true }) } }

        val fields = { onAllNodes(hasSetTextAction()) }
        fields()[0].performTextReplacement(" Yeni@Ornek.test ")
        fields()[1].performTextReplacement("Yanlis123")
        onNode(hasText(AppText.authKodGonder()) and hasClickAction()).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Mevcut şifreniz hatalı").fetchSemanticsNodes().isNotEmpty() }

        wrongPassword = false
        fields()[1].performTextReplacement("GizliSifre1")
        onNode(hasText(AppText.authKodGonder()) and hasClickAction()).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(AppText.moreEpostaKodGonderildi("y***@ornek.test")).fetchSemanticsNodes().isNotEmpty() }
        val start = json.decodeFromString(StartEmailChangeRequest.serializer(), bodyOf("POST /api/me/email/code"))
        assertEquals("yeni@ornek.test", start.newEmail)
        assertEquals("GizliSifre1", start.currentPassword)

        fields()[2].performTextReplacement("123456")
        onNode(hasText(AppText.moreEpostayiDegistir()) and hasClickAction()).performClick()
        waitUntil(timeoutMillis = 5_000) { bodies.any { it.first == "PUT /api/me/email" } }
        assertEquals("123456", json.decodeFromString(ConfirmEmailChangeRequest.serializer(), bodyOf("PUT /api/me/email")).code)
        // Onaydan sonra profil yenilenir ve ekran "değişti" mesajıyla kapanır.
        waitUntil(timeoutMillis = 5_000) { bodies.any { it.first == "GET /api/me" } }
        waitUntil(timeoutMillis = 10_000) { closed || onAllNodesWithText(AppText.moreEpostaDegisti()).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun phoneChangeSendsCodeThenConfirms() = runComposeUiTest {
        val container = container { path, _ ->
            when (path) {
                "POST /api/me/phone/code" -> HttpStatusCode.OK to json.encodeToString(PhoneCodeSentResponse.serializer(), PhoneCodeSentResponse("+90 5•• ••• •• 33", expires))
                "PUT /api/me/phone" -> ok()
                else -> null
            }
        }
        var closed = false
        setContent { TestHost { PhoneChangeScreen(container, PhoneNumbers.default, onBack = { closed = true }) } }

        val fields = { onAllNodes(hasSetTextAction()) }
        fields()[0].performTextReplacement("5321112233")
        onNode(hasText(AppText.authKodGonder()) and hasClickAction()).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(AppText.authKodGonderildi("+90 5•• ••• •• 33")).fetchSemanticsNodes().isNotEmpty() }
        val start = json.decodeFromString(StartPhoneChangeRequest.serializer(), bodyOf("POST /api/me/phone/code"))
        assertTrue(start.phone.filter(Char::isDigit).endsWith("5321112233"), start.phone)

        fields()[1].performTextReplacement("654321")
        onNode(hasText(AppText.moreNumarayiDegistir()) and hasClickAction()).performClick()
        waitUntil(timeoutMillis = 5_000) { bodies.any { it.first == "PUT /api/me/phone" } }
        assertEquals("654321", json.decodeFromString(ConfirmPhoneChangeRequest.serializer(), bodyOf("PUT /api/me/phone")).code)
        waitUntil(timeoutMillis = 10_000) { closed || onAllNodesWithText(AppText.moreNumaraDegisti()).fetchSemanticsNodes().isNotEmpty() }
    }
}
