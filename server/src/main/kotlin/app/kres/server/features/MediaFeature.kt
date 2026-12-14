package app.kres.server.features

import app.kres.server.auth.UserPrincipal
import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.server.storage.StorageKeys
import app.kres.shared.api.Api
import app.kres.shared.model.*
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import java.util.UUID

fun ApiRegistry.mediaFeature(s: Services) {

    handle(Api.createUpload) {
        val req = body
        ensure(UploadRules.kindOf(req.contentType) != null) { "Desteklenmeyen dosya türü: ${req.contentType}" }
        ensure(UploadRules.kindOf(req.contentType) == req.kind) { "Dosya türü ile medya türü uyuşmuyor" }
        ensure(req.sizeBytes in 1..s.config.storage.maxUploadBytes) { "Dosya en fazla ${s.config.storage.maxUploadBytes / 1024 / 1024} MB olabilir" }
        ensure(req.participantIds.isNotEmpty()) { "Fotoğraftaki en az bir çocuğu etiketleyin" }
        ensure((req.caption?.length ?: 0) <= UploadRules.CAPTION_MAX_LENGTH) { "Açıklama en fazla ${UploadRules.CAPTION_MAX_LENGTH} karakter olabilir" }

        dbQuery {
            val groupId = parseUuid(req.groupId, "groupId")
            Access.requireStaffGroup(context, groupId)
            val tagged = req.participantIds.map { parseUuid(it, "participantId") }.toSet()
            val inGroup = Participants.select(Participants.id)
                .where { (Participants.id inList tagged) and (Participants.groupId eq groupId) and (Participants.active eq true) }
                .map { it[Participants.id] }.toSet()
            ensure(inGroup == tagged) { "Etiketlenen çocuklar bu sınıfta değil" }

            // KVKK: velisi fotoğraf/video açık rızası vermemiş çocuk etiketlenemez.
            val consent = Policy.mediaConsent(user.orgId, tagged)
            val withoutConsent = tagged.filter { consent[it] != true }
            if (withoutConsent.isNotEmpty()) {
                val names = participantNames(withoutConsent).values.joinToString()
                throw ApiException(io.ktor.http.HttpStatusCode.Conflict, "media_consent_missing", "Şu çocuklar için veli fotoğraf izni yok: $names")
            }

            val mediaId = UUID.randomUUID()
            val now = s.clock.now()
            val local = now.toLocalDateTime(TimeZone.UTC)
            val key = StorageKeys.media(user.orgId.toString(), mediaId.toString(), req.contentType, local.year, local.monthNumber)
            Media.insert {
                it[id] = mediaId
                it[orgId] = user.orgId
                it[Media.groupId] = groupId
                it[kind] = req.kind.name
                it[storageKey] = key
                it[contentType] = req.contentType
                it[sizeBytes] = req.sizeBytes
                it[caption] = req.caption?.trim()?.ifBlank { null }
                it[status] = "PENDING"
                it[uploadedBy] = user.userId
                it[createdAt] = now
            }
            MediaTags.batchInsert(tagged) { pid ->
                this[MediaTags.mediaId] = mediaId
                this[MediaTags.participantId] = pid
            }
            val ticket = s.storage.presignUpload(key, req.contentType, req.sizeBytes)
            UploadTicket(mediaId.toString(), ticket.url, ticket.method, ticket.headers, ticket.expiresAt)
        }
    }

    handle(Api.completeUpload) {
        val mediaId = pathId("mediaId")
        val (row, groupId) = dbQuery {
            val row = Media.selectAll().where { (Media.id eq mediaId) and (Media.orgId eq user.orgId) }.singleOrNull() ?: notFound("Medya bulunamadı")
            Access.requireStaffGroup(context, row[Media.groupId])
            row to row[Media.groupId]
        }
        val key = row[Media.storageKey]
        val actualSize = s.storage.sizeOf(key) ?: badRequest("Dosya henüz yüklenmemiş", "upload_missing")
        // Süreli link boyutu sınırlamaz: bildirilenden farklı (ör. çok daha büyük) dosya kabul edilmez ve silinir.
        if (actualSize != row[Media.sizeBytes]) {
            runCatching { s.storage.delete(key) }
            badRequest("Yüklenen dosyanın boyutu bildirilenle aynı değil; yeniden yükleyin", "upload_size_mismatch")
        }
        val (dto, tagged, wasPending) = dbQuery {
            val wasPending = Media.update({ (Media.id eq mediaId) and (Media.status eq "PENDING") }) { it[status] = "READY" } > 0
            val dto = mediaDtos(s, Media.selectAll().where { Media.id eq mediaId }.toList()).single()
            Triple(dto, dto.taggedParticipantIds.map(UUID::fromString), wasPending)
        }
        if (wasPending) {
            // Her veli yalnızca kendi çocuğunun adını görür.
            val byGuardian = dbQuery {
                Guardianships.join(Users, JoinType.INNER, Guardianships.userId, Users.id)
                    .selectAll().where { (Guardianships.participantId inList tagged) and (Users.active eq true) }
                    .groupBy({ it[Guardianships.userId] }, { it[Guardianships.participantId] })
            }
            val names = dbQuery { participantNames(tagged) }
            byGuardian.forEach { (guardian, children) ->
                val who = children.joinToString { names[it]?.substringBefore(' ').orEmpty() }
                val what = if (dto.kind == MediaKind.VIDEO) "video" else "fotoğraf"
                s.notifier.notify(listOf(guardian), NotificationType.MEDIA, "Yeni $what", "$who için yeni bir $what paylaşıldı", mapOf("mediaId" to dto.id, "groupId" to groupId.toString()))
            }
        }
        dto
    }

    handle(Api.deleteMedia) {
        val mediaId = pathId("mediaId")
        val key = dbQuery {
            val row = Media.selectAll().where { (Media.id eq mediaId) and (Media.orgId eq user.orgId) }.singleOrNull() ?: notFound("Medya bulunamadı")
            Access.requireStaffGroup(context, row[Media.groupId])
            Access.requireAuthorOrClassroom(user, row[Media.uploadedBy])
            Media.deleteWhere { Media.id eq mediaId } // Etiketler ON DELETE CASCADE ile silinir.
            listOfNotNull(row[Media.storageKey], row[Media.thumbnailKey])
        }
        // Kayıt silindikten sonra dosya: dosya silinemezse bile kimse ona link alamaz.
        key.forEach { runCatching { s.storage.delete(it) } }
        OkResponse()
    }

    handle(Api.media) {
        val limit = (queryInt("limit") ?: 30).coerceIn(1, 100)
        dbQuery { mediaPage(s, context, queryId("groupId"), queryId("participantId"), query("cursor"), limit) }
    }
}

