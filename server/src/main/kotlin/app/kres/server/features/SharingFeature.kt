package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.server.storage.StorageKeys
import app.kres.shared.api.Api
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNotNull
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNull
import org.jetbrains.exposed.sql.SqlExpressionBuilder.notInSubQuery
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

/*
 * Kurumdan velilere paylaşımlar: bülten, belge, veli onayı.
 * Hedef kitle ve düzeltme yetkisi duyurudakiyle aynıdır (bkz. requireAudience, requireEditable).
 */
fun ApiRegistry.sharingFeature(s: Services) {

    // ---------- Bülten ----------

    handle(Api.bulletins) {
        dbQuery {
            val rows = Bulletins.selectAll()
                .where {
                    var op = (Bulletins.orgId eq user.orgId) and audience(Bulletins.groupId, Access.groupIds(context))
                    if (user.isGuardian) op = op and (Bulletins.status eq BulletinStatus.PUBLISHED.name)
                    op
                }
                .orderBy(Bulletins.createdAt, SortOrder.DESC).limit(100).toList()
            SharingDtos.bulletins(rows)
        }
    }

    handle(Api.bulletin) {
        val id = pathId("bulletinId")
        dbQuery { SharingDtos.bulletins(listOf(SharingAccess.visibleBulletin(context, id))).single() }
    }

    handle(Api.createBulletin) {
        val req = SharingRules.bulletin(body)
        dbQuery {
            val groupId = body.groupId?.let { parseUuid(it, "groupId") }
            requireAudience(context, groupId)
            val id = UUID.randomUUID()
            val now = s.clock.now()
            Bulletins.insert {
                it[Bulletins.id] = id
                it[orgId] = user.orgId
                it[Bulletins.groupId] = groupId
                it[title] = req.title
                it[periodLabel] = req.periodLabel
                it[summary] = req.summary
                it[Bulletins.body] = req.body
                it[status] = BulletinStatus.DRAFT.name
                it[createdBy] = user.userId
                it[createdAt] = now
                it[updatedAt] = now
            }
            SharingDtos.bulletins(Bulletins.selectAll().where { Bulletins.id eq id }.toList()).single()
        }
    }

    handle(Api.updateBulletin) {
        val id = pathId("bulletinId")
        val req = SharingRules.bulletin(body)
        dbQuery {
            requireEditable(context, Bulletins, id, Bulletins.orgId, Bulletins.groupId, Bulletins.createdBy)
            Bulletins.update({ Bulletins.id eq id }) {
                it[title] = req.title
                it[periodLabel] = req.periodLabel
                it[summary] = req.summary
                it[Bulletins.body] = req.body
                it[updatedAt] = s.clock.now()
            }
            SharingDtos.bulletins(Bulletins.selectAll().where { Bulletins.id eq id }.toList()).single()
        }
    }

    handle(Api.publishBulletin) {
        val id = pathId("bulletinId")
        val (dto, recipients) = dbQuery {
            val row = requireEditable(context, Bulletins, id, Bulletins.orgId, Bulletins.groupId, Bulletins.createdBy)
            if (row[Bulletins.status] == BulletinStatus.PUBLISHED.name) conflict("Bülten zaten yayında", "bulletin_published")
            val now = s.clock.now()
            Bulletins.update({ Bulletins.id eq id }) {
                it[status] = BulletinStatus.PUBLISHED.name
                it[publishedAt] = now
                it[updatedAt] = now
            }
            SharingDtos.bulletins(Bulletins.selectAll().where { Bulletins.id eq id }.toList()).single() to
                guardiansOfAudience(user, row[Bulletins.groupId])
        }
        val text = dto.summary ?: dto.body.take(140)
        s.notifier.notify(recipients, NotificationType.BULLETIN, dto.title, text, mapOf("bulletinId" to dto.id))
        dto
    }

    handle(Api.deleteBulletin) {
        val id = pathId("bulletinId")
        dbQuery {
            requireEditable(context, Bulletins, id, Bulletins.orgId, Bulletins.groupId, Bulletins.createdBy)
            Bulletins.deleteWhere { Bulletins.id eq id }
        }
        OkResponse()
    }

    // ---------- Belge ----------

    handle(Api.documents) {
        dbQuery {
            val participantId = queryId("participantId")
            if (participantId != null) Access.requireParticipant(context, participantId)
            val rows = Documents.selectAll()
                .where {
                    var op = (Documents.orgId eq user.orgId) and (Documents.status eq "READY") and SharingAccess.documentAudience(context)
                    if (participantId != null) op = op and (Documents.participantId eq participantId)
                    op
                }
                .orderBy(Documents.createdAt, SortOrder.DESC).limit(200).toList()
            SharingDtos.documents(rows)
        }
    }

    handle(Api.createDocument) {
        val req = body
        val title = req.title.trim()
        val fileName = SharingRules.fileName(req.fileName)
        val description = req.description?.trim()?.ifBlank { null }
        val maxBytes = minOf(DocumentRules.MAX_BYTES, s.config.storage.maxUploadBytes)
        ensure(title.isNotEmpty() && title.length <= DocumentRules.MAX_TITLE) { "Başlık 1-${DocumentRules.MAX_TITLE} karakter olmalı" }
        ensure((description?.length ?: 0) <= DocumentRules.MAX_DESCRIPTION) { "Açıklama en fazla ${DocumentRules.MAX_DESCRIPTION} karakter olabilir" }
        ensure(req.contentType in DocumentRules.contentTypes) { "Desteklenmeyen dosya türü: ${req.contentType} (PDF, görsel, Word ya da Excel)" }
        ensure(req.sizeBytes in 1..maxBytes) { "Dosya en fazla ${maxBytes / 1024 / 1024} MB olabilir" }
        ensure(req.groupId == null || req.participantId == null) { "Belge ya bir sınıfa ya da bir çocuğa gönderilir" }
        dbQuery {
            val groupId = req.groupId?.let { parseUuid(it, "groupId") }
            val participantId = req.participantId?.let { parseUuid(it, "participantId") }
            if (participantId != null) Access.requireActiveParticipant(context, participantId) else requireAudience(context, groupId)
            val id = UUID.randomUUID()
            val key = StorageKeys.document(user.orgId.toString(), id.toString(), req.contentType)
            Documents.insert {
                it[Documents.id] = id
                it[orgId] = user.orgId
                it[Documents.groupId] = groupId
                it[Documents.participantId] = participantId
                it[Documents.title] = title
                it[Documents.description] = description
                it[Documents.fileName] = fileName
                it[contentType] = req.contentType
                it[sizeBytes] = req.sizeBytes
                it[storageKey] = key
                it[status] = "PENDING"
                it[createdBy] = user.userId
                it[createdAt] = s.clock.now()
            }
            val ticket = s.storage.presignUpload(key, req.contentType, req.sizeBytes)
            DocumentUploadTicket(id.toString(), ticket.url, ticket.method, ticket.headers, ticket.expiresAt)
        }
    }

    handle(Api.completeDocument) {
        val id = pathId("documentId")
        val row = dbQuery { SharingAccess.editableDocument(context, id) }
        val key = row[Documents.storageKey]
        val actual = s.storage.sizeOf(key) ?: badRequest("Dosya henüz yüklenmemiş", "upload_missing")
        if (actual != row[Documents.sizeBytes]) {
            runCatching { s.storage.delete(key) }
            badRequest("Yüklenen dosyanın boyutu bildirilenle aynı değil; yeniden yükleyin", "upload_size_mismatch")
        }
        val (dto, recipients, first) = dbQuery {
            val first = Documents.update({ (Documents.id eq id) and (Documents.status eq "PENDING") }) { it[status] = "READY" } > 0
            val recipients = row[Documents.participantId]?.let { Access.guardianIdsOf(listOf(it)) }
                ?: guardiansOfAudience(user, row[Documents.groupId])
            Triple(SharingDtos.documents(Documents.selectAll().where { Documents.id eq id }.toList()).single(), recipients, first)
        }
        if (first) s.notifier.notify(recipients, NotificationType.DOCUMENT, "Yeni belge: ${dto.title}", dto.description?.take(140) ?: dto.fileName, mapOf("documentId" to dto.id))
        dto
    }

    handle(Api.documentDownload) {
        val id = pathId("documentId")
        val key = dbQuery {
            Documents.selectAll()
                .where { (Documents.id eq id) and (Documents.orgId eq user.orgId) and (Documents.status eq "READY") and SharingAccess.documentAudience(context) }
                .singleOrNull()?.get(Documents.storageKey) ?: notFound("Belge bulunamadı")
        }
        DownloadLinkDto(s.storage.presignDownload(key), s.clock.now() + s.config.storage.urlTtlSeconds.seconds)
    }

    handle(Api.deleteDocument) {
        val id = pathId("documentId")
        val key = dbQuery {
            val row = SharingAccess.editableDocument(context, id)
            Documents.deleteWhere { Documents.id eq id }
            row[Documents.storageKey]
        }
        // Kayıt silindikten sonra dosya: dosya silinemezse bile kimse ona link alamaz.
        runCatching { s.storage.delete(key) }
        OkResponse()
    }

    // ---------- Veli onayları ----------

    handle(Api.approvals) {
        dbQuery {
            val rows = ApprovalRequests.selectAll()
                .where { (ApprovalRequests.orgId eq user.orgId) and audience(ApprovalRequests.groupId, Access.groupIds(context)) }
                .orderBy(ApprovalRequests.createdAt, SortOrder.DESC).limit(100).toList()
            rows.map { SharingDtos.approval(context, it) }
        }
    }

    handle(Api.createApproval) {
        val req = body
        val title = req.title.trim()
        val description = req.description.trim()
        ensure(title.isNotEmpty() && title.length <= CreateApprovalRequest.MAX_TITLE) { "Başlık 1-${CreateApprovalRequest.MAX_TITLE} karakter olmalı" }
        ensure(description.isNotEmpty() && description.length <= CreateApprovalRequest.MAX_DESCRIPTION) { "Açıklama 1-${CreateApprovalRequest.MAX_DESCRIPTION} karakter olmalı" }
        val (dto, recipients) = dbQuery {
            ensure(req.dueDate == null || req.dueDate!! >= s.clock.today(orgTimezone(user))) { "Son gün geçmiş olamaz" }
            val groupId = req.groupId?.let { parseUuid(it, "groupId") }
            requireAudience(context, groupId)
            val id = UUID.randomUUID()
            ApprovalRequests.insert {
                it[ApprovalRequests.id] = id
                it[orgId] = user.orgId
                it[ApprovalRequests.groupId] = groupId
                it[kind] = req.kind.name
                it[ApprovalRequests.title] = title
                it[ApprovalRequests.description] = description
                it[dueDate] = req.dueDate
                it[createdBy] = user.userId
                it[createdAt] = s.clock.now()
            }
            val row = ApprovalRequests.selectAll().where { ApprovalRequests.id eq id }.single()
            SharingDtos.approval(context, row) to guardiansOfAudience(user, groupId)
        }
        val due = dto.dueDate?.let { " Son gün: ${formatDate(it)}." }.orEmpty()
        s.notifier.notify(recipients, NotificationType.APPROVAL, "${dto.kind.title}: ${dto.title}", dto.description.take(120) + due, mapOf("approvalId" to dto.id))
        dto
    }

    handle(Api.deleteApproval) {
        val id = pathId("approvalId")
        dbQuery {
            requireEditable(context, ApprovalRequests, id, ApprovalRequests.orgId, ApprovalRequests.groupId, ApprovalRequests.createdBy)
            ApprovalRequests.deleteWhere { ApprovalRequests.id eq id } // Yanıtlar ON DELETE CASCADE ile silinir.
        }
        OkResponse()
    }

    handle(Api.approvalResponses) {
        val id = pathId("approvalId")
        dbQuery {
            val row = ApprovalRequests.selectAll().where { (ApprovalRequests.id eq id) and (ApprovalRequests.orgId eq user.orgId) }.singleOrNull()
                ?: notFound("Onay formu bulunamadı")
            row[ApprovalRequests.groupId]?.let { Access.requireStaffGroup(context, it) }
            SharingDtos.approvalResponses(id, SharingAccess.approvalChildren(context, row))
        }
    }

    handle(Api.respondApproval) {
        val id = pathId("approvalId")
        val req = body
        val note = req.note?.trim()?.ifBlank { null }
        ensure((note?.length ?: 0) <= CreateApprovalRequest.MAX_NOTE) { "Not en fazla ${CreateApprovalRequest.MAX_NOTE} karakter olabilir" }
        dbQuery {
            val row = ApprovalRequests.selectAll().where { (ApprovalRequests.id eq id) and (ApprovalRequests.orgId eq user.orgId) }.singleOrNull()
                ?: notFound("Onay formu bulunamadı")
            val participantId = parseUuid(req.participantId, "participantId")
            val child = Access.requireActiveParticipant(context, participantId)
            val groupId = row[ApprovalRequests.groupId]
            ensure(groupId == null || groupId == child[Participants.groupId]) { "Bu onay formu çocuğunuzun sınıfı için değil" }
            row[ApprovalRequests.dueDate]?.let { due ->
                if (s.clock.today(orgTimezone(user)) > due) conflict("Son gün geçti; yanıt artık değiştirilemez", "approval_closed")
            }
            ApprovalResponses.upsert {
                it[approvalId] = id
                it[ApprovalResponses.participantId] = participantId
                it[decision] = req.decision.name
                it[ApprovalResponses.note] = note
                it[decidedBy] = user.userId
                it[decidedAt] = s.clock.now()
            }
            SharingDtos.approvalResponses(id, listOf(child)).single()
        }
    }
}

