package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.server.storage.StorageKeys
import app.kres.shared.api.HomeworkApi
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import java.util.UUID
import kotlin.time.Duration.Companion.hours

/*
 * Ödev takibi (bkz. shared model/Homework.kt, api/HomeworkApi.kt).
 *
 * Kurallar:
 * - Personel: HOMEWORK modülü (uç noktada) + sınıf kapsamı (Access.requireStaffGroup). Öğretmenin kapsamı diğer
 *   modüllerle aynıdır (AccessRules.defaultTeacherScope); servis görevlisine modül açılırsa yalnız rotasındaki çocuklar.
 *   Ödevi silmek ve fotoğrafını değiştirmek: veren kişi ya da sınıf personeli (müdür, öğretmen).
 * - Veli: yalnızca kendi çocuğunun hedeflendiği ödevleri görür; yalnızca kendi çocuğunu işaretler. Başka çocuğun
 *   ödevi yokmuş gibi 404 döner (varlığı sızmaz).
 * - Bildirim yalnızca hedeflenen çocukların (açık hesaplı) velilerine gider.
 * - Fotoğraf linkleri süreli ve imzalıdır; yalnızca ödevi görebilen kişinin yanıtında üretilir.
 */
fun ApiRegistry.homeworkFeature(s: Services) {

    handle(HomeworkApi.list) {
        val groupFilter = queryId("groupId")
        dbQuery {
            val rows = if (user.isGuardian) {
                val mine = Access.childIds(user)
                val ids = if (mine.isEmpty()) emptySet()
                else HomeworkTargets.select(HomeworkTargets.homeworkId).where { HomeworkTargets.participantId inList mine }
                    .map { it[HomeworkTargets.homeworkId] }.toSet()
                if (ids.isEmpty()) emptyList()
                else Homework.selectAll().where { (Homework.id inList ids) and (Homework.orgId eq user.orgId) }
                    .orderBy(Homework.createdAt, SortOrder.DESC).limit(LIST_LIMIT).toList()
            } else {
                val groups = if (groupFilter != null) setOf(Access.requireStaffGroup(context, groupFilter)[Groups.id]) else Access.groupIds(context)
                if (groups.isEmpty()) emptyList()
                else Homework.selectAll().where { (Homework.orgId eq user.orgId) and (Homework.groupId inList groups) }
                    .orderBy(Homework.createdAt, SortOrder.DESC).limit(LIST_LIMIT).toList()
            }
            val dtos = HomeworkData.dtos(context, s, rows, withChildren = user.isGuardian)
            // Servis gibi dar kapsamlı personel, kapsamındaki hiçbir çocuğa verilmemiş ödevi görmez.
            if (!user.isGuardian && Access.staffChildScope(context) != null) dtos.filter { it.targetCount > 0 } else dtos
        }
    }

    handle(HomeworkApi.detail) {
        val id = pathId("homeworkId")
        dbQuery { HomeworkData.detail(context, s, HomeworkData.requireVisible(context, id)) }
    }

    handle(HomeworkApi.create) {
        val req = body
        val title = req.title.trim()
        val description = req.description.trim()
        ensure(title.isNotEmpty()) { "Ödevin başlığını yazın" }
        ensure(title.length <= CreateHomeworkRequest.MAX_TITLE) { "Başlık en fazla ${CreateHomeworkRequest.MAX_TITLE} karakter olabilir" }
        ensure(description.length <= CreateHomeworkRequest.MAX_DESCRIPTION) { "Açıklama en fazla ${CreateHomeworkRequest.MAX_DESCRIPTION} karakter olabilir" }
        val (dto, recipients) = dbQuery {
            val groupId = parseUuid(req.groupId, "groupId")
            Access.requireStaffGroup(context, groupId)
            req.dueDate?.let { due -> ensure(due >= s.clock.today(orgTimezone(user))) { "Teslim günü geçmiş bir gün olamaz" } }
            val targets: List<UUID> = if (req.participantIds.isEmpty()) {
                Access.visibleChildrenOf(context, groupId).map { it[Participants.id] }
            } else {
                req.participantIds.map { parseUuid(it, "participantId") }.distinct().onEach { childId ->
                    val child = Access.requireActiveParticipant(context, childId)
                    ensure(child[Participants.groupId] == groupId) { "Seçilen çocuklar ödevin sınıfında olmalı" }
                }
            }
            ensure(targets.isNotEmpty()) { "Bu sınıfta ödev verilecek çocuk yok" }
            val id = UUID.randomUUID()
            Homework.insert {
                it[Homework.id] = id
                it[orgId] = user.orgId
                it[Homework.groupId] = groupId
                it[Homework.title] = title
                it[Homework.description] = description
                it[dueDate] = req.dueDate
                it[wholeClass] = req.participantIds.isEmpty()
                it[createdBy] = user.userId
                it[createdAt] = s.clock.now()
            }
            HomeworkTargets.batchInsert(targets) { childId ->
                this[HomeworkTargets.homeworkId] = id
                this[HomeworkTargets.participantId] = childId
            }
            val row = Homework.selectAll().where { Homework.id eq id }.single()
            HomeworkData.detail(context, s, row) to Access.guardianIdsOf(targets)
        }
        s.notifier.notify(recipients, NotificationType.HOMEWORK, "Yeni ödev", dto.title, mapOf("homeworkId" to dto.id))
        dto
    }

    handle(HomeworkApi.delete) {
        val id = pathId("homeworkId")
        val keys = dbQuery {
            HomeworkData.requireEditable(context, id)
            val keys = HomeworkData.storageKeys(id)
            Homework.deleteWhere { Homework.id eq id }
            keys
        }
        keys.forEach { runCatching { s.storage.delete(it) } }
        OkResponse()
    }

    // ---------- Öğretmenin fotoğrafları ----------

    handle(HomeworkApi.addPhoto) {
        val id = pathId("homeworkId")
        val req = body
        HomeworkData.checkImage(s, req)
        val (ticketId, key, stale) = dbQuery {
            HomeworkData.requireEditable(context, id)
            // Yarım kalan (bir günden eski, tamamlanmamış) yüklemeler yer tutmasın.
            val staleRows = HomeworkPhotos.selectAll()
                .where { (HomeworkPhotos.homeworkId eq id) and (HomeworkPhotos.ready eq false) and (HomeworkPhotos.createdAt less s.clock.now() - PENDING_TTL) }
                .toList()
            if (staleRows.isNotEmpty()) HomeworkPhotos.deleteWhere { HomeworkPhotos.id inList staleRows.map { it[HomeworkPhotos.id] } }
            val count = HomeworkPhotos.selectAll().where { HomeworkPhotos.homeworkId eq id }.count()
            ensure(count < CreateHomeworkRequest.MAX_PHOTOS) { "Bir ödeve en fazla ${CreateHomeworkRequest.MAX_PHOTOS} fotoğraf eklenebilir" }
            val photoId = UUID.randomUUID()
            val key = HomeworkData.key(user.orgId, id, photoId, req.contentType)
            HomeworkPhotos.insert {
                it[HomeworkPhotos.id] = photoId
                it[homeworkId] = id
                it[storageKey] = key
                it[contentType] = req.contentType
                it[sizeBytes] = req.sizeBytes
                it[ready] = false
                it[createdBy] = user.userId
                it[createdAt] = s.clock.now()
            }
            Triple(photoId, key, staleRows.map { it[HomeworkPhotos.storageKey] })
        }
        stale.forEach { runCatching { s.storage.delete(it) } }
        HomeworkData.ticket(s, ticketId, key, req)
    }

    handle(HomeworkApi.completePhoto) {
        val id = pathId("homeworkId")
        val photoId = pathId("photoId")
        val photo = dbQuery {
            HomeworkData.requireEditable(context, id)
            HomeworkPhotos.selectAll().where { (HomeworkPhotos.id eq photoId) and (HomeworkPhotos.homeworkId eq id) }.singleOrNull()
                ?: notFound("Fotoğraf bulunamadı")
        }
        if (!photo[HomeworkPhotos.ready]) {
            val key = photo[HomeworkPhotos.storageKey]
            val actual = s.storage.sizeOf(key) ?: badRequest("Dosya henüz yüklenmemiş", "upload_missing")
            if (actual != photo[HomeworkPhotos.sizeBytes]) {
                runCatching { s.storage.delete(key) }
                dbQuery { HomeworkPhotos.deleteWhere { HomeworkPhotos.id eq photoId } }
                badRequest("Yüklenen dosyanın boyutu bildirilenle aynı değil; yeniden yükleyin", "upload_size_mismatch")
            }
            dbQuery { HomeworkPhotos.update({ HomeworkPhotos.id eq photoId }) { it[ready] = true } }
        }
        dbQuery { HomeworkData.detail(context, s, HomeworkData.requireVisible(context, id)) }
    }

    handle(HomeworkApi.deletePhoto) {
        val id = pathId("homeworkId")
        val photoId = pathId("photoId")
        val (dto, key) = dbQuery {
            HomeworkData.requireEditable(context, id)
            val photo = HomeworkPhotos.selectAll().where { (HomeworkPhotos.id eq photoId) and (HomeworkPhotos.homeworkId eq id) }.singleOrNull()
                ?: notFound("Fotoğraf bulunamadı")
            HomeworkPhotos.deleteWhere { HomeworkPhotos.id eq photoId }
            HomeworkData.detail(context, s, HomeworkData.requireVisible(context, id)) to photo[HomeworkPhotos.storageKey]
        }
        runCatching { s.storage.delete(key) }
        dto
    }

    // ---------- Velinin "Yaptık" işareti ----------

    handle(HomeworkApi.markDone) {
        val id = pathId("homeworkId")
        val childId = pathId("participantId")
        dbQuery {
            val (homework, child) = HomeworkData.requireOwnTarget(context, id, childId)
            Access.requireActive(child)
            // Tekrar çağrılabilir: işaret zaten varsa ilk işaretin zamanı ve kişisi korunur.
            HomeworkCompletions.insertIgnore {
                it[HomeworkCompletions.id] = UUID.randomUUID()
                it[homeworkId] = id
                it[participantId] = childId
                it[doneBy] = user.userId
                it[doneAt] = s.clock.now()
            }
            HomeworkData.detail(context, s, homework)
        }
    }

    handle(HomeworkApi.undoDone) {
        val id = pathId("homeworkId")
        val childId = pathId("participantId")
        val (dto, keys) = dbQuery {
            val (homework, child) = HomeworkData.requireOwnTarget(context, id, childId)
            Access.requireActive(child)
            val match = (HomeworkCompletions.homeworkId eq id) and (HomeworkCompletions.participantId eq childId)
            val keys = HomeworkCompletions.select(HomeworkCompletions.photoKey, HomeworkCompletions.pendingPhotoKey).where { match }
                .flatMap { listOfNotNull(it[HomeworkCompletions.photoKey], it[HomeworkCompletions.pendingPhotoKey]) }
            HomeworkCompletions.deleteWhere { match }
            HomeworkData.detail(context, s, homework) to keys
        }
        keys.forEach { runCatching { s.storage.delete(it) } }
        dto
    }

    handle(HomeworkApi.proofPhoto) {
        val id = pathId("homeworkId")
        val childId = pathId("participantId")
        val req = body
        HomeworkData.checkImage(s, req)
        val (completionId, key, oldPending) = dbQuery {
            val (_, child) = HomeworkData.requireOwnTarget(context, id, childId)
            Access.requireActive(child)
            val completion = HomeworkData.completion(id, childId) ?: conflict("Fotoğraf eklemek için önce \"Yaptık\" işaretleyin", "homework_not_done")
            val completionId = completion[HomeworkCompletions.id]
            val key = HomeworkData.key(user.orgId, id, UUID.randomUUID(), req.contentType)
            HomeworkCompletions.update({ HomeworkCompletions.id eq completionId }) {
                it[pendingPhotoKey] = key
                it[pendingPhotoSize] = req.sizeBytes
            }
            Triple(completionId, key, completion[HomeworkCompletions.pendingPhotoKey])
        }
        oldPending?.let { runCatching { s.storage.delete(it) } }
        HomeworkData.ticket(s, completionId, key, req)
    }

    handle(HomeworkApi.completeProofPhoto) {
        val id = pathId("homeworkId")
        val childId = pathId("participantId")
        val completion = dbQuery {
            val (_, child) = HomeworkData.requireOwnTarget(context, id, childId)
            Access.requireActive(child)
            HomeworkData.completion(id, childId) ?: conflict("Fotoğraf eklemek için önce \"Yaptık\" işaretleyin", "homework_not_done")
        }
        val completionId = completion[HomeworkCompletions.id]
        val key = completion[HomeworkCompletions.pendingPhotoKey] ?: badRequest("Dosya henüz yüklenmemiş", "upload_missing")
        val actual = s.storage.sizeOf(key) ?: badRequest("Dosya henüz yüklenmemiş", "upload_missing")
        if (actual != completion[HomeworkCompletions.pendingPhotoSize]) {
            runCatching { s.storage.delete(key) }
            dbQuery {
                HomeworkCompletions.update({ HomeworkCompletions.id eq completionId }) {
                    it[pendingPhotoKey] = null
                    it[pendingPhotoSize] = null
                }
            }
            badRequest("Yüklenen dosyanın boyutu bildirilenle aynı değil; yeniden yükleyin", "upload_size_mismatch")
        }
        val (dto, old) = dbQuery {
            HomeworkCompletions.update({ HomeworkCompletions.id eq completionId }) {
                it[photoKey] = key
                it[pendingPhotoKey] = null
                it[pendingPhotoSize] = null
            }
            HomeworkData.detail(context, s, HomeworkData.requireVisible(context, id)) to completion[HomeworkCompletions.photoKey]
        }
        old?.takeIf { it != key }?.let { runCatching { s.storage.delete(it) } }
        dto
    }
}

