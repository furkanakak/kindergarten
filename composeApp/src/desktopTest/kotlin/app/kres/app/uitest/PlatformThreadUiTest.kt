package app.kres.app.uitest

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.common.Format
import app.kres.app.ui.messages.ConversationScreen
import app.kres.app.ui.messages.ThreadsScreen
import app.kres.shared.i18n.AppText
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.Feature
import app.kres.shared.model.MessageDto
import app.kres.shared.model.Role
import app.kres.shared.model.SendMessageRequest
import app.kres.shared.model.ThreadDto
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
import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Platform Yönetimi'nin kurum yöneticisine konuşması, sahte HTTP motoruyla: listede "Platform · Sistem mesajı" ve sistem
 * simgesi; konuşmada "Platform" gönderen ve "Sistem mesajı" rozeti, gün ayraçları (Dün / Bugün), balon saatleri,
 * kendi mesajında görüldü işareti ve "Görüldü HH:mm"; cevap aynı konuşmaya gider.
 */
@OptIn(ExperimentalTestApi::class)
class PlatformThreadUiTest {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private val access = Access(Fixtures.me(Role.ADMIN))
    private val zone = access.timeZone
    private val today = Clock.System.now().toLocalDateTime(zone).date
    private fun at(daysAgo: Int, hour: Int, minute: Int) =
        LocalDateTime(today.minus(DatePeriod(days = daysAgo)), LocalTime(hour, minute)).toInstant(zone)

    private val thread = ThreadDto(
        id = "t-platform", participantId = "", participantName = "", guardianId = "", guardianName = "",
        lastMessage = "Yeni sürüm yarın yayında.", lastMessageAt = at(1, 10, 5), unreadCount = 1, platform = true,
    )
    private val messages = listOf(
        MessageDto("m1", "t-platform", "platform", "Platform", null, "Yeni sürüm yarın yayında.", at(1, 10, 5), platform = true, seenAt = at(0, 8, 0)),
        MessageDto("m2", "t-platform", "u1", "Test Kullanıcı", Role.ADMIN, "Teşekkürler, hazırız.", at(0, 9, 15), seenAt = at(0, 9, 40)),
    )
    private val sent = CopyOnWriteArrayList<SendMessageRequest>()
    private val inboxCalls = CopyOnWriteArrayList<String>()

    private fun container(): AppContainer {
        val engine = MockEngine { request ->
            val (status, body) = handle(request)
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
    }

    private fun handle(request: HttpRequestData): Pair<HttpStatusCode, String> {
        val path = request.url.encodedPath
        val ok = HttpStatusCode.OK
        return when {
            request.method == HttpMethod.Get && path == "/api/threads" -> ok to json.encodeToString(ListSerializer(ThreadDto.serializer()), listOf(thread))
            request.method == HttpMethod.Get && path == "/api/platform-inbox" -> {
                inboxCalls += path
                ok to json.encodeToString(ListSerializer(ThreadDto.serializer()), listOf(thread))
            }
            // Platform konuşması Mesajlar modülünden bağımsız uçtan okunur ve cevaplanır.
            request.method == HttpMethod.Post && path == "/api/platform-inbox/t-platform/messages" -> {
                val body = json.decodeFromString(SendMessageRequest.serializer(), (request.body as TextContent).text)
                sent += body
                ok to json.encodeToString(MessageDto.serializer(), MessageDto("m3", "t-platform", "u1", "Test Kullanıcı", Role.ADMIN, body.body, Clock.System.now()))
            }
            path == "/api/platform-inbox/t-platform/messages" -> ok to json.encodeToString(ListSerializer(MessageDto.serializer()), messages)
            else -> HttpStatusCode.NotFound to json.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı"))
        }
    }

    private fun ComposeUiTest.awaitText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun platformThreadIsLabelledInList() = runComposeUiTest {
        val c = container()
        val opened = CopyOnWriteArrayList<ThreadDto>()
        setContent { TestHost { ThreadsScreen(c, access, onBack = {}, onOpenThread = { opened += it }) } }

        awaitText(AppText.messagesPlatformBaslik())
        onNodeWithText(AppText.messagesSistemMesaji()).assertExists()
        // Sistem simgesi (kişi yüzü değil).
        onNodeWithContentDescription(AppText.messagesSistemMesaji()).assertExists()
        onNodeWithText(AppText.messagesPlatformBaslik()).performClick()
        assertEquals("t-platform", opened.single().id)
    }

    @Test
    fun platformThreadListedWhenMessagesModuleIsOff() = runComposeUiTest {
        val c = container()
        val moduleOff = Access(Fixtures.me(Role.ADMIN, features = Feature.entries - Feature.MESSAGES))
        val opened = CopyOnWriteArrayList<ThreadDto>()
        setContent { TestHost { ThreadsScreen(c, moduleOff, onBack = {}, onOpenThread = { opened += it }) } }

        awaitText(AppText.messagesPlatformBaslik())
        assertTrue(inboxCalls.isNotEmpty(), "Modül kapalıyken liste platform ucundan gelir")
        // Veliye yazma düğmesi yok (modül kapalı).
        onNodeWithText(AppText.messagesVeliyeYaz()).assertDoesNotExist()
        onNodeWithText(AppText.messagesPlatformBaslik()).performClick()
        assertTrue(opened.single().platform)
    }

    @Test
    fun conversationShowsDaysTimesSeenAndReplies() = runComposeUiTest {
        val c = container()
        setContent { TestHost { ConversationScreen(c, access, "t-platform", AppText.messagesPlatformBaslik(), onBack = {}, platform = true) } }

        awaitText("Yeni sürüm yarın yayında.")
        // Platform mesajı: gönderen "Platform", "Sistem mesajı" rozeti.
        onNodeWithText("Platform").assertExists()
        onNodeWithText(AppText.messagesSistemMesaji()).assertExists()
        // Gün ayraçları ve balon saatleri.
        onNodeWithText(AppText.messagesDun()).assertExists()
        onNodeWithText(AppText.commonBugun()).assertExists()
        onNodeWithText(Format.time(messages[0].createdAt, zone)).assertExists()
        onNodeWithText(Format.time(messages[1].createdAt, zone)).assertExists()
        // Kendi mesajı görüldü: çift tik ve görülme saati; karşı tarafın mesajında tik yok.
        assertEquals(1, onAllNodesWithContentDescription(AppText.messagesGoruldu()).fetchSemanticsNodes().size)
        assertTrue(onAllNodesWithContentDescription(AppText.messagesGonderildi()).fetchSemanticsNodes().isEmpty())
        onNodeWithText(AppText.messagesGorulduSaat(Format.time(messages[1].seenAt!!, zone))).assertExists()

        // Cevap: aynı konuşmaya gider, yeni mesaj henüz görülmedi (tek tik).
        onNodeWithText(AppText.messagesMesajiniziYazin()).performTextInput("Bir sorum var")
        // (Yazma çubuğu test penceresinin altında kalabilir; düğmenin tıklama eylemi doğrudan çağrılır.)
        onNodeWithContentDescription(AppText.commonGonder()).performSemanticsAction(SemanticsActions.OnClick)
        waitUntil(timeoutMillis = 5_000) { sent.isNotEmpty() }
        assertEquals("Bir sorum var", sent.single().body)
        awaitText("Bir sorum var")
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithContentDescription(AppText.messagesGonderildi()).fetchSemanticsNodes().size == 1 }
    }
}
