package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.AuthResponse
import app.kres.shared.model.BrandingDto
import app.kres.shared.model.DecideConsentRequest
import app.kres.shared.model.InvitePreviewResponse
import app.kres.shared.model.LegalDocumentDto
import app.kres.shared.model.LoginRequest
import app.kres.shared.model.MeResponse
import app.kres.shared.model.OkResponse
import app.kres.shared.model.RedeemInviteRequest
import app.kres.shared.model.AcceptInviteRequest
import app.kres.shared.model.SwitchContextRequest

/*
 * Repository'ler ekranların veriye eriştiği arayüzlerdir. Ekranlar (ViewModel'ler) yalnızca bu arayüzleri bilir;
 * verinin sunucudan mı, önbellekten mi, testte sahte bir kaynaktan mı geldiğini bilmez.
 *
 * Her dosyada önce arayüz, ardından sunucuya giden gerçek uygulaması (Remote...) durur.
 * Sahte (fake) uygulamalar yalnızca test kaynak kümesindedir: uygulama paketine hiçbir zaman girmez.
 */

interface AuthRepository {
    suspend fun login(email: String, password: String): AuthResponse
    suspend fun previewInvite(code: String): InvitePreviewResponse
    suspend fun redeemInvite(request: RedeemInviteRequest): AuthResponse
    suspend fun me(): MeResponse

    /** Aynı oturumda başka bir bağlama (kurum üyeliğine) geçer; yeni token döner. */
    suspend fun switchContext(membershipId: String): AuthResponse

    /** Girişli hesap davet kodunu kabul eder; çocuğun bağlandığı bağlama geçilmiş token döner. */
    suspend fun acceptInvite(code: String): AuthResponse

    /** Oturumu sunucuda kapatır: token o anda geçersiz olur. */
    suspend fun logout()

    /** Kuruma özel derlemede giriş ekranının markası. */
    suspend fun branding(organizationId: String): BrandingDto
}

class RemoteAuthRepository(private val api: ApiClient) : AuthRepository {
    override suspend fun login(email: String, password: String) =
        api.send(Api.login, LoginRequest(email.trim(), password))

    override suspend fun previewInvite(code: String) =
        api.get(Api.invitePreview, path = mapOf("code" to code.trim()))

    override suspend fun redeemInvite(request: RedeemInviteRequest) =
        api.send(Api.redeemInvite, request)

    override suspend fun me() = api.get(Api.me)

    override suspend fun switchContext(membershipId: String) =
        api.send(Api.switchContext, SwitchContextRequest(membershipId))

    override suspend fun acceptInvite(code: String) =
        api.send(Api.acceptInvite, AcceptInviteRequest(code.trim()))

    override suspend fun logout() {
        api.send(Api.logout, OkResponse())
    }

    override suspend fun branding(organizationId: String) =
        api.get(Api.branding, path = mapOf("organizationId" to organizationId))
}

/** KVKK aydınlatma ve açık rıza metinleri. */
interface LegalRepository {
    suspend fun documents(): List<LegalDocumentDto>
    suspend fun decide(documentId: String, accepted: Boolean): LegalDocumentDto
}

class RemoteLegalRepository(private val api: ApiClient) : LegalRepository {
    override suspend fun documents() = api.get(Api.legalDocuments)

    override suspend fun decide(documentId: String, accepted: Boolean) =
        api.send(Api.decideConsent, DecideConsentRequest(documentId, accepted))
}
