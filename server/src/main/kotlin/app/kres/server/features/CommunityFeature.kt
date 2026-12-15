package app.kres.server.features

import app.kres.server.auth.UserPrincipal
import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.DatePeriod
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import io.ktor.http.HttpStatusCode
import java.util.UUID

fun ApiRegistry.communityFeature(s: Services) {

    // ---------- Duyuru ----------

    handle(Api.announcements) {
        dbQuery {
            val groups = Access.audienceGroups(context)
            val rows = Announcements.selectAll()
                .where { (Announcements.orgId eq user.orgId) and audience(Announcements.groupId, groups) }
                .orderBy(Announcements.createdAt, SortOrder.DESC).limit(100).toList()
            val users = userNames(rows.map { it[Announcements.createdBy] })
            val groupNames = groupNames(rows.map { it[Announcements.groupId] })
            // Okundu bilgisi: personele gören / kitle sayısı, veliye "gördüm mü" (bkz. AnnouncementReadsFeature).
            val counts = if (user.isGuardian) emptyMap() else announcementReadCounts(context, rows)
            val seenByMe = if (user.isGuardian) announcementsSeenBy(user.userId, rows.map { it[Announcements.id] }) else emptySet()
            rows.map {
                val id = it[Announcements.id]
                AnnouncementDto(
                    id.toString(), it[Announcements.groupId]?.toString(), it[Announcements.groupId]?.let(groupNames::get),
                    it[Announcements.title], it[Announcements.body], it[Announcements.createdAt], users[it[Announcements.createdBy]].orEmpty(),
                    seenCount = counts[id]?.first, audienceCount = counts[id]?.second,
                    seenByMe = if (user.isGuardian) id in seenByMe else null,
                )
            }
        }
    }

    handle(Api.createAnnouncement) {
        val req = body
        ensure(req.title.isNotBlank() && req.body.isNotBlank()) { "Başlık ve metin gerekli" }
        val (dto, recipients) = dbQuery {
            val groupId = req.groupId?.let { parseUuid(it, "groupId") }
            requireAudience(context, groupId)
            val id = UUID.randomUUID()
            Announcements.insert {
                it[Announcements.id] = id
                it[orgId] = user.orgId
                it[Announcements.groupId] = groupId
                it[title] = req.title.trim()
                it[Announcements.body] = req.body.trim()
                it[createdBy] = user.userId
                it[createdAt] = s.clock.now()
            }
            val dto = AnnouncementDto(
                id.toString(), groupId?.toString(), groupId?.let { groupNames(listOf(it))[it] },
                req.title.trim(), req.body.trim(), s.clock.now(), userNames(listOf(user.userId))[user.userId].orEmpty(),
            )
            val audience = announcementReadCounts(context, Announcements.selectAll().where { Announcements.id eq id }.toList())[id]
            dto.copy(seenCount = audience?.first, audienceCount = audience?.second) to guardiansOfAudience(user, groupId)
        }
        s.notifier.notify(recipients, NotificationType.ANNOUNCEMENT, dto.title, dto.body.take(140), mapOf("announcementId" to dto.id))
        dto
    }

    handle(Api.updateAnnouncement) {
        val id = pathId("announcementId")
        val req = body
        ensure(req.title.isNotBlank() && req.body.isNotBlank()) { "Başlık ve metin gerekli" }
        dbQuery {
            val row = requireEditable(context, Announcements, id, Announcements.orgId, Announcements.groupId, Announcements.createdBy)
            Announcements.update({ Announcements.id eq id }) {
                it[title] = req.title.trim()
                it[Announcements.body] = req.body.trim()
            }
            val groupId = row[Announcements.groupId]
            AnnouncementDto(
                id.toString(), groupId?.toString(), groupId?.let { groupNames(listOf(it))[it] },
                req.title.trim(), req.body.trim(), row[Announcements.createdAt], userNames(listOf(row[Announcements.createdBy]))[row[Announcements.createdBy]].orEmpty(),
            )
        }
    }

    handle(Api.deleteAnnouncement) {
        val id = pathId("announcementId")
        dbQuery {
            requireEditable(context, Announcements, id, Announcements.orgId, Announcements.groupId, Announcements.createdBy)
            Announcements.deleteWhere { Announcements.id eq id }
        }
        OkResponse()
    }

    // ---------- Etkinlik ----------

    handle(Api.events) {
        dbQuery {
            val tz = TimeZone.of(orgTimezone(user))
            val today = s.clock.today(tz.id)
            val from = (queryDate("from") ?: today.plus(DatePeriod(days = -30))).atStartOfDayIn(tz)
            val to = (queryDate("to") ?: today.plus(DatePeriod(days = 90))).plus(DatePeriod(days = 1)).atStartOfDayIn(tz)
            val groups = Access.audienceGroups(context)
            val rows = Events.selectAll()
                .where { (Events.orgId eq user.orgId) and audience(Events.groupId, groups) and (Events.startsAt greaterEq from) and (Events.startsAt less to) }
                .orderBy(Events.startsAt).toList()
            eventDtos(context, s, rows)
        }
    }

    handle(Api.createEvent) {
        val req = body
        ensure(req.title.isNotBlank()) { "Etkinlik adı gerekli" }
        ensure(req.endsAt == null || req.endsAt!! >= req.startsAt) { "Bitiş başlangıçtan önce olamaz" }
        val (dto, recipients) = dbQuery {
            val groupId = req.groupId?.let { parseUuid(it, "groupId") }
            requireAudience(context, groupId)
            val id = UUID.randomUUID()
            Events.insert {
                it[Events.id] = id
                it[orgId] = user.orgId
                it[Events.groupId] = groupId
                it[title] = req.title.trim()
                it[description] = req.description.trim()
                it[startsAt] = req.startsAt
                it[endsAt] = req.endsAt
                it[location] = req.location?.trim()?.ifBlank { null }
                it[requiresConsent] = req.requiresConsent
                it[coverPreset] = req.coverPreset?.name
                it[createdBy] = user.userId
                it[createdAt] = s.clock.now()
            }
            eventDtos(context, s, Events.selectAll().where { Events.id eq id }.toList()).single() to guardiansOfAudience(user, groupId)
        }
        val suffix = if (dto.requiresConsent) " İzin formunu onaylamayı unutmayın." else ""
        s.notifier.notify(recipients, NotificationType.EVENT, "Yeni etkinlik: ${dto.title}", dto.description.take(120) + suffix, mapOf("eventId" to dto.id))
        dto
    }

    handle(Api.updateEvent) {
        val id = pathId("eventId")
        val req = body
        ensure(req.title.isNotBlank()) { "Etkinlik adı gerekli" }
        ensure(req.endsAt == null || req.endsAt!! >= req.startsAt) { "Bitiş başlangıçtan önce olamaz" }
        dbQuery {
            requireEditable(context, Events, id, Events.orgId, Events.groupId, Events.createdBy)
            Events.update({ Events.id eq id }) {
                it[title] = req.title.trim()
                it[description] = req.description.trim()
                it[startsAt] = req.startsAt
                it[endsAt] = req.endsAt
                it[location] = req.location?.trim()?.ifBlank { null }
            }
            eventDtos(context, s, Events.selectAll().where { Events.id eq id }.toList()).single()
        }
    }

    handle(Api.deleteEvent) {
        val id = pathId("eventId")
        val cover = dbQuery {
            val row = requireEditable(context, Events, id, Events.orgId, Events.groupId, Events.createdBy)
            Events.deleteWhere { Events.id eq id } // İzin formları ON DELETE CASCADE ile silinir.
            row[Events.coverKey]
        }
        cover?.let { runCatching { s.storage.delete(it) } }
        OkResponse()
    }

    handle(Api.eventConsents) {
        val eventId = pathId("eventId")
        dbQuery {
            val event = Events.selectAll().where { (Events.id eq eventId) and (Events.orgId eq user.orgId) }.singleOrNull() ?: notFound("Etkinlik bulunamadı")
            // Kurum geneli etkinlikte öğretmen yalnızca kendi sınıflarının durumunu görür (eventChildren süzer).
            event[Events.groupId]?.let { Access.requireStaffGroup(context, it) }
            // İzin formu istemeyen etkinlikte liste boştur (özet sayılar da sıfırdır).
            if (!event[Events.requiresConsent]) return@dbQuery emptyList()
            // Karar vermemiş çocuk da listede: kararı boş (bekliyor).
            consentsFor(eventId, eventChildren(context, event))
        }
    }

    handle(Api.giveConsent) {
        val eventId = pathId("eventId")
        val req = body
        dbQuery {
            val event = Events.selectAll().where { (Events.id eq eventId) and (Events.orgId eq user.orgId) }.singleOrNull() ?: notFound("Etkinlik bulunamadı")
            ensure(event[Events.requiresConsent]) { "Bu etkinlik izin formu gerektirmiyor" }
            val pid = parseUuid(req.participantId, "participantId")
            val child = Access.requireActiveParticipant(context, pid)
            // Etkinlik başladıktan sonra izin kararı değişmez: öğretmen çıkışta listeye güvenir.
            if (event[Events.startsAt] <= s.clock.now()) conflict("Etkinlik başladı; izin kararı artık değiştirilemez", "event_started")
            ensure(event[Events.groupId] == null || event[Events.groupId] == child[Participants.groupId]) { "Bu etkinlik çocuğunuzun sınıfı için değil" }
            EventConsents.upsert {
                it[EventConsents.eventId] = eventId
                it[participantId] = pid
                it[decision] = req.decision.name
                it[decidedBy] = user.userId
                it[decidedAt] = s.clock.now()
            }
            consentsFor(eventId, listOf(child)).single()
        }
    }

    // ---------- Yemek listesi ----------

    handle(Api.menus) {
        val month = query("month") ?: badRequest("month parametresi gerekli (YYYY-AA)")
        val first = runCatching { LocalDate.parse("$month-01") }.getOrElse { badRequest("month YYYY-AA biçiminde olmalı") }
        val next = first.plus(DatePeriod(months = 1))
        dbQuery {
            MenuDays.selectAll()
                .where { (MenuDays.orgId eq user.orgId) and (MenuDays.day greaterEq first) and (MenuDays.day less next) }
                .orderBy(MenuDays.day).map { it.toMenuDto() }
        }
    }

    handle(Api.upsertMenus) {
        val req = body
        ensure(req.days.isNotEmpty()) { "En az bir gün gerekli" }
        ensure(req.days.map { it.date }.toSet().size == req.days.size) { "Aynı gün iki kez yazılmış" }
        dbQuery {
            req.days.forEach { d ->
                MenuDays.upsert {
                    it[orgId] = user.orgId
                    it[day] = d.date
                    it[breakfast] = d.breakfast.trim()
                    it[lunch] = d.lunch.trim()
                    it[snack] = d.snack.trim()
                }
            }
            MenuDays.selectAll().where { (MenuDays.orgId eq user.orgId) and (MenuDays.day inList req.days.map { it.date }) }
                .orderBy(MenuDays.day).map { it.toMenuDto() }
        }
    }

    // ---------- Anket ----------

    handle(Api.polls) {
        dbQuery {
            val groups = Access.audienceGroups(context)
            val ids = Polls.select(Polls.id)
                .where { (Polls.orgId eq user.orgId) and audience(Polls.groupId, groups) }
                .orderBy(Polls.createdAt, SortOrder.DESC).limit(50).map { it[Polls.id] }
            pollDtos(user, ids)
        }
    }

    handle(Api.createPoll) {
        val req = body
        val options = req.options.map { it.trim() }.filter { it.isNotEmpty() }
        val kind = req.kind ?: if (req.multipleChoice) PollKind.MULTIPLE else PollKind.SINGLE
        ensure(req.question.isNotBlank()) { "Soru gerekli" }
        if (kind == PollKind.TEXT) {
            ensure(options.isEmpty()) { "Yazılı yanıtlı ankette seçenek olmaz" }
        } else {
            ensure(options.size in 2..CreatePollRequest.MAX_OPTIONS) { "2 ile ${CreatePollRequest.MAX_OPTIONS} arasında seçenek olmalı" }
            ensure(options.map { it.lowercase() }.toSet().size == options.size) { "Aynı seçenek iki kez yazılmış" }
        }
        val (dto, recipients) = dbQuery {
            val groupId = req.groupId?.let { parseUuid(it, "groupId") }
            requireAudience(context, groupId)
            val id = UUID.randomUUID()
            Polls.insert {
                it[Polls.id] = id
                it[orgId] = user.orgId
                it[Polls.groupId] = groupId
                it[question] = req.question.trim()
                it[Polls.kind] = kind.name
                // Yazılı ankette yanıtın kendisi yorumdur; ayrı yorum alanı yok.
                it[allowComment] = req.allowComment && kind != PollKind.TEXT
                it[anonymous] = req.anonymous
                it[closesAt] = req.closesAt
                it[createdBy] = user.userId
                it[createdAt] = s.clock.now()
            }
            PollOptions.batchInsert(options.withIndex()) { (i, text) ->
                this[PollOptions.id] = UUID.randomUUID()
                this[PollOptions.pollId] = id
                this[PollOptions.text] = text
                this[PollOptions.position] = i
            }
            pollDtos(user, listOf(id)).single() to guardiansOfAudience(user, groupId)
        }
        s.notifier.notify(recipients, NotificationType.POLL, "Yeni anket", dto.question, mapOf("pollId" to dto.id))
        dto
    }

    handle(Api.deletePoll) {
        val id = pathId("pollId")
        dbQuery {
            requireEditable(context, Polls, id, Polls.orgId, Polls.groupId, Polls.createdBy)
            Polls.deleteWhere { Polls.id eq id }
        }
        OkResponse()
    }

    handle(Api.vote) {
        val pollId = pathId("pollId")
        val req = body
        dbQuery {
            val poll = Polls.selectAll().where { (Polls.id eq pollId) and (Polls.orgId eq user.orgId) }.singleOrNull() ?: notFound("Anket bulunamadı")
            val groupId = poll[Polls.groupId]
            val groups = Access.audienceGroups(context) ?: notFound("Anket bulunamadı")
            if (groupId != null && groupId !in groups) notFound("Anket bulunamadı")
            poll[Polls.closesAt]?.let { if (it < s.clock.now()) conflict("Anket kapandı", "poll_closed") }
            val kind = PollKind.valueOf(poll[Polls.kind])
            val comment = req.comment?.trim()?.ifBlank { null }
            ensure((comment?.length ?: 0) <= CreatePollRequest.MAX_COMMENT) { "Yanıt en fazla ${CreatePollRequest.MAX_COMMENT} karakter olabilir" }
            val chosen = req.optionIds.map { parseUuid(it, "optionId") }.toSet()
            if (kind == PollKind.TEXT) {
                ensure(chosen.isEmpty()) { "Bu ankette seçenek yok; yanıtınızı yazın" }
                ensure(comment != null) { "Yanıtınızı yazın" }
            } else {
                ensure(chosen.isNotEmpty()) { "En az bir seçenek seçin" }
                ensure(kind == PollKind.MULTIPLE || chosen.size == 1) { "Bu ankette tek seçenek seçilebilir" }
                ensure(comment == null || poll[Polls.allowComment]) { "Bu ankette yorum alanı yok" }
                val valid = PollOptions.select(PollOptions.id).where { PollOptions.pollId eq pollId }.map { it[PollOptions.id] }.toSet()
                ensure(valid.containsAll(chosen)) { "Geçersiz seçenek" }
            }
            PollVotes.deleteWhere { (PollVotes.pollId eq pollId) and (PollVotes.userId eq user.userId) }
            PollVotes.batchInsert(chosen) { optionId ->
                this[PollVotes.pollId] = pollId
                this[PollVotes.optionId] = optionId
                this[PollVotes.userId] = user.userId
                this[PollVotes.votedAt] = s.clock.now()
            }
            PollComments.deleteWhere { (PollComments.pollId eq pollId) and (PollComments.userId eq user.userId) }
            if (comment != null) {
                PollComments.insert {
                    it[PollComments.pollId] = pollId
                    it[userId] = user.userId
                    it[body] = comment
                    it[createdAt] = s.clock.now()
                }
            }
            pollDtos(user, listOf(pollId)).single()
        }
    }

    handle(Api.pollVoters) {
        val pollId = pathId("pollId")
        dbQuery {
            // Sonuçları görebilen personel: anket kurumda ve kişinin kitlesinde (anket listesiyle aynı kural).
            val poll = Polls.selectAll().where { (Polls.id eq pollId) and (Polls.orgId eq user.orgId) }.singleOrNull() ?: notFound("Anket bulunamadı")
            val groups = Access.audienceGroups(context) ?: notFound("Anket bulunamadı")
            val groupId = poll[Polls.groupId]
            if (groupId != null && groupId !in groups) notFound("Anket bulunamadı")
            // Anonim ankette kimin neye oy verdiği kimseye (müdür dahil) gösterilmez.
            if (poll[Polls.anonymous]) throw ApiException(HttpStatusCode.Forbidden, "poll_anonymous", "Anonim ankette oy verenler gösterilmez")
            pollVoters(context, poll)
        }
    }
}

