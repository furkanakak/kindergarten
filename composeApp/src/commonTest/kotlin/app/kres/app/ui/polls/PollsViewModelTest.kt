package app.kres.app.ui.polls

import app.kres.app.data.network.ApiException
import app.kres.app.data.repository.CommunityRepository
import app.kres.app.ui.common.valueOrNull
import app.kres.shared.i18n.AppText
import app.kres.shared.model.AnnouncementDto
import app.kres.shared.model.ConsentDecision
import app.kres.shared.model.ConsentDto
import app.kres.shared.model.CreateAnnouncementRequest
import app.kres.shared.model.CreateEventRequest
import app.kres.shared.model.CreatePollRequest
import app.kres.shared.model.EventDto
import app.kres.shared.model.MenuDayDto
import app.kres.shared.model.PollDto
import app.kres.shared.model.PollOptionDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalCoroutinesApi::class)
class PollsViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val at = Instant.parse("2026-12-14T08:00:00Z")

    private fun poll(id: String, votes: Int = 0, mine: List<String> = emptyList()) = PollDto(
        id = id, question = "Gezi günü?", multipleChoice = false,
        options = listOf(PollOptionDto("a", "Salı", votes), PollOptionDto("b", "Perşembe", 0)),
        myOptionIds = mine, totalVoters = votes, createdByName = "Elif", createdAt = at,
    )

    private inner class FakeCommunity(
        var polls: List<PollDto>,
        val voteFails: Boolean = false,
    ) : CommunityRepository {
        var created: CreatePollRequest? = null
        override suspend fun polls() = polls
        override suspend fun vote(pollId: String, optionIds: List<String>): PollDto {
            if (voteFails) throw ApiException(409, "poll_closed", "Anket kapandı")
            return poll(pollId, votes = 1, mine = optionIds)
        }
        override suspend fun createPoll(request: CreatePollRequest): PollDto {
            created = request
            return poll("yeni").copy(question = request.question)
        }

        override suspend fun announcements(): List<AnnouncementDto> = emptyList()
        override suspend fun createAnnouncement(request: CreateAnnouncementRequest): AnnouncementDto = error("kullanılmıyor")
        override suspend fun events(from: LocalDate, to: LocalDate): List<EventDto> = emptyList()
        override suspend fun createEvent(request: CreateEventRequest): EventDto = error("kullanılmıyor")
        override suspend fun decideEventConsent(eventId: String, participantId: String, decision: ConsentDecision): ConsentDto = error("kullanılmıyor")
        override suspend fun menus(month: String): List<MenuDayDto> = emptyList()
        override suspend fun saveMenus(days: List<MenuDayDto>): List<MenuDayDto> = emptyList()
    }

    @Test
    fun voteReplacesPollInPlaceAndShowsMessage() = runTest {
        val vm = PollsViewModel(FakeCommunity(listOf(poll("p1"), poll("p2"))))

        vm.vote(poll("p2"), listOf("a"))

        val list = vm.state.value.polls.valueOrNull!!
        assertEquals(listOf("p1", "p2"), list.map { it.id })
        assertEquals(listOf("a"), list[1].myOptionIds)
        assertEquals(AppText.pollsOyunuzKaydedildi(), vm.state.value.message)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun createdPollGoesToTopAndCallsDone() = runTest {
        val repo = FakeCommunity(listOf(poll("p1")))
        val vm = PollsViewModel(repo)
        var done = false

        vm.create(CreatePollRequest(question = "Pijama günü?", options = listOf("Evet", "Hayır"))) { done = true }

        assertEquals(listOf("yeni", "p1"), vm.state.value.polls.valueOrNull!!.map { it.id })
        assertEquals("Pijama günü?", repo.created?.question)
        assertEquals(true, done)
    }

    @Test
    fun failedVoteKeepsListAndShowsError() = runTest {
        val vm = PollsViewModel(FakeCommunity(listOf(poll("p1")), voteFails = true))

        vm.vote(poll("p1"), listOf("b"))

        assertEquals(emptyList(), vm.state.value.polls.valueOrNull!!.single().myOptionIds)
        assertEquals("Anket kapandı", vm.state.value.message)
        assertFalse(vm.state.value.busy)
    }
}
