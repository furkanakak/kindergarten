package app.kres.app.uitest

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import app.kres.app.AppContainer
import app.kres.app.Fixtures
import app.kres.app.PlatformDependencies
import app.kres.app.config.AppConfig
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.session.Access
import app.kres.app.ui.meetings.MeetingDetailScreen
import app.kres.app.ui.meetings.MeetingsScreen
import app.kres.app.ui.more.MoreScreen
import app.kres.shared.i18n.MeetingText
import app.kres.shared.model.ApproveMeetingRequest
import app.kres.shared.model.CloseMeetingRequest
import app.kres.shared.model.CreateMeetingRequest
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.MeetingDto
import app.kres.shared.model.MeetingFollowUpDto
import app.kres.shared.model.MeetingPendingCountDto
import app.kres.shared.model.MeetingRecordDto
import app.kres.shared.model.MeetingSlotDto
import app.kres.shared.model.MeetingStatus
import app.kres.shared.model.ParticipantDto
import app.kres.shared.model.ProposeMeetingRequest
import app.kres.shared.model.RequestMeetingRequest
import app.kres.shared.model.Role
import app.kres.shared.model.SaveMeetingRecordRequest
import app.kres.shared.model.SetFollowUpDoneRequest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.Clock
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * Görüşme defteri arayüzü: veli isteği, personelin "Görüşmelerim" ekranı (bekleyenler üstte; Kabul et, Başka saat öner,
 * İptal et, Görüştüm), artı düğmesiyle planlama, kayıt ve önceki görüşmeden gelen takip maddeleri, velinin yalnız
 * paylaşılan özeti görmesi ve menü rozeti. Sunucu yerine bellekteki sahte görüşmelerle çalışan MockEngine.
 */