// ---------- Hedef kitle ----------

/** Kuruma açık (grup yok) ya da kullanıcının erişebildiği gruplardan birine ait kayıtlar; kitlesi yoksa ([groups] null) hiçbiri. */
internal fun SqlExpressionBuilder.audience(column: Column<UUID?>, groups: Set<UUID>?): Op<Boolean> = when {
    groups == null -> Op.FALSE
    groups.isEmpty() -> column.isNull()
    else -> column.isNull() or (column inList groups)
}

/**
 * Duyuru, etkinlik ve anketin düzeltilip silinebilmesi: kurumdaki kayıt, kişinin kitlesine erişimi var
 * (sınıf ya da kurum geneli izni) ve kaydı kendisi oluşturmuş ya da yönetici.
 */
internal fun requireEditable(
    context: UserContext, table: Table, id: UUID,
    orgColumn: Column<UUID>, groupColumn: Column<UUID?>, authorColumn: Column<UUID>,
): ResultRow {
    val idColumn = table.primaryKey!!.columns.single() as Column<UUID>
    val row = table.selectAll().where { (idColumn eq id) and (orgColumn eq context.principal.orgId) }.singleOrNull() ?: notFound()
    requireAudience(context, row[groupColumn])
    Access.requireAuthorOrClassroom(context.principal, row[authorColumn])
    return row
}

