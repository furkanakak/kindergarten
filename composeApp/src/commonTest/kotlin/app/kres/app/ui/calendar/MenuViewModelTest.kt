package app.kres.app.ui.calendar

import app.kres.app.data.repository.CommunityRepository
import app.kres.shared.model.AnnouncementDto
import app.kres.shared.model.ConsentDecision
import app.kres.shared.model.ConsentDto
import app.kres.shared.model.CreateAnnouncementRequest
import app.kres.shared.model.CreateEventRequest
import app.kres.shared.model.CreatePollRequest
import app.kres.shared.model.EventDto
import app.kres.shared.model.MenuDayDto
import app.kres.shared.model.PollDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Yemek listesi ekranı: bugünle açılır, günler arasında hafta sonunu atlayarak ve ay sınırını geçerek gezilir. */
@OptIn(ExperimentalCoroutinesApi::class)
class MenuViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private class FakeCommunity : CommunityRepository {
        val months = mutableListOf<String>()
        override suspend fun menus(month: String): List<MenuDayDto> {
            months += month
            return emptyList()
        }
        override suspend fun saveMenus(days: List<MenuDayDto>): List<MenuDayDto> = days
        override suspend fun announcements(): List<AnnouncementDto> = emptyList()
        override suspend fun createAnnouncement(request: CreateAnnouncementRequest): AnnouncementDto = error("kullanılmıyor")
        override suspend fun events(from: LocalDate, to: LocalDate): List<EventDto> = emptyList()
        override suspend fun createEvent(request: CreateEventRequest): EventDto = error("kullanılmıyor")
        override suspend fun decideEventConsent(eventId: String, participantId: String, decision: ConsentDecision): ConsentDto = error("kullanılmıyor")
        override suspend fun polls(): List<PollDto> = emptyList()
        override suspend fun createPoll(request: CreatePollRequest): PollDto = error("kullanılmıyor")
        override suspend fun pollVoters(pollId: String): app.kres.shared.model.PollVotersDto = error("kullanılmıyor")
        override suspend fun vote(pollId: String, optionIds: List<String>): PollDto = error("kullanılmıyor")
    }

    @Test
    fun opensOnTodayAndSkipsWeekends() = runTest {
        val community = FakeCommunity()
        val vm = MenuViewModel(community, LocalDate(2026, 12, 11)) // cuma
        assertEquals(LocalDate(2026, 12, 11), vm.state.value.selected)
        assertEquals(listOf("2026-12"), community.months)

        vm.step(1)
        assertEquals(LocalDate(2026, 12, 14), vm.state.value.selected) // pazartesi
        vm.step(-1)
        assertEquals(LocalDate(2026, 12, 11), vm.state.value.selected)
    }

    @Test
    fun weekendOpensOnNextMonday() = runTest {
        val vm = MenuViewModel(FakeCommunity(), LocalDate(2026, 12, 13)) // pazar
        assertEquals(LocalDate(2026, 12, 14), vm.state.value.selected)
    }

    @Test
    fun steppingPastMonthEndLoadsNextMonth() = runTest {
        val community = FakeCommunity()
        val vm = MenuViewModel(community, LocalDate(2026, 12, 31)) // perşembe
        vm.step(1)
        assertEquals(LocalDate(2027, 1, 1), vm.state.value.selected)
        assertEquals(LocalDate(2027, 1, 1), vm.state.value.month)
        assertEquals(listOf("2026-12", "2027-01"), community.months)

        vm.changeMonth(-1)
        assertEquals(LocalDate(2026, 12, 1), vm.state.value.selected)
    }
}
