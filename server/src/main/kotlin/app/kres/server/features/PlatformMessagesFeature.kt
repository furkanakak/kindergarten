package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.PlatformApi
import app.kres.shared.model.*
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNotNull
import java.util.UUID

/**
 * Platform Yönetimi ↔ kurum yöneticisi mesajlaşması. Platform bir kurum seçer, kurumun hesabı açık yöneticilerinden
 * (müdür) birini ya da birkaçını seçip yazar. Konuşma yönetici başınadır: her alıcıya ayrı konuşma açılır ya da var olanına
 * eklenir; böylece cevaplar karışmaz ve yalnızca o yönetici görür (diğer yöneticiler, personel ve veliler görmez).
 *
 * Uygulamada konuşma "Platform · Sistem mesajı" olarak görünür; yeni platform mesajı alıcıya anlık bildirimle gider
 * ([NotificationType.PLATFORM_MESSAGE]). Platform tarafına bildirim gitmez; panel okunmamış sayısını gösterir.
 *
 * Bu uçlar yalnızca konuşmanın kendisini ve yöneticinin adını / e-postasını okur: çocuk, veli ya da kurum içi başka mesaj
 * verisi yoktur. Gönderim değişiklik kaydına yazılır (metin yazılmaz, yalnızca kime gittiği).
 */
fun ApiRegistry.platformMessagesFeature(s: Services) {

    handle(PlatformApi.messageRecipients) {
        val orgId = pathId("organizationId")
        dbQuery {
            requireOrg(orgId)
            Users.select(Users.id, Users.displayName, Users.email)
                .where { (Users.orgId eq orgId) and (Users.role eq Role.ADMIN.name) and (Users.active eq true) }
                .orderBy(Users.displayName)
                .map { PlatformMessageRecipientDto(it[Users.id].toString(), it[Users.displayName], it[Users.email]) }
        }
    }

    handle(PlatformApi.platformThreads) {
        val orgId = queryId("organizationId")
        dbQuery {
            val rows = Threads.selectAll()
                .where { Threads.platformRecipientId.isNotNull() and (if (orgId != null) Threads.orgId eq orgId else Op.TRUE) }
                .toList()
            platformThreadDtos(rows).sortedByDescending { it.lastMessageAt }
        }
    }

    handle(PlatformApi.platformThread) {
        val threadId = pathId("threadId")
        dbQuery {
            val thread = requirePlatformThread(threadId)
            val now = s.clock.now()
            // Platform açınca yöneticinin mesajları görüldü olur; ekip ortak kutusunun okuma anı ilerler.
            Messages.update({ (Messages.threadId eq threadId) and Messages.seenAt.isNull() and Messages.senderId.isNotNull() }) { it[seenAt] = now }
            Threads.update({ Threads.id eq threadId }) { it[platformReadAt] = now }
            val fresh = Threads.selectAll().where { Threads.id eq thread[Threads.id] }.single()
            PlatformThreadDetailDto(platformThreadDtos(listOf(fresh)).single(), platformMessageDtos(threadId))
        }
    }

    handle(PlatformApi.sendPlatformMessage) {
        val req = body
        val text = validBody(req.body)
        val recipientIds = req.recipientIds.map { parseUuid(it, "recipientIds") }.toSet()
        ensure(recipientIds.isNotEmpty()) { "En az bir yönetici seçin" }
        ensure(recipientIds.size <= MAX_RECIPIENTS) { "Tek seferde en fazla $MAX_RECIPIENTS yöneticiye yazılabilir" }
        val (threads, notify) = dbQuery {
            val orgId = requireOrg(parseUuid(req.organizationId, "organizationId"))
            val recipients = recipientIds.map { requireRecipient(orgId, it) }
            val now = s.clock.now()
            val threadIds = recipients.map { (userId, _) ->
                val threadId = findOrOpenThread(orgId, userId, now)
                insertPlatformMessage(threadId, platform.principal.userId, text, now)
                threadId
            }
            PlatformAudit.record(now, platform.principal.userId, "message.send", orgId, "Mesaj gönderildi: ${recipients.joinToString { it.second }}")
            val rows = Threads.selectAll().where { Threads.id inList threadIds }.toList()
            platformThreadDtos(rows) to recipients.map { it.first }.zip(threadIds)
        }
        notify.forEach { (userId, threadId) -> pushToRecipient(s, userId, threadId, text) }
        threads
    }

    handle(PlatformApi.replyPlatformThread) {
        val threadId = pathId("threadId")
        val text = validBody(body.body)
        val (dto, recipient) = dbQuery {
            val thread = requirePlatformThread(threadId)
            val orgId = thread[Threads.orgId]
            val (userId, name) = requireRecipient(orgId, thread[Threads.platformRecipientId]!!)
            val now = s.clock.now()
            // Yazan platform, yöneticinin önceki mesajlarını da görmüş sayılır.
            Messages.update({ (Messages.threadId eq threadId) and Messages.seenAt.isNull() and Messages.senderId.isNotNull() }) { it[seenAt] = now }
            Threads.update({ Threads.id eq threadId }) { it[platformReadAt] = now }
            val id = insertPlatformMessage(threadId, platform.principal.userId, text, now)
            PlatformAudit.record(now, platform.principal.userId, "message.reply", orgId, "Mesaj gönderildi: $name")
            platformMessageDtos(threadId).single { it.id == id.toString() } to userId
        }
        pushToRecipient(s, recipient, threadId, text)
        dto
    }
}

