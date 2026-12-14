package app.kres.app.ui.notifications

import app.kres.app.Fixtures
import app.kres.app.data.network.ApiException
import app.kres.app.data.repository.NotificationsRepository
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.fakes.FakeAuthRepository
import app.kres.app.session.SessionManager
import app.kres.app.session.SessionState
import app.kres.app.ui.common.LoadState
import app.kres.app.ui.common.valueOrNull
import app.kres.shared.model.NotificationDto
import app.kres.shared.model.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val at = Instant.parse("2026-12-14T08:00:00Z")

    private class FakeNotifications(var items: List<NotificationDto>, var failAll: Boolean = false) : NotificationsRepository {
        val markedIds = mutableListOf<String>()
        var markedAll = 0
        override suspend fun list() = items
        override suspend fun markRead(ids: List<String>) {
            markedIds += ids
        }
        override suspend fun markAllRead() {
            if (failAll) throw ApiException(0, ApiException.NETWORK, "Sunucuya ulaşılamadı")
            markedAll++
        }
    }

    private fun n(id: String, read: Boolean) = NotificationDto(id, "announcement", "Başlık $id", "Gövde", at, readAt = if (read) at else null)

    private suspend fun TestScope.signedIn(): SessionManager {
        val auth = FakeAuthRepository(me = { Fixtures.me(Role.GUARDIAN).copy(unreadNotifications = 2) })
        return SessionManager(auth, InMemoryTokenStore("t"), MutableSharedFlow(), backgroundScope).also { it.restore() }
    }

    private fun unread(session: SessionManager) = assertIs<SessionState.SignedIn>(session.state.value).access.me.unreadNotifications

    @Test
    fun markingOneReadUpdatesListServerAndBadge() = runTest {
        val repo = FakeNotifications(listOf(n("1", read = false), n("2", read = false), n("3", read = true)))
        val session = signedIn()
        val vm = NotificationsViewModel(repo, session)

        vm.markRead(repo.items[0])

        assertEquals(listOf("1"), repo.markedIds)
        assertNotNull(vm.state.value.items.valueOrNull!!.first { it.id == "1" }.readAt)
        assertEquals(1, unread(session))
    }

    @Test
    fun alreadyReadNotificationIsNotSentAgain() = runTest {
        val repo = FakeNotifications(listOf(n("3", read = true)))
        val vm = NotificationsViewModel(repo, signedIn())
        vm.markRead(repo.items[0])
        assertTrue(repo.markedIds.isEmpty())
    }

    @Test
    fun markAllReadClearsBadge() = runTest {
        val repo = FakeNotifications(listOf(n("1", read = false), n("2", read = false)))
        val session = signedIn()
        val vm = NotificationsViewModel(repo, session)

        vm.markAllRead()

        assertEquals(1, repo.markedAll)
        assertTrue(vm.state.value.items.valueOrNull!!.all { it.readAt != null })
        assertEquals(0, unread(session))
    }

    @Test
    fun markAllReadFailureShowsMessageAndKeepsUnread() = runTest {
        val repo = FakeNotifications(listOf(n("1", read = false)), failAll = true)
        val vm = NotificationsViewModel(repo, signedIn())

        vm.markAllRead()

        assertEquals("Sunucuya ulaşılamadı", vm.state.value.message)
        assertTrue(vm.state.value.items.valueOrNull!!.single().readAt == null)
        vm.messageShown()
        assertEquals(null, vm.state.value.message)
    }

    @Test
    fun loadFailureIsShownAsFailedState() = runTest {
        val repo = object : NotificationsRepository {
            override suspend fun list(): List<NotificationDto> = throw ApiException(500, "internal", "Sunucu hatası")
            override suspend fun markRead(ids: List<String>) = Unit
            override suspend fun markAllRead() = Unit
        }
        val vm = NotificationsViewModel(repo, signedIn())
        assertEquals(LoadState.Failed("Sunucu hatası"), vm.state.value.items)
    }
}
