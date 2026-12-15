package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.CreatePostRequest
import app.kres.shared.model.MediaKind
import app.kres.shared.model.OkResponse
import app.kres.shared.model.PostDto
import app.kres.shared.model.PostItemRequest
import app.kres.shared.model.PostPage

/** Gönderiler: fotoğraflar ve videolar, sınıflara ya da tüm okula. */
interface MediaRepository {
    /** Sayfalı gönderiler. Veli yalnızca çocuğunun sınıfına ve tüm okula gidenleri alır (sunucu süzer). */
    suspend fun page(groupId: String?, cursor: String?, limit: Int = 20): PostPage

    /**
     * Üç adımlı yükleme: gönderiyi aç (her dosya için bilet al) → dosyaları sırayla gönder → yayınla.
     * [onProgress] her dosya bittiğinde (bitenSayısı, toplam) ile çağrılır.
     */
    suspend fun upload(
        groupIds: List<String>,
        wholeSchool: Boolean,
        files: List<PickedFile>,
        caption: String?,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): PostDto
}

/** Kullanıcının seçtiği dosya (platforma özgü seçiciden gelir, bkz. ui/media/PlatformMedia.kt). */
class PickedFile(
    val name: String,
    val contentType: String,
    val bytes: ByteArray,
) {
    val kind: MediaKind get() = if (contentType.startsWith("video/")) MediaKind.VIDEO else MediaKind.PHOTO
}

class RemoteMediaRepository(private val api: ApiClient) : MediaRepository {
    override suspend fun page(groupId: String?, cursor: String?, limit: Int) =
        api.get(Api.posts, query = mapOf("groupId" to groupId, "cursor" to cursor, "limit" to limit))

    override suspend fun upload(
        groupIds: List<String>,
        wholeSchool: Boolean,
        files: List<PickedFile>,
        caption: String?,
        onProgress: (done: Int, total: Int) -> Unit,
    ): PostDto {
        val ticket = api.send(
            Api.createPost,
            CreatePostRequest(
                groupIds = if (wholeSchool) emptyList() else groupIds,
                wholeSchool = wholeSchool,
                caption = caption,
                items = files.map { PostItemRequest(it.kind, it.contentType, it.bytes.size.toLong()) },
            ),
        )
        ticket.uploads.zip(files).forEachIndexed { index, (upload, file) ->
            api.upload(upload, file.bytes, file.contentType)
            onProgress(index + 1, files.size)
        }
        return api.send(Api.completePost, OkResponse(), path = mapOf("postId" to ticket.postId))
    }
}
