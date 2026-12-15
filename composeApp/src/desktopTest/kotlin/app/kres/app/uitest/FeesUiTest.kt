package app.kres.app.uitest

import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.fees.FeesAdminScreen
import app.kres.app.ui.fees.FeesAdminViewModel
import app.kres.app.ui.fees.MONTH_TAG
import app.kres.app.ui.main.ChildFeesRoute
import app.kres.app.ui.people.ChildDetailScreen
import app.kres.shared.model.ChildFeeDto
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.FeeChargeDto
import app.kres.shared.model.FeeStatus
import app.kres.shared.model.GuardianLinkDto
import app.kres.shared.model.ParticipantDetailDto
import app.kres.shared.model.RemindUnpaidResponse
import app.kres.shared.model.Role
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.LocalDate
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Aidat ekranları sahte HTTP motoruyla: ay seçici (önceki aya geçince o ayın borçları istenir), gecikme gösterimi,
 * "hepsine hatırlat" sonucu ve çocuk ayrıntısındaki borç özeti ile aidat geçmişi bağlantısı.
 */
@OptIn(ExperimentalTestApi::class)
class FeesUiTest {
    private val json = Json { encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private val today = LocalDate(2026, 12, 15)
    private val requestedMonths = CopyOnWriteArrayList<String>()
    private val reminded = CopyOnWriteArrayList<String>()

    private fun charge(id: String, name: String, month: String, due: LocalDate, status: FeeStatus, overdue: Int = 0) = FeeChargeDto(
        id = id, periodId = "per-$month", periodName = "$month aidatı", participantId = "p1", participantName = name, groupName = "Papatyalar",
        amountKurus = 1_450_000, dueDate = due, status = status, month = month, overdueDays = overdue,
        paidKurus = if (status == FeeStatus.PAID) 1_450_000 else 0, remainingKurus = if (status == FeeStatus.PAID) 0 else 1_450_000,
    )

    private val december = listOf(
        charge("c1", "Defne Çelik", "2026-12", LocalDate(2026, 12, 10), FeeStatus.OVERDUE, overdue = 5),
        charge("c2", "Can Yılmaz", "2026-12", LocalDate(2026, 12, 31), FeeStatus.UNPAID),
    )
    private val november = listOf(charge("c3", "Ela Kaya", "2026-11", LocalDate(2026, 11, 5), FeeStatus.PAID))

    private fun container(): AppContainer {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val body: String? = when {
                path == "/api/fees/charges" -> {
                    val month = request.url.parameters["month"].orEmpty()
                    requestedMonths += month
                    json.encodeToString(ListSerializer(FeeChargeDto.serializer()), if (month == "2026-11") november else if (month == "2026-12") december else emptyList())
                }
                path.startsWith("/api/fees/months/") && path.endsWith("/reminders") && request.method == HttpMethod.Post -> {
                    reminded += path.removePrefix("/api/fees/months/").removeSuffix("/reminders")
                    json.encodeToString(RemindUnpaidResponse.serializer(), RemindUnpaidResponse(messages = 3, charges = 4, skippedRecent = 2))
                }
                path == "/api/participants/p1" -> json.encodeToString(
                    ParticipantDetailDto.serializer(),
                    ParticipantDetailDto(
                        participant = Fixtures.child,
                        groupName = "Papatyalar",
                        guardians = listOf(GuardianLinkDto("u2", "Ayşe Çelik", "Anne")),
                        fee = ChildFeeDto(monthlyFeeKurus = 1_450_000, dueDay = 31, unpaidMonths = 2, overdueCount = 1, outstandingKurus = 2_900_000),
                    ),
                )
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

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun monthSelectorShowsOverdueAndSwitchesMonth() = runDesktopComposeUiTest(420, 900) {
        val c = container()
        setContent { TestHost { FeesAdminScreen(c, onBack = {}, today = today) } }
        waitForText("Defne Çelik")
        onNodeWithTag(MONTH_TAG).assertTextEquals("Aralık 2026")
        assertEquals("2026-12", requestedMonths.last())
        // Satır: çocuk, ay, tutar, son ödeme ve gecikme günü; ödenmemişte "Bekliyor".
        waitForText("Aralık · ₺14.500,00")
        waitForText("5 gün gecikti")
        waitForText("Bekliyor")
        // Ay toplamları: beklenen ₺29.000,00, tahsil ₺0,00.
        waitForText("₺29.000,00")

        onNode(hasContentDescription("Önceki ay")).performClick()
        waitForText("Ela Kaya")
        onNodeWithTag(MONTH_TAG).assertTextEquals("Kasım 2026")
        assertEquals("2026-11", requestedMonths.last())
        waitForText("Kasım · ₺14.500,00")
        assertTrue(onAllNodes(hasText("Defne Çelik")).fetchSemanticsNodes().isEmpty())
        // Bütün borçlar ödenmişse "hepsine hatırlat" görünmez.
        assertTrue(onAllNodes(hasText("Hepsine hatırlat")).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun remindAllShowsHowManyWereSent() = runDesktopComposeUiTest(420, 900) {
        val c = container()
        setContent { TestHost { FeesAdminScreen(c, onBack = {}, today = today) } }
        waitForText("Hepsine hatırlat")
        onNode(hasText("Hepsine hatırlat")).performScrollTo().performClick()
        waitForText("3 veliye hatırlatma gönderildi (4 borç)")
        waitForText("2 borç son 24 saatte hatırlatıldığı için atlandı")
        assertEquals(listOf("2026-12"), reminded.toList())
    }

    @Test
    fun reminderMessageWhenNothingToSend() {
        assertEquals("Hatırlatılacak ödenmemiş aidat yok", FeesAdminViewModel.reminderMessage(RemindUnpaidResponse(0, 0, 0)))
        assertEquals("1 veliye hatırlatma gönderildi (2 borç)", FeesAdminViewModel.reminderMessage(RemindUnpaidResponse(1, 2, 0)))
        assertEquals("2 borç son 24 saatte hatırlatıldığı için atlandı", FeesAdminViewModel.reminderMessage(RemindUnpaidResponse(0, 0, 2)))
    }

    @Test
    fun childDetailShowsDebtAndLinksToHistory() = runDesktopComposeUiTest(420, 1200) {
        val c = container()
        val access = Access(Fixtures.me(Role.ADMIN))
        setContent { TestHost { ChildDetailScreen(c, access, "p1", "Defne Çelik", onBack = {}, onOpenParent = { _, _ -> }) } }
        waitForText("Toplam borç")
        waitForText("₺29.000,00")
        waitForText("Her ayın 31. günü")
        waitForText("Aidatı düzenle")
        onNode(hasText("Aidat geçmişi")).performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { c.navigator.requests.replayCache.isNotEmpty() }
        assertEquals(ChildFeesRoute("p1", "Defne Çelik"), c.navigator.requests.replayCache.last())
    }
}
