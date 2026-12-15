package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.GuardianSummaryDto
import app.kres.shared.model.InviteDto
import app.kres.shared.model.ResendInviteRequest
import app.kres.shared.model.ParticipantDetailDto
import app.kres.shared.model.PickupPersonDto
import app.kres.shared.model.PickupPlanDto
import app.kres.shared.model.PickupPlanRequest
import app.kres.shared.model.SavePickupPersonRequest

/**
 * Personelin kişi ekranları: veli listesi, veli ve çocuk ayrıntısı, teslim alabilecek kişiler. Kapsam sunucudadır:
 * personel yalnızca görebildiği çocukların velilerini ve yalnız o çocukları alır (servis yalnız rotasındakileri).
 */
class PeopleRepository(private val api: ApiClient) {
    suspend fun guardians(): List<GuardianSummaryDto> = api.get(Api.guardians)

    suspend fun guardian(userId: String): GuardianSummaryDto = api.get(Api.guardian, path = mapOf("userId" to userId))

    /** Hesabı kapatılmış veliye yeni, tek kullanımlık davet linki (yalnızca müdür); önceki link geçersiz olur. */
    suspend fun inviteGuardian(userId: String, sendSms: Boolean = false): InviteDto =
        api.send(Api.guardianInvite, ResendInviteRequest(sendSms = sendSms), path = mapOf("userId" to userId))

    suspend fun child(participantId: String): ParticipantDetailDto = api.get(Api.participant, path = mapOf("participantId" to participantId))

    suspend fun pickupPeople(participantId: String): List<PickupPersonDto> =
        api.get(Api.pickupPeople, path = mapOf("participantId" to participantId))

    /** Veli ya da sınıf personeli teslim alabilecek kişi ekler. */
    suspend fun addPickupPerson(participantId: String, request: SavePickupPersonRequest): PickupPersonDto =
        api.send(Api.addPickupPerson, request, path = mapOf("participantId" to participantId))

    /** Velinin bugünkü teslim planı ("bugün kim alacak?"); yoksa null. */
    suspend fun pickupPlan(participantId: String): PickupPlanDto? =
        api.get(Api.pickupPlan, path = mapOf("participantId" to participantId))

    /** Veli bugünkü planı kaydeder; aynı gün yeniden seçilince üzerine yazılır. */
    suspend fun savePickupPlan(participantId: String, request: PickupPlanRequest): PickupPlanDto =
        api.send(Api.savePickupPlan, request, path = mapOf("participantId" to participantId))

    /** Sınıfın bugünkü teslim planları (personel). */
    suspend fun groupPickupPlans(groupId: String): List<PickupPlanDto> =
        api.get(Api.groupPickupPlans, path = mapOf("groupId" to groupId))
}