private const val LIST_LIMIT = 100
private val PENDING_TTL = 24.hours

/** Ödev verisinin okunması ve yetki denetimi. Hepsi bir `dbQuery` içinden çağrılır. */
internal object HomeworkData {
    /** Kurum dışa aktarımına giren dosyalar: ödev fotoğrafları ve velilerin fotoğrafları (bkz. OrganizationExport). */
    fun exportKeys(orgId: UUID): List<String> {
        val ids = Homework.select(Homework.id).where { Homework.orgId eq orgId }
        return HomeworkPhotos.select(HomeworkPhotos.storageKey).where { (HomeworkPhotos.homeworkId inSubQuery ids) and (HomeworkPhotos.ready eq true) }
            .map { it[HomeworkPhotos.storageKey] } +
            HomeworkCompletions.select(HomeworkCompletions.photoKey).where { HomeworkCompletions.homeworkId inSubQuery ids }
                .mapNotNull { it[HomeworkCompletions.photoKey] }
    }


    /** Kurumdaki ödev; personel için sınıf kapsamında, veli için kendi çocuklarından birine verilmiş olmalı. */
    fun requireVisible(ctx: UserContext, id: UUID): ResultRow {
        val user = ctx.principal
        val row = Homework.selectAll().where { (Homework.id eq id) and (Homework.orgId eq user.orgId) }.singleOrNull()
            ?: notFound("Ödev bulunamadı")
        if (user.isGuardian) {
            val mine = Access.childIds(user)
            val targeted = mine.isNotEmpty() && !HomeworkTargets.selectAll()
                .where { (HomeworkTargets.homeworkId eq id) and (HomeworkTargets.participantId inList mine) }.empty()
            if (!targeted) notFound("Ödev bulunamadı")
        } else {
            Access.requireStaffGroup(ctx, row[Homework.groupId])
        }
        return row
    }