private const val MAX_RECIPIENTS = 20

private fun validBody(raw: String): String {
    val text = raw.trim()
    ensure(text.isNotEmpty()) { "Mesaj boş olamaz" }
    ensure(text.length <= SendPlatformMessageRequest.MAX_LENGTH) { "Mesaj en fazla ${SendPlatformMessageRequest.MAX_LENGTH} karakter olabilir" }
    return text
}

private fun requireOrg(id: UUID): UUID {
    if (Organizations.select(Organizations.id).where { Organizations.id eq id }.empty()) notFound("Kurum bulunamadı")
    return id
}

/** Alıcı, gönderim anında bu kurumun hesabı açık yöneticisi olmalı. Dönüş: kimlik ve ad. */
private fun requireRecipient(orgId: UUID, userId: UUID): Pair<UUID, String> {
    val row = Users.select(Users.id, Users.displayName, Users.role, Users.active)
        .where { (Users.id eq userId) and (Users.orgId eq orgId) }.singleOrNull()
    // Başka kurumun ya da var olmayan kişinin varlığı sızdırılmaz; kurumdaki kişi yönetici değilse açıkça söylenir.
    if (row == null || row[Users.role] == Role.GUARDIAN.name) notFound("Yönetici bulunamadı")
    if (row[Users.role] != Role.ADMIN.name) badRequest("Yalnızca kurum yöneticisine (müdür) mesaj yazılabilir", "not_admin")
    if (!row[Users.active]) conflict("Bu yöneticinin hesabı kapalı", "recipient_inactive")
    return row[Users.id] to row[Users.displayName]
}

private fun requirePlatformThread(id: UUID): ResultRow =
    Threads.selectAll().where { (Threads.id eq id) and Threads.platformRecipientId.isNotNull() }.singleOrNull()
        ?: notFound("Konuşma bulunamadı")

private fun findOrOpenThread(orgId: UUID, recipientId: UUID, now: Instant): UUID {
    val find = { Threads.select(Threads.id).where { Threads.platformRecipientId eq recipientId }.singleOrNull()?.get(Threads.id) }
    return find() ?: run {
        // Aynı anda iki gönderim olursa benzersiz dizin ikincisini yok sayar; ikisi de aynı konuşmaya yazar.
        Threads.insertIgnore {
            it[id] = UUID.randomUUID()
            it[Threads.orgId] = orgId
            it[platformRecipientId] = recipientId
            it[createdAt] = now
        }
        find() ?: error("Konuşma açılamadı")
    }
}

