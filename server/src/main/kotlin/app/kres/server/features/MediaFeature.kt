package app.kres.server.features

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
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNull
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import java.util.UUID

/*
 * Gönderiler: bir ya da birden fazla fotoğraf / video, açıklama ve kitle. Kitle sınıflardır ya da tüm okul.
 *   1. [Api.createPost] gönderiyi PENDING açar ve her dosya için süreli yükleme linki verir,
 *   2. istemci dosyaları doğrudan depolamaya yükler,
 *   3. [Api.completePost] boyutları denetler, gönderiyi yayınlar ve kitledeki velilere bildirim gönderir.
 * Veli, çocuğunun (kaydı süren) sınıfına ve tüm okula giden gönderileri görür. Eski (V35 öncesi) etiketli
 * paylaşımlar ayrıca etiketli çocuğun velisine görünmeye devam eder.
 */
fun ApiRegistry.mediaFeature(s: Services) {

    handle(Api.createPost) {
        val req = body
        ensure(req.items.isNotEmpty()) { "En az bir fotoğraf ya da video seçin" }
        ensure(req.items.size <= UploadRules.MAX_ITEMS) { "Bir gönderide en fazla ${UploadRules.MAX_ITEMS} fotoğraf / video olabilir" }
        ensure((req.caption?.length ?: 0) <= UploadRules.CAPTION_MAX_LENGTH) { "Açıklama en fazla ${UploadRules.CAPTION_MAX_LENGTH} karakter olabilir" }
        req.items.forEach { item ->
            val kind = UploadRules.kindOf(item.contentType)
            ensure(kind != null) { "Desteklenmeyen dosya türü: ${item.contentType}" }
            ensure(kind == item.kind) { "Dosya türü ile medya türü uyuşmuyor" }
            val max = maxBytes(s, item.kind)
            ensure(item.sizeBytes >= 1) { "Dosya boş" }
            if (item.sizeBytes > max) {
                val what = if (item.kind == MediaKind.VIDEO) "Video" else "Fotoğraf"
                badRequest("$what en fazla ${max / 1024 / 1024} MB olabilir", "upload_too_large")
            }
        }

        dbQuery {
            val groups = req.groupIds.map { parseUuid(it, "groupId") }.distinct()
            requirePostAudience(context, groups, req.wholeSchool)
            val tagged = req.participantIds.map { parseUuid(it, "participantId") }.toSet()
            requireTaggable(context, tagged, groups, req.wholeSchool)

            val postId = UUID.randomUUID()
            val now = s.clock.now()
            val local = now.toLocalDateTime(TimeZone.UTC)
            Posts.insert {
                it[id] = postId
                it[orgId] = user.orgId
                it[caption] = req.caption?.trim()?.ifBlank { null }
                it[wholeSchool] = req.wholeSchool
                it[taggedOnly] = false
                it[status] = "PENDING"
                it[uploadedBy] = user.userId
                it[createdAt] = now
            }
            if (!req.wholeSchool) {
                PostGroups.batchInsert(groups) { g ->
                    this[PostGroups.postId] = postId
                    this[PostGroups.groupId] = g
                }
            }
            val uploads = req.items.mapIndexed { index, item ->
                val mediaId = UUID.randomUUID()
                val key = StorageKeys.media(user.orgId.toString(), mediaId.toString(), item.contentType, local.year, local.monthNumber)
                Media.insert {
                    it[id] = mediaId
                    it[orgId] = user.orgId
                    it[Media.postId] = postId
                    it[position] = index
                    it[groupId] = groups.singleOrNull()?.takeIf { !req.wholeSchool }
                    it[kind] = item.kind.name
                    it[storageKey] = key
                    it[contentType] = item.contentType
                    it[sizeBytes] = item.sizeBytes
                    it[status] = "PENDING"
                    it[uploadedBy] = user.userId
                    it[createdAt] = now
                }
                if (tagged.isNotEmpty()) {
                    MediaTags.batchInsert(tagged) { pid ->
                        this[MediaTags.mediaId] = mediaId
                        this[MediaTags.participantId] = pid
                    }
                }
                val ticket = s.storage.presignUpload(key, item.contentType, item.sizeBytes)
                UploadTicket(mediaId.toString(), ticket.url, ticket.method, ticket.headers, ticket.expiresAt)
            }
            PostUploadTicket(postId.toString(), uploads)
        }
    }

    handle(Api.completePost) {
        val postId = pathId("postId")
        val items = dbQuery {
            val post = requirePostEditable(context, postId)
            // Yayınlamayı yalnızca gönderiyi açan kişi yapar.
            if (post[Posts.uploadedBy] != user.userId) notFound("Gönderi bulunamadı")
            Media.selectAll().where { Media.postId eq postId }.toList()
        }
        // Süreli link boyutu sınırlamaz: bildirilenden farklı (ör. çok daha büyük) dosya kabul edilmez ve silinir.
        for (row in items) {
            val key = row[Media.storageKey]
            val actual = s.storage.sizeOf(key) ?: badRequest("Dosya henüz yüklenmemiş", "upload_missing")
            if (actual != row[Media.sizeBytes]) {
                runCatching { s.storage.delete(key) }
                badRequest("Yüklenen dosyanın boyutu bildirilenle aynı değil; yeniden yükleyin", "upload_size_mismatch")
            }
        }
        val (dto, recipients, wasPending) = dbQuery {
            Media.update({ (Media.postId eq postId) and (Media.status eq "PENDING") }) { it[status] = "READY" }
            val wasPending = Posts.update({ (Posts.id eq postId) and (Posts.status eq "PENDING") }) { it[status] = "READY" } > 0
            val row = Posts.selectAll().where { Posts.id eq postId }.single()
            val dto = postDtos(s, context, listOf(row)).single()
            val recipients = if (!wasPending) emptySet()
            else if (row[Posts.wholeSchool]) guardiansOfAudience(user, null)
            else dto.groupIds.flatMap { guardiansOfAudience(user, UUID.fromString(it)) }.toSet()
            Triple(dto, recipients, wasPending)
        }
        if (wasPending && recipients.isNotEmpty()) {
            val photos = dto.media.count { it.kind == MediaKind.PHOTO }
            val videos = dto.media.count { it.kind == MediaKind.VIDEO }
            val what = listOfNotNull(
                photos.takeIf { it > 0 }?.let { "$it fotoğraf" },
                videos.takeIf { it > 0 }?.let { "$it video" },
            ).joinToString(" ve ")
            val body = dto.caption?.take(140) ?: "${dto.uploadedByName} $what paylaştı"
            s.notifier.notify(recipients.toList(), NotificationType.MEDIA, "Yeni gönderi", body, mapOf("postId" to dto.id))
        }
        dto
    }

    handle(Api.deletePost) {
        val postId = pathId("postId")
        val keys = dbQuery {
            val post = requirePostEditable(context, postId)
            Access.requireAuthorOrClassroom(user, post[Posts.uploadedBy])
            val keys = Media.select(Media.storageKey, Media.thumbnailKey).where { Media.postId eq postId }
                .flatMap { listOfNotNull(it[Media.storageKey], it[Media.thumbnailKey]) }
            Posts.deleteWhere { Posts.id eq postId } // Medya, etiketler ve sınıflar ON DELETE CASCADE ile silinir.
            keys
        }
        // Kayıt silindikten sonra dosya: dosya silinemezse bile kimse ona link alamaz.
        keys.forEach { runCatching { s.storage.delete(it) } }
        OkResponse()
    }

    handle(Api.posts) {
        val limit = (queryInt("limit") ?: 20).coerceIn(1, 50)
        dbQuery { postPage(s, context, queryId("groupId"), query("cursor"), limit) }
    }

    handle(Api.media) {
        val limit = (queryInt("limit") ?: 30).coerceIn(1, 100)
        dbQuery { mediaPage(s, context, queryId("groupId"), queryId("participantId"), query("cursor"), limit) }
    }
}

