package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.ApproveMeetingRequest
import app.kres.shared.model.CloseMeetingRequest
import app.kres.shared.model.CreateMeetingRequest
import app.kres.shared.model.MeetingDto
import app.kres.shared.model.MeetingFollowUpDto
import app.kres.shared.model.OkResponse
import app.kres.shared.model.ProposeMeetingRequest
import app.kres.shared.model.RequestMeetingRequest
import app.kres.shared.model.SaveMeetingRecordRequest
import app.kres.shared.model.SetFollowUpDoneRequest

/**
 * Görüşme defteri. Kapsam ve gizlilik sunucudadır: personel yalnızca yetkili olduğu sınıfların görüşmelerini alır;
 * veliye notlar, kararlar ve takip maddeleri hiç gelmez.
 */
class MeetingsRepository(private val api: ApiClient) {
    private fun meeting(id: String) = mapOf("meetingId" to id)

    suspend fun list(participantId: String? = null, mine: Boolean = false): List<MeetingDto> =
        api.get(Api.meetings, query = mapOf("participantId" to participantId, "mine" to (if (mine) "true" else null)))

    suspend fun get(id: String): MeetingDto = api.get(Api.meeting, path = meeting(id))

    suspend fun pendingCount(): Int = api.get(Api.meetingPendingCount).count

    suspend fun request(participantId: String, request: RequestMeetingRequest): MeetingDto =
        api.send(Api.requestMeeting, request, path = mapOf("participantId" to participantId))

    suspend fun create(request: CreateMeetingRequest): MeetingDto = api.send(Api.createMeeting, request)

    suspend fun approve(id: String, slotId: String): MeetingDto = api.send(Api.approveMeeting, ApproveMeetingRequest(slotId), path = meeting(id))

    suspend fun propose(id: String, request: ProposeMeetingRequest): MeetingDto = api.send(Api.proposeMeeting, request, path = meeting(id))

    suspend fun reject(id: String, reason: String?): MeetingDto = api.send(Api.rejectMeeting, CloseMeetingRequest(reason), path = meeting(id))

    suspend fun accept(id: String): MeetingDto = api.send(Api.acceptMeeting, OkResponse(), path = meeting(id))

    suspend fun cancel(id: String, reason: String?): MeetingDto = api.send(Api.cancelMeeting, CloseMeetingRequest(reason), path = meeting(id))

    suspend fun markHeld(id: String): MeetingDto = api.send(Api.markMeetingHeld, OkResponse(), path = meeting(id))

    suspend fun saveRecord(id: String, request: SaveMeetingRecordRequest): MeetingDto = api.send(Api.saveMeetingRecord, request, path = meeting(id))

    suspend fun shareSummary(id: String): MeetingDto = api.send(Api.shareMeetingSummary, OkResponse(), path = meeting(id))

    suspend fun setFollowUpDone(followUpId: String, done: Boolean, meetingId: String?): MeetingFollowUpDto =
        api.send(Api.setFollowUpDone, SetFollowUpDoneRequest(done, meetingId), path = mapOf("followUpId" to followUpId))
}
