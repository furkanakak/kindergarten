package app.kres.app.uitest

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.lessonplan.LessonPlanScreen
import app.kres.app.ui.lessonplan.lessonPlanTodayItem
import app.kres.app.ui.lessonplan.rememberLessonPlanToday
import app.kres.shared.i18n.AppText
import app.kres.shared.i18n.LessonPlanText
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.LessonArea
import app.kres.shared.model.LessonEntryDto
import app.kres.shared.model.LessonPlanRules
import app.kres.shared.model.LessonPlanStatus
import app.kres.shared.model.LessonPlanWeekDto
import app.kres.shared.model.LessonWeekRequest
import app.kres.shared.model.Permission
import app.kres.shared.model.Role
import app.kres.shared.model.SaveLessonEntryRequest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Ders programı ekranı, sahte sunucuya (MockEngine) karşı: personel boş haftayı önceki haftadan kopyalar, yayınlar,
 * ders ekler ve düzeltir; veli yalnız yayındaki haftayı görür ve ana sayfada bugünün programını görür.
 */
@OptIn(ExperimentalTestApi::class)
class LessonPlanUiTest {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private val today = Clock.System.todayIn(TimeZone.of("Europe/Istanbul"))
    private val thisWeek = LessonPlanRules.weekStart(today)

    /** Sahte sunucunun haftaları (sınıf g1). */
    private val weeks = ConcurrentHashMap<LocalDate, LessonPlanWeekDto>()
    private val requests = java.util.Collections.synchronizedList(mutableListOf<String>())
    private var nextId = 1

    private fun rows(weekStart: LocalDate, title: String) = LessonPlanRules.days(weekStart).map { d ->
        LessonEntryDto("e${nextId++}", d, "09:30", "10:00", LessonArea.SCIENCE, "$title ${d.dayOfWeek.isoDayNumber}", "Açıklama")
    }

    private fun week(weekStart: LocalDate) = weeks[weekStart] ?: LessonPlanWeekDto("g1", weekStart, canEdit = true)

