package app.kres.server.features

import app.kres.server.auth.UserPrincipal
import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.*
import java.util.UUID

/*
 * Öğretmen ↔ veli birebir mesajlaşma. Konuşma bir çocuk ve bir veli için açılır;
 * çocuğun sınıfındaki öğretmenler ve yönetici aynı konuşmayı görür (öğretmen değişse de geçmiş kaybolmaz).
 * Veliler arası mesajlaşma bilinçli olarak yok.
 */
fun ApiRegistry.messagesFeature(s: Services) {

    handle(Api.threads) {
        dbQuery {
            val rows = Threads.selectAll().where { visibleThreads(user) }.toList()
            threadDtos(user, rows).sortedByDescending { it.lastMessageAt }
        }
    }

    handle(Api.openThread) {
        val req = body
        dbQuery {
            val participantId = parseUuid(req.participantId, "participantId")
            Access.requireParticipant(user, participantId)
            val guardianId = if (user.isGuardian) user.userId else {
                val guardians = Guardianships.select(Guardianships.userId).where { Guardianships.participantId eq participantId }
                    .map { it[Guardianships.userId] }
                ensure(guardians.isNotEmpty()) { "Bu çocuğun kayıtlı velisi yok" }
                req.guardianId?.let { parseUuid(it, "guardianId") }?.also { ensure(it in guardians) { "Bu kişi çocuğun velisi değil" } }
                    ?: guardians.first()
            }
            val existing = Threads.selectAll()
                .where { (Threads.participantId eq participantId) and (Threads.guardianId eq guardianId) }.singleOrNull()
            val row = existing ?: run {
                val id = UUID.randomUUID()
                Threads.insert {
                    it[Threads.id] = id
                    it[orgId] = user.orgId
                    it[Threads.participantId] = participantId
                    it[Threads.guardianId] = guardianId
                    it[createdAt] = s.clock.now()
                }
                Threads.selectAll().where { Threads.id eq id }.single()
            }
            threadDtos(user, listOf(row)).single()
        }
    }

    handle(Api.threadMessages) {
        val threadId = pathId("threadId")
        dbQuery {
            requireThread(user, threadId)
            val rows = Messages.selectAll().where { Messages.threadId eq threadId }.orderBy(Messages.createdAt).toList()
            markRead(threadId, user.userId, s.clock.now())
            messageDtos(rows)
        }
    }

    handle(Api.sendMessage) {
        val threadId = pathId("threadId")
        val text = body.body.trim()
        ensure(text.isNotEmpty()) { "Mesaj boş olamaz" }
        ensure(text.length <= 4000) { "Mesaj en fazla 4000 karakter olabilir" }
        val (dto, recipients, childName) = dbQuery {
            val thread = requireThread(user, threadId)
            val id = UUID.randomUUID()
            val now = s.clock.now()
            Messages.insert {
                it[Messages.id] = id
                it[Messages.threadId] = threadId
                it[senderId] = user.userId
                it[Messages.body] = text
                it[createdAt] = now
            }
            markRead(threadId, user.userId, now)
            val child = Participants.selectAll().where { Participants.id eq thread[Threads.participantId] }.single()
            // Veli yazarsa sınıfın öğretmenlerine, personel yazarsa veliye bildirim gider.
            val recipients = if (user.isGuardian) Access.teacherIdsOf(child[Participants.groupId])
            else setOf(thread[Threads.guardianId])
            Triple(messageDtos(Messages.selectAll().where { Messages.id eq id }.toList()).single(), recipients - user.userId, child.participantName)
        }
        s.notifier.notify(
            recipients, NotificationType.MESSAGE, "${dto.senderName} ($childName)", dto.body.take(140),
            mapOf("threadId" to threadId.toString()),
        )
        dto
    }
}

