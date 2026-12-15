package app.kres.app.uitest

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.SessionState
import app.kres.app.ui.auth.InviteScreen
import app.kres.app.ui.auth.LoginScreen
import app.kres.shared.i18n.AppText
import app.kres.shared.model.AuthResponse
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.InvitePreviewResponse
import app.kres.shared.model.InvitedChild
import app.kres.shared.model.LoginAudience
import app.kres.shared.model.LoginRequest
import io.ktor.http.content.TextContent
import app.kres.shared.model.MeResponse
import app.kres.shared.model.Role
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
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
 * Giriş ve davet ekranları uçtan uca, sunucu yerine sahte HTTP motoruyla (MockEngine): gerçek ViewModel,
 * gerçek repository ve gerçek ApiClient çalışır; yalnızca ağ yanıtları testte yazılır.
 */
@OptIn(ExperimentalTestApi::class)
class AuthScreensUiTest {
    private val json = Json { encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob())
    private val requests = CopyOnWriteArrayList<String>()
    private val tokens = InMemoryTokenStore()

    @AfterTest
    fun tearDown() = scope.cancel()

    private val me: MeResponse = Fixtures.me(Role.GUARDIAN)
    private val authResponse = AuthResponse("token-1", Instant.parse("2027-01-01T00:00:00Z"), me.user)

