package app.kres.server.features

import app.kres.server.auth.UserPrincipal
import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNotNull
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNull
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import java.util.UUID

/*
 * Personel ↔ veli mesajlaşma. Konuşma bir çocuk ve bir veli için açılır:
 * - Sınıf konuşması: çocuğun sınıfındaki öğretmenler ve müdür aynı konuşmayı görür (öğretmen değişse de geçmiş kalır).
 * - Birebir konuşma: muhasebe ya da servis görevlisi ile veli arasında. Sınıf konuşmasının bakım içeriği bu kişilere
 *   açılmaz; müdür birebir konuşmaları da görür.
 * - Personel ↔ personel birebir konuşma: aynı kurumda, hesabı ve mesaj modülü açık iki personel arasında; çocuk ve
 *   veli yoktur, yalnızca iki taraf görür (müdür başkalarının konuşmasını görmez).
 * - Platform konuşması: Platform Yönetimi ↔ kurum yöneticisi (bkz. [platformMessagesFeature]); yalnızca alıcı yönetici
 *   görür ve cevap yazar. Gönderen "Platform"dur; hangi platform çalışanının yazdığı yalnızca platform tarafında görünür.
 * Görüldü: konuşmayı açan, karşı tarafın henüz görülmemiş mesajlarını görüldü işaretler ([markSeen]).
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

    handle(Api.openDirectThread) {
        val req = body
        dbQuery {
            val peerId = parseUuid(req.userId, "userId")
            ensure(peerId != user.userId) { "Kendinize mesaj gönderemezsiniz" }
            // Başka kurumun, kapalı hesabın ya da velinin varlığı da sızdırılmaz.
            if (!staffMessageable(user.orgId, peerId)) notFound("Personel bulunamadı")
            val (low, high) = staffPair(user.userId, peerId)
            val pair = { Threads.selectAll().where { (Threads.orgId eq user.orgId) and (Threads.staffUserId eq low) and (Threads.peerUserId eq high) }.singleOrNull() }
            val row = pair() ?: run {
                // Aynı anda iki istek gelirse benzersiz dizin ikincisini yok sayar; ikisi de aynı konuşmayı alır.
                Threads.insertIgnore {
                    it[Threads.id] = UUID.randomUUID()
                    it[orgId] = user.orgId
                    it[staffUserId] = low
                    it[peerUserId] = high
                    it[createdAt] = s.clock.now()
                }
                pair() ?: error("Konuşma açılamadı")
            }
            threadDtos(user, listOf(row)).single()
        }
    }

    handle(Api.threadMessages) {
        val threadId = pathId("threadId")
        dbQuery {
            val thread = requireThread(context, threadId)
            val now = s.clock.now()
            markSeen(thread, user, now)
            val rows = Messages.selectAll().where { Messages.threadId eq threadId }.orderBy(Messages.createdAt).toList()
            markRead(threadId, user.userId, now)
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
            // Yazan, karşı tarafın önceki mesajlarını da görmüş sayılır.
            markSeen(thread, user, now)
            val sent = messageDtos(Messages.selectAll().where { Messages.id eq id }.toList()).single()
            // Personel ↔ personel konuşması: kurum tarafının bildirim alanı yok; karşı taraf okunmamış sayısında görür.
            // Platform konuşması: platform tarafına anlık bildirim gitmez; panel okunmamış sayısını gösterir.
            val childId = thread[Threads.participantId] ?: return@dbQuery Triple(sent, emptySet<UUID>(), "")
            val child = Participants.selectAll().where { Participants.id eq childId }.single()
            // Personel yazarsa veliye bildirim gider. Veli yazarsa bildirim gitmez: kurum tarafının bildirim alanı yok,
            // personel yeni mesajı konuşma listesinde (okunmamış sayısıyla) görür.
            // Veli çocuktan ayrıldıysa ya da hesabı kapandıysa konuşma geçmişi kalır ama bildirim gitmez.
            val recipients = if (user.isGuardian) emptySet()
            else setOfNotNull(thread[Threads.guardianId]) intersect Access.guardianIdsOf(listOf(child[Participants.id]))
            Triple(sent, recipients - user.userId, child.participantName)
        }
        s.notifier.notify(
            recipients, NotificationType.MESSAGE, "${dto.senderName} ($childName)", dto.body.take(140),
            mapOf("threadId" to threadId.toString()),
        )
        dto
    }
}

/**
 * Platform Yönetimi'nin yöneticiye konuşmaları, Mesajlar modülünden bağımsız: modül veli / personel mesajlaşmasını
 * açıp kapatır; platformun kuruma tek kanalı bu olduğu için alıcı yönetici modül kapalıyken de görür ve cevap yazar.
 * Konuşmayı yalnızca alıcı görür (aynı [visibleThreads] kuralı); modül açıkken aynı konuşma /api/threads'te de vardır.
 */