private fun SqlExpressionBuilder.visibleThreads(user: UserPrincipal): Op<Boolean> {
    val base = Threads.orgId eq user.orgId
    return when {
        user.isGuardian -> base and (Threads.guardianId eq user.userId)
        user.isAdmin -> base
        else -> {
            val groups = Access.groupIds(user)
            base and exists(
                Participants.select(Participants.id)
                    .where { (Participants.id eq Threads.participantId) and (Participants.groupId inList groups) }
            )
        }
    }
}

private fun requireThread(user: UserPrincipal, threadId: UUID): ResultRow =
    Threads.selectAll().where { (Threads.id eq threadId) and visibleThreads(user) }.singleOrNull()
        ?: notFound("Konuşma bulunamadı")

private fun markRead(threadId: UUID, userId: UUID, at: kotlinx.datetime.Instant) {
    ThreadReads.upsert {
        it[ThreadReads.threadId] = threadId
        it[ThreadReads.userId] = userId
        it[lastReadAt] = at
    }
}

private fun threadDtos(user: UserPrincipal, rows: List<ResultRow>): List<ThreadDto> {
    if (rows.isEmpty()) return emptyList()
    val ids = rows.map { it[Threads.id] }
    val children = participantNames(rows.map { it[Threads.participantId] })
    val guardians = userNames(rows.map { it[Threads.guardianId] })
    // Konuşma başına yalnızca son mesaj ve okunmamış sayısı okunur; bütün mesajlar belleğe alınmaz.
    val lastAt = Messages.createdAt.max()
    val latestAt = Messages.select(Messages.threadId, lastAt).where { Messages.threadId inList ids }
        .groupBy(Messages.threadId).mapNotNull { row -> row[lastAt]?.let { row[Messages.threadId] to it } }.toMap()
    val latest = if (latestAt.isEmpty()) emptyMap() else
        Messages.selectAll().where { (Messages.threadId inList latestAt.keys) and (Messages.createdAt inList latestAt.values.toSet()) }
            .filter { latestAt[it[Messages.threadId]] == it[Messages.createdAt] }
            .associateBy { it[Messages.threadId] }
    val unreadCount = Messages.id.count()
    val unread = Messages.join(ThreadReads, JoinType.LEFT, Messages.threadId, ThreadReads.threadId) { ThreadReads.userId eq user.userId }
        .select(Messages.threadId, unreadCount)
        .where {
            (Messages.threadId inList ids) and (Messages.senderId neq user.userId) and
                (ThreadReads.lastReadAt.isNull() or (Messages.createdAt greater ThreadReads.lastReadAt))
        }
        .groupBy(Messages.threadId)
        .associate { it[Messages.threadId] to it[unreadCount].toInt() }
    return rows.map { t ->
        val id = t[Threads.id]
        val last = latest[id]
        ThreadDto(
            id = id.toString(),
            participantId = t[Threads.participantId].toString(),
            participantName = children[t[Threads.participantId]].orEmpty(),
            guardianId = t[Threads.guardianId].toString(),
            guardianName = guardians[t[Threads.guardianId]].orEmpty(),
            lastMessage = last?.get(Messages.body)?.take(120),
            lastMessageAt = last?.get(Messages.createdAt),
            unreadCount = unread[id] ?: 0,
        )
    }
}

private fun messageDtos(rows: List<ResultRow>): List<MessageDto> {
    val senders = Users.select(Users.id, Users.displayName, Users.role).where { Users.id inList rows.map { it[Messages.senderId] }.toSet() }
        .associateBy { it[Users.id] }
    return rows.map {
        val sender = senders.getValue(it[Messages.senderId])
        MessageDto(
            id = it[Messages.id].toString(),
            threadId = it[Messages.threadId].toString(),
            senderId = it[Messages.senderId].toString(),
            senderName = sender[Users.displayName],
            senderRole = Role.valueOf(sender[Users.role]),
            body = it[Messages.body],
            createdAt = it[Messages.createdAt],
        )
    }
}