    private fun container(handler: (HttpRequestData) -> Pair<HttpStatusCode, String>): AppContainer {
        val engine = MockEngine { request ->
            requests += "${request.method.value} ${request.url.encodedPath}"
            val (status, body) = handler(request)
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, tokens, deviceLanguage = { "tr" }), scope)
    }

    private fun notFound() = HttpStatusCode.NotFound to json.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı"))

    @Test
    fun loginButtonEnablesWithValidInputAndSignsIn() = runComposeUiTest {
        val container = container { request ->
            when (request.url.encodedPath) {
                "/api/auth/login" -> HttpStatusCode.OK to json.encodeToString(AuthResponse.serializer(), authResponse)
                "/api/me" -> HttpStatusCode.OK to json.encodeToString(MeResponse.serializer(), me)
                else -> notFound()
            }
        }
        var invites = 0
        setContent { TestHost { LoginScreen(container, title = "Papatya Çocuk Evi", logoUrl = null, onInvite = { invites++ }) } }

        onNodeWithText("Papatya Çocuk Evi").assertIsDisplayed()
        onNodeWithText(AppText.authGelistirmeSunucusu("http://test")).assertIsDisplayed()
        onNodeWithText(AppText.authGirisYap()).assertIsNotEnabled()

        onNodeWithText(AppText.authEPosta()).performTextInput("veli@papatya.test")
        onNodeWithText(AppText.authGirisYap()).assertIsNotEnabled()
        onNodeWithText(AppText.authSifre()).performTextInput("sifre1234")
        onNodeWithText(AppText.authGirisYap()).assertIsEnabled().performClick()

        waitUntil(timeoutMillis = 5_000) { container.session.state.value is SessionState.SignedIn }
        assertEquals("token-1", tokens.read())
        assertEquals(listOf("POST /api/auth/login", "GET /api/me"), requests.toList())

        onNodeWithText(AppText.authDavetKodumVar()).performClick()
        assertEquals(1, invites)
    }

    @Test
    fun wrongPasswordShowsServerMessage() = runComposeUiTest {
        val container = container {
            HttpStatusCode.Unauthorized to json.encodeToString(ErrorResponse.serializer(), ErrorResponse("invalid_credentials", "E-posta ya da şifre hatalı"))
        }
        setContent { TestHost { LoginScreen(container, title = "Kreş", logoUrl = null, onInvite = {}) } }

        onNodeWithText(AppText.authEPosta()).performTextInput("veli@papatya.test")
        onNodeWithText(AppText.authSifre()).performTextInput("yanlis")
        onNodeWithText(AppText.authGirisYap()).performClick()

        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("E-posta ya da şifre hatalı")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(AppText.authGirisYap()).assertIsEnabled()
        assertTrue(container.session.state.value !is SessionState.SignedIn)
    }

    @Test
    fun wrongLoginTabShowsMessageAndSwitchesTabKeepingEmail() = runComposeUiTest {
        val audiences = CopyOnWriteArrayList<String>()
        val container = container { request ->
            when (request.url.encodedPath) {
                "/api/auth/login" -> {
                    val body = json.decodeFromString(LoginRequest.serializer(), (request.body as TextContent).text)
                    audiences += body.audience.toString()
                    if (body.audience == LoginAudience.STAFF) HttpStatusCode.OK to json.encodeToString(AuthResponse.serializer(), authResponse)
                    else HttpStatusCode.Forbidden to json.encodeToString(
                        ErrorResponse.serializer(),
                        ErrorResponse("wrong_login_tab", "Bu hesap personel hesabı. Lütfen Personel girişini kullanın."),
                    )
                }
                "/api/me" -> HttpStatusCode.OK to json.encodeToString(MeResponse.serializer(), me)
                else -> notFound()
            }
        }
        setContent { TestHost { LoginScreen(container, title = "Kreş", logoUrl = null, onInvite = {}) } }

        // Veli sekmesi (varsayılan) personel hesabını reddeder: mesaj ve "Personel girişine geç" görünür.
        onNodeWithText(AppText.authEPosta()).performTextInput("elif@papatya.test")
        onNodeWithText(AppText.authSifre()).performTextInput("sifre1234")
        onNodeWithText(AppText.authGirisYap()).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(AppText.authPersonelHesabi())).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("GUARDIAN"), audiences.toList())
        assertTrue(container.session.state.value !is SessionState.SignedIn)

        // Tek dokunuşla personel sekmesine geçilir; e-posta korunur, hata silinir.
        onNodeWithText(AppText.authPersonelGirisineGec()).performClick()
        onNodeWithText(AppText.authPersonelGirisAciklama()).assertIsDisplayed()
        onNodeWithText("elif@papatya.test").assertIsDisplayed()
        assertTrue(onAllNodes(hasText(AppText.authPersonelHesabi())).fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodes(hasText(AppText.authPersonelGirisineGec())).fetchSemanticsNodes().isEmpty())

        onNodeWithText(AppText.authGirisYap()).assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 5_000) { container.session.state.value is SessionState.SignedIn }
        assertEquals(listOf("GUARDIAN", "STAFF"), audiences.toList())
    }

    @Test
    fun inviteScreenPreviewsCodeAndShowsAccountForm() = runComposeUiTest {
        val preview = InvitePreviewResponse(
            organizationName = "Papatya Çocuk Evi",
            children = listOf(InvitedChild("Defne", "Anne"), InvitedChild("Can", "Anne")),
            expiresAt = Instant.parse("2027-01-01T00:00:00Z"),
        )
        val container = container { request ->
            when (request.url.encodedPath) {
                "/api/auth/invites/ABC123" -> HttpStatusCode.OK to json.encodeToString(InvitePreviewResponse.serializer(), preview)
                else -> notFound()
            }
        }
        var backs = 0
        setContent { TestHost { InviteScreen(container, onBack = { backs++ }) } }

        onNodeWithText(AppText.authKoduKontrolEt()).assertIsNotEnabled()
        // Başlık da "Davet kodu" olduğu için alan, yazılabilir tek düğüm olarak bulunur.
        onNode(hasSetTextAction()).performTextInput("abc123")
        onNodeWithText(AppText.authKoduKontrolEt()).assertIsEnabled().performClick()

        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(AppText.authHesabimiAc())).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(AppText.authDavetCocuklari("Papatya Çocuk Evi", "Defne (anne) ve Can (anne)")).assertIsDisplayed()
        onNodeWithText(AppText.authHesabimiAc()).assertIsNotEnabled()

        onNodeWithText(AppText.authAdinizSoyadiniz()).performTextInput("Ayşe Yılmaz")
        onNodeWithText(AppText.authEPosta()).performTextInput("ayse@example.com")
        onNodeWithText(AppText.authSifreEnAzKarakter(8)).performTextInput("sifre1234")
        onNodeWithText(AppText.authHesabimiAc()).assertIsEnabled()

        onNode(hasContentDescription(AppText.commonGeri())).performClick()
        assertEquals(1, backs)
    }

    @Test
    fun unknownInviteCodeShowsError() = runComposeUiTest {
        val container = container { notFound() }
        setContent { TestHost { InviteScreen(container, onBack = {}) } }

        onNode(hasSetTextAction()).performTextInput("YOK")
        onNodeWithText(AppText.authKoduKontrolEt()).performClick()

        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Bulunamadı")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(AppText.authHesabimiAc()).assertDoesNotExist()
    }
}