    private fun container(guardian: Boolean = false): AppContainer {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            requests += "${request.method.value} $path"
            suspend fun body() = request.body.toByteArray().decodeToString()
            val result: LessonPlanWeekDto? = when {
                path == "/api/groups/g1/lesson-plan" && request.method == HttpMethod.Get -> {
                    val start = LessonPlanRules.weekStart(request.url.parameters["week"]?.let(LocalDate::parse) ?: today)
                    val w = week(start)
                    if (guardian) {
                        if (w.status == LessonPlanStatus.PUBLISHED) w.copy(canEdit = false, hasUnpublishedChanges = false)
                        else LessonPlanWeekDto("g1", start)
                    } else {
                        w
                    }
                }
                path == "/api/groups/g1/lesson-plan/copy-previous" -> {
                    val start = LessonPlanRules.weekStart(json.decodeFromString(LessonWeekRequest.serializer(), body()).weekStart)
                    val previous = weeks[start.minus(DatePeriod(days = 7))]!!
                    week(start).copy(
                        status = LessonPlanStatus.DRAFT,
                        entries = previous.entries.map { it.copy(id = "e${nextId++}", day = it.day.plus7()) },
                    ).also { weeks[start] = it }
                }
                path == "/api/groups/g1/lesson-plan/publish" -> {
                    val start = LessonPlanRules.weekStart(json.decodeFromString(LessonWeekRequest.serializer(), body()).weekStart)
                    week(start).copy(status = LessonPlanStatus.PUBLISHED, hasUnpublishedChanges = false).also { weeks[start] = it }
                }
                path == "/api/groups/g1/lesson-plan/entries" -> {
                    val r = json.decodeFromString(SaveLessonEntryRequest.serializer(), body())
                    val start = LessonPlanRules.weekStart(r.day)
                    val w = week(start)
                    val entry = LessonEntryDto("e${nextId++}", r.day, r.startTime, r.endTime, r.area, r.title, r.description)
                    w.copy(
                        status = w.status ?: LessonPlanStatus.DRAFT,
                        hasUnpublishedChanges = w.status == LessonPlanStatus.PUBLISHED,
                        entries = LessonPlanRules.sorted(w.entries + entry),
                    ).also { weeks[start] = it }
                }
                path.startsWith("/api/lesson-plan-entries/") && request.method == HttpMethod.Put -> {
                    val id = path.substringAfterLast('/')
                    val r = json.decodeFromString(SaveLessonEntryRequest.serializer(), body())
                    val start = LessonPlanRules.weekStart(r.day)
                    val w = week(start)
                    w.copy(
                        hasUnpublishedChanges = w.status == LessonPlanStatus.PUBLISHED,
                        entries = LessonPlanRules.sorted(
                            w.entries.map { if (it.id == id) it.copy(day = r.day, startTime = r.startTime, endTime = r.endTime, area = r.area, title = r.title, description = r.description) else it },
                        ),
                    ).also { weeks[start] = it }
                }
                else -> null
            }
            if (result != null) {
                respond(json.encodeToString(LessonPlanWeekDto.serializer(), result), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            } else {
                respond(
                    json.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı")),
                    HttpStatusCode.NotFound,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
    }

    private fun LocalDate.plus7() = LocalDate.fromEpochDays(toEpochDays() + 7)

    private val teacher = Access(Fixtures.me(Role.TEACHER, permissions = listOf(Permission.LESSON_PLAN)))
    private val guardian = Access(Fixtures.me(Role.GUARDIAN))

    /** Seçili gün: bugün hafta içiyse bugün, değilse pazartesi (ekranın varsayılanı). */
    private val shownDay = if (LessonPlanRules.isSchoolDay(today)) today else thisWeek

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.waitForGone(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isEmpty() }

    @Test
    fun staffCopiesPublishesAddsAndEdits() = runDesktopComposeUiTest(420, 900) {
        weeks[thisWeek.minus(DatePeriod(days = 7))] = LessonPlanWeekDto(
            "g1", thisWeek.minus(DatePeriod(days = 7)), LessonPlanStatus.PUBLISHED, entries = rows(thisWeek.minus(DatePeriod(days = 7)), "Mıknatıs"),
        )
        val c = container()
        setContent { TestHost { LessonPlanScreen(c, teacher, week = null, onBack = {}) } }

        // Boş hafta: önceki haftayı kopyala.
        waitForText(LessonPlanText.oncekiHaftayiKopyala())
        onNodeWithText(LessonPlanText.oncekiHaftayiKopyala()).performClick()
        waitForText("Mıknatıs ${shownDay.dayOfWeek.isoDayNumber}")
        assertEquals(LessonPlanStatus.DRAFT, weeks[thisWeek]?.status)
        onNodeWithText(LessonPlanText.taslak()).assertExists()

        // Yayınla.
        onNodeWithText(LessonPlanText.yayinla()).performClick()
        waitForText(LessonPlanText.yayinda())
        assertEquals(LessonPlanStatus.PUBLISHED, weeks[thisWeek]?.status)

        // Ders ekle: günün altındaki düğmeyle form açılır, başlık yazılıp kaydedilir.
        onAllNodes(hasText(LessonPlanText.dersEkle())).onFirst().performClick()
        waitForText(LessonPlanText.dersBasligi())
        onNodeWithText(LessonPlanText.dersBasligi()).performTextInput("Kukla tiyatrosu")
        onNodeWithText(AppText.commonKaydet()).performClick()
        waitUntil(timeoutMillis = 5_000) { weeks[thisWeek]!!.entries.any { it.title == "Kukla tiyatrosu" && it.day == shownDay } }
        // Yayındaki haftada değişiklik: "Değişiklikleri bildir" çıkar.
        waitForText(LessonPlanText.degisiklikleriBildir())

        // Düzelt: satıra dokunup başlığı değiştir.
        waitForGone(LessonPlanText.dersBasligi())
        onNodeWithText("Mıknatıs ${shownDay.dayOfWeek.isoDayNumber}", substring = true).performClick()
        waitForText(LessonPlanText.dersiDuzenle())
        onNodeWithText(LessonPlanText.dersBasligi()).performTextClearance()
        onNodeWithText(LessonPlanText.dersBasligi()).performTextInput("Mıknatıslar ve metaller")
        onNodeWithText(AppText.commonKaydet()).performClick()
        waitUntil(timeoutMillis = 5_000) { weeks[thisWeek]!!.entries.any { it.title == "Mıknatıslar ve metaller" } }
        waitForText("Mıknatıslar ve metaller")
        assertTrue(requests.any { it.startsWith("PUT /api/lesson-plan-entries/") })
    }

    @Test
    fun guardianSeesOnlyThePublishedWeek() = runDesktopComposeUiTest(420, 900) {
        weeks[thisWeek] = LessonPlanWeekDto("g1", thisWeek, LessonPlanStatus.DRAFT, canEdit = true, entries = rows(thisWeek, "Taslak ders"))
        val c = container(guardian = true)
        setContent { TestHost { LessonPlanScreen(c, guardian, week = null, onBack = {}) } }
        waitForText(LessonPlanText.haftaBos())
        assertTrue(onAllNodes(hasText("Taslak ders", substring = true)).fetchSemanticsNodes().isEmpty())
        // Velide düzenleme yok.
        assertTrue(onAllNodes(hasText(LessonPlanText.oncekiHaftayiKopyala())).fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodes(hasText(LessonPlanText.yayinla())).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun guardianReadsPublishedWeek() = runDesktopComposeUiTest(420, 900) {
        weeks[thisWeek] = LessonPlanWeekDto("g1", thisWeek, LessonPlanStatus.PUBLISHED, canEdit = true, entries = rows(thisWeek, "Ritim"))
        val c = container(guardian = true)
        setContent { TestHost { LessonPlanScreen(c, guardian, week = null, onBack = {}) } }
        waitForText("Ritim ${shownDay.dayOfWeek.isoDayNumber}")
        assertTrue(onAllNodes(hasText(LessonPlanText.dersEkle())).fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodes(hasText(LessonPlanText.yayinda())).fetchSemanticsNodes().isEmpty(), "Durum rozeti personel içindir")
    }

    @Test
    fun guardianHomeCardShowsTodayOnlyWhenPublished() = runDesktopComposeUiTest(420, 700) {
        val entries = listOf(
            LessonEntryDto("t1", today, "09:30", "10:00", LessonArea.MUSIC, "Şarkı saati"),
            LessonEntryDto("t2", today, "10:15", null, LessonArea.ART, "Kâğıttan kuş"),
        )
        weeks[thisWeek] = LessonPlanWeekDto("g1", thisWeek, LessonPlanStatus.PUBLISHED, entries = entries)
        val c = container(guardian = true)
        var opened: Any? = null
        setContent {
            TestHost {
                val lessons = rememberLessonPlanToday(c, guardian, "g1")
                LazyColumn { lessonPlanTodayItem(lessons) { opened = it } }
            }
        }
        waitForText(LessonPlanText.bugununProgrami())
        onNodeWithText("Şarkı saati").assertExists()
        onNodeWithText("Kâğıttan kuş").performClick()
        waitForIdle()
        assertTrue(opened is app.kres.app.ui.lessonplan.LessonPlanRoute)
    }

    @Test
    fun guardianHomeCardHiddenForDraftWeek() = runDesktopComposeUiTest(420, 700) {
        weeks[thisWeek] = LessonPlanWeekDto("g1", thisWeek, LessonPlanStatus.DRAFT, entries = listOf(LessonEntryDto("t1", today, "09:30", null, LessonArea.MUSIC, "Gizli taslak")))
        val c = container(guardian = true)
        setContent {
            TestHost {
                val lessons = rememberLessonPlanToday(c, guardian, "g1")
                LazyColumn { lessonPlanTodayItem(lessons) {} }
            }
        }
        waitUntil(timeoutMillis = 5_000) { requests.any { it == "GET /api/groups/g1/lesson-plan" } }
        waitForIdle()
        assertTrue(onAllNodes(hasText(LessonPlanText.bugununProgrami())).fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodes(hasText("Gizli taslak")).fetchSemanticsNodes().isEmpty())
    }
}
