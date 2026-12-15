package app.kres.app.uitest

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.runDesktopComposeUiTest
import app.kres.app.ui.main.ChildDetailRoute
import app.kres.app.ui.main.MainShell
import app.kres.shared.model.MessageDto
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.common.LocalPhoneDialer
import app.kres.app.ui.common.PhoneDialer
import app.kres.app.ui.people.ChildDetailScreen
import app.kres.app.ui.people.ParentDetailScreen
import app.kres.app.ui.people.ParentsScreen
import app.kres.app.ui.staff.StaffDetailScreen
import app.kres.app.ui.staff.StaffScreen
import app.kres.shared.i18n.AppText
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.GuardianChildDto
import app.kres.shared.model.GuardianLinkDto
import app.kres.shared.model.GuardianSummaryDto
import app.kres.shared.model.OpenDirectThreadRequest
import app.kres.shared.model.OpenThreadRequest
import app.kres.shared.model.ParticipantDetailDto
import app.kres.shared.model.Role
import app.kres.shared.model.StaffAccessEventDto
import app.kres.shared.model.StaffMemberDto
import app.kres.shared.model.StaffModule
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
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Personelin kişi ekranlarında "Ara" ve "Mesaj gönder", sahte HTTP motoru ve sahte arama açıcıyla: numarası olan kişide
 * "Ara" doğru numarayı açar, numarası olmayanda görünmez; "Mesaj gönder" veliyle çocuğun konuşmasını (birden çok
 * çocukta önce seçimle), personelle birebir konuşmayı açar; kişinin kendi satırında ikisi de yoktur.
 */
@OptIn(ExperimentalTestApi::class)
class ContactActionsUiTest {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private val access = Access(Fixtures.me(Role.ADMIN))

    /** Sunucuya giden konuşma açma istekleri. */
    private val opens = CopyOnWriteArrayList<OpenThreadRequest>()
    private val directOpens = CopyOnWriteArrayList<OpenDirectThreadRequest>()

    /** Sahte arama açıcıya gelen numaralar. */
    private val dialed = CopyOnWriteArrayList<String>()
    private var dialWorks = true
    private val dialer = PhoneDialer { number, onCopied ->
        dialed += number
        if (!dialWorks) onCopied()
    }

    private val opened = CopyOnWriteArrayList<ThreadDto>()
    private var shellLists = false

    private val ayse = GuardianLinkDto(userId = "gA", displayName = "Ayşe Çelik", relation = "Anne", phone = "0532 111 22 33")
    private val mehmet = GuardianLinkDto(userId = "gM", displayName = "Mehmet Çelik", relation = "Baba", phone = null)
    private val kapali = GuardianLinkDto(userId = "gK", displayName = "Kapalı Veli", relation = "Teyze", phone = "0533 000 00 00", active = false)
    private val childDetail = ParticipantDetailDto(Fixtures.child, groupName = "Papatyalar", guardians = listOf(ayse, mehmet, kapali))

    private fun guardianChild(id: String, first: String) = GuardianChildDto(id, first, "Çelik", "Papatyalar", "Anne")
    private val guardians = listOf(
        GuardianSummaryDto("gA", "Ayşe Çelik", phone = "+90 532 111 22 33", children = listOf(guardianChild("p1", "Defne"), guardianChild("p2", "Can"))),
        GuardianSummaryDto("gL", "Ali Kaya", phone = null, children = listOf(guardianChild("p3", "Ece"))),
    )

    private val staff = listOf(
        member("u1", "Test Kullanıcı", Role.ADMIN, "0532 999 99 99"),
        member("s2", "Zeynep Öğretmen", Role.TEACHER, "0532 222 33 44"),
        member("s3", "Burak Öğretmen", Role.TEACHER, "0532 555 66 77", active = false),
        member("s4", "Servis Ahmet", Role.DRIVER, null, modules = emptyList()),
    )

    private fun member(id: String, name: String, role: Role, phone: String?, active: Boolean = true, modules: List<StaffModule> = listOf(StaffModule.MESSAGES)) =
        StaffMemberDto(id = id, displayName = name, role = role, phone = phone, grantedPermissions = emptyList(), groupIds = emptyList(), active = active, passwordSet = true, modules = modules)

