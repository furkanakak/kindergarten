package app.kres.app.uitest

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryCacheStore
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.session.ClassroomSection
import app.kres.app.ui.classroom.ClassTopicScreen
import app.kres.shared.i18n.AppText
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.AttendanceStatus
import app.kres.shared.model.AttendanceSyncRequest
import app.kres.shared.model.AttendanceSyncResultDto
import app.kres.shared.model.BulkAttendanceRequest
import app.kres.shared.model.DayLock
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.Role
import app.kres.shared.model.SyncOpStatus
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Yoklamanın anında kaydı: "Kaydet" düğmesi yok, her dokunuş hemen gider; satırda kaydediliyor / kaydedildi /
 * kuyrukta / hata + "Tekrar dene"; hızlı dokunuşlarda son seçim kazanır; toplu "Kalanlar geldi"; çevrimdışı kuyruk.
 */
@OptIn(ExperimentalTestApi::class)
class InstantAttendanceUiTest {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private val today = Clock.System.now().toLocalDateTime(TimeZone.of("Europe/Istanbul")).date
    private val staff = Access(Fixtures.me(Role.ADMIN))

    /** Sunucudaki yoklama (çocuk → durum). */
    private val server = linkedMapOf("p1" to AttendanceStatus.UNKNOWN, "p2" to AttendanceStatus.UNKNOWN, "p3" to AttendanceStatus.REPORTED_ABSENT)
    private val names = mapOf("p1" to "Defne Çelik", "p2" to "Can Yıldız", "p3" to "Ela Kaya")

    /** Gelen yoklama yazımları sırasıyla: "p1=PRESENT". */
    private val writes = CopyOnWriteArrayList<String>()

    @Volatile private var offline = false
    @Volatile private var failNext: ErrorResponse? = null

    /** Doluysa ilk PUT bu tamamlanana kadar bekletilir (yolda kalan istek). */
    @Volatile private var hold: CompletableDeferred<Unit>? = null

    private fun entries(day: LocalDate) = server.map { (id, s) -> AttendanceEntryDto(id, names.getValue(id), day, s) }

    private suspend fun bodyOf(request: HttpRequestData): String = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()