private object SharingRules {
    data class Bulletin(val title: String, val body: String, val periodLabel: String?, val summary: String?)

    fun bulletin(req: SaveBulletinRequest): Bulletin {
        val title = req.title.trim()
        val body = req.body.trim()
        val summary = req.summary?.trim()?.ifBlank { null }
        ensure(title.isNotEmpty() && title.length <= SaveBulletinRequest.MAX_TITLE) { "Başlık 1-${SaveBulletinRequest.MAX_TITLE} karakter olmalı" }
        ensure(body.isNotEmpty() && body.length <= SaveBulletinRequest.MAX_BODY) { "Metin 1-${SaveBulletinRequest.MAX_BODY} karakter olmalı" }
        ensure((summary?.length ?: 0) <= SaveBulletinRequest.MAX_SUMMARY) { "Özet en fazla ${SaveBulletinRequest.MAX_SUMMARY} karakter olabilir" }
        return Bulletin(title, body, req.periodLabel?.trim()?.ifBlank { null }?.take(60), summary)
    }

    /** Görünen dosya adı: yol ve denetim karakterleri atılır (indirmede ad olarak önerilir, depolama anahtarı değildir). */
    fun fileName(raw: String): String {
        val name = raw.substringAfterLast('/').substringAfterLast('\\').filter { !it.isISOControl() }.trim()
        ensure(name.isNotEmpty() && name.length <= DocumentRules.MAX_FILE_NAME) { "Dosya adı 1-${DocumentRules.MAX_FILE_NAME} karakter olmalı" }
        return name
    }
}

