package app.kres.app.uitest

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.session.ClassroomSection
import app.kres.app.ui.classroom.ClassTopicScreen
import app.kres.shared.i18n.AppText
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.AttendanceStatus
import app.kres.shared.model.BulkAttendanceRequest
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.GroupDto
import app.kres.shared.model.Role
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * "Tüm öğrenciler": sınıf seçicide yoklama için tüm (yetkili olunan) sınıfların çocukları tek listede, sınıf
 * başlıklarıyla. Arama bütün listede çalışır, toplu "Kalanlar geldi" görünen listeye uygulanır; anında kayıt ve
 * geçmiş gün kilidi burada da geçerlidir. Sunucu yerine sahte HTTP motoru; yetki süzmesini sunucu yapar.
 */
@OptIn(ExperimentalTestApi::class)
class AllChildrenAttendanceUiTest {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private val today = Clock.System.now().toLocalDateTime(TimeZone.of("Europe/Istanbul")).date
    private val papatya = GroupDto(id = "g1", name = "Papatyalar", participantCount = 2)
    private val lale = GroupDto(id = "g2", name = "Laleler", participantCount = 2)
    private val kids = listOf(
        Triple("p1", "Defne Çelik", "g1"), Triple("p2", "Can Yıldız", "g1"),
        Triple("p3", "Ece Demir", "g2"), Triple("p4", "Mert Kaya", "g2"),
    )
    private val status = mutableMapOf<String, AttendanceStatus>()

    /** "g2:p3=PRESENT" biçiminde, gelen yazımlar. */
    private val writes = CopyOnWriteArrayList<String>()

    private fun entries(day: LocalDate, groups: Set<String>) = kids.filter { it.third in groups }.sortedBy { if (it.third == "g2") 0 else 1 }
        .map { (id, name, g) -> AttendanceEntryDto(id, name, day, status[id] ?: AttendanceStatus.UNKNOWN, groupId = g) }

    /** [allowed]: sunucunun "tüm öğrenciler" isteğinde döndürdüğü (yetkili) sınıflar. */
    private fun container(allowed: Set<String>): AppContainer {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val day = request.url.parameters["date"]?.let(LocalDate::parse) ?: today
            val list = ListSerializer(AttendanceEntryDto.serializer())
            val body: String? = when {
                path == "/api/attendance" -> json.encodeToString(list, entries(day, allowed))
                path.matches(Regex("/api/groups/g[12]/attendance")) && request.method == HttpMethod.Put -> {
                    val g = path.split('/')[3]
                    val req = json.decodeFromString(BulkAttendanceRequest.serializer(), (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString())
                    req.marks.forEach { writes += "$g:${it.participantId}=${it.status}"; status[it.participantId] = it.status }
                    json.encodeToString(list, entries(req.date, setOf(g)))
                }
                path.matches(Regex("/api/groups/g[12]/attendance")) -> json.encodeToString(list, entries(day, setOf(path.split('/')[3])))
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

    private val admin = Access(Fixtures.me(Role.ADMIN).copy(groups = listOf(lale, papatya)))
    private val teacher = Access(Fixtures.me(Role.TEACHER).copy(groups = listOf(lale, papatya), assignedGroupIds = listOf("g1")))

    private fun ComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.count(text: String) = onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().size

    private fun ComposeUiTest.openAllChildren(access: Access, c: AppContainer) {
        setContent { TestHost { ClassTopicScreen(c, access, ClassroomSection.ATTENDANCE, onBack = null) } }
        waitForText(AppText.classroomKalanlarGeldi()) // ilk sınıf yüklendi
        onNode(hasText(AppText.akisDegistir())).performClick()
        waitForText(AppText.classroomTumOgrenciler())
        onNode(hasText(AppText.classroomTumOgrenciler()) and hasClickAction()).performClick()
        waitForText(AppText.classroomTumOgrenciler())
        waitForText("Defne Çelik")
    }

    private fun ComposeUiTest.segment(child: String, label: String) =
        onNode(hasText(label) and isSelectable() and hasAnyAncestor(hasTestTag("attendance-row-$child")))

    @Test
    fun adminSeesEveryClassGroupedUnderHeaders() = runComposeUiTest {
        val c = container(setOf("g1", "g2"))
        openAllChildren(admin, c)
        waitForText("Ece Demir")
        assertEquals(1, onAllNodes(isHeading() and hasText("Laleler", substring = true)).fetchSemanticsNodes().size)
        assertEquals(1, onAllNodes(isHeading() and hasText("Papatyalar", substring = true)).fetchSemanticsNodes().size)
        kids.forEach { assertTrue(count(it.second) > 0, it.second) }
    }

    @Test
    fun teacherSeesOnlyOwnClass() = runComposeUiTest {
        val c = container(setOf("g1"))
        openAllChildren(teacher, c)
        waitUntil(timeoutMillis = 5_000) { onAllNodes(isHeading() and hasText("Papatyalar", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, count("Ece Demir"))
        assertEquals(0, onAllNodes(isHeading() and hasText("Laleler", substring = true)).fetchSemanticsNodes().size)
    }

    @Test
    fun searchSpansClassesAndBulkAppliesToFilteredList() = runComposeUiTest {
        val c = container(setOf("g1", "g2"))
        openAllChildren(admin, c)
        waitForText("Mert Kaya")
        onNode(hasSetTextAction()).performTextInput("e")
        // "e" ile: Defne, Ece, Mert (Can elenir) — iki sınıftan.
        waitUntil(timeoutMillis = 5_000) { count("Can Yıldız") == 0 }
        assertTrue(count("Ece Demir") > 0 && count("Defne Çelik") > 0)

        onNode(hasText(AppText.classroomKalanlarGeldi()) and hasClickAction()).performClick()
        waitUntil(timeoutMillis = 5_000) { writes.size == 3 }
        assertEquals(setOf("g1:p1=PRESENT", "g2:p3=PRESENT", "g2:p4=PRESENT"), writes.toSet(), "Görünmeyen Can'a dokunulmaz")
    }

    @Test
    fun tapSavesInstantlyToTheChildsOwnClass() = runComposeUiTest {
        val c = container(setOf("g1", "g2"))
        openAllChildren(admin, c)
        waitForText("Ece Demir")
        segment("p3", AppText.classroomGelmedi()).performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodes(hasText(AppText.classroomKaydedildi()) and hasAnyAncestor(hasTestTag("attendance-row-p3"))).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(listOf("g2:p3=ABSENT"), writes)
    }

    @Test
    fun pastDayLockAppliesInAllChildrenView() = runComposeUiTest {
        val c = container(setOf("g1", "g2"))
        openAllChildren(admin, c)
        onNode(hasContentDescription(AppText.commonOncekiGun()) and hasClickAction()).performClick()
        waitForText(AppText.classroomGecmisGunlerDegistirilemez())
        waitForText("Ece Demir")
        segment("p3", AppText.classroomGeldi2()).assertIsNotEnabled()
        onNode(hasText(AppText.classroomKalanlarGeldi()) and hasClickAction()).assertIsNotEnabled()
    }
}