    private fun container(store: InMemoryCacheStore = InMemoryCacheStore()): AppContainer {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val day = request.url.parameters["date"]?.let(LocalDate::parse) ?: today
            fun json200(body: String) = respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            when {
                path == "/api/groups/g1/attendance" && request.method == HttpMethod.Put -> {
                    if (offline) throw IOException("bağlantı yok")
                    hold?.let { h -> hold = null; h.await() }
                    failNext?.let { e ->
                        failNext = null
                        return@MockEngine respond(json.encodeToString(ErrorResponse.serializer(), e), HttpStatusCode.Conflict, headersOf(HttpHeaders.ContentType, "application/json"))
                    }
                    val req = json.decodeFromString(BulkAttendanceRequest.serializer(), bodyOf(request))
                    req.marks.forEach { writes += "${it.participantId}=${it.status}"; server[it.participantId] = it.status }
                    json200(json.encodeToString(ListSerializer(AttendanceEntryDto.serializer()), entries(req.date)))
                }
                path == "/api/sync/attendance" -> {
                    if (offline) throw IOException("bağlantı yok")
                    val req = json.decodeFromString(AttendanceSyncRequest.serializer(), bodyOf(request))
                    val results = req.ops.map { op ->
                        if (op.date < today) AttendanceSyncResultDto(op.opId, SyncOpStatus.REJECTED, error = "Geçmiş günler değiştirilemez", errorCode = DayLock.PAST_DAY_LOCKED)
                        else {
                            op.marks.forEach { writes += "sync:${it.participantId}=${it.status}"; server[it.participantId] = it.status }
                            AttendanceSyncResultDto(op.opId, SyncOpStatus.APPLIED)
                        }
                    }
                    json200(json.encodeToString(ListSerializer(AttendanceSyncResultDto.serializer()), results))
                }
                path == "/api/groups/g1/attendance" -> json200(json.encodeToString(ListSerializer(AttendanceEntryDto.serializer()), entries(day)))
                else -> respond(
                    json.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı")),
                    HttpStatusCode.NotFound,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), cacheStore = store, deviceLanguage = { "tr" }), scope)
    }

    private fun ComposeUiTest.waitForText(text: String, timeout: Long = 5_000) =
        waitUntil(timeoutMillis = timeout) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    /** [child] satırındaki [label] durum düğmesi. */
    private fun ComposeUiTest.segment(child: String, label: String) =
        onNode(hasText(label) and isSelectable() and hasAnyAncestor(hasTestTag("attendance-row-$child")))

    private fun ComposeUiTest.rowHas(child: String, text: String) =
        onAllNodes(hasText(text, substring = true) and hasAnyAncestor(hasTestTag("attendance-row-$child"))).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.waitRow(child: String, text: String) = waitUntil(timeoutMillis = 5_000) { rowHas(child, text) }

    private fun ComposeUiTest.open(c: AppContainer) {
        setContent { TestHost { ClassTopicScreen(c, staff, ClassroomSection.ATTENDANCE, onBack = null) } }
        waitForText("Defne Çelik")
    }

    @Test
    fun tapSavesImmediatelyWithoutSaveButton() = runComposeUiTest {
        val c = container()
        open(c)
        assertTrue(onAllNodes(hasText(AppText.classroomKaydet(1))).fetchSemanticsNodes().isEmpty())

        segment("p1", AppText.classroomGeldi2()).performClick()
        waitRow("p1", AppText.classroomKaydedildi())
        assertEquals(listOf("p1=PRESENT"), writes)
        assertTrue(onAllNodes(hasText(AppText.classroomKaydet(1), substring = true)).fetchSemanticsNodes().isEmpty(), "Kaydet düğmesi yok")
    }

    @Test
    fun savingIndicatorShowsWhileRequestIsInFlight() = runComposeUiTest {
        val c = container()
        open(c)
        val gate = CompletableDeferred<Unit>()
        hold = gate
        segment("p1", AppText.classroomGelmedi()).performClick()
        waitRow("p1", AppText.classroomKaydediliyor())
        gate.complete(Unit)
        waitRow("p1", AppText.classroomKaydedildi())
    }

    @Test
    fun errorShowsRetryWhichSavesAgain() = runComposeUiTest {
        val c = container()
        open(c)
        failNext = ErrorResponse("conflict", "Sunucu hatası")
        segment("p2", AppText.classroomGeldi2()).performClick()
        waitRow("p2", "Sunucu hatası")
        onNode(hasText(AppText.commonTekrarDene()) and hasClickAction() and hasAnyAncestor(hasTestTag("attendance-row-p2"))).performClick()
        waitRow("p2", AppText.classroomKaydedildi())
        assertEquals(listOf("p2=PRESENT"), writes)
    }

    @Test
    fun rapidTapsGoInOrderAndLastSelectionWins() = runComposeUiTest {
        val c = container()
        open(c)
        val gate = CompletableDeferred<Unit>()
        hold = gate // ilk istek yolda kalır
        segment("p1", AppText.classroomGeldi2()).performClick()
        waitRow("p1", AppText.classroomKaydediliyor())
        segment("p1", AppText.classroomGelmedi()).performClick()
        segment("p1", AppText.classroomGeldi2()).performClick()
        segment("p1", AppText.classroomGelmedi()).performClick()
        waitForIdle()
        assertTrue(writes.isEmpty(), "İlk istek bitmeden ikincisi gönderilmez")
        gate.complete(Unit)
        waitUntil(timeoutMillis = 5_000) { writes.size == 2 && rowHas("p1", AppText.classroomKaydedildi()) }
        // Aradaki seçimler birleşir: önce yoldaki, sonra en son seçim; sunucuda son seçim kalır.
        assertEquals(listOf("p1=PRESENT", "p1=ABSENT"), writes)
        assertEquals(AttendanceStatus.ABSENT, server["p1"])
    }

    @Test
    fun bulkMarkSavesEachWaitingChildImmediately() = runComposeUiTest {
        val c = container()
        open(c)
        onNode(hasText(AppText.classroomKalanlarGeldi()) and hasClickAction()).performClick()
        waitRow("p1", AppText.classroomKaydedildi())
        waitRow("p2", AppText.classroomKaydedildi())
        assertEquals(setOf("p1=PRESENT", "p2=PRESENT"), writes.toSet(), "Veli bildirimi olan çocuğa dokunulmaz")
        assertEquals(AttendanceStatus.REPORTED_ABSENT, server["p3"])
    }

    @Test
    fun offlineTapIsQueuedAndSyncedLater() = runComposeUiTest {
        val store = InMemoryCacheStore()
        val c = container(store)
        open(c)
        offline = true
        segment("p1", AppText.classroomGeldi2()).performClick()
        waitRow("p1", AppText.classroomBaglantiGelinceGonderilecek())
        assertTrue(store.read("attendance.outbox.v1")!!.contains("p1"), "Kuyruk cihazda saklanır")

        offline = false
        c.attendanceSaver.flush()
        waitRow("p1", AppText.classroomKaydedildi())
        assertEquals(listOf("sync:p1=PRESENT"), writes)
        assertEquals(null, store.read("attendance.outbox.v1"))
    }

    @Test
    fun pastDayControlsStayDisabled() = runComposeUiTest {
        val c = container()
        open(c)
        onNode(hasContentDescription(AppText.commonOncekiGun()) and hasClickAction()).performClick()
        waitForText(AppText.classroomGecmisGunlerDegistirilemez())
        waitForText("Defne Çelik")
        segment("p1", AppText.classroomGeldi2()).assertIsNotEnabled()
        onNode(hasText(AppText.classroomKalanlarGeldi()) and hasClickAction()).assertIsNotEnabled()
    }
}