/**
 * Personelin bir hedef kitleye paylaşım yapma yetkisi.
 * Tüm kuruma (grup yok) paylaşım ORG_BROADCAST izni ister; öğretmen kendi sınıfına paylaşır.
 */
internal fun requireAudience(context: UserContext, groupId: UUID?) {
    if (groupId == null) {
        if (!context.has(Permission.ORG_BROADCAST)) forbidden("Tüm kuruma paylaşım için izniniz yok; bir sınıf seçin")
    } else {
        Access.requireStaffGroup(context, groupId)
    }
}

internal fun guardiansOfAudience(user: UserPrincipal, groupId: UUID?): Set<UUID> {
    val children = Participants.select(Participants.id).where {
        val base = (Participants.orgId eq user.orgId) and (Participants.active eq true)
        if (groupId != null) base and (Participants.groupId eq groupId) else base
    }.map { it[Participants.id] }
    return Access.guardianIdsOf(children)
}

// ---------- Etkinlik yardımcıları ----------

private fun eventChildren(context: UserContext, event: ResultRow): List<ResultRow> {
    val user = context.principal
    val groupId = event[Events.groupId]
    return if (user.isGuardian) {
        val mine = Access.childIds(user)
        Participants.selectAll().where { Participants.id inList mine }
            .filter { groupId == null || it[Participants.groupId] == groupId }
    } else {
        val groups = if (groupId != null) setOf(groupId) else Access.groupIds(context)
        groups.flatMap { Access.visibleChildrenOf(context, it) }.sortedBy { it[Participants.firstName] }
    }
}