private fun maxBytes(s: Services, kind: MediaKind): Long =
    if (kind == MediaKind.VIDEO) minOf(UploadRules.VIDEO_MAX_BYTES, s.config.storage.maxUploadBytes) else s.config.storage.maxUploadBytes

/**
 * Personelin gönderi kitlesi: tüm okul ORG_BROADCAST izni ister; sınıflar personelin erişebildiği sınıflar olmalı
 * (öğretmen yalnızca kendi sınıfları).
 */
internal fun requirePostAudience(context: UserContext, groups: List<UUID>, wholeSchool: Boolean) {
    if (wholeSchool) {
        requireAudience(context, null)
    } else {
        ensure(groups.isNotEmpty()) { "Bir sınıf ya da tüm okul seçin" }
        groups.forEach { Access.requireStaffGroup(context, it) }
    }
}

/**
 * Gönderide görünen (etiketlenen) çocuklar: kitledeki sınıflarda (tüm okulda kurumda) kaydı süren çocuklar olmalı.
 * KVKK: velisi fotoğraf / video açık rızası vermemiş çocuk etiketlenemez (409 `media_consent_missing`).
 */
internal fun requireTaggable(context: UserContext, tagged: Set<UUID>, groups: List<UUID>, wholeSchool: Boolean) {
    if (tagged.isEmpty()) return
    val user = context.principal
    val found = Participants.select(Participants.id).where {
        var op: Op<Boolean> = (Participants.id inList tagged) and (Participants.orgId eq user.orgId) and
            (Participants.active eq true) and Participants.deletedAt.isNull()
        if (!wholeSchool) op = op and (Participants.groupId inList groups)
        op
    }.map { it[Participants.id] }.toSet()
    ensure(found == tagged) { "Etiketlenen çocuklar gönderinin sınıflarında değil" }
    tagged.forEach { Access.requireParticipant(context, it) }
    val consent = Policy.mediaConsent(user.orgId, tagged)
    val withoutConsent = tagged.filter { consent[it] != true }
    if (withoutConsent.isNotEmpty()) {
        val names = participantNames(withoutConsent).values.joinToString()
        conflict("Şu çocuklar için veli fotoğraf izni yok: $names", "media_consent_missing")
    }
}

