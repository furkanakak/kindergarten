package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.GuardianSummaryDto
import app.kres.shared.model.ParticipantDetailDto
import app.kres.shared.model.PickupPersonDto

/**
 * Personelin kişi ekranları: veli listesi, veli ve çocuk ayrıntısı, teslim alabilecek kişiler. Kapsam sunucudadır:
 * personel yalnızca görebildiği çocukların velilerini ve yalnız o çocukları alır (servis yalnız rotasındakileri).
 */
class PeopleRepository(private val api: ApiClient) {
    suspend fun guardians(): List<GuardianSummaryDto> = api.get(Api.guardians)

    suspend fun guardian(userId: String): GuardianSummaryDto = api.get(Api.guardian, path = mapOf("userId" to userId))

    suspend fun child(participantId: String): ParticipantDetailDto = api.get(Api.participant, path = mapOf("participantId" to participantId))

    suspend fun pickupPeople(participantId: String): List<PickupPersonDto> =
        api.get(Api.pickupPeople, path = mapOf("participantId" to participantId))
}