private fun consentsFor(eventId: UUID, children: List<ResultRow>): List<ConsentDto> {
    val ids = children.map { it[Participants.id] }
    val rows = EventConsents.selectAll().where { (EventConsents.eventId eq eventId) and (EventConsents.participantId inList ids) }
        .associateBy { it[EventConsents.participantId] }
    val names = userNames(rows.values.map { it[EventConsents.decidedBy] })
    val groups = groupNames(children.map { it[Participants.groupId] })
    return children.map { c ->
        val r = rows[c[Participants.id]]
        ConsentDto(
            c[Participants.id].toString(), c.participantName,
            r?.let { ConsentDecision.valueOf(it[EventConsents.decision]) }, r?.let { names[it[EventConsents.decidedBy]] }, r?.get(EventConsents.decidedAt),
            groupId = c[Participants.groupId].toString(), groupName = groups[c[Participants.groupId]],
        )
    }
}

internal fun eventDtos(context: UserContext, s: Services, rows: List<ResultRow>): List<EventDto> {
    val user = context.principal
    val groupNames = groupNames(rows.map { it[Events.groupId] })
    return rows.map { e ->
        val consents = if (e[Events.requiresConsent]) consentsFor(e[Events.id], eventChildren(context, e)) else emptyList()
        EventDto(
            id = e[Events.id].toString(),
            groupId = e[Events.groupId]?.toString(),
            groupName = e[Events.groupId]?.let(groupNames::get),
            title = e[Events.title],
            description = e[Events.description],
            startsAt = e[Events.startsAt],
            endsAt = e[Events.endsAt],
            location = e[Events.location],
            requiresConsent = e[Events.requiresConsent],
            coverUrl = e[Events.coverKey]?.let { s.storage.presignDownload(it) },
            coverPreset = e[Events.coverPreset]?.let(EventCoverPreset::valueOf),
            myConsents = if (user.isGuardian) consents else emptyList(),
            approvedCount = consents.count { it.decision == ConsentDecision.APPROVED },
            declinedCount = consents.count { it.decision == ConsentDecision.DECLINED },
            pendingCount = consents.count { it.decision == null },
        )
    }
}

