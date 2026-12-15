package app.kres.app.session

import app.kres.app.Fixtures
import app.kres.app.data.network.ApiException
import app.kres.app.data.network.SessionEnd
import app.kres.app.data.repository.AuthRepository
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.shared.model.AuthResponse
import app.kres.shared.model.BrandingDto
import app.kres.shared.model.InvitePreviewResponse
import app.kres.shared.model.MeResponse
import app.kres.shared.model.RedeemInviteRequest
import app.kres.shared.model.Role
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionManagerTest {
    /** `me()` cevabını testin belirlediği sahte oturum kaynağı. */
    private class FakeAuth(var me: () -> MeResponse) : AuthRepository {
        override suspend fun login(email: String, password: String, audience: app.kres.shared.model.LoginAudience?) =
            AuthResponse("yeni-token", Instant.fromEpochSeconds(0), me().user)
        override suspend fun previewInvite(code: String): InvitePreviewResponse = error("kullanılmıyor")
        override suspend fun redeemInvite(request: RedeemInviteRequest): AuthResponse = error("kullanılmıyor")
        override suspend fun me(): MeResponse = me.invoke()
        override suspend fun branding(organizationId: String): BrandingDto = error("kullanılmıyor")
        override suspend fun switchContext(membershipId: String): AuthResponse = error("kullanılmıyor")
        override suspend fun acceptInvite(code: String, phoneCode: String?): AuthResponse = error("kullanılmıyor")
        override suspend fun sendInvitePhoneCode(code: String): app.kres.shared.model.PhoneCodeSentResponse = error("kullanılmıyor")
        override suspend fun sendPhoneChangeCode(phone: String): app.kres.shared.model.PhoneCodeSentResponse = error("kullanılmıyor")
        override suspend fun confirmPhoneChange(code: String) = error("kullanılmıyor")
        override suspend fun sendEmailChangeCode(newEmail: String, currentPassword: String): app.kres.shared.model.EmailCodeSentResponse = error("kullanılmıyor")
        override suspend fun confirmEmailChange(code: String) = error("kullanılmıyor")
        override suspend fun pendingInvites(): List<app.kres.shared.model.PendingInviteDto> = emptyList()
        override suspend fun declineInvite(code: String) = error("kullanılmıyor")
        override suspend fun contexts(): List<app.kres.shared.model.ContextDto> = error("kullanılmıyor")
        var logouts = 0
        override suspend fun logout() {
            logouts++
        }
    }

    private fun TestScope.manager(token: String?, auth: FakeAuth, expired: MutableSharedFlow<SessionEnd> = MutableSharedFlow()) =
        InMemoryTokenStore(token).let { tokens ->
            tokens to SessionManager(auth, tokens, expired, backgroundScope)
        }

    @Test
    fun withoutStoredTokenUserIsSignedOut() = runTest {
        val (_, session) = manager(token = null, auth = FakeAuth { Fixtures.me(Role.GUARDIAN) })
        session.restore()
        assertEquals(SessionState.SignedOut, session.state.value)
    }

    @Test
    fun storedTokenRestoresSessionAndConsentFlag() = runTest {
        val (_, session) = manager(token = "t", auth = FakeAuth { Fixtures.me(Role.GUARDIAN, consentRequired = true) })
        session.restore()
        val state = assertIs<SessionState.SignedIn>(session.state.value)
        assertTrue(state.needsConsent)
    }

    @Test
    fun rejectedTokenIsClearedOnRestore() = runTest {
        val (tokens, session) = manager(token = "eski", auth = FakeAuth { throw ApiException(401, "unauthorized", "Oturum süresi doldu") })
        session.restore()
        assertEquals(SessionState.SignedOut, session.state.value)
        assertNull(tokens.read())
    }

    @Test
    fun serverDownKeepsTokenAndOffersRetry() = runTest {
        val (tokens, session) = manager(token = "t", auth = FakeAuth { throw ApiException(0, ApiException.NETWORK, "Sunucuya ulaşılamadı") })
        session.restore()
        assertIs<SessionState.Unreachable>(session.state.value)
        assertEquals("t", tokens.read())
    }

    @Test
    fun expiredSessionSignalSignsUserOut() = runTest(UnconfinedTestDispatcher()) {
        val expired = MutableSharedFlow<SessionEnd>()
        val (tokens, session) = manager(token = "t", auth = FakeAuth { Fixtures.me(Role.TEACHER) }, expired = expired)
        session.restore()
        assertIs<SessionState.SignedIn>(session.state.value)

        expired.emit(SessionEnd(notice = null))

        assertEquals(SessionState.SignedOut, session.state.value)
        assertNull(tokens.read())
        assertNull(session.notice.value)
    }

    @Test
    fun suspendedOrganizationSignsOutWithNotice() = runTest(UnconfinedTestDispatcher()) {
        val expired = MutableSharedFlow<SessionEnd>()
        val (tokens, session) = manager(token = "t", auth = FakeAuth { Fixtures.me(Role.TEACHER) }, expired = expired)
        session.restore()

        expired.emit(SessionEnd(notice = "Kurumunuzun hesabı askıya alındı"))

        assertEquals(SessionState.SignedOut, session.state.value)
        assertNull(tokens.read())
        assertEquals("Kurumunuzun hesabı askıya alındı", session.notice.value)
    }

    @Test
    fun signOutClosesSessionOnServerToo() = runTest(UnconfinedTestDispatcher()) {
        val auth = FakeAuth { Fixtures.me(Role.GUARDIAN) }
        val (tokens, session) = manager(token = "t", auth = auth)
        session.restore()

        session.signOut()

        assertEquals(1, auth.logouts)
        assertEquals(SessionState.SignedOut, session.state.value)
        assertNull(tokens.read())
    }
}
