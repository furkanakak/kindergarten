package app.kres.app.ui.notifications

import app.kres.app.Fixtures
import app.kres.app.session.Access
import app.kres.app.ui.main.ChildMedicationsRoute
import app.kres.app.ui.main.ConversationRoute
import app.kres.shared.model.Feature
import app.kres.shared.model.NotificationDto
import app.kres.shared.model.NotificationType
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
    fun platformMessageOpensPlatformConversationForAdmin() {
        val access = Access(Fixtures.me(Role.ADMIN))
        assertEquals(
            ConversationRoute("t9", app.kres.shared.i18n.AppText.messagesPlatformBaslik(), platform = true),
            notificationRoute(notification("platform_message", mapOf("threadId" to "t9")), access),
        )
        // Mesajlar modülü kapalıyken de platform konuşması açılır; kurum içi mesaj bildirimi açılmaz.
        val moduleOff = Access(Fixtures.me(Role.ADMIN, features = app.kres.shared.model.Feature.entries - app.kres.shared.model.Feature.MESSAGES))
        assertFalse(moduleOff.showMessages)
        assertTrue(moduleOff.showPlatformMessages && moduleOff.showMessagesEntry)
        assertEquals(
            ConversationRoute("t9", app.kres.shared.i18n.AppText.messagesPlatformBaslik(), platform = true),
            notificationRoute(notification("platform_message", mapOf("threadId" to "t9")), moduleOff),
        )
        assertNull(notificationRoute(notification("message", mapOf("threadId" to "t1")), moduleOff))
        // Yönetici olmayan personelde platform girişi yok.
        assertFalse(Access(Fixtures.me(Role.TEACHER)).showPlatformMessages)
        assertTrue(NotificationType.PLATFORM_MESSAGE.toStaff)
        assertFalse(NotificationType.MESSAGE.toStaff)
    }

    @Test
    fun medicationGivenOpensMedicationsOnlyForGuardian() {
        assertEquals(ChildMedicationsRoute, notificationRoute(notification("medication_given"), Access(Fixtures.me(Role.GUARDIAN))))
        assertNull(notificationRoute(notification("medication_given"), Access(Fixtures.me(Role.TEACHER))))
    }

    @Test
    fun staffOnlyNotificationTypesAreGone() {
        // Kurum tarafının bildirim alanı yok: personele giden türler sözleşmeden kaldırıldı (eski kayıtlar tanınmaz).
        listOf("absence", "medication_added", "vaccination_added", "institution_notice", "pre_registration").forEach {
            assertNull(NotificationType.fromWire(it), it)
        }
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