// ---------- Anket yardımcıları ----------

private fun pollDtos(user: UserPrincipal, ids: List<UUID>): List<PollDto> {
    if (ids.isEmpty()) return emptyList()
    val polls = Polls.selectAll().where { Polls.id inList ids }.associateBy { it[Polls.id] }
    val options = PollOptions.selectAll().where { PollOptions.pollId inList ids }.orderBy(PollOptions.position)
        .groupBy { it[PollOptions.pollId] }
    val votes = PollVotes.selectAll().where { PollVotes.pollId inList ids }.toList()
    val comments = PollComments.selectAll().where { PollComments.pollId inList ids }.orderBy(PollComments.createdAt).toList()
    val creators = userNames(polls.values.map { it[Polls.createdBy] })
    // Yorum yazanların adı yalnızca personele gösterilir; veli yalnızca kendi yorumunu görür.
    val commenters = if (user.isGuardian) emptyMap() else userNames(comments.map { it[PollComments.userId] })
    return ids.mapNotNull { id ->
        val p = polls[id] ?: return@mapNotNull null
        val pollVotes = votes.filter { it[PollVotes.pollId] == id }
        val pollComments = comments.filter { it[PollComments.pollId] == id }
        val kind = PollKind.valueOf(p[Polls.kind])
        PollDto(
            id = id.toString(),
            groupId = p[Polls.groupId]?.toString(),
            question = p[Polls.question],
            multipleChoice = kind == PollKind.MULTIPLE,
            kind = kind,
            allowComment = p[Polls.allowComment],
            myComment = pollComments.firstOrNull { it[PollComments.userId] == user.userId }?.get(PollComments.body),
            // Anonim ankette yanıt metni görünür ama kime ait olduğu kimseye (öğretmen ve müdür dahil) gösterilmez.
            comments = if (user.isGuardian) emptyList() else pollComments.map {
                val author = if (p[Polls.anonymous]) null else commenters[it[PollComments.userId]].orEmpty()
                PollCommentDto(author, it[PollComments.body], it[PollComments.createdAt])
            },
            anonymous = p[Polls.anonymous],
            closesAt = p[Polls.closesAt],
            options = options[id].orEmpty().map { o ->
                PollOptionDto(o[PollOptions.id].toString(), o[PollOptions.text], pollVotes.count { it[PollVotes.optionId] == o[PollOptions.id] })
            },
            myOptionIds = pollVotes.filter { it[PollVotes.userId] == user.userId }.map { it[PollVotes.optionId].toString() },
            totalVoters = (pollVotes.map { it[PollVotes.userId] } + pollComments.map { it[PollComments.userId] }).toSet().size,
            createdByName = creators[p[Polls.createdBy]].orEmpty(),
            createdAt = p[Polls.createdAt],
        )
    }
}