/** Gönderiyi değiştirme / silme: kurumun gönderisi ve kişi gönderinin bütün kitlesine paylaşım yapabilir. */
internal fun requirePostEditable(context: UserContext, postId: UUID): ResultRow {
    val row = Posts.selectAll().where { (Posts.id eq postId) and (Posts.orgId eq context.principal.orgId) }.singleOrNull()
        ?: notFound("Gönderi bulunamadı")
    if (context.principal.isGuardian) notFound("Gönderi bulunamadı")
    val groups = PostGroups.select(PostGroups.groupId).where { PostGroups.postId eq postId }.map { it[PostGroups.groupId] }
    if (row[Posts.wholeSchool]) requireAudience(context, null) else groups.forEach { Access.requireStaffGroup(context, it) }
    return row
}

/**
 * Kişinin görebildiği gönderiler; hiçbiri yoksa null.
 * - Veli: çocuklarının (kaydı süren) sınıflarına ve tüm okula gidenler ile çocuğunun etiketli olduğu gönderiler.
 *   Eski (V35 öncesi) paylaşımlar ([Posts.taggedOnly]) yalnızca etiketli çocuğun velisine görünür, kitle genişlemez.
 * - Personel: erişebildiği sınıflara ve tüm okula gidenler (geniş kapsamlı personel hepsini).
 * - [participantId]: o çocuğun sınıfına ve tüm okula gidenler ile çocuğun etiketli olduğu eski paylaşımlar.
 */
private fun visiblePosts(context: UserContext, groupId: UUID?, participantId: UUID?): Op<Boolean>? {
    val user = context.principal
    var condition: Op<Boolean> = (Posts.orgId eq user.orgId) and (Posts.status eq "READY")
    val children: Set<UUID>? = when {
        participantId != null -> setOf(Access.requireParticipant(context, participantId)[Participants.id])
        user.isGuardian -> Access.childIds(user)
        else -> null
    }
    if (children != null) {
        if (children.isEmpty()) return null
        val childGroups = Participants.select(Participants.groupId).where {
            var op: Op<Boolean> = Participants.id inList children
            if (participantId == null) op = op and (Participants.active eq true)
            op
        }.map { it[Participants.groupId] }.toSet()
        // Eski paylaşım (taggedOnly) yalnızca etiketli çocuğun velisine görünür; yenileri sınıfa ya da tüm okula.
        var classLevel: Op<Boolean> = Posts.wholeSchool eq true
        if (childGroups.isNotEmpty()) classLevel = classLevel or inGroups(childGroups)
        val audience = ((Posts.taggedOnly eq false) and classLevel) or exists(
            Media.join(MediaTags, JoinType.INNER, Media.id, MediaTags.mediaId).select(Media.id)
                .where { (Media.postId eq Posts.id) and (MediaTags.participantId inList children) },
        )
        condition = condition and audience
    } else if (Access.staffChildScope(context) != null) {
        val groups = Access.groupIds(context)
        condition = condition and if (groups.isEmpty()) (Posts.wholeSchool eq true) else ((Posts.wholeSchool eq true) or inGroups(groups))
    }
    if (groupId != null) {
        if (!user.isGuardian) Access.requireStaffGroup(context, groupId)
        condition = condition and ((Posts.wholeSchool eq true) or inGroups(setOf(groupId)))
    }
    return condition
}

private fun inGroups(groups: Set<UUID>): Op<Boolean> =
    exists(PostGroups.select(PostGroups.postId).where { (PostGroups.postId eq Posts.id) and (PostGroups.groupId inList groups) })

private fun parseCursor(cursor: String): Pair<Instant, UUID> {
    val (millis, id) = cursor.split('_').takeIf { it.size == 2 } ?: badRequest("Geçersiz sayfa imleci")
    val at = Instant.fromEpochMilliseconds(millis.toLongOrNull() ?: badRequest("Geçersiz sayfa imleci"))
    return at to parseUuid(id, "cursor")
}

