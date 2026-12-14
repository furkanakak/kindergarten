package app.kres.server.features

import app.kres.server.auth.UserPrincipal
import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.*
import java.util.UUID

/*
 * Personel ↔ veli mesajlaşma. Konuşma bir çocuk ve bir veli için açılır:
 * - Sınıf konuşması: çocuğun sınıfındaki öğretmenler ve müdür aynı konuşmayı görür (öğretmen değişse de geçmiş kalır).
 * - Birebir konuşma: muhasebe ya da servis görevlisi ile veli arasında. Sınıf konuşmasının bakım içeriği bu kişilere
 *   açılmaz; müdür birebir konuşmaları da görür.
 * Veliler arası mesajlaşma bilinçli olarak yok.
 */
fun ApiRegistry.messagesFeature(s: Services) {

    handle(Api.threads) {
        dbQuery {
            val rows = Threads.selectAll().where { visibleThreads(context) }.toList()
            threadDtos(user, rows).sortedByDescending { it.lastMessageAt }
        }
    }

    handle(Api.openThread) {
        val req = body
        dbQuery {
            val participantId = parseUuid(req.participantId, "participantId")
            Access.requireParticipant(context, participantId)
            val staffId = channelStaffId(context, req.staffId, participantId)
            val guardianId = if (user.isGuardian) user.userId else {
                // Varsayılan olarak hesabı açık bir veli seçilir.
                val guardians = Guardianships.join(Users, JoinType.INNER, Guardianships.userId, Users.id)
                    .select(Guardianships.userId, Users.active).where { Guardianships.participantId eq participantId }
                    .sortedByDescending { it[Users.active] }.map { it[Guardianships.userId] }
                ensure(guardians.isNotEmpty()) { "Bu çocuğun kayıtlı velisi yok" }
                req.guardianId?.let { parseUuid(it, "guardianId") }?.also { ensure(it in guardians) { "Bu kişi çocuğun velisi değil" } }
                    ?: guardians.first()
            }
            val existing = Threads.selectAll()
                .where {
                    (Threads.participantId eq participantId) and (Threads.guardianId eq guardianId) and
                        (if (staffId == null) Threads.staffUserId.isNull() else Threads.staffUserId eq staffId)
                }.singleOrNull()
            val row = existing ?: run {
                val id = UUID.randomUUID()
                Threads.insert {
                    it[Threads.id] = id
                    it[orgId] = user.orgId
                    it[Threads.participantId] = participantId
                    it[Threads.guardianId] = guardianId
                    it[staffUserId] = staffId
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
            requireThread(context, threadId)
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
            val thread = requireThread(context, threadId)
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
            // Veli yazarsa sınıfın öğretmenlerine (birebir konuşmada o personele), personel yazarsa veliye bildirim gider.
            val recipients = when {
                // Veli çocuktan ayrıldıysa ya da hesabı kapandıysa konuşma geçmişi kalır ama bildirim gitmez.
                !user.isGuardian -> setOf(thread[Threads.guardianId]) intersect Access.guardianIdsOf(listOf(child[Participants.id]))
                // Birebir konuşmada personel o çocuğu artık göremiyorsa (rota değişti, hesap kapandı) bildirim gitmez.
                thread[Threads.staffUserId] != null -> setOfNotNull(
                    thread[Threads.staffUserId]!!.takeIf { staffReaches(user.orgId, it, child[Participants.id]) },
                )
                else -> Access.teacherIdsOf(child[Participants.groupId])
            }
            Triple(messageDtos(Messages.selectAll().where { Messages.id eq id }.toList()).single(), recipients - user.userId, child.participantName)
        }
        s.notifier.notify(
            recipients, NotificationType.MESSAGE, "${dto.senderName} ($childName)", dto.body.take(140),
            mapOf("threadId" to threadId.toString()),
        )
        dto
    }
}

/**
 * Veli kendi konuşmalarını görür. Öğretmen kapsamındaki çocukların sınıf konuşmalarını, müdür bunlara ek olarak
 * birebir konuşmaları da görür; diğer personel yalnızca kendi birebir konuşmalarını.
 */
private fun SqlExpressionBuilder.visibleThreads(context: UserContext): Op<Boolean> {
    val user = context.principal
    // Silinen çocuğun konuşmaları kimseye görünmez, yazılamaz (geri alınırsa döner).
    val deleted = Participants.select(Participants.id).where { (Participants.orgId eq user.orgId) and Participants.deletedAt.isNotNull() }
    val base = (Threads.orgId eq user.orgId) and (Threads.participantId notInSubQuery deleted)
    // Veli yalnızca hâlâ bağlı olduğu çocukların konuşmalarını görür: çocuktan ayrılınca konuşma da kapanır.
    if (user.isGuardian) {
        val children = Access.childIds(user)
        if (children.isEmpty()) return Op.FALSE
        return base and (Threads.guardianId eq user.userId) and (Threads.participantId inList children)
    }
    val channel = when (user.role) {
        Role.ADMIN -> Op.TRUE
        Role.TEACHER -> Threads.staffUserId.isNull() or (Threads.staffUserId eq user.userId)
        else -> Threads.staffUserId eq user.userId
    }
    val scope = Access.staffChildScope(context) ?: return base and channel
    return base and channel and (Threads.participantId inList scope)
}

/**
 * Konuşmanın kanalı: null = sınıf konuşması, dolu = o personelle birebir. Müdür ve öğretmen sınıf konuşmasında yazar;
 * diğer personel kendi birebir konuşmasında. Veli birebir konuşma için kurumun etkin bir personelini seçer.
 */
private fun channelStaffId(context: UserContext, requested: String?, participantId: UUID): UUID? {
    val user = context.principal
    if (!user.isGuardian) return if (user.role in AccessRules.CLASSROOM) null else user.userId
    val staffId = requested?.let { parseUuid(it, "staffId") } ?: return null
    val staff = Users.select(Users.role).where {
        (Users.id eq staffId) and (Users.orgId eq user.orgId) and (Users.active eq true) and (Users.role neq Role.GUARDIAN.name)
    }.singleOrNull() ?: notFound("Personel bulunamadı")
    // Müdür ve öğretmenle sınıf konuşmasında yazışılır.
    if (Role.valueOf(staff[Users.role]) in AccessRules.CLASSROOM) return null
    if (!staffReaches(user.orgId, staffId, participantId)) notFound("Personel bulunamadı")
    return staffId
}

/**
 * Birebir konuşmanın personeli çocuğa hâlâ ulaşıyor mu: hesap açık ve mesaj modülü açık olmalı; kayıt bilgisi
 * açık olmayan personel (servis) yalnızca rotasındaki çocuk için.
 */
private fun staffReaches(orgId: UUID, staffId: UUID, participantId: UUID): Boolean {
    val staff = Users.select(Users.role).where { (Users.id eq staffId) and (Users.orgId eq orgId) and (Users.active eq true) }
        .singleOrNull() ?: return false
    val role = Role.valueOf(staff[Users.role])
    if (role == Role.GUARDIAN) return false
    val access = Policy.accessOf(staffId, role)
    if (StaffModule.MESSAGES !in access.modules) return false
    return Permission.ENROLLMENT in access.permissions || participantId in Access.routeChildIds(staffId)
}

private fun requireThread(context: UserContext, threadId: UUID): ResultRow =
    Threads.selectAll().where { (Threads.id eq threadId) and visibleThreads(context) }.singleOrNull()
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
    val staff = userNames(rows.mapNotNull { it[Threads.staffUserId] })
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
            staffId = t[Threads.staffUserId]?.toString(),
            staffName = t[Threads.staffUserId]?.let { staff[it] },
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
