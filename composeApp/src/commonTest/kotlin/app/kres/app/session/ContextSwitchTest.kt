package app.kres.app.session

import app.kres.app.Fixtures
import app.kres.app.data.network.SessionEnd
import app.kres.app.data.repository.AuthRepository
import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.app.ui.main.pickerEntries
import app.kres.shared.model.AuthResponse
import app.kres.shared.model.BrandingDto
import app.kres.shared.model.ContextChildDto
import app.kres.shared.model.ContextDto
import app.kres.shared.model.ContextOrganizationDto
import app.kres.shared.model.InvitePreviewResponse
import app.kres.shared.model.MeResponse
import app.kres.shared.model.OrganizationDto
import app.kres.shared.model.ParticipantDto
import app.kres.shared.model.RedeemInviteRequest
import app.kres.shared.model.Role
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Çok çocuklu, çok kurumlu veli: aynı kurumdaki kardeşe geçmek yalnızca seçili çocuğu değiştirir (token ve kurum
 * aynı); başka kurumdaki çocuğa geçmek sunucudan yeni token alır, kurumun adını ve logosunu değiştirir. Renk her
 * kurumda aynıdır (sabit palet), markada renk alanı yoktur.
 */
class ContextSwitchTest {
    private val papatyaLogo = "https://cdn.test/papatya.png"
    private val laleLogo = "https://cdn.test/lale.png"

    private fun child(id: String, name: String) = ParticipantDto(id = id, groupId = "g-$id", firstName = name, lastName = "Çelik", mediaConsent = true)

    private val contexts = listOf(
        ContextDto("m-papatya", Role.GUARDIAN, ContextOrganizationDto("o-papatya", "Papatya", papatyaLogo),
            listOf(ContextChildDto("defne", "Defne", "Çelik"), ContextChildDto("kerem", "Kerem", "Çelik"))),
        ContextDto("m-lale", Role.GUARDIAN, ContextOrganizationDto("o-lale", "Lale", laleLogo),
            listOf(ContextChildDto("ece", "Ece", "Çelik"))),
    )

    private fun meFor(membership: String): MeResponse {
        val base = Fixtures.me(Role.GUARDIAN)
        val papatya = membership == "m-papatya"
        return base.copy(
            user = base.user.copy(id = membership),
            organization = OrganizationDto(
                id = if (papatya) "o-papatya" else "o-lale", name = if (papatya) "Papatya" else "Lale", kind = "kindergarten", timezone = "Europe/Istanbul",
                branding = BrandingDto(displayName = if (papatya) "Papatya" else "Lale", logoUrl = if (papatya) papatyaLogo else laleLogo, version = 1),
            ),
            children = if (papatya) listOf(child("defne", "Defne"), child("kerem", "Kerem")) else listOf(child("ece", "Ece")),
            contexts = contexts.map { it.copy(current = it.membershipId == membership) },
        )
    }

    /** Sunucu yerine: token hangi bağlamın ise `me` onu döner; geçişler sayılır. */
    private class FakeServer(private val meFor: (String) -> MeResponse) : AuthRepository {
        var membership = "m-papatya"
        val switches = mutableListOf<String>()
        override suspend fun login(email: String, password: String, audience: app.kres.shared.model.LoginAudience?) = error("kullanılmıyor")
        override suspend fun previewInvite(code: String): InvitePreviewResponse = error("kullanılmıyor")
        override suspend fun redeemInvite(request: RedeemInviteRequest): AuthResponse = error("kullanılmıyor")
        override suspend fun me() = meFor(membership)
        override suspend fun logout() {}
        override suspend fun branding(organizationId: String): BrandingDto = error("kullanılmıyor")
        override suspend fun switchContext(membershipId: String): AuthResponse {
            switches += membershipId
            membership = membershipId
            return AuthResponse("token-$membershipId", Instant.fromEpochSeconds(0), meFor(membershipId).user)
        }
        override suspend fun acceptInvite(code: String, phoneCode: String?): AuthResponse = error("kullanılmıyor")
        override suspend fun sendInvitePhoneCode(code: String): app.kres.shared.model.PhoneCodeSentResponse = error("kullanılmıyor")
        override suspend fun sendPhoneChangeCode(phone: String): app.kres.shared.model.PhoneCodeSentResponse = error("kullanılmıyor")
        override suspend fun confirmPhoneChange(code: String) = error("kullanılmıyor")
        override suspend fun sendEmailChangeCode(newEmail: String, currentPassword: String): app.kres.shared.model.EmailCodeSentResponse = error("kullanılmıyor")
        override suspend fun confirmEmailChange(code: String) = error("kullanılmıyor")
        override suspend fun pendingInvites(): List<app.kres.shared.model.PendingInviteDto> = emptyList()
        override suspend fun declineInvite(code: String) = error("kullanılmıyor")
        /** Kapanan bağlamlar listeden düşer (sunucunun açık bağlam listesi gibi). */
        val closed = mutableSetOf<String>()
        override suspend fun contexts(): List<ContextDto> = meFor(membership).contexts.filter { it.membershipId !in closed }
    }