fun ApiRegistry.platformInboxFeature(s: Services) {

    handle(Api.platformInbox) {
        dbQuery {
            val rows = Threads.selectAll().where { (Threads.orgId eq user.orgId) and (Threads.platformRecipientId eq user.userId) }.toList()
            threadDtos(user, rows).sortedByDescending { it.lastMessageAt }
        }
    }

    handle(Api.platformInboxMessages) {
        val threadId = pathId("threadId")
        dbQuery {
            val thread = requireInboxThread(user, threadId)
            val now = s.clock.now()
            markSeen(thread, user, now)
            val rows = Messages.selectAll().where { Messages.threadId eq threadId }.orderBy(Messages.createdAt).toList()
            markRead(threadId, user.userId, now)
            messageDtos(rows)
        }
    }

    handle(Api.replyPlatformInbox) {
        val threadId = pathId("threadId")
        val text = body.body.trim()
        ensure(text.isNotEmpty()) { "Mesaj boş olamaz" }
        ensure(text.length <= 4000) { "Mesaj en fazla 4000 karakter olabilir" }
        // Platform tarafına anlık bildirim gitmez; panel okunmamış sayısını gösterir.
        dbQuery {
            val thread = requireInboxThread(user, threadId)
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
            markSeen(thread, user, now)
            messageDtos(Messages.selectAll().where { Messages.id eq id }.toList()).single()
        }
    }
}

private fun requireInboxThread(user: UserPrincipal, threadId: UUID): ResultRow =
    Threads.selectAll().where { (Threads.id eq threadId) and (Threads.orgId eq user.orgId) and (Threads.platformRecipientId eq user.userId) }
        .singleOrNull() ?: notFound("Konuşma bulunamadı")

/**
 * Veli kendi konuşmalarını görür. Öğretmen kapsamındaki çocukların sınıf konuşmalarını, müdür bunlara ek olarak
 * birebir konuşmaları da görür; diğer personel yalnızca kendi birebir konuşmalarını.
 */
private fun SqlExpressionBuilder.visibleThreads(context: UserContext): Op<Boolean> {
    val user = context.principal
    // Silinen çocuğun konuşmaları kimseye görünmez, yazılamaz (geri alınırsa döner).
    val deleted = Participants.select(Participants.id).where { (Participants.orgId eq user.orgId) and Participants.deletedAt.isNotNull() }
    val org = Threads.orgId eq user.orgId
    // Çocuk konuşması (personel ↔ personel konuşmasında çocuk yoktur).
    val base = org and Threads.participantId.isNotNull() and (Threads.participantId notInSubQuery deleted)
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
    // Personel ↔ personel birebir konuşmayı yalnızca iki taraf görür.
    val direct = org and Threads.peerUserId.isNotNull() and ((Threads.staffUserId eq user.userId) or (Threads.peerUserId eq user.userId))
    // Platform konuşmasını yalnızca alıcı yönetici görür (diğer yöneticiler ve personel görmez).
    val platform = org and (Threads.platformRecipientId eq user.userId)
    val scope = Access.staffChildScope(context) ?: return (base and channel) or direct or platform
    return (base and channel and (Threads.participantId inList scope)) or direct or platform
}

/** Personel ↔ personel konuşmasının sırası: küçük kimlik önce (veritabanındaki uuid sıralamasıyla aynı). */
private fun staffPair(a: UUID, b: UUID): Pair<UUID, UUID> = if (a.toString() < b.toString()) a to b else b to a

