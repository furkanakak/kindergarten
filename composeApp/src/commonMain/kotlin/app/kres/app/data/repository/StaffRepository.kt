package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.StaffAccessEventDto
import app.kres.shared.model.StaffMemberDto
import app.kres.shared.model.StaffStatusRequest
import app.kres.shared.model.UpdateStaffRequest

/**
 * Personel listesi, sistemden çıkarma / geri açma ve yetki değişiklik kaydı. "Personel yönetimi" izni ister
 * (yönetici varsayılan olarak sahiptir). Kurallar sunucudadır: yönetici olmayan yönetici hesabına dokunamaz,
 * kurumda en az bir yönetici kalır, kimse kendini çıkaramaz.
 */
interface StaffRepository {
    suspend fun staff(): List<StaffMemberDto>
    /** Ad, e-posta, telefon ve sınıflar (rol ve izinler istekte olduğu gibi geri gönderilir). */
    suspend fun update(userId: String, request: UpdateStaffRequest): StaffMemberDto
    suspend fun deactivate(userId: String, reason: String?): StaffMemberDto
    suspend fun reactivate(userId: String): StaffMemberDto
    suspend fun accessLog(): List<StaffAccessEventDto>
}

class RemoteStaffRepository(private val api: ApiClient) : StaffRepository {
    override suspend fun staff() = api.get(Api.staff)

    override suspend fun update(userId: String, request: UpdateStaffRequest) =
        api.send(Api.updateStaff, request, path = user(userId))

    override suspend fun deactivate(userId: String, reason: String?) =
        api.send(Api.deactivateStaff, StaffStatusRequest(reason), path = user(userId))

    override suspend fun reactivate(userId: String) =
        api.send(Api.reactivateStaff, StaffStatusRequest(), path = user(userId))

    override suspend fun accessLog() = api.get(Api.staffAccessLog)

    private fun user(id: String) = mapOf("userId" to id)
}
