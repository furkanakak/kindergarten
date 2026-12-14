package app.kres.app.data

import app.kres.app.data.push.PushRegistration
import app.kres.app.data.push.PushToken
import app.kres.shared.model.RegisterDeviceRequest
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PushRegistrationTest {
    @Test
    fun `token varsa sunucuya kaydedilir, yoksa ya da hata olursa sessizce gecilir`() = runTest {
        val sent = mutableListOf<RegisterDeviceRequest>()
        assertTrue(PushRegistration({ PushToken("abc", "android") }) { sent += it }.registerOnce())
        assertEquals(listOf(RegisterDeviceRequest("abc", "android")), sent)

        assertFalse(PushRegistration({ null }) { sent += it }.registerOnce())
        assertFalse(PushRegistration({ PushToken("x", "ios") }) { error("ağ yok") }.registerOnce())
        assertEquals(1, sent.size)
    }
}
