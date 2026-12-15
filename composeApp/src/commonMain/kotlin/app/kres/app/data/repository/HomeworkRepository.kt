package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.api.HomeworkApi
import app.kres.shared.model.CreateHomeworkRequest
import app.kres.shared.model.HomeworkDto
import app.kres.shared.model.ImageUploadRequest
import app.kres.shared.model.OkResponse
import app.kres.shared.model.ParticipantDto

/** Ödev takibi: personel ödev verir ve kimin yaptığını görür; veli çocuğu için "Yaptık" işaretler. */
interface HomeworkRepository {
    suspend fun list(): List<HomeworkDto>
    suspend fun detail(id: String): HomeworkDto

    /** Ödevi verir, sonra fotoğrafları sırayla yükler (her biri üç adım); son hâli döner. */
    suspend fun create(request: CreateHomeworkRequest, photos: List<PickedFile>): HomeworkDto
    suspend fun delete(id: String)

    /** Ödev verilirken "seçili çocuklar" için sınıfın çocukları. */
    suspend fun groupChildren(groupId: String): List<ParticipantDto>

    suspend fun markDone(id: String, participantId: String): HomeworkDto
    suspend fun undo(id: String, participantId: String): HomeworkDto
    suspend fun attachProof(id: String, participantId: String, file: PickedFile): HomeworkDto
}

class RemoteHomeworkRepository(private val api: ApiClient) : HomeworkRepository {
    override suspend fun list() = api.get(HomeworkApi.list)

    override suspend fun detail(id: String) = api.get(HomeworkApi.detail, path = mapOf("homeworkId" to id))

    override suspend fun create(request: CreateHomeworkRequest, photos: List<PickedFile>): HomeworkDto {
        var homework = api.send(HomeworkApi.create, request)
        photos.forEach { file ->
            val path = mapOf("homeworkId" to homework.id)
            val ticket = api.send(HomeworkApi.addPhoto, ImageUploadRequest(file.contentType, file.bytes.size.toLong()), path)
            api.upload(ticket.uploadUrl, ticket.method, ticket.headers, file.bytes, file.contentType)
            homework = api.send(HomeworkApi.completePhoto, OkResponse(), path + ("photoId" to ticket.photoId))
        }
        return homework
    }

    override suspend fun delete(id: String) {
        api.delete(HomeworkApi.delete, path = mapOf("homeworkId" to id))
    }

    override suspend fun groupChildren(groupId: String) = api.get(Api.groupParticipants, path = mapOf("groupId" to groupId))

    override suspend fun markDone(id: String, participantId: String) =
        api.send(HomeworkApi.markDone, OkResponse(), path = mapOf("homeworkId" to id, "participantId" to participantId))

    override suspend fun undo(id: String, participantId: String) =
        api.delete(HomeworkApi.undoDone, path = mapOf("homeworkId" to id, "participantId" to participantId))

    override suspend fun attachProof(id: String, participantId: String, file: PickedFile): HomeworkDto {
        val path = mapOf("homeworkId" to id, "participantId" to participantId)
        val ticket = api.send(HomeworkApi.proofPhoto, ImageUploadRequest(file.contentType, file.bytes.size.toLong()), path)
        api.upload(ticket.uploadUrl, ticket.method, ticket.headers, file.bytes, file.contentType)
        return api.send(HomeworkApi.completeProofPhoto, OkResponse(), path)
    }
}