@OptIn(ExperimentalTestApi::class)
class MeetingsUiTest {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob())

    @AfterTest
    fun tearDown() = scope.cancel()

    private val now = Clock.System.now()
    private val today = now.toLocalDateTime(kotlinx.datetime.TimeZone.of("Europe/Istanbul")).date
    private val meetings = ConcurrentHashMap<String, MeetingDto>()
    private val calls = CopyOnWriteArrayList<Pair<String, String>>()

    private fun meeting(id: String, status: MeetingStatus, topic: String, startsIn: kotlin.time.Duration? = null, slots: List<MeetingSlotDto> = emptyList()) =
        MeetingDto(
            id = id, participantId = "p1", participantName = "Defne Çelik", groupId = "g1", groupName = "Papatyalar", status = status,
            topic = topic, slots = slots, startsAt = startsIn?.let { now + it }, endsAt = startsIn?.let { now + it + 30.minutes },
            createdAt = now - 2.days, updatedAt = now - 2.days,
        )

    private fun put(m: MeetingDto) { meetings[m.id] = m }

    private fun body(request: io.ktor.client.request.HttpRequestData): String = (request.body as? TextContent)?.text.orEmpty()

    private fun container(): AppContainer {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val post = request.method != HttpMethod.Get
            if (post) calls += path to body(request)
            val id = Regex("/api/meetings/([^/]+)").find(path)?.groupValues?.get(1)
            fun ok(m: MeetingDto): String { put(m); return json.encodeToString(MeetingDto.serializer(), m) }
            val text: String? = when {
                path == "/api/meetings/pending-count" ->
                    json.encodeToString(MeetingPendingCountDto.serializer(), MeetingPendingCountDto(meetings.values.count { it.status == MeetingStatus.REQUESTED }))
                path == "/api/meetings" && !post -> json.encodeToString(ListSerializer(MeetingDto.serializer()), meetings.values.toList())
                path == "/api/meetings" -> {
                    val r = json.decodeFromString(CreateMeetingRequest.serializer(), body(request))
                    ok(meeting("new", MeetingStatus.SCHEDULED, r.topic).copy(startsAt = r.startsAt, endsAt = r.endsAt))
                }
                path == "/api/participants/p1/meetings" -> {
                    val r = json.decodeFromString(RequestMeetingRequest.serializer(), body(request))
                    ok(meeting("req", MeetingStatus.REQUESTED, r.topic, slots = r.slots.mapIndexed { i, s -> MeetingSlotDto("rs$i", s.startsAt, s.endsAt) }).copy(requestedByMe = true))
                }
                path == "/api/participants/p1/today" -> json.encodeToString(
                    app.kres.shared.model.ChildTodayDto.serializer(),
                    app.kres.shared.model.ChildTodayDto(
                        participant = Fixtures.child,
                        date = today,
                        attendance = app.kres.shared.model.AttendanceEntryDto("p1", "Defne Çelik", today, app.kres.shared.model.AttendanceStatus.PRESENT),
                        handovers = emptyList(),
                        medications = emptyList(),
                        latestMedia = emptyList(),
                    ),
                )
                path == "/api/events" || path == "/api/announcements" || path == "/api/polls" || path == "/api/threads" -> "[]"
                path == "/api/groups/g1/participants" ->
                    json.encodeToString(ListSerializer(ParticipantDto.serializer()), listOf(Fixtures.child))
                path.startsWith("/api/meeting-follow-ups/") -> {
                    val fid = path.removePrefix("/api/meeting-follow-ups/").removeSuffix("/done")
                    val r = json.decodeFromString(SetFollowUpDoneRequest.serializer(), body(request))
                    json.encodeToString(MeetingFollowUpDto.serializer(), MeetingFollowUpDto(fid, "old", "Tuvalet alışkanlığı", r.done, meetingAt = now - 30.days))
                }
                id != null && meetings[id] != null -> {
                    val m = meetings.getValue(id)
                    when {
                        path.endsWith("/approve") -> {
                            val slot = m.slots.first { it.id == json.decodeFromString(ApproveMeetingRequest.serializer(), body(request)).slotId }
                            ok(m.copy(status = MeetingStatus.SCHEDULED, startsAt = slot.startsAt, endsAt = slot.endsAt))
                        }
                        path.endsWith("/propose") -> {
                            val r = json.decodeFromString(ProposeMeetingRequest.serializer(), body(request))
                            ok(m.copy(status = MeetingStatus.PROPOSED, startsAt = r.startsAt, endsAt = r.endsAt))
                        }
                        path.endsWith("/reject") -> ok(m.copy(status = MeetingStatus.REJECTED))
                        path.endsWith("/cancel") ->
                            ok(m.copy(status = MeetingStatus.CANCELLED, closedReason = json.decodeFromString(CloseMeetingRequest.serializer(), body(request)).reason))
                        path.endsWith("/accept") -> ok(m.copy(status = MeetingStatus.SCHEDULED))
                        path.endsWith("/held") -> ok(m.copy(status = MeetingStatus.HELD, record = MeetingRecordDto(heldAt = m.startsAt)))
                        path.endsWith("/record") -> {
                            val r = json.decodeFromString(SaveMeetingRecordRequest.serializer(), body(request))
                            ok(
                                m.copy(
                                    summary = r.summary,
                                    record = (m.record ?: MeetingRecordDto()).copy(
                                        notes = r.notes, decisions = r.decisions,
                                        followUps = r.followUps.mapIndexed { i, f -> MeetingFollowUpDto(f.id ?: "f$i", m.id, f.text, false) },
                                    ),
                                ),
                            )
                        }
                        path.endsWith("/share-summary") -> ok(m.copy(summarySharedAt = now))
                        else -> json.encodeToString(MeetingDto.serializer(), m)
                    }
                }
                else -> null
            }
            if (text != null) respond(text, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            else respond(
                json.encodeToString(ErrorResponse.serializer(), ErrorResponse("not_found", "Bulunamadı")),
                HttpStatusCode.NotFound,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val config = AppConfig(apiBaseUrl = "http://test", brandOrganizationId = null, appDisplayName = "Kreş")
        return AppContainer(config, PlatformDependencies(engine, InMemoryTokenStore(), deviceLanguage = { "tr" }), scope)
    }

    private val admin = Access(Fixtures.me(Role.ADMIN))
    private val teacher = Access(Fixtures.me(Role.TEACHER))
    private val guardian = Access(Fixtures.me(Role.GUARDIAN))

    private fun DesktopComposeUiTest.waitForText(text: String) =
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun DesktopComposeUiTest.waitForCall(suffix: String): String {
        waitUntil(timeoutMillis = 5_000) { calls.any { it.first.endsWith(suffix) } }
        return calls.last { it.first.endsWith(suffix) }.second
    }

    private fun DesktopComposeUiTest.top(text: String): Float = onAllNodes(hasText(text)).onFirst().fetchSemanticsNode().boundsInRoot.top

    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.onFirst(): SemanticsNodeInteraction = get(0)

    /** Alanı etiketinden bulup yazar (etiket alanın kendisine bağlıdır). */
    private fun DesktopComposeUiTest.type(label: String, text: String) =
        onAllNodes(hasText(label) and hasSetTextAction()).onFirst().also { runCatching { it.performScrollTo() } }.performTextInput(text)

    @Test
    fun guardianRequestsAMeetingFromTheFab() = runDesktopComposeUiTest(480, 1100) {
        val c = container()
        setContent { TestHost { MeetingsScreen(c, guardian, onBack = {}, onOpen = {}) } }
        waitForText(MeetingText.bosVeli())
        onNode(hasContentDescription(MeetingText.gorusmeIste())).performClick()
        waitForText(MeetingText.uygunZamanlar())
        type(MeetingText.konu(), "Uyku düzeni")
        onNodeWithText(MeetingText.gonder()).performScrollTo().assertIsEnabled().performClick()

        val sent = json.decodeFromString(RequestMeetingRequest.serializer(), waitForCall("/api/participants/p1/meetings"))
        assertEquals("Uyku düzeni", sent.topic)
        assertEquals(1, sent.slots.size, "önerilen varsayılan zaman gönderilir")
        assertTrue(sent.slots.single().startsAt > now)
        waitForText(MeetingText.durumIstek())
        onNodeWithText("Uyku düzeni").assertIsDisplayed()
    }

    @Test
    fun guardianRequestsAMeetingFromTheChildPage() = runDesktopComposeUiTest(480, 1400) {
        put(meeting("m4", MeetingStatus.HELD, "Uyum görüşmesi", startsIn = -3.days).copy(summary = "Uyum iyi gidiyor", summarySharedAt = now))
        val c = container()
        setContent { TestHost { app.kres.app.ui.today.TodayScreen(c, guardian) } }
        // Çocuğun sayfasında görüşmeler ve paylaşılan özet.
        waitForText("Uyum iyi gidiyor")
        onNodeWithText(MeetingText.gorusmeIste()).performScrollTo().performClick()
        waitForText(MeetingText.uygunZamanlar())
        type(MeetingText.konu(), "Servis saati")
        onNodeWithText(MeetingText.gonder()).performScrollTo().assertIsEnabled().performClick()

        val sent = json.decodeFromString(RequestMeetingRequest.serializer(), waitForCall("/api/participants/p1/meetings"))
        assertEquals("Servis saati", sent.topic)
        assertEquals(1, sent.slots.size)
        // İstek bölümde "onay bekliyor" olarak görünür.
        waitForText("Servis saati")
        waitForText(MeetingText.durumIstek())
    }

    @Test
    fun staffSeesPendingOnTopAndUsesInlineActions() = runDesktopComposeUiTest(480, 1600) {
        put(meeting("m1", MeetingStatus.REQUESTED, "Uyku düzeni", slots = listOf(MeetingSlotDto("s1", now + 1.days, now + 1.days + 30.minutes), MeetingSlotDto("s2", now + 2.days, now + 2.days + 30.minutes))))
        put(meeting("m2", MeetingStatus.SCHEDULED, "Yemek alışkanlığı", startsIn = 3.days))
        put(meeting("m3", MeetingStatus.SCHEDULED, "Arkadaşlık", startsIn = -2.hours))
        put(meeting("m4", MeetingStatus.HELD, "Eski görüşme", startsIn = -20.days))
        val c = container()
        var opened: String? = null
        setContent { TestHost { MeetingsScreen(c, teacher, onBack = {}, onOpen = { opened = it }) } }
        waitForText("Uyku düzeni")
        waitForIdle()

        // Bekleyenler (istek + saati geçmiş planlı) üstte, sonra yaklaşanlar, en altta geçmiş.
        assertTrue(top(MeetingText.bekleyenler()) < top("Uyku düzeni"))
        assertTrue(top("Arkadaşlık") < top(MeetingText.yaklasanlar()))
        assertTrue(top("Uyku düzeni") < top(MeetingText.yaklasanlar()))
        assertTrue(top(MeetingText.yaklasanlar()) < top("Yemek alışkanlığı"))
        assertTrue(top("Yemek alışkanlığı") < top(MeetingText.gecmis()))
        assertTrue(top(MeetingText.gecmis()) < top("Eski görüşme"))
        onNodeWithText(MeetingText.gorustumBekliyor()).assertIsDisplayed()

        // Kabul et: iki zaman var → küçük sayfadan ikincisi seçilir.
        onNodeWithText(MeetingText.kabulEt()).performClick()
        waitForText(MeetingText.zamanSecNotu())
        val second = app.kres.app.ui.meetings.range(now + 2.days, now + 2.days + 30.minutes, teacher.timeZone)
        onAllNodesWithText(second).let { it.get(it.fetchSemanticsNodes().size - 1) }.performClick()
        assertEquals("s2", json.decodeFromString(ApproveMeetingRequest.serializer(), waitForCall("/m1/approve")).slotId)
        waitUntil(timeoutMillis = 5_000) { meetings.getValue("m1").status == MeetingStatus.SCHEDULED }

        // Görüştüm: saati geçmiş görüşme görüşüldü olur ve kayıt açılır (veliye bildirim sunucuda yok).
        waitForText(MeetingText.gorustum())
        onNodeWithText(MeetingText.gorustum()).performClick()
        waitForCall("/m3/held")
        waitUntil(timeoutMillis = 5_000) { opened == "m3" }

        // İptal et: gerekçe yazılır, veliye gider.
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(MeetingText.gorustum()).fetchSemanticsNodes().isEmpty() }
        val before = onAllNodesWithText(MeetingText.iptalEt()).fetchSemanticsNodes().size
        onAllNodesWithText(MeetingText.iptalEt()).get(before - 1).performScrollTo().performClick()
        waitForText(MeetingText.iptalBaslik())
        type(MeetingText.gerekceIstegeBagli(), "Öğretmen raporlu")
        onAllNodesWithText(MeetingText.iptalEt()).let { it.get(it.fetchSemanticsNodes().size - 1) }.performClick()
        val cancelled = json.decodeFromString(CloseMeetingRequest.serializer(), waitForCall("/cancel"))
        assertEquals("Öğretmen raporlu", cancelled.reason)
    }

    @Test
    fun staffRejectsARequestAndProposesAnotherTime() = runDesktopComposeUiTest(480, 1200) {
        put(meeting("m1", MeetingStatus.REQUESTED, "Uyum", slots = listOf(MeetingSlotDto("s1", now + 1.days, now + 1.days + 30.minutes))))
        put(meeting("m5", MeetingStatus.REQUESTED, "Servis", slots = listOf(MeetingSlotDto("s5", now + 4.days, now + 4.days + 30.minutes))))
        val c = container()
        setContent { TestHost { MeetingsScreen(c, teacher, onBack = {}, onOpen = {}) } }
        waitForText("Uyum")
        waitForIdle()

        // Başka saat öner (ilk kart): varsayılan zaman yarın 15.00 → öneri gönderilir.
        onAllNodesWithText(MeetingText.baskaSaatOner()).get(0).performClick()
        waitForText(MeetingText.gun())
        onNodeWithText(MeetingText.gonder()).performScrollTo().assertIsEnabled().performClick()
        val proposed = json.decodeFromString(ProposeMeetingRequest.serializer(), waitForCall("/propose"))
        assertTrue(proposed.startsAt > now && proposed.endsAt > proposed.startsAt)
        waitForText(MeetingText.durumOneri())

        // İptal et (istek) → reddedilir.
        onNodeWithText(MeetingText.kabulEt()).assertIsDisplayed()
        val cancels = onAllNodesWithText(MeetingText.iptalEt())
        cancels.get(0).performClick()
        waitForText(MeetingText.retBaslik())
        onAllNodesWithText(MeetingText.iptalEt()).let { it.get(it.fetchSemanticsNodes().size - 1) }.performClick()
        waitForCall("/reject")
        waitUntil(timeoutMillis = 5_000) { meetings.values.count { it.status == MeetingStatus.REJECTED } == 1 }
    }

    @Test
    fun staffPlansAMeetingWithTheFab() = runDesktopComposeUiTest(480, 1200) {
        val c = container()
        setContent { TestHost { MeetingsScreen(c, admin, onBack = {}, onOpen = {}) } }
        waitForText(MeetingText.bosPersonel())
        // Müdür süzgeci: Tümü / Yalnız benim.
        onNodeWithText(MeetingText.yalnizBenim()).assertIsDisplayed()
        onNode(hasContentDescription(MeetingText.gorusmePlanla())).performClick()
        waitForText("Defne Çelik")
        onNodeWithText("Defne Çelik").performClick()
        type(MeetingText.konu(), "Tanışma")
        onNodeWithText(app.kres.shared.i18n.AppText.commonKaydet()).performScrollTo().assertIsEnabled().performClick()
        val sent = json.decodeFromString(CreateMeetingRequest.serializer(), waitForCall("/api/meetings"))
        assertEquals("p1", sent.participantId)
        assertEquals("Tanışma", sent.topic)
        waitForText(MeetingText.durumPlanli())
    }

    @Test
    fun staffWritesTheRecordAndClosesACarriedFollowUp() = runDesktopComposeUiTest(480, 2200) {
        put(
            meeting("m4", MeetingStatus.HELD, "Uyum görüşmesi", startsIn = -1.hours).copy(
                record = MeetingRecordDto(
                    heldAt = now - 1.hours,
                    carriedFollowUps = listOf(MeetingFollowUpDto("old", "m0", "Tuvalet alışkanlığı", false, meetingAt = now - 30.days)),
                ),
            ),
        )
        val c = container()
        setContent { TestHost { MeetingDetailScreen(c, teacher, "m4", onBack = {}) } }
        waitForText(MeetingText.oncekiMaddeler())
        onNodeWithText("Tuvalet alışkanlığı").performScrollTo().performClick()
        val done = json.decodeFromString(SetFollowUpDoneRequest.serializer(), waitForCall("/api/meeting-follow-ups/old/done"))
        assertTrue(done.done)
        assertEquals("m4", done.meetingId)

        type(MeetingText.notlar(), "GIZLI not")
        onNodeWithText(MeetingText.maddeEkle()).performScrollTo().performClick()
        type(MeetingText.takipMaddesi(), "Uyku saatini düzenle")
        type(MeetingText.ozet(), "Uyum iyi gidiyor")
        onNodeWithText(MeetingText.kaydet()).performScrollTo().performClick()
        val saved = json.decodeFromString(SaveMeetingRecordRequest.serializer(), waitForCall("/m4/record"))
        assertEquals("GIZLI not", saved.notes)
        assertEquals(listOf("Uyku saatini düzenle"), saved.followUps.map { it.text })
        assertEquals("Uyum iyi gidiyor", saved.summary)

        // Kaydedilen özet paylaşılır.
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithText(MeetingText.ozetPaylas()).assertIsEnabled() }.isSuccess }
        onNodeWithText(MeetingText.ozetPaylas()).performScrollTo().performClick()
        waitForCall("/m4/share-summary")
        waitForText(MeetingText.paylasildi())
    }

    @Test
    fun guardianSeesOnlyTheSharedSummary() = runDesktopComposeUiTest(480, 1200) {
        // Sunucu veliye kaydı hiç göndermez (record = null); özet yalnızca paylaşılınca gelir.
        put(meeting("m4", MeetingStatus.HELD, "Uyum görüşmesi", startsIn = -3.days).copy(summary = "Uyum iyi gidiyor", summarySharedAt = now))
        put(meeting("m6", MeetingStatus.HELD, "Beslenme", startsIn = -1.days))
        val c = container()
        var screen by androidx.compose.runtime.mutableStateOf("list")
        setContent {
            TestHost {
                when (screen) {
                    "list" -> MeetingsScreen(c, guardian, onBack = {}, onOpen = {})
                    else -> MeetingDetailScreen(c, guardian, screen, onBack = {})
                }
            }
        }
        waitForText("Uyum iyi gidiyor")
        assertTrue(onAllNodesWithText(MeetingText.kabulEt()).fetchSemanticsNodes().isEmpty())
        screen = "m4"
        waitForText(MeetingText.gorusmeOzeti())
        onNodeWithText("Uyum iyi gidiyor").assertIsDisplayed()
        listOf(MeetingText.kayit(), MeetingText.notlar(), MeetingText.kararlar(), MeetingText.takipMaddeleri(), MeetingText.gorustum()).forEach {
            assertTrue(onAllNodesWithText(it).fetchSemanticsNodes().isEmpty(), "velide görünmemeli: $it")
        }
        screen = "m6"
        waitForText(MeetingText.ozetHenuzYok())
    }

    @Test
    fun staffMenuShowsPendingRequestCount() = runDesktopComposeUiTest(480, 1400) {
        repeat(3) { i -> put(meeting("r$i", MeetingStatus.REQUESTED, "İstek$i", slots = listOf(MeetingSlotDto("s$i", now + 1.days, now + 1.days + 30.minutes)))) }
        put(meeting("m2", MeetingStatus.SCHEDULED, "Planlı", startsIn = 1.days))
        val c = container()
        setContent { TestHost { MoreScreen(c, teacher, onNavigate = {}) } }
        waitForText(MeetingText.gorusmeler())
        waitForText("3")
        onNodeWithText("3").assertIsDisplayed()
    }
}