/** Gönderi sayfası (yeniden eskiye). */
fun postPage(s: Services, context: UserContext, groupId: UUID?, cursor: String?, limit: Int): PostPage {
    var condition = visiblePosts(context, groupId, null) ?: return PostPage(emptyList())
    if (cursor != null) {
        val (at, lastId) = parseCursor(cursor)
        condition = condition and ((Posts.createdAt less at) or ((Posts.createdAt eq at) and (Posts.id less lastId)))
    }
    val rows = Posts.selectAll().where(condition)
        .orderBy(Posts.createdAt to SortOrder.DESC, Posts.id to SortOrder.DESC)
        .limit(limit + 1).toList()
    val page = rows.take(limit)
    val next = if (rows.size > limit) page.last().let { "${it[Posts.createdAt].toEpochMilliseconds()}_${it[Posts.id]}" } else null
    return PostPage(postDtos(s, context, page), next)
}

fun postDtos(s: Services, context: UserContext, rows: List<ResultRow>): List<PostDto> {
    if (rows.isEmpty()) return emptyList()
    val user = context.principal
    val ids = rows.map { it[Posts.id] }
    val visibleChildren = if (user.isGuardian) Access.childIds(user) else null
    val media = mediaDtos(
        s, Media.selectAll().where { (Media.postId inList ids) and (Media.status eq "READY") }
            .orderBy(Media.position to SortOrder.ASC).toList(),
        visibleChildren,
    ).groupBy { it.postId }
    val groups = PostGroups.selectAll().where { PostGroups.postId inList ids }
        .groupBy({ it[PostGroups.postId] }, { it[PostGroups.groupId] })
    // Veli, başka sınıfların adlarını görmez: yalnızca çocuklarının sınıfları.
    val ownGroups = if (user.isGuardian) Access.groupIds(context) else null
    val names = groupNames(groups.values.flatten())
    val uploaders = userNames(rows.map { it[Posts.uploadedBy] })
    return rows.map { r ->
        val id = r[Posts.id]
        val targets = groups[id].orEmpty().filter { ownGroups == null || it in ownGroups }.sortedBy { names[it] }
        val caption = r[Posts.caption]
        PostDto(
            id = id.toString(),
            caption = caption,
            createdAt = r[Posts.createdAt],
            uploadedByName = uploaders[r[Posts.uploadedBy]].orEmpty(),
            wholeSchool = r[Posts.wholeSchool],
            groupIds = targets.map { it.toString() },
            groupNames = targets.mapNotNull { names[it] },
            media = media[id.toString()].orEmpty().map { it.copy(caption = caption) },
        )
    }
}

/**
 * Gönderilerdeki fotoğraf ve videolar tek tek (çocuğun günündeki "son fotoğraflar" gibi küçük listeler için).
 * Görünürlük gönderilerle aynıdır.
 */
fun mediaPage(s: Services, context: UserContext, groupId: UUID?, participantId: UUID?, cursor: String?, limit: Int): MediaPage {
    var condition = visiblePosts(context, groupId, participantId) ?: return MediaPage(emptyList())
    condition = condition and (Media.status eq "READY")
    if (cursor != null) {
        val (at, lastId) = parseCursor(cursor)
        condition = condition and ((Media.createdAt less at) or ((Media.createdAt eq at) and (Media.id less lastId)))
    }
    val rows = Media.join(Posts, JoinType.INNER, Media.postId, Posts.id).selectAll().where(condition)
        .orderBy(Media.createdAt to SortOrder.DESC, Media.id to SortOrder.DESC)
        .limit(limit + 1).toList()
    val page = rows.take(limit)
    val next = if (rows.size > limit) page.last().let { "${it[Media.createdAt].toEpochMilliseconds()}_${it[Media.id]}" } else null
    val visibleChildren = if (context.principal.isGuardian) Access.childIds(context.principal) else null
    val captions = page.associate { it[Media.id] to it[Posts.caption] }
    return MediaPage(mediaDtos(s, page, visibleChildren).map { it.copy(caption = captions[UUID.fromString(it.id)]) }, next)
}

/** Medya kayıtları → DTO. Veliye etiket listesinde yalnızca kendi çocukları görünür (sınıftaki diğer adlar sızmaz). */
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
            groupId = r[Media.groupId]?.toString(),
            kind = MediaKind.valueOf(r[Media.kind]),
            caption = r[Media.caption],
            url = s.storage.presignDownload(r[Media.storageKey]),
            contentType = r[Media.contentType],
            createdAt = r[Media.createdAt],
            uploadedByName = uploaders[r[Media.uploadedBy]].orEmpty(),
            taggedParticipantIds = tagged.map { it.toString() },
            taggedNames = tagged.mapNotNull { names[it] },
            thumbnailUrl = r[Media.thumbnailKey]?.let { s.storage.presignDownload(it) },
            postId = r[Media.postId].toString(),
        )
    }
}
