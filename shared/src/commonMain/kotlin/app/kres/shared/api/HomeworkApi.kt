package app.kres.shared.api

import app.kres.shared.model.AccessRules.ALL_STAFF
import app.kres.shared.model.CreateHomeworkRequest
import app.kres.shared.model.Feature
import app.kres.shared.model.HomeworkDto
import app.kres.shared.model.HomeworkUploadTicket
import app.kres.shared.model.ImageUploadRequest
import app.kres.shared.model.OkResponse
import app.kres.shared.model.Role
import kotlinx.serialization.serializer

/*
 * Ödev takibi uç noktaları (bkz. model/Homework.kt). [Api.organization] listesine [HomeworkApi.all] ile katılır.
 *
 * Yetki: kurumda HOMEWORK modülü açık olmalı. Personelde HOMEWORK modülü (müdür ve öğretmende her zaman açık; yalnız
 * muhasebe / yalnız servis olan kişiye müdür açabilir) ve sınıf kapsamı (Access.requireStaffGroup) aranır. Veli
 * yalnızca kendi çocuğunun hedeflendiği ödevleri görür ve yalnızca kendi çocuğunu işaretler.
 */

private const val TAG = "Ödev"
private val GUARDIAN_ONLY = setOf(Role.GUARDIAN)

private inline fun <reified Res> read(path: String, summary: String, query: List<QueryParam> = emptyList()) =
    Endpoint<Nothing, Res>(HttpVerb.GET, path, null, serializer<Res>(), TAG, summary, feature = Feature.HOMEWORK, query = query)

private inline fun <reified Req : Any, reified Res : Any> write(method: HttpVerb, path: String, summary: String, roles: Set<Role>) =
    Endpoint(method, path, serializer<Req>(), serializer<Res>(), TAG, summary, roles = roles, feature = Feature.HOMEWORK)

private inline fun <reified Res : Any> remove(path: String, summary: String, roles: Set<Role>) =
    Endpoint<Nothing, Res>(HttpVerb.DELETE, path, null, serializer<Res>(), TAG, summary, roles = roles, feature = Feature.HOMEWORK)

object HomeworkApi {
    val list = read<List<HomeworkDto>>(
        "/api/homework", "Ödevler, yeniden eskiye (personel: kapsamındaki sınıflar; veli: yalnız kendi çocuklarına verilenler)",
        query = listOf(QueryParam("groupId", description = "Yalnızca bu sınıfın ödevleri (personel)")),
    )
    val detail = read<HomeworkDto>("/api/homework/{homeworkId}", "Ödev ayrıntısı: fotoğraflar ve çocuk çocuk yaptı / henüz yapmadı")
    val create = write<CreateHomeworkRequest, HomeworkDto>(
        HttpVerb.POST, "/api/homework", "Ödev ver: sınıfa ya da sınıftan seçilen çocuklara; hedef çocukların velilerine bildirim", ALL_STAFF,
    )
    val delete = remove<OkResponse>("/api/homework/{homeworkId}", "Ödevi sil (veren ya da sınıf personeli); fotoğrafları da silinir", ALL_STAFF)
    val addPhoto = write<ImageUploadRequest, HomeworkUploadTicket>(
        HttpVerb.POST, "/api/homework/{homeworkId}/photos", "Ödeve fotoğraf için süreli yükleme linki", ALL_STAFF,
    )
    val completePhoto = write<OkResponse, HomeworkDto>(
        HttpVerb.POST, "/api/homework/{homeworkId}/photos/{photoId}/complete", "Fotoğraf yüklendi: boyutu denetle ve ödevde göster", ALL_STAFF,
    )
    val deletePhoto = remove<HomeworkDto>("/api/homework/{homeworkId}/photos/{photoId}", "Ödevin fotoğrafını kaldır", ALL_STAFF)
    val markDone = write<OkResponse, HomeworkDto>(
        HttpVerb.PUT, "/api/homework/{homeworkId}/children/{participantId}/done", "Veli: çocuğu için \"Yaptık\" (tekrar çağrılabilir)", GUARDIAN_ONLY,
    )
    val undoDone = remove<HomeworkDto>(
        "/api/homework/{homeworkId}/children/{participantId}/done", "Veli: \"Yaptık\" işaretini geri al (eklediği fotoğraf da silinir)", GUARDIAN_ONLY,
    )
    val proofPhoto = write<ImageUploadRequest, HomeworkUploadTicket>(
        HttpVerb.POST, "/api/homework/{homeworkId}/children/{participantId}/photo", "Veli: \"Yaptık\" fotoğrafı için süreli yükleme linki (önce işaretlenmeli)", GUARDIAN_ONLY,
    )
    val completeProofPhoto = write<OkResponse, HomeworkDto>(
        HttpVerb.POST, "/api/homework/{homeworkId}/children/{participantId}/photo/complete", "Veli: fotoğraf yüklendi; öncekinin yerine geçer", GUARDIAN_ONLY,
    )

    val all: List<Endpoint<*, *>> = listOf(list, detail, create, delete, addPhoto, completePhoto, deletePhoto, markDone, undoDone, proofPhoto, completeProofPhoto)
}
