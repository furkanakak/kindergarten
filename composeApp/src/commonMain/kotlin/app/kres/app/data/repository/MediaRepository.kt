package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.CreateUploadRequest
import app.kres.shared.model.MediaDto
import app.kres.shared.model.MediaKind
import app.kres.shared.model.MediaPage
import app.kres.shared.model.OkResponse

/** Etkinlik fotoğrafları ve videoları. */
interface MediaRepository {
    /** Sayfalı akış. Veli yalnızca kendi çocuğunun etiketli olduğu medyayı alır (sunucu süzer). */
    suspend fun page(groupId: String?, cursor: String?, limit: Int = 24): MediaPage

    /** Üç adımlı yükleme: bilet al → dosyayı gönder → tamamlandı bildir. */
    suspend fun upload(
        groupId: String,
        file: PickedFile,
        caption: String?,
        participantIds: List<String>,
    ): MediaDto
}

/** Kullanıcının seçtiği dosya (platforma özgü seçiciden gelir, bkz. ui/media/MediaPicker.kt). */
class PickedFile(
    val name: String,
    val contentType: String,
    val bytes: ByteArray,
) {
    val kind: MediaKind get() = if (contentType.startsWith("video/")) MediaKind.VIDEO else MediaKind.PHOTO
}

class RemoteMediaRepository(private val api: ApiClient) : MediaRepository {
    override suspend fun page(groupId: String?, cursor: String?, limit: Int) =
        api.get(Api.media, query = mapOf("groupId" to groupId, "cursor" to cursor, "limit" to limit))

    override suspend fun upload(
        groupId: String,
        file: PickedFile,
        caption: String?,
        participantIds: List<String>,
    ): MediaDto {
        val ticket = api.send(
            Api.createUpload,
            CreateUploadRequest(
                groupId = groupId,
                kind = file.kind,
                contentType = file.contentType,
                sizeBytes = file.bytes.size.toLong(),
                caption = caption,
                participantIds = participantIds,
            ),
        )
        api.upload(ticket, file.bytes, file.contentType)
        return api.send(Api.completeUpload, OkResponse(), path = mapOf("mediaId" to ticket.mediaId))
    }
}