/** [userId] aynı kurumda, hesabı açık, mesaj modülü açık bir personel mi (veli değil)? */
private fun staffMessageable(orgId: UUID, userId: UUID): Boolean {
    val row = Users.select(Users.role).where { (Users.id eq userId) and (Users.orgId eq orgId) and (Users.active eq true) }
        .singleOrNull() ?: return false
    val role = Role.valueOf(row[Users.role])
    if (role == Role.GUARDIAN) return false
    return StaffModule.MESSAGES in Policy.accessOf(userId, role).modules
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

/**
 * Görüldü: [viewer] konuşmayı açınca karşı tarafın henüz görülmemiş mesajlarına görülme anı yazılır (ilk görülme kalır).
 * Veli ↔ personel konuşmasında taraflar veli ve personeldir: sınıftaki bir öğretmenin açması, başka öğretmenin mesajını
 * görüldü yapmaz; velinin mesajını yapar.
 */
internal fun markSeen(thread: ResultRow, viewer: UserPrincipal, at: kotlinx.datetime.Instant) {
    val guardianId = thread[Threads.guardianId]
    val fromOtherSide: Op<Boolean> = when {
        thread[Threads.platformRecipientId] != null -> Messages.platformSenderId.isNotNull()
        guardianId != null && !viewer.isGuardian -> Messages.senderId eq guardianId
        else -> Messages.senderId.isNull() or (Messages.senderId neq viewer.userId)
    }
    Messages.update({ (Messages.threadId eq thread[Threads.id]) and Messages.seenAt.isNull() and fromOtherSide }) { it[seenAt] = at }
}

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
    val children = participantNames(rows.mapNotNull { it[Threads.participantId] })
    val guardians = userNames(rows.mapNotNull { it[Threads.guardianId] })
    val staff = userNames(rows.flatMap { listOfNotNull(it[Threads.staffUserId], it[Threads.peerUserId]) })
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
            (Messages.threadId inList ids) and (Messages.senderId.isNull() or (Messages.senderId neq user.userId)) and
                (ThreadReads.lastReadAt.isNull() or (Messages.createdAt greater ThreadReads.lastReadAt))
        }
        .groupBy(Messages.threadId)
        .associate { it[Messages.threadId] to it[unreadCount].toInt() }
    return rows.map { t ->
        val id = t[Threads.id]
        val last = latest[id]
        val peerUser = t[Threads.peerUserId]
        // Personel ↔ personel konuşmasında karşı taraf: isteyen çiftin hangi tarafındaysa öbürü.
        val peer = peerUser?.let { if (it == user.userId) t[Threads.staffUserId] else it }
        ThreadDto(
            id = id.toString(),
            participantId = t[Threads.participantId]?.toString().orEmpty(),
            participantName = t[Threads.participantId]?.let { children[it] }.orEmpty(),
            guardianId = t[Threads.guardianId]?.toString().orEmpty(),
            guardianName = t[Threads.guardianId]?.let { guardians[it] }.orEmpty(),
            lastMessage = last?.get(Messages.body)?.take(120),
            lastMessageAt = last?.get(Messages.createdAt),
            unreadCount = unread[id] ?: 0,
            staffId = if (peerUser == null) t[Threads.staffUserId]?.toString() else null,
            staffName = if (peerUser == null) t[Threads.staffUserId]?.let { staff[it] } else null,
            direct = peerUser != null,
            peerId = peer?.toString(),
            peerName = peer?.let { staff[it] },
            platform = t[Threads.platformRecipientId] != null,
        )
    }
}

/** Kurum tarafında platform mesajının göndereni: kişi değil, "Platform". */
internal const val PLATFORM_SENDER_ID = "platform"
internal const val PLATFORM_SENDER_NAME = "Platform"

private fun messageDtos(rows: List<ResultRow>): List<MessageDto> {
    val senders = Users.select(Users.id, Users.displayName, Users.role).where { Users.id inList rows.mapNotNull { it[Messages.senderId] }.toSet() }
        .associateBy { it[Users.id] }
    return rows.map {
        val senderId = it[Messages.senderId]
        val sender = senderId?.let(senders::getValue)
        MessageDto(
            id = it[Messages.id].toString(),
            threadId = it[Messages.threadId].toString(),
            senderId = senderId?.toString() ?: PLATFORM_SENDER_ID,
            senderName = sender?.get(Users.displayName) ?: PLATFORM_SENDER_NAME,
            senderRole = sender?.let { row -> Role.valueOf(row[Users.role]) },
            body = it[Messages.body],
            createdAt = it[Messages.createdAt],
            platform = senderId == null,
            seenAt = it[Messages.seenAt],
        )
    }
}
