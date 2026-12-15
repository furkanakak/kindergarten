package app.kres.app.uitest

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.staff.StaffDetailScreen
import app.kres.shared.i18n.AppText
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.GroupDto
import app.kres.shared.model.Permission
import app.kres.shared.model.Role
import app.kres.shared.model.StaffAccessEventDto
import app.kres.shared.model.StaffMemberDto
import app.kres.shared.model.UpdateStaffRequest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Müdürün personel ayrıntı ekranında bilgileri düzenlemesi uçtan uca, sahte HTTP motoruyla: PUT gövdesinde ad,
 * telefon, e-posta ve sınıflar gider (rol ve paket olduğu gibi), ekran kaydedilen değerleri gösterir; sunucunun
 * 409 e-posta hatası alanın altında görünür.
 */
@OptIn(ExperimentalTestApi::class)
class StaffEditUiTest {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob())
    private val puts = CopyOnWriteArrayList<UpdateStaffRequest>()

    @AfterTest
    fun tearDown() = scope.cancel()

    private val groups = listOf(Fixtures.group, GroupDto(id = "g2", name = "Laleler", participantCount = 3))
    private val access = Access(Fixtures.me(Role.ADMIN).copy(groups = groups))

    private var member = StaffMemberDto(
        id = "s1", displayName = "Ayşe Öğretmen", role = Role.TEACHER, email = "ayse@papatya.test", phone = "0532 111 22 33",
        grantedPermissions = listOf(Permission.TRANSPORT), groupIds = listOf("g1"), active = true, passwordSet = true,
    )

    private fun error(code: String, message: String) =
        HttpStatusCode.Conflict to json.encodeToString(ErrorResponse.serializer(), ErrorResponse(code, message))

    private fun container(onPut: (UpdateStaffRequest) -> Pair<HttpStatusCode, String>?): AppContainer {
        val engine = MockEngine { request ->
            val (status, body) = handle(request, onPut)
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
    }

    private fun handle(request: HttpRequestData, onPut: (UpdateStaffRequest) -> Pair<HttpStatusCode, String>?): Pair<HttpStatusCode, String> =
        when {
            request.method == HttpMethod.Put && request.url.encodedPath == "/api/staff/s1" -> {
                val text = (request.body as TextContent).text
                val body = json.decodeFromString(UpdateStaffRequest.serializer(), text)
                puts += body
                onPut(body) ?: run {
                    member = member.copy(displayName = body.displayName, email = body.email ?: member.email, phone = body.phone, groupIds = body.groupIds)
                    HttpStatusCode.OK to json.encodeToString(StaffMemberDto.serializer(), member)
                }
            }
            request.url.encodedPath == "/api/staff" -> HttpStatusCode.OK to json.encodeToString(ListSerializer(StaffMemberDto.serializer()), listOf(member))
            request.url.encodedPath == "/api/staff/access-log" -> HttpStatusCode.OK to json.encodeToString(ListSerializer(StaffAccessEventDto.serializer()), emptyList())
            else -> HttpStatusCode.NotFound to json.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı"))
        }

    @Test
    fun adminEditsPhoneClassesAndEmail() = runComposeUiTest {
        val container = container { null }
        setContent { TestHost { StaffDetailScreen(container, access, "s1", "Ayşe", onBack = {}) } }

        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("ayse@papatya.test").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(AppText.staffBilgileriDuzenle()).performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size >= 3 }

        onAllNodes(hasSetTextAction())[1].performTextReplacement(" Ayse.Yeni@Papatya.test ")
        onAllNodes(hasSetTextAction())[2].performTextReplacement("0533 999 88 77")
        onNode(hasText("Papatyalar") and hasClickAction()).performClick() // çıkar
        onNode(hasText("Laleler") and hasClickAction()).performClick() // ekle
        onNodeWithText(AppText.commonKaydet()).performClick()

        waitUntil(timeoutMillis = 5_000) { puts.isNotEmpty() }
        val sent = puts.single()
        assertEquals("ayse.yeni@papatya.test", sent.email)
        assertEquals("0533 999 88 77", sent.phone)
        assertEquals(listOf("g2"), sent.groupIds)
        assertEquals("Ayşe Öğretmen", sent.displayName)
        // Rol ve paket olduğu gibi geri gider (düzenleme bunları değiştirmez).
        assertEquals(Role.TEACHER, sent.role)
        assertEquals(listOf(Permission.TRANSPORT), sent.permissions)

        // Pencere kapanır, ayrıntı kartı kaydedilen değerleri gösterir.
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("ayse.yeni@papatya.test").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("0533 999 88 77").assertExists()
        onNodeWithText("Laleler").assertExists()
    }

    @Test
    fun conflictIsShownUnderEmailField() = runComposeUiTest {
        var answer = error("email_taken", "Bu e-posta başka bir hesapta kullanılıyor")
        val container = container { answer }
        setContent { TestHost { StaffDetailScreen(container, access, "s1", "Ayşe", onBack = {}) } }

        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("ayse@papatya.test").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(AppText.staffBilgileriDuzenle()).performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size >= 3 }

        // Biçim hatası istemcide yakalanır, istek gitmez.
        onAllNodes(hasSetTextAction())[1].performTextReplacement("gecersiz")
        onNodeWithText(AppText.commonKaydet()).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(AppText.staffGecerliEposta()).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(puts.isEmpty())

        onAllNodes(hasSetTextAction())[1].performTextReplacement("baskasi@papatya.test")
        onNodeWithText(AppText.commonKaydet()).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(AppText.staffEpostaKullaniliyor()).fetchSemanticsNodes().isNotEmpty() }

        // Hesap başka kurumda da kullanılıyor: müdüre kişinin kendi profilinden değiştirebileceği söylenir.
        answer = error("email_profile_only", "Bu kişi e-postasını kendi profilinden değiştirebilir")
        onAllNodes(hasSetTextAction())[1].performTextReplacement("yeni@papatya.test")
        onNodeWithText(AppText.commonKaydet()).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(AppText.staffEpostaProfilden()).fetchSemanticsNodes().isNotEmpty() }
        // Pencere açık kalır, değer korunur.
        onNode(hasSetTextAction() and hasText("yeni@papatya.test")).assertExists()
        assertEquals(2, puts.size)
    }
}