    /** Silme ve fotoğraf: ödevi veren ya da sınıf personeli (müdür, öğretmen); paket personeli yalnız kendi verdiğini. */
    fun requireEditable(ctx: UserContext, id: UUID): ResultRow {
        val row = requireVisible(ctx, id)
        val user = ctx.principal
        if (user.isGuardian) forbidden()
        if (user.role !in AccessRules.CLASSROOM && row[Homework.createdBy] != user.userId) {
            forbidden("Bu ödevi yalnızca veren kişi ya da sınıf personeli değiştirebilir")
        }
        return row
    }

    /**
     * Velinin kendi çocuğuna verilmiş ödev: ödev kurumda, çocuk velinin ve ödev o çocuğa verilmiş olmalı.
     * Değilse 404 (başka çocuğun ödevi yokmuş gibi).
     */
    fun requireOwnTarget(ctx: UserContext, id: UUID, childId: UUID): Pair<ResultRow, ResultRow> {
        val user = ctx.principal
        if (!user.isGuardian) forbidden()
        val homework = Homework.selectAll().where { (Homework.id eq id) and (Homework.orgId eq user.orgId) }.singleOrNull()
            ?: notFound("Ödev bulunamadı")
        if (!Access.isGuardianOf(user, childId)) notFound("Ödev bulunamadı")
        val child = Participants.selectAll()
            .where { (Participants.id eq childId) and (Participants.orgId eq user.orgId) and Participants.deletedAt.isNull() }
            .singleOrNull() ?: notFound("Ödev bulunamadı")
        val targeted = !HomeworkTargets.selectAll()
            .where { (HomeworkTargets.homeworkId eq id) and (HomeworkTargets.participantId eq childId) }.empty()
        if (!targeted) notFound("Ödev bulunamadı")
        return homework to child
    }