/**
 * Medya akışı. Veli için yalnızca çocuğunun etiketli olduğu medya döner ve etiket listesinde
 * yalnızca kendi çocukları görünür (sınıftaki diğer çocukların adları sızmaz).
 */
fun mediaPage(s: Services, context: UserContext, groupId: UUID?, participantId: UUID?, cursor: String?, limit: Int): MediaPage {
    val user = context.principal
    val visibleChildren: Set<UUID>? = if (user.isGuardian) Access.childIds(user) else null
    participantId?.let { Access.requireParticipant(context, it) }
    groupId?.let { if (!user.isGuardian) Access.requireStaffGroup(context, it) }
    // Veliyi etiket süzgeci sınırlar (çocuğu sınıftan ayrılsa da kendi fotoğraflarını görür); personeli sınıfları.
    var condition: Op<Boolean> = (Media.orgId eq user.orgId) and (Media.status eq "READY")
    if (!user.isGuardian) {
        val groups = Access.groupIds(context)
        if (groups.isEmpty()) return MediaPage(emptyList())
        condition = condition and (Media.groupId inList groups)
    }
    if (groupId != null) condition = condition and (Media.groupId eq groupId)
    val tagFilter = participantId?.let { setOf(it) } ?: visibleChildren
    if (tagFilter != null) {
        if (tagFilter.isEmpty()) return MediaPage(emptyList())
        condition = condition and exists(
            MediaTags.selectAll().where { (MediaTags.mediaId eq Media.id) and (MediaTags.participantId inList tagFilter) }
        )
    }
    if (cursor != null) {
        val (millis, id) = cursor.split('_').takeIf { it.size == 2 } ?: badRequest("Geçersiz sayfa imleci")
        val at = Instant.fromEpochMilliseconds(millis.toLongOrNull() ?: badRequest("Geçersiz sayfa imleci"))
        val lastId = parseUuid(id, "cursor")
        condition = condition and ((Media.createdAt less at) or ((Media.createdAt eq at) and (Media.id less lastId)))
    }
    val rows = Media.selectAll().where(condition)
        .orderBy(Media.createdAt to SortOrder.DESC, Media.id to SortOrder.DESC)
        .limit(limit + 1).toList()
    val page = rows.take(limit)
    val next = if (rows.size > limit) page.last().let { "${it[Media.createdAt].toEpochMilliseconds()}_${it[Media.id]}" } else null
    return MediaPage(mediaDtos(s, page, visibleChildren), next)
}

fun mediaDtos(s: Services, rows: List<ResultRow>, visibleChildren: Set<UUID>? = null): List<MediaDto> {
    if (rows.isEmpty()) return emptyList()
    val ids = rows.map { it[Media.id] }
    val tags = MediaTags.selectAll().where { MediaTags.mediaId inList ids }
        .groupBy({ it[MediaTags.mediaId] }, { it[MediaTags.participantId] })
        .mapValues { (_, list) -> if (visibleChildren == null) list else list.filter { it in visibleChildren } }
    val names = participantNames(tags.values.flatten())
    val uploaders = userNames(rows.map { it[Media.uploadedBy] })
    return rows.map { r ->
        val tagged = tags[r[Media.id]].orEmpty()
        MediaDto(
            id = r[Media.id].toString(),
            groupId = r[Media.groupId].toString(),
            kind = MediaKind.valueOf(r[Media.kind]),
            caption = r[Media.caption],
            url = s.storage.presignDownload(r[Media.storageKey]),
            contentType = r[Media.contentType],
            createdAt = r[Media.createdAt],
            uploadedByName = uploaders[r[Media.uploadedBy]].orEmpty(),
            taggedParticipantIds = tagged.map { it.toString() },
            taggedNames = tagged.mapNotNull { names[it] },
            thumbnailUrl = r[Media.thumbnailKey]?.let { s.storage.presignDownload(it) },
        )
    }
}