    @Test
    fun siblingInSameOrganizationKeepsTokenAndOrganization() = runTest(UnconfinedTestDispatcher()) {
        val server = FakeServer(::meFor)
        val tokens = InMemoryTokenStore("token-m-papatya")
        val session = SessionManager(server, tokens, MutableSharedFlow<SessionEnd>(), backgroundScope)
        session.restore()
        val before = assertIs<SessionState.SignedIn>(session.state.value).access
        assertEquals("defne", before.selectedChild?.id)

        session.selectChild("m-papatya", "kerem")

        val after = assertIs<SessionState.SignedIn>(session.state.value).access
        assertEquals("kerem", after.selectedChild?.id)
        assertEquals("o-papatya", after.me.organization.id)
        assertEquals(before.me.organization.branding, after.me.organization.branding)
        assertEquals("token-m-papatya", tokens.read())
        assertTrue(server.switches.isEmpty())
    }

    @Test
    fun childInAnotherOrganizationSwitchesContextAndOrganization() = runTest(UnconfinedTestDispatcher()) {
        val server = FakeServer(::meFor)
        val tokens = InMemoryTokenStore("token-m-papatya")
        val session = SessionManager(server, tokens, MutableSharedFlow<SessionEnd>(), backgroundScope)
        session.restore()

        session.selectChild("m-lale", "ece")

        val access = assertIs<SessionState.SignedIn>(session.state.value).access
        assertEquals(listOf("m-lale"), server.switches)
        assertEquals("token-m-lale", tokens.read())
        assertEquals("o-lale", access.me.organization.id)
        assertEquals(laleLogo, access.me.organization.branding.logoUrl)
        assertEquals("Lale", access.me.organization.branding.displayName)
        assertEquals(listOf("ece"), access.children.map { it.id })
        assertEquals("ece", access.selectedChild?.id)
        assertFalse(session.switching.value)

        // Geri dönüş: Papatya'da seçilen kardeş açılır.
        session.selectChild("m-papatya", "kerem")
        val back = assertIs<SessionState.SignedIn>(session.state.value).access
        assertEquals("o-papatya", back.me.organization.id)
        assertEquals("kerem", back.selectedChild?.id)
    }

    @Test
    fun closedContextMovesToOpenOneInsteadOfSigningOut() = runTest(UnconfinedTestDispatcher()) {
        val server = FakeServer(::meFor)
        server.membership = "m-lale"
        val tokens = InMemoryTokenStore("token-m-lale")
        val expired = MutableSharedFlow<SessionEnd>()
        val session = SessionManager(server, tokens, expired, backgroundScope)
        session.restore()
        assertEquals("o-lale", assertIs<SessionState.SignedIn>(session.state.value).access.me.organization.id)

        // Lale'deki erişim kapandı (ör. çocuk ayrıldı); hesabın Papatya bağlamı açık.
        server.closed += "m-lale"
        expired.emit(SessionEnd(notice = "Bu kurumdaki erişiminiz değişti", contextClosed = true))

        val access = assertIs<SessionState.SignedIn>(session.state.value).access
        assertEquals("o-papatya", access.me.organization.id)
        assertEquals("token-m-papatya", tokens.read())
        assertEquals("Bu kurumdaki erişiminiz değişti", session.notice.value)
    }

    @Test
    fun pickerShowsSiblingsFirstAndBadgesOtherOrganization() {
        val access = Access(meFor("m-papatya"), selectedChildId = "kerem")
        val entries = pickerEntries(access)
        assertEquals(listOf("Defne", "Kerem", "Ece"), entries.map { it.label })
        assertEquals(listOf(false, false, true), entries.map { it.otherOrganization })
        assertEquals(listOf(false, true, false), entries.map { it.selected })
        assertTrue(access.showContextPicker)
        // Tek kurumda tek çocuk: seçici gizli.
        val single = Fixtures.me(Role.GUARDIAN).let { it.copy(contexts = listOf(contexts.last().copy(membershipId = it.user.id))) }
        assertFalse(Access(single).showContextPicker)
    }
}
