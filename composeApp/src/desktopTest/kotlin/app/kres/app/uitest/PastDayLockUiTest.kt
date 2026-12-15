package app.kres.app.uitest

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.session.ClassroomSection
import app.kres.app.ui.classroom.ClassTopicScreen
import app.kres.app.ui.classroom.TODAY_TICK_MILLIS
import app.kres.app.ui.classroom.rememberOrgToday
import app.kres.shared.i18n.AppText
import app.kres.shared.model.AttendanceEntryDto
import app.kres.shared.model.AttendanceStatus
import app.kres.shared.model.DailyReportDto
import app.kres.shared.model.DailyReportFields
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.MedicationDoseDto
import app.kres.shared.model.MedicationDto
import app.kres.shared.model.ParticipantDto
import app.kres.shared.model.Role
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Geçmiş gün kilidi: yoklama, yemek, ilaç ve teslim sayfalarında bugün düğmeler açıktır; önceki güne geçince
 * düğmeler görünür ama kapalıdır ve "Geçmiş günler değiştirilemez" notu çıkar. Sunucu yerine sahte HTTP motoru.
 */
@OptIn(ExperimentalTestApi::class)
class PastDayLockUiTest {
    private val json = Json { encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private val today = Clock.System.now().toLocalDateTime(TimeZone.of("Europe/Istanbul")).date
    private val kids = listOf(ParticipantDto(id = "p1", groupId = "g1", firstName = "Defne", lastName = "Çelik"))
    private val staff = Access(Fixtures.me(Role.ADMIN))
    private val note = AppText.classroomGecmisGunlerDegistirilemez()

    private fun container(): AppContainer {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val day = request.url.parameters["date"]?.let(LocalDate::parse) ?: today
            val body: String? = when (path) {
                "/api/groups/g1/participants" -> json.encodeToString(ListSerializer(ParticipantDto.serializer()), kids)
                "/api/groups/g1/attendance" -> json.encodeToString(
                    ListSerializer(AttendanceEntryDto.serializer()),
                    listOf(AttendanceEntryDto("p1", "Defne Çelik", day, AttendanceStatus.UNKNOWN)),
                )
                "/api/groups/g1/daily-reports" -> json.encodeToString(
                    ListSerializer(DailyReportDto.serializer()),
                    listOf(DailyReportDto("p1", "Defne Çelik", day, DailyReportFields())),
                )
                "/api/groups/g1/medication-doses" -> json.encodeToString(
                    ListSerializer(MedicationDoseDto.serializer()),
                    listOf(
                        MedicationDoseDto(
                            MedicationDto("m1", "p1", "Defne Çelik", "Şurup", "5 ml", timeOfDay = "12:00", startDate = day, endDate = day, createdByName = "Veli"),
                            day,
                        ),
                    ),
                )
                else -> if (path.startsWith("/api/groups/g1/")) "[]" else null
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

    private fun ComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.goToPreviousDay(waitFor: String) {
        onNode(hasContentDescription(AppText.commonOncekiGun()) and hasClickAction()).performClick()
        waitForText(note)
        waitForText(waitFor)
    }

    private fun SemanticsNodeInteractionCollection.assertAll(enabled: Boolean) {
        val count = fetchSemanticsNodes().size
        assertTrue(count > 0, "Düğme bulunamadı")
        repeat(count) { if (enabled) get(it).assertIsEnabled() else get(it).assertIsNotEnabled() }
    }

    @Test
    fun attendanceIsEditableTodayAndLockedOnPastDays() = runComposeUiTest {
        val c = container()
        setContent { TestHost { ClassTopicScreen(c, staff, ClassroomSection.ATTENDANCE, onBack = null) } }
        waitForText("Defne Çelik")
        val segments = { onAllNodes(hasText(AppText.classroomGeldi2()) and isSelectable()) }
        segments().assertAll(enabled = true)
        assertTrue(onAllNodesWithText(note).fetchSemanticsNodes().isEmpty(), "Bugün not görünmez")

        goToPreviousDay("Defne Çelik")
        segments().assertAll(enabled = false)
        onNode(hasText(AppText.classroomKalanlarGeldi()) and hasClickAction()).assertIsNotEnabled()
    }

    @Test
    fun mealChipsLockOnPastDays() = runComposeUiTest {
        val c = container()
        setContent { TestHost { ClassTopicScreen(c, staff, ClassroomSection.MEALS, onBack = null) } }
        waitForText("Defne Çelik")
        val chips = { onAllNodes(hasText(AppText.commonHepsi()) and isSelectable()) }
        chips().assertAll(enabled = true)

        goToPreviousDay("Defne Çelik")
        chips().assertAll(enabled = false)
    }

    @Test
    fun doseButtonLocksOnPastDays() = runComposeUiTest {
        val c = container()
        setContent { TestHost { ClassTopicScreen(c, staff, ClassroomSection.MEDICATION, onBack = null) } }
        waitForText("Şurup")
        onNode(hasText(AppText.classroomVerildi()) and hasClickAction()).assertIsEnabled()

        goToPreviousDay("Şurup")
        onNode(hasText(AppText.classroomVerildi()) and hasClickAction()).assertIsNotEnabled()
    }

    @Test
    fun handoverButtonsLockOnPastDays() = runComposeUiTest {
        val c = container()
        setContent { TestHost { ClassTopicScreen(c, staff, ClassroomSection.HANDOVER, onBack = null) } }
        waitForText("Defne Çelik")
        onNode(hasText(AppText.classroomOkulaUlasti()) and hasClickAction()).assertIsEnabled()

        goToPreviousDay("Defne Çelik")
        onNode(hasText(AppText.classroomOkulaUlasti()) and hasClickAction()).assertIsNotEnabled()
        onNode(hasText(AppText.classroomTeslimEdildi()) and hasClickAction()).assertIsNotEnabled()
    }

    @Test
    fun orgTodayRefreshesAfterMidnightWithoutRestart() = runComposeUiTest {
        var clockDay by mutableStateOf(today.minus(DatePeriod(days = 1)))
        setContent { TestHost { Text("Gün ${rememberOrgToday { clockDay }}") } }
        onNodeWithText("Gün ${today.minus(DatePeriod(days = 1))}").assertExists()

        clockDay = today // gece yarısı geçti
        mainClock.advanceTimeBy(TODAY_TICK_MILLIS + 1_000)
        waitForIdle()
        onNodeWithText("Gün $today").assertExists()
    }
}
