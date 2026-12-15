package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.ForgotPasswordRequest
import app.kres.shared.model.OkResponse
import app.kres.shared.model.PasswordResetSentResponse

/**
 * Şifre sıfırlama: oturumsuz "Şifremi unuttum" (yanıt her durumda aynıdır) ve müdürün veli profilinden velinin
 * e-postasına gönderttiği tek kullanımlık bağlantı (bağlantı personele dönmez).
 */
class PasswordResetRepository(private val api: ApiClient) {
    suspend fun forgotPassword(email: String) {
        api.send(Api.forgotPassword, ForgotPasswordRequest(email.trim().lowercase()))
    }

    suspend fun guardianPasswordReset(userId: String): PasswordResetSentResponse =
        api.send(Api.guardianPasswordReset, OkResponse(), path = mapOf("userId" to userId))
}
