package app.kres.app.data

import app.kres.app.data.push.PushRegistration
import app.kres.app.data.push.PushToken
import app.kres.shared.model.RegisterDeviceRequest
import app.kres.app.Fixtures
import app.kres.app.session.Access
import app.kres.app.session.SessionState
import app.kres.shared.model.ContextDto
import app.kres.shared.model.ContextOrganizationDto
import app.kres.shared.model.Role
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PushRegistrationTest {
    @Test
    fun `token varsa sunucuya kaydedilir yoksa ya da hata olursa sessizce gecilir`() = runTest {
        val sent = mutableListOf<RegisterDeviceRequest>()
        assertTrue(PushRegistration({ PushToken("abc", "android") }) { sent += it }.registerOnce())
        assertEquals(listOf(RegisterDeviceRequest("abc", "android")), sent)

        assertFalse(PushRegistration({ null }) { sent += it }.registerOnce())
        assertFalse(PushRegistration({ PushToken("x", "ios") }) { error("ağ yok") }.registerOnce())
        assertEquals(1, sent.size)
    }

    @Test
    fun `yalnizca personel olan hesap cihaz kaydetmez, veli baglami olan hesap kaydeder`() = runTest {
        val sent = mutableListOf<RegisterDeviceRequest>()
        val session = MutableStateFlow<SessionState>(SessionState.SignedIn(Access(Fixtures.me(Role.TEACHER))))
        PushRegistration({ PushToken("abc", "android") }) { sent += it }.start(session, backgroundScope)
        runCurrent()
        assertTrue(sent.isEmpty())

        // Aynı hesabın veli bağlamına geçince kaydolur (bildirim yalnızca veli üyeliğine gider).
        val org = ContextOrganizationDto("o1", "Papatya", null)
        val guardian = Fixtures.me(Role.GUARDIAN)
        session.value = SessionState.SignedIn(Access(guardian.copy(user = guardian.user.copy(id = "u2"), contexts = listOf(ContextDto("u2", Role.GUARDIAN, org, current = true)))))
        runCurrent()
        assertEquals(listOf(RegisterDeviceRequest("abc", "android")), sent)
    }

    @Test
    fun `yonetici hesabi platform mesaji icin cihaz kaydeder`() = runTest {
        val sent = mutableListOf<RegisterDeviceRequest>()
        val session = MutableStateFlow<SessionState>(SessionState.SignedIn(Access(Fixtures.me(Role.ADMIN))))
        PushRegistration({ PushToken("abc", "android") }) { sent += it }.start(session, backgroundScope)
        runCurrent()
        assertEquals(listOf(RegisterDeviceRequest("abc", "android")), sent)
    }
}