/**
 * Seçenek başına oy veren veliler ve onları anketin kitlesine bağlayan çocukları. Personelin çocuk kapsamı
 * dararsa (ör. yalnızca kendi sınıfı) kapsamı dışındaki çocukların velileri yalnızca sayı olarak döner.
 */
private fun pollVoters(context: UserContext, poll: ResultRow): PollVotersDto {
    val pollId = poll[Polls.id]
    val orgId = poll[Polls.orgId]
    val groupId = poll[Polls.groupId]
    val options = PollOptions.selectAll().where { PollOptions.pollId eq pollId }.orderBy(PollOptions.position).toList()
    val votes = PollVotes.selectAll().where { PollVotes.pollId eq pollId }.toList()
    val voterIds = votes.map { it[PollVotes.userId] }.toSet()
    val names = userNames(voterIds)
    val links = if (voterIds.isEmpty()) emptyList()
    else Guardianships.join(Participants, JoinType.INNER, Guardianships.participantId, Participants.id)
        .selectAll()
        .where { (Guardianships.userId inList voterIds) and (Participants.orgId eq orgId) and Participants.deletedAt.isNull() }
        .toList()
    val groupNames = groupNames(links.map { it[Participants.groupId] })
    val scope = Access.staffChildScope(context)
    val childrenOf: Map<UUID, List<PollVoterChildDto>> = links.groupBy { it[Guardianships.userId] }.mapValues { (_, rows) ->
        // Önce anketin kitlesindeki (sınıfı ya da kurum geneli için kaydı süren) çocuklar; yoksa (çocuk sonradan
        // ayrıldı / sınıf değişti) velinin kurumdaki bütün çocukları.
        val inAudience = rows.filter { it[Participants.active] && (groupId == null || it[Participants.groupId] == groupId) }
        (inAudience.ifEmpty { rows })
            .filter { scope == null || it[Participants.id] in scope }
            .sortedBy { it[Participants.firstName] }
            .map {
                PollVoterChildDto(
                    it[Participants.id].toString(), it.participantName,
                    groupNames[it[Participants.groupId]], it[Guardianships.relation].ifBlank { null },
                )
            }
    }
    return PollVotersDto(
        pollId = pollId.toString(),
        question = poll[Polls.question],
        options = options.map { o ->
            val optionVotes = votes.filter { it[PollVotes.optionId] == o[PollOptions.id] }
            val voters = optionVotes.mapNotNull { v ->
                val children = childrenOf[v[PollVotes.userId]].orEmpty()
                if (scope != null && children.isEmpty()) return@mapNotNull null
                PollVoterDto(v[PollVotes.userId].toString(), names[v[PollVotes.userId]].orEmpty(), children, v[PollVotes.votedAt])
            }.sortedBy { it.name.lowercase() }
            PollOptionVotersDto(o[PollOptions.id].toString(), o[PollOptions.text], optionVotes.size, voters, optionVotes.size - voters.size)
        },
    )
}