private object SharingAccess {
    /** Veli yayındaki, personel taslak dahil kendi kitlesindeki bülteni görür. */
    fun visibleBulletin(context: UserContext, id: UUID): ResultRow {
        val row = Bulletins.selectAll()
            .where { (Bulletins.id eq id) and (Bulletins.orgId eq context.principal.orgId) and audience(Bulletins.groupId, Access.groupIds(context)) }
            .singleOrNull() ?: notFound("Bülten bulunamadı")
        if (context.principal.isGuardian && row[Bulletins.status] != BulletinStatus.PUBLISHED.name) notFound("Bülten bulunamadı")
        return row
    }

    /**
     * Belgenin kitlesi: kurum geneli, kişinin sınıflarından biri ya da kişinin çocuğu. Tek çocuğa gönderilen belgeyi
     * veli (kendi çocuğu), müdür ve öğretmen görür; diğer personel (muhasebe, servis) yalnızca kendi gönderdiğini görür
     * (kişisel belge sağlık raporu gibi hassas içerik taşıyabilir).
     */
    fun documentAudience(context: UserContext): Op<Boolean> {
        val user = context.principal
        val groups = Access.groupIds(context)
        val shared = (Documents.participantId.isNull()) and
            (if (groups.isEmpty()) Documents.groupId.isNull() else (Documents.groupId.isNull() or (Documents.groupId inList groups)))
        val personal: Op<Boolean> = when {
            user.isGuardian -> Access.childIds(user).let { if (it.isEmpty()) Op.FALSE else Documents.participantId inList it }
            user.role in AccessRules.CLASSROOM -> Access.staffChildScope(context)
                ?.let { scope -> if (scope.isEmpty()) Op.FALSE else Documents.participantId inList scope }
                ?: Documents.participantId.isNotNull()
            else -> (Documents.participantId.isNotNull()) and (Documents.createdBy eq user.userId)
        }
        // Silinen çocuğa gönderilmiş kişisel belge listelenmez (geri alınırsa döner).
        val deleted = Participants.select(Participants.id).where { (Participants.orgId eq user.orgId) and Participants.deletedAt.isNotNull() }
        return shared or (personal and (Documents.participantId notInSubQuery deleted))
    }