    fun completion(id: UUID, childId: UUID): ResultRow? =
        HomeworkCompletions.selectAll()
            .where { (HomeworkCompletions.homeworkId eq id) and (HomeworkCompletions.participantId eq childId) }
            .singleOrNull()

    /** Ödevin depolamadaki bütün dosyaları (öğretmenin fotoğrafları, velilerin fotoğrafları, yarım yüklemeler). */
    fun storageKeys(id: UUID): List<String> =
        HomeworkPhotos.select(HomeworkPhotos.storageKey).where { HomeworkPhotos.homeworkId eq id }.map { it[HomeworkPhotos.storageKey] } +
            HomeworkCompletions.select(HomeworkCompletions.photoKey, HomeworkCompletions.pendingPhotoKey)
                .where { HomeworkCompletions.homeworkId eq id }
                .flatMap { listOfNotNull(it[HomeworkCompletions.photoKey], it[HomeworkCompletions.pendingPhotoKey]) }

    /** Kalıcı silinen çocuğun velisinin eklediği fotoğraflar (KVKK: çocukla birlikte silinir). */
    fun proofKeysOf(participantId: UUID): List<String> =
        HomeworkCompletions.select(HomeworkCompletions.photoKey, HomeworkCompletions.pendingPhotoKey)
            .where { HomeworkCompletions.participantId eq participantId }
            .flatMap { listOfNotNull(it[HomeworkCompletions.photoKey], it[HomeworkCompletions.pendingPhotoKey]) }

