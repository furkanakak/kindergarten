package app.kres.app.data.repository

import app.kres.app.data.network.ApiClient
import app.kres.shared.api.Api
import app.kres.shared.model.GuardianLinkDto
import app.kres.shared.model.MessageDto
import app.kres.shared.model.OpenDirectThreadRequest
import app.kres.shared.model.OpenThreadRequest
import app.kres.shared.model.SendMessageRequest
import app.kres.shared.model.ThreadDto

/**
 * Öğretmen ↔ veli birebir mesajlaşma. Konuşma bir çocuk ve bir veli içindir; çocuğun sınıfındaki öğretmenler ve
 * yönetici aynı konuşmayı görür. Veliler arası mesaj yoktur (sunucu kuralı).
 */
interface MessagesRepository {
    suspend fun threads(): List<ThreadDto>

    /** Konuşmayı açar ya da var olanı getirir. Veli [guardianId] vermez; personel hangi veliye yazdığını seçer. */
    suspend fun open(participantId: String, guardianId: String? = null): ThreadDto

    /** Personelin başka bir personelle birebir konuşmasını açar ya da var olanı getirir. */
    suspend fun openDirect(userId: String): ThreadDto

    /** Mesajlar, eskiden yeniye. Okumak konuşmayı okundu işaretler. */
    suspend fun messages(threadId: String): List<MessageDto>
    suspend fun send(threadId: String, body: String): MessageDto

    /** Personelin yazabileceği veliler (çocuğun ayrıntısından). */
    suspend fun guardiansOf(participantId: String): List<GuardianLinkDto>

    /**
     * Platform Yönetimi'nin yöneticiye konuşmaları. Mesajlar modülüne bağlı değil: modül kapalıyken de alıcı yönetici
     * görür, okur (görüldü yazılır) ve cevaplar.
     */
    suspend fun platformThreads(): List<ThreadDto>
    suspend fun platformMessages(threadId: String): List<MessageDto>
    suspend fun replyPlatform(threadId: String, body: String): MessageDto
}

class RemoteMessagesRepository(private val api: ApiClient) : MessagesRepository {
    override suspend fun threads() = api.get(Api.threads)

    override suspend fun open(participantId: String, guardianId: String?) =
        api.send(Api.openThread, OpenThreadRequest(participantId, guardianId))

    override suspend fun openDirect(userId: String) = api.send(Api.openDirectThread, OpenDirectThreadRequest(userId))

    override suspend fun messages(threadId: String) = api.get(Api.threadMessages, path = thread(threadId))

    override suspend fun send(threadId: String, body: String) =
        api.send(Api.sendMessage, SendMessageRequest(body), path = thread(threadId))

    override suspend fun guardiansOf(participantId: String) =
        api.get(Api.participant, path = mapOf("participantId" to participantId)).guardians

    override suspend fun platformThreads() = api.get(Api.platformInbox)

    override suspend fun platformMessages(threadId: String) = api.get(Api.platformInboxMessages, path = thread(threadId))

    override suspend fun replyPlatform(threadId: String, body: String) =
        api.send(Api.replyPlatformInbox, SendMessageRequest(body), path = thread(threadId))

    private fun thread(id: String) = mapOf("threadId" to id)
}
