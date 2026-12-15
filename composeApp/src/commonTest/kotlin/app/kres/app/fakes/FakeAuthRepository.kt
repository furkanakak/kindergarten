package app.kres.app.fakes

import app.kres.app.Fixtures
import app.kres.app.data.repository.AuthRepository
import app.kres.shared.model.AuthResponse
import app.kres.shared.model.BrandingDto
import app.kres.shared.model.ContextDto
import app.kres.shared.model.InvitePreviewResponse
import app.kres.shared.model.LoginAudience
import app.kres.shared.model.MeResponse
import app.kres.shared.model.PendingInviteDto
import app.kres.shared.model.PhoneCodeSentResponse
import app.kres.shared.model.EmailCodeSentResponse
import app.kres.shared.model.RedeemInviteRequest
import app.kres.shared.model.Role
import kotlinx.datetime.Instant

/**
 * Testler için ayarlanabilir oturum kaynağı: her çağrı kaydedilir, cevabı alanlardan gelir. Bir alan hata fırlatırsa
 * (ör. `login = { throw ApiException(...) }`) ViewModel'in hata yolu denenir. Yalnızca test kaynak kümesindedir.
 */
class FakeAuthRepository(
    var me: () -> MeResponse = { Fixtures.me(Role.GUARDIAN) },
    var login: (email: String, password: String) -> AuthResponse = { _, _ -> auth() },
    var preview: (code: String) -> InvitePreviewResponse = { error("previewInvite beklenmiyordu") },
    var redeem: (RedeemInviteRequest) -> AuthResponse = { auth() },
    var accept: (code: String, phoneCode: String?) -> AuthResponse = { _, _ -> auth() },
    var invitePhoneCode: (code: String) -> PhoneCodeSentResponse = { PhoneCodeSentResponse("+90 5•• ••• •• 33", EXPIRES) },
    var phoneChangeCode: (phone: String) -> PhoneCodeSentResponse = { PhoneCodeSentResponse("+90 5•• ••• •• 44", EXPIRES) },
    var confirmPhone: (code: String) -> Unit = {},
) : AuthRepository {
    val calls = mutableListOf<String>()

    override suspend fun login(email: String, password: String, audience: LoginAudience?): AuthResponse {
        calls += "login:$email"
        return login.invoke(email, password)
    }

    override suspend fun previewInvite(code: String): InvitePreviewResponse {
        calls += "preview:$code"
        return preview.invoke(code)
    }

    override suspend fun redeemInvite(request: RedeemInviteRequest): AuthResponse {
        calls += "redeem:${request.code}"
        return redeem.invoke(request)
    }

    override suspend fun me(): MeResponse = me.invoke()
    override suspend fun contexts(): List<ContextDto> = emptyList()
    override suspend fun switchContext(membershipId: String): AuthResponse = auth()

    override suspend fun acceptInvite(code: String, phoneCode: String?): AuthResponse {
        calls += "accept:$code:$phoneCode"
        return accept.invoke(code, phoneCode)
    }

    override suspend fun pendingInvites(): List<PendingInviteDto> = emptyList()
    override suspend fun declineInvite(code: String) {
        calls += "decline:$code"
    }

    override suspend fun sendInvitePhoneCode(code: String): PhoneCodeSentResponse {
        calls += "invitePhoneCode:$code"
        return invitePhoneCode.invoke(code)
    }

    override suspend fun sendPhoneChangeCode(phone: String): PhoneCodeSentResponse {
        calls += "phoneChangeCode:$phone"
        return phoneChangeCode.invoke(phone)
    }

    override suspend fun confirmPhoneChange(code: String) {
        calls += "confirmPhone:$code"
        confirmPhone.invoke(code)
    }

    override suspend fun sendEmailChangeCode(newEmail: String, currentPassword: String): EmailCodeSentResponse {
        calls += "emailChangeCode:$newEmail"
        return EmailCodeSentResponse("y***@ornek.test", EXPIRES)
    }

    override suspend fun confirmEmailChange(code: String) {
        calls += "confirmEmail:$code"
    }

    override suspend fun logout() {
        calls += "logout"
    }

    override suspend fun branding(organizationId: String): BrandingDto = Fixtures.me(Role.GUARDIAN).organization.branding

    companion object {
        val EXPIRES: Instant = Instant.parse("2026-12-14T10:00:00Z")
        fun auth(token: String = "yeni-token") = AuthResponse(token, EXPIRES, Fixtures.me(Role.GUARDIAN).user)
    }
}