    fun editableDocument(context: UserContext, id: UUID): ResultRow {
        val row = Documents.selectAll().where { (Documents.id eq id) and (Documents.orgId eq context.principal.orgId) }.singleOrNull()
            ?: notFound("Belge bulunamadı")
        val participantId = row[Documents.participantId]
        if (participantId != null) Access.requireParticipant(context, participantId) else requireAudience(context, row[Documents.groupId])
        Access.requireAuthorOrClassroom(context.principal, row[Documents.createdBy])
        return row
    }

    /** Onay formunun çocukları: veliye kendi çocukları, personele kapsamındaki çocuklar. */
    fun approvalChildren(context: UserContext, row: ResultRow): List<ResultRow> {
        val user = context.principal
        val groupId = row[ApprovalRequests.groupId]
        return if (user.isGuardian) {
            val mine = Access.childIds(user)
            if (mine.isEmpty()) emptyList()
            else Participants.selectAll().where { (Participants.id inList mine) and (Participants.active eq true) }
                .filter { groupId == null || it[Participants.groupId] == groupId }
        } else {
            val groups = if (groupId != null) setOf(groupId) else Access.groupIds(context)
            groups.flatMap { Access.visibleChildrenOf(context, it) }.sortedBy { it[Participants.firstName] }
        }
    }
}