    fun key(orgId: UUID, homeworkId: UUID, fileId: UUID, contentType: String): String =
        "org/$orgId/homework/$homeworkId/$fileId.${StorageKeys.extensionFor(contentType)}"

    /** Görsel kuralları (bkz. [ImageRules]): JPEG, PNG ya da WebP; sunucu sınırını da aşmaz. */
    fun checkImage(s: Services, req: ImageUploadRequest) {
        ensure(req.contentType in ImageRules.contentTypes) { "Desteklenmeyen görsel türü: ${req.contentType} (JPEG, PNG ya da WebP)" }
        val max = minOf(ImageRules.MAX_BYTES, s.config.storage.maxUploadBytes)
        ensure(req.sizeBytes in 1..max) { "Görsel en fazla ${max / 1024 / 1024} MB olabilir" }
    }

    fun ticket(s: Services, id: UUID, key: String, req: ImageUploadRequest): HomeworkUploadTicket {
        val upload = s.storage.presignUpload(key, req.contentType, req.sizeBytes)
        return HomeworkUploadTicket(id.toString(), upload.url, upload.method, upload.headers, upload.expiresAt)
    }

    fun detail(ctx: UserContext, s: Services, row: ResultRow): HomeworkDto = dtos(ctx, s, listOf(row), withChildren = true).single()

