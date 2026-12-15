package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.AnnouncementDto
import app.kres.shared.model.AnnouncementReadReportDto
import app.kres.shared.model.ConsentDecision
import app.kres.shared.model.ConsentDto
import app.kres.shared.model.ConsentRequest
import app.kres.shared.model.CreateAnnouncementRequest
import app.kres.shared.model.CreateEventRequest
import app.kres.shared.model.CreatePollRequest
import app.kres.shared.model.EventDto
import app.kres.shared.model.MenuDayDto
import app.kres.shared.model.OkResponse
import app.kres.shared.model.PollDto
import app.kres.shared.model.PollVotersDto
import app.kres.shared.model.UpsertMenuRequest
import app.kres.shared.model.VoteRequest
import kotlinx.datetime.LocalDate

/** Kurumla veliler arasındaki paylaşımlar: duyuru, etkinlik takvimi, anket, yemek listesi. */
interface CommunityRepository {
    suspend fun announcements(): List<AnnouncementDto>
    suspend fun createAnnouncement(request: CreateAnnouncementRequest): AnnouncementDto

    /** Veli duyuruyu gördü (sunucuda tek kayıt; tekrarı zararsız). Duyuru okundu özelliğini kullanmayan sahte depolar için boş. */
    suspend fun markAnnouncementSeen(announcementId: String) {}

    /** Personel: okundu raporu (Gördü / Henüz görmedi). */
    suspend fun announcementReads(announcementId: String): AnnouncementReadReportDto =
        throw UnsupportedOperationException("announcementReads")

    suspend fun events(from: LocalDate, to: LocalDate): List<EventDto>
    suspend fun createEvent(request: CreateEventRequest): EventDto
    suspend fun decideEventConsent(eventId: String, participantId: String, decision: ConsentDecision): ConsentDto

    /** Personel: izin formunun çocuk çocuk durumu (karar vermemiş çocuk da listede, kararı boş). */
    suspend fun eventConsents(eventId: String): List<ConsentDto> =
        throw UnsupportedOperationException("eventConsents")

    suspend fun polls(): List<PollDto>
    suspend fun createPoll(request: CreatePollRequest): PollDto
    suspend fun vote(pollId: String, optionIds: List<String>): PollDto
    /** Personel: seçenek başına oy veren veliler (anonim ankette sunucu 403 `poll_anonymous` döner). */
    suspend fun pollVoters(pollId: String): PollVotersDto

    /** [month] "2026-12" biçiminde. */
    suspend fun menus(month: String): List<MenuDayDto>
    suspend fun saveMenus(days: List<MenuDayDto>): List<MenuDayDto>
}

class RemoteCommunityRepository(private val api: ApiClient) : CommunityRepository {
    override suspend fun announcements() = api.get(Api.announcements)

    override suspend fun createAnnouncement(request: CreateAnnouncementRequest) =
        api.send(Api.createAnnouncement, request)

    override suspend fun markAnnouncementSeen(announcementId: String) {
        api.send(Api.markAnnouncementSeen, OkResponse(), path = mapOf("announcementId" to announcementId))
    }

    override suspend fun announcementReads(announcementId: String) =
        api.get(Api.announcementReads, path = mapOf("announcementId" to announcementId))

    override suspend fun events(from: LocalDate, to: LocalDate) =
        api.get(Api.events, query = mapOf("from" to from, "to" to to))

    override suspend fun createEvent(request: CreateEventRequest) = api.send(Api.createEvent, request)

    override suspend fun decideEventConsent(eventId: String, participantId: String, decision: ConsentDecision) =
        api.send(Api.giveConsent, ConsentRequest(participantId, decision), path = mapOf("eventId" to eventId))

    override suspend fun eventConsents(eventId: String) = api.get(Api.eventConsents, path = mapOf("eventId" to eventId))

    override suspend fun polls() = api.get(Api.polls)

    override suspend fun createPoll(request: CreatePollRequest) = api.send(Api.createPoll, request)

    override suspend fun vote(pollId: String, optionIds: List<String>) =
        api.send(Api.vote, VoteRequest(optionIds), path = mapOf("pollId" to pollId))

    override suspend fun pollVoters(pollId: String) = api.get(Api.pollVoters, path = mapOf("pollId" to pollId))

    override suspend fun menus(month: String) = api.get(Api.menus, query = mapOf("month" to month))

    override suspend fun saveMenus(days: List<MenuDayDto>) = api.send(Api.upsertMenus, UpsertMenuRequest(days))
}
