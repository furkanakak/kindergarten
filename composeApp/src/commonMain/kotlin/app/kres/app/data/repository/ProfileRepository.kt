package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.ImageDto
import app.kres.shared.model.ImageUploadRequest
import app.kres.shared.model.OkResponse

/**
 * Kişinin kendi profil fotoğrafı. Uç noktalar yalnızca oturumdaki kişiye yazar (sunucu hedefi kimlikten alır);
 * başkasının fotoğrafını değiştirmenin bir yolu yoktur.
 */
class ProfileRepository(private val api: ApiClient) {
    /** Üç adım: yükleme linki → dosya doğrudan depolamaya → tamamla (eski fotoğraf silinir). */
    suspend fun uploadPhoto(file: PickedFile): ImageDto {
        val ticket = api.send(Api.uploadMyPhoto, ImageUploadRequest(file.contentType, file.bytes.size.toLong()))
        api.upload(ticket.uploadUrl, ticket.method, ticket.headers, file.bytes, file.contentType)
        return api.send(Api.completeImageUpload, OkResponse(), path = mapOf("uploadId" to ticket.uploadId))
    }

    suspend fun deletePhoto() {
        api.delete(Api.deleteMyPhoto, path = emptyMap())
    }
}