    /**
     * Ödevlerin yanıtı. Hedef çocuklar kişinin kapsamıyla süzülür: veli yalnızca kendi çocuklarını, dar kapsamlı
     * personel (servis) yalnızca kapsamındakileri görür; sayılar da buna göredir. Kalıcı silinmeyi bekleyen çocuk sayılmaz.
     */
    fun dtos(ctx: UserContext, s: Services, rows: List<ResultRow>, withChildren: Boolean): List<HomeworkDto> {
        if (rows.isEmpty()) return emptyList()
        val user = ctx.principal
        val ids = rows.map { it[Homework.id] }
        val allowed: Set<UUID>? = if (user.isGuardian) Access.childIds(user) else Access.staffChildScope(ctx)
        val targets = HomeworkTargets.join(Participants, JoinType.INNER, HomeworkTargets.participantId, Participants.id)
            .select(HomeworkTargets.homeworkId, Participants.id, Participants.firstName, Participants.lastName, Participants.groupId)
            .where { (HomeworkTargets.homeworkId inList ids) and Participants.deletedAt.isNull() }
            .filter { allowed == null || it[Participants.id] in allowed }
            .groupBy { it[HomeworkTargets.homeworkId] }
        val completions = HomeworkCompletions.selectAll().where { HomeworkCompletions.homeworkId inList ids }
            .associateBy { it[HomeworkCompletions.homeworkId] to it[HomeworkCompletions.participantId] }
        val photos = HomeworkPhotos.selectAll().where { (HomeworkPhotos.homeworkId inList ids) and (HomeworkPhotos.ready eq true) }
            .orderBy(HomeworkPhotos.createdAt).toList().groupBy { it[HomeworkPhotos.homeworkId] }
        val names = userNames(rows.map { it[Homework.createdBy] } + completions.values.map { it[HomeworkCompletions.doneBy] })
        val groups = groupNames(rows.map { it[Homework.groupId] } + targets.values.flatten().map { it[Participants.groupId] })

        return rows.map { row ->
            val id = row[Homework.id]
            val children = targets[id].orEmpty()
                .sortedWith(compareBy({ it[Participants.firstName] }, { it[Participants.lastName] }))
                .map { child ->
                    val done = completions[id to child[Participants.id]]
                    HomeworkChildDto(
                        participantId = child[Participants.id].toString(),
                        firstName = child[Participants.firstName],
                        lastName = child[Participants.lastName],
                        groupName = groups[child[Participants.groupId]].orEmpty(),
                        done = done != null,
                        doneAt = done?.get(HomeworkCompletions.doneAt),
                        doneByName = done?.get(HomeworkCompletions.doneBy)?.let(names::get),
                        proofPhotoUrl = done?.get(HomeworkCompletions.photoKey)?.let(s.storage::presignDownload),
                    )
                }
            HomeworkDto(
                id = id.toString(),
                groupId = row[Homework.groupId].toString(),
                groupName = groups[row[Homework.groupId]].orEmpty(),
                title = row[Homework.title],
                description = row[Homework.description],
                dueDate = row[Homework.dueDate],
                wholeClass = row[Homework.wholeClass],
                photos = photos[id].orEmpty().map { HomeworkPhotoDto(it[HomeworkPhotos.id].toString(), s.storage.presignDownload(it[HomeworkPhotos.storageKey])) },
                createdAt = row[Homework.createdAt],
                createdByName = row[Homework.createdBy]?.let(names::get).orEmpty(),
                targetCount = children.size,
                doneCount = children.count { it.done },
                children = if (withChildren) children else emptyList(),
            )
        }
    }
}