    private fun thread(id: String, direct: Boolean = false) = ThreadDto(
        id = id, participantId = if (direct) "" else "p1", participantName = if (direct) "" else "Defne Çelik",
        guardianId = if (direct) "" else "gA", guardianName = if (direct) "" else "Ayşe Çelik", unreadCount = 0,
        direct = direct, peerId = if (direct) "s2" else null, peerName = if (direct) "Zeynep Öğretmen" else null,
    )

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
            request.method == HttpMethod.Post && path == "/api/threads/direct" -> {
                directOpens += json.decodeFromString(OpenDirectThreadRequest.serializer(), (request.body as TextContent).text)
                ok to json.encodeToString(ThreadDto.serializer(), thread("t-direct", direct = true))
            }
            request.method == HttpMethod.Post && path == "/api/threads" -> {
                val body = json.decodeFromString(OpenThreadRequest.serializer(), (request.body as TextContent).text)
                opens += body
                ok to json.encodeToString(ThreadDto.serializer(), thread("t-${body.participantId}-${body.guardianId}"))
            }
            path.startsWith("/api/threads/") && path.endsWith("/messages") -> ok to json.encodeToString(ListSerializer(MessageDto.serializer()), emptyList())
            path == "/api/participants/p1" -> ok to json.encodeToString(ParticipantDetailDto.serializer(), childDetail)
            path == "/api/guardians" -> ok to json.encodeToString(ListSerializer(GuardianSummaryDto.serializer()), guardians)
            path.startsWith("/api/guardians/") -> ok to json.encodeToString(GuardianSummaryDto.serializer(), guardians.first { it.userId == path.substringAfterLast('/') })
            path == "/api/staff" -> ok to json.encodeToString(ListSerializer(StaffMemberDto.serializer()), staff)
            path == "/api/staff/access-log" -> ok to json.encodeToString(ListSerializer(StaffAccessEventDto.serializer()), emptyList())
            // Kabuğun başka ekranları (Bugün vb.) boş liste alır.
            shellLists && path.startsWith("/api/") -> ok to (if (path == "/api/media" || path == "/api/posts") """{"items":[]}""" else "[]")
            else -> HttpStatusCode.NotFound to json.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı"))
        }
    }

    private fun ComposeUiTest.show(content: @Composable () -> Unit) =
        setContent { TestHost { CompositionLocalProvider(LocalPhoneDialer provides dialer) { content() } } }

    private fun ComposeUiTest.awaitDescription(label: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.assertNoDescription(label: String) =
        assertTrue(onAllNodesWithContentDescription(label).fetchSemanticsNodes().isEmpty(), "$label görünmemeli")

    private fun call(name: String) = AppText.v2peopleAraKisi(name)
    private fun message(name: String) = AppText.v2peopleMesajGonderKisi(name)

    @Test
    fun childDetailGuardianRowsCallAndMessage() = runComposeUiTest {
        val c = container()
        val parents = CopyOnWriteArrayList<String>()
        show { ChildDetailScreen(c, access, "p1", "Defne Çelik", onBack = {}, onOpenParent = { id, _ -> parents += id }, onOpenThread = { opened += it }) }

        awaitDescription(call("Ayşe Çelik"))
        onNodeWithContentDescription(message("Ayşe Çelik")).assertExists()
        // Numarası olmayan velide "Ara" yok, mesaj var; hesabı kapalı veliye mesaj yok, arama var.
        assertNoDescription(call("Mehmet Çelik"))
        onNodeWithContentDescription(message("Mehmet Çelik")).assertExists()
        onNodeWithContentDescription(call("Kapalı Veli")).assertExists()
        assertNoDescription(message("Kapalı Veli"))

        onNodeWithContentDescription(call("Ayşe Çelik")).performClick()
        assertEquals(listOf("05321112233"), dialed.toList())

        onNodeWithContentDescription(message("Ayşe Çelik")).performClick()
        waitUntil(timeoutMillis = 5_000) { opened.isNotEmpty() }
        assertEquals(OpenThreadRequest("p1", "gA"), opens.single())
        assertEquals("t-p1-gA", opened.single().id)
        assertTrue(parents.isEmpty(), "Düğmeye basmak veli ayrıntısını açmamalı")

        // Satırın kendisi hâlâ veli ayrıntısına gider.
        onNodeWithText("Ayşe Çelik").performClick()
        assertEquals(listOf("gA"), parents.toList())
    }

    @Test
    fun parentsListAsksWhichChildWhenSeveral() = runComposeUiTest {
        val c = container()
        show { ParentsScreen(c, access, onBack = {}, onOpen = {}, onOpenThread = { opened += it }) }

        awaitDescription(message("Ali Kaya"))
        assertNoDescription(call("Ali Kaya"))
        onNodeWithContentDescription(call("Ayşe Çelik")).performClick()
        assertEquals(listOf("+905321112233"), dialed.toList())

        // Tek çocuk: doğrudan o çocuğun konuşması.
        onNodeWithContentDescription(message("Ali Kaya")).performClick()
        waitUntil(timeoutMillis = 5_000) { opened.size == 1 }
        assertEquals(OpenThreadRequest("p3", "gL"), opens.last())

        // İki çocuk: önce hangi çocuk için yazıldığı sorulur.
        onNodeWithContentDescription(message("Ayşe Çelik")).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(AppText.v2peopleHangiCocukIcin()).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, opens.size, "Seçim yapılmadan konuşma açılmamalı")
        onNode(hasText("Can Çelik")).performClick()
        waitUntil(timeoutMillis = 5_000) { opened.size == 2 }
        assertEquals(OpenThreadRequest("p2", "gA"), opens.last())
    }

    @Test
    fun parentDetailShowsLabeledButtons() = runComposeUiTest {
        val c = container()
        show { ParentDetailScreen(c, access, "gL", "Ali Kaya", onBack = {}, onOpenChild = {}, onOpenThread = { opened += it }) }

        awaitDescription(message("Ali Kaya"))
        onNodeWithText(AppText.v2peopleMesajGonder()).assertExists()
        assertNoDescription(call("Ali Kaya"))
        onNodeWithContentDescription(message("Ali Kaya")).performClick()
        waitUntil(timeoutMillis = 5_000) { opened.isNotEmpty() }
        assertEquals(OpenThreadRequest("p3", "gL"), opens.single())
    }

    @Test
    fun staffListMessagesColleagueButNotSelf() = runComposeUiTest {
        val c = container()
        show { StaffScreen(c, access, onBack = {}, onOpen = {}, onOpenThread = { opened += it }) }

        awaitDescription(message("Zeynep Öğretmen"))
        // Kendi satırında ne arama ne mesaj.
        assertNoDescription(call("Test Kullanıcı"))
        assertNoDescription(message("Test Kullanıcı"))
        // Sistemden çıkarılmış personel aranabilir, yazılamaz; mesaj modülü kapalı olana da yazılamaz.
        onNodeWithContentDescription(call("Burak Öğretmen")).assertExists()
        assertNoDescription(message("Burak Öğretmen"))
        assertNoDescription(message("Servis Ahmet"))
        assertNoDescription(call("Servis Ahmet"))

        onNodeWithContentDescription(call("Zeynep Öğretmen")).performClick()
        assertEquals(listOf("05322223344"), dialed.toList())
        onNodeWithContentDescription(message("Zeynep Öğretmen")).performClick()
        waitUntil(timeoutMillis = 5_000) { opened.isNotEmpty() }
        assertEquals(listOf(OpenDirectThreadRequest("s2")), directOpens.toList())
        assertTrue(opened.single().direct)
        assertTrue(opens.isEmpty())
    }

    @Test
    fun staffDetailButtonsHiddenOnOwnAccount() = runComposeUiTest {
        val c = container()
        show { StaffDetailScreen(c, access, "u1", "Test Kullanıcı", onBack = {}, onOpenThread = { opened += it }) }

        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("0532 999 99 99").fetchSemanticsNodes().isNotEmpty() }
        assertNoDescription(call("Test Kullanıcı"))
        assertNoDescription(message("Test Kullanıcı"))
    }

    @Test
    fun staffDetailCallsAndMessagesColleague() = runComposeUiTest {
        val c = container()
        show { StaffDetailScreen(c, access, "s2", "Zeynep Öğretmen", onBack = {}, onOpenThread = { opened += it }) }

        awaitDescription(message("Zeynep Öğretmen"))
        onNodeWithText(AppText.v2peopleAra()).assertExists()
        onNodeWithContentDescription(call("Zeynep Öğretmen")).performClick()
        assertEquals(listOf("05322223344"), dialed.toList())
        onNodeWithContentDescription(message("Zeynep Öğretmen")).performClick()
        waitUntil(timeoutMillis = 5_000) { opened.isNotEmpty() }
        assertEquals(listOf(OpenDirectThreadRequest("s2")), directOpens.toList())
    }

    @Test
    fun numberIsCopiedWhenDeviceCannotCall() = runComposeUiTest {
        dialWorks = false
        val c = container()
        show { ChildDetailScreen(c, access, "p1", "Defne Çelik", onBack = {}, onOpenParent = { _, _ -> }) }

        awaitDescription(call("Ayşe Çelik"))
        onNodeWithContentDescription(call("Ayşe Çelik")).performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText(AppText.v2peopleNumaraKopyalandi("0532 111 22 33")).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(listOf("05321112233"), dialed.toList())
    }

    /**
     * Çocuk → veli → mesaj akışı uygulama kabuğunda: çocuk ayrıntısında veliye dokununca veli ayrıntısı, orada
     * "Mesaj gönder" ve çocuk seçimiyle konuşma açılır; geri tuşu sırayla veli ve çocuk ayrıntısına döner.
     */
    @Test
    fun childToGuardianToConversationAndBack() {
        var failure: Throwable? = null
        javax.swing.SwingUtilities.invokeAndWait {
            failure = runCatching { runDesktopComposeUiTest(420, 900) { childFlow() } }.exceptionOrNull()
        }
        failure?.let { throw it }
    }

    /**
     * Ana iş parçacığında beklerken sunucu yanıtları da ana iş parçacığında işlenir (ViewModel'ler oraya döner):
     * bekleme süresince Swing olay kuyruğu ikincil bir döngüyle boşaltılır.
     */
    private fun DesktopComposeUiTest.pumpUntil(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        waitForIdle()
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Beklenen olmadı: $what" }
            val loop = java.awt.Toolkit.getDefaultToolkit().systemEventQueue.createSecondaryLoop()
            javax.swing.Timer(20) { loop.exit() }.apply { isRepeats = false; start() }
            loop.enter()
            waitForIdle()
        }
    }

    private fun DesktopComposeUiTest.hasDescription(label: String) = onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()
    private fun DesktopComposeUiTest.hasTextNode(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun DesktopComposeUiTest.childFlow() {
        shellLists = true
        val c = container()
        setContent { TestHost { CompositionLocalProvider(LocalPhoneDialer provides dialer) { MainShell(c, access) } } }
        waitForIdle()
        c.navigator.open(ChildDetailRoute("p1", "Defne Çelik"))
        pumpUntil("çocuk ayrıntısı") { hasDescription(message("Mehmet Çelik")) }

        // Çocuk ayrıntısından veliye.
        onNodeWithText("Ayşe Çelik").performClick()
        pumpUntil("veli ayrıntısı") { hasTextNode(AppText.v2peopleMesajGonder()) }
        onNodeWithContentDescription(call("Ayşe Çelik")).performClick()
        assertEquals("+905321112233", dialed.last())

        // Velinin iki çocuğu var: çocuk seçilir, konuşma açılır.
        onNodeWithContentDescription(message("Ayşe Çelik")).performClick()
        pumpUntil("çocuk seçimi") { hasTextNode(AppText.v2peopleHangiCocukIcin()) }
        // Sayfadaki "Çocukları" listesinde de aynı ad var; alt sayfadaki satır en sonda çizilir.
        onAllNodes(hasText("Defne Çelik") and hasClickAction()).onLast().performClick()
        pumpUntil("konuşma") { hasTextNode("Ayşe Çelik · Defne Çelik") }
        assertEquals(OpenThreadRequest("p1", "gA"), opens.single())

        // Geri: önce veli ayrıntısı, sonra çocuk ayrıntısı.
        onNodeWithContentDescription(AppText.commonGeri()).performClick()
        pumpUntil("veli ayrıntısına dönüş") { hasTextNode(AppText.v2peopleMesajGonder()) && !hasTextNode("Ayşe Çelik · Defne Çelik") }
        onNodeWithContentDescription(AppText.commonGeri()).performClick()
        pumpUntil("çocuk ayrıntısına dönüş") { hasDescription(message("Mehmet Çelik")) && !hasTextNode(AppText.v2peopleMesajGonder()) }
    }
}