private fun insertPlatformMessage(threadId: UUID, platformUserId: UUID, text: String, now: Instant): UUID {
    val id = UUID.randomUUID()
    Messages.insert {
        it[Messages.id] = id
        it[Messages.threadId] = threadId
        it[platformSenderId] = platformUserId
        it[body] = text
        it[createdAt] = now
    }
    // Platform kendi yazdığını okumuş sayılır (okunmamış sayısı yalnızca yöneticinin mesajlarını sayar).
    Threads.update({ Threads.id eq threadId }) { it[platformReadAt] = now }
    return id
}

private suspend fun pushToRecipient(s: Services, userId: UUID, threadId: UUID, text: String) =
    s.notifier.notify(
        listOf(userId), NotificationType.PLATFORM_MESSAGE, NotificationType.PLATFORM_MESSAGE.title, text.take(140),
        mapOf("threadId" to threadId.toString()),
    )

private fun platformThreadDtos(rows: List<ResultRow>): List<PlatformThreadDto> {
    if (rows.isEmpty()) return emptyList()
    val ids = rows.map { it[Threads.id] }
    val orgs = Organizations.select(Organizations.id, Organizations.name).where { Organizations.id inList rows.map { it[Threads.orgId] }.toSet() }
        .associate { it[Organizations.id] to it[Organizations.name] }
    val recipients = Users.select(Users.id, Users.displayName, Users.email, Users.role, Users.active)
        .where { Users.id inList rows.mapNotNull { it[Threads.platformRecipientId] }.toSet() }
        .associateBy { it[Users.id] }
    val messages = Messages.select(Messages.threadId, Messages.senderId, Messages.body, Messages.createdAt)
        .where { Messages.threadId inList ids }.orderBy(Messages.createdAt).groupBy { it[Messages.threadId] }
    return rows.map { t ->
        val id = t[Threads.id]
        val list = messages[id].orEmpty()
        val last = list.lastOrNull()
        val readAt = t[Threads.platformReadAt]
        val recipient = recipients.getValue(t[Threads.platformRecipientId]!!)
        PlatformThreadDto(
            id = id.toString(),
            organizationId = t[Threads.orgId].toString(),
            organizationName = orgs[t[Threads.orgId]].orEmpty(),
            recipientId = recipient[Users.id].toString(),
            recipientName = recipient[Users.displayName],
            recipientEmail = recipient[Users.email],
            recipientActive = recipient[Users.active] && recipient[Users.role] == Role.ADMIN.name,
            lastMessage = last?.get(Messages.body)?.take(120),
            lastMessageAt = last?.get(Messages.createdAt),
            lastFromPlatform = last != null && last[Messages.senderId] == null,
            unreadCount = list.count { m -> m[Messages.senderId] != null && (readAt == null || m[Messages.createdAt] > readAt) },
        )
    }
}

private fun platformMessageDtos(threadId: UUID): List<PlatformMessageDto> {
    val rows = Messages.selectAll().where { Messages.threadId eq threadId }.orderBy(Messages.createdAt).toList()
    val users = Users.select(Users.id, Users.displayName).where { Users.id inList rows.mapNotNull { it[Messages.senderId] }.toSet() }
        .associate { it[Users.id] to it[Users.displayName] }
    val staff = PlatformUsers.select(PlatformUsers.id, PlatformUsers.displayName)
        .where { PlatformUsers.id inList rows.mapNotNull { it[Messages.platformSenderId] }.toSet() }
        .associate { it[PlatformUsers.id] to it[PlatformUsers.displayName] }
    return rows.map {
        val fromPlatform = it[Messages.senderId] == null
        PlatformMessageDto(
            id = it[Messages.id].toString(),
            threadId = threadId.toString(),
            fromPlatform = fromPlatform,
            senderName = if (fromPlatform) staff[it[Messages.platformSenderId]].orEmpty() else users[it[Messages.senderId]].orEmpty(),
            body = it[Messages.body],
            createdAt = it[Messages.createdAt],
            seenAt = it[Messages.seenAt],
        )
    }
}