private object SharingDtos {
    fun bulletins(rows: List<ResultRow>): List<BulletinDto> {
        val users = userNames(rows.map { it[Bulletins.createdBy] })
        val groups = groupNames(rows.map { it[Bulletins.groupId] })
        return rows.map {
            BulletinDto(
                id = it[Bulletins.id].toString(),
                groupId = it[Bulletins.groupId]?.toString(),
                groupName = it[Bulletins.groupId]?.let(groups::get),
                title = it[Bulletins.title],
                periodLabel = it[Bulletins.periodLabel],
                summary = it[Bulletins.summary],
                body = it[Bulletins.body],
                status = BulletinStatus.valueOf(it[Bulletins.status]),
                publishedAt = it[Bulletins.publishedAt],
                createdByName = users[it[Bulletins.createdBy]].orEmpty(),
                createdAt = it[Bulletins.createdAt],
                updatedAt = it[Bulletins.updatedAt],
            )
        }
    }

    fun documents(rows: List<ResultRow>): List<DocumentDto> {
        val users = userNames(rows.map { it[Documents.createdBy] })
        val groups = groupNames(rows.map { it[Documents.groupId] })
        val children = participantNames(rows.mapNotNull { it[Documents.participantId] })
        return rows.map {
            DocumentDto(
                id = it[Documents.id].toString(),
                title = it[Documents.title],
                description = it[Documents.description],
                groupId = it[Documents.groupId]?.toString(),
                groupName = it[Documents.groupId]?.let(groups::get),
                participantId = it[Documents.participantId]?.toString(),
                participantName = it[Documents.participantId]?.let(children::get),
                fileName = it[Documents.fileName],
                contentType = it[Documents.contentType],
                sizeBytes = it[Documents.sizeBytes],
                createdByName = users[it[Documents.createdBy]].orEmpty(),
                createdAt = it[Documents.createdAt],
            )
        }
    }

    fun approval(context: UserContext, row: ResultRow): ApprovalRequestDto {
        val id = row[ApprovalRequests.id]
        val responses = approvalResponses(id, SharingAccess.approvalChildren(context, row))
        val groupId = row[ApprovalRequests.groupId]
        return ApprovalRequestDto(
            id = id.toString(),
            kind = ApprovalKind.valueOf(row[ApprovalRequests.kind]),
            title = row[ApprovalRequests.title],
            description = row[ApprovalRequests.description],
            groupId = groupId?.toString(),
            groupName = groupId?.let { groupNames(listOf(it))[it] },
            dueDate = row[ApprovalRequests.dueDate],
            createdByName = userNames(listOf(row[ApprovalRequests.createdBy]))[row[ApprovalRequests.createdBy]].orEmpty(),
            createdAt = row[ApprovalRequests.createdAt],
            approvedCount = responses.count { it.decision == ConsentDecision.APPROVED },
            declinedCount = responses.count { it.decision == ConsentDecision.DECLINED },
            pendingCount = responses.count { it.decision == null },
            myResponses = if (context.principal.isGuardian) responses else emptyList(),
        )
    }

    fun approvalResponses(approvalId: UUID, children: List<ResultRow>): List<ApprovalResponseDto> {
        val ids = children.map { it[Participants.id] }
        val rows = if (ids.isEmpty()) emptyMap()
        else ApprovalResponses.selectAll()
            .where { (ApprovalResponses.approvalId eq approvalId) and (ApprovalResponses.participantId inList ids) }
            .associateBy { it[ApprovalResponses.participantId] }
        val names = userNames(rows.values.map { it[ApprovalResponses.decidedBy] })
        return children.map { c ->
            val r = rows[c[Participants.id]]
            ApprovalResponseDto(
                participantId = c[Participants.id].toString(),
                participantName = c.participantName,
                decision = r?.let { ConsentDecision.valueOf(it[ApprovalResponses.decision]) },
                note = r?.get(ApprovalResponses.note),
                decidedByName = r?.get(ApprovalResponses.decidedBy)?.let(names::get),
                decidedAt = r?.get(ApprovalResponses.decidedAt),
            )
        }
    }
}
