package app.kres.app.ui.notifications

import app.kres.app.Fixtures
import app.kres.app.session.Access
import app.kres.app.ui.main.ChildVaccinationsRoute
import app.kres.app.ui.main.ConversationRoute
import app.kres.shared.model.Feature
import app.kres.shared.model.NotificationDto
import app.kres.shared.model.Role
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NotificationTargetTest {
    private fun notification(type: String, data: Map<String, String> = emptyMap()) =
        NotificationDto(id = "n1", type = type, title = "Başlık", body = "Metin", createdAt = Instant.fromEpochSeconds(0), data = data)

    @Test
    fun messageOpensConversation() {
        val access = Access(Fixtures.me(Role.GUARDIAN))
        assertEquals(ConversationRoute("t1"), notificationRoute(notification("message", mapOf("threadId" to "t1")), access))
    }

    @Test
    fun vaccinationOpensCardOnlyForGuardian() {
        assertEquals(ChildVaccinationsRoute, notificationRoute(notification("vaccination_added"), Access(Fixtures.me(Role.GUARDIAN))))
        assertNull(notificationRoute(notification("vaccination_added"), Access(Fixtures.me(Role.TEACHER))))
    }

    @Test
    fun closedModuleOrUnknownTypeHasNoTarget() {
        val noMessages = Access(Fixtures.me(Role.GUARDIAN, features = Feature.entries - Feature.MESSAGES))
        assertNull(notificationRoute(notification("message", mapOf("threadId" to "t1")), noMessages))
        assertNull(notificationRoute(notification("bilinmeyen"), Access(Fixtures.me(Role.GUARDIAN))))
    }

    @Test
    fun everyStaffMemberMessagesGuardians() {
        // Muhasebe ve servis veliyle birebir yazışır (sınıf konuşmasını sunucu kapatır).
        assertTrue(Access(Fixtures.me(Role.TEACHER)).showMessages)
        assertTrue(Access(Fixtures.me(Role.GUARDIAN)).canStartThread)
        assertTrue(Access(Fixtures.me(Role.DRIVER)).showMessages)
        assertTrue(Access(Fixtures.me(Role.STAFF)).showMessages)
    }
}
