package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.server.storage.StorageKeys
import app.kres.shared.api.Api
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import java.util.UUID

/*
 * Görsel yüklemeleri: profil fotoğrafı, çocuk fotoğrafı, etkinlik kapağı, video küçük resmi.
 * Hepsi aynı akıştan geçer (bkz. shared Uploads.kt): yetki yükleme linki verilirken denetlenir, tamamlanırken
 * hedef yeniden doğrulanır, görsel yerine konur ve eskisi depolamadan silinir.
 */
fun ApiRegistry.imagesFeature(s: Services) {

    handle(Api.uploadMyPhoto) {
        val req = body
        dbQuery { Images.ticket(s, user.orgId, user.userId, ImageUploadPurpose.USER_PHOTO, user.userId, req) }
    }

    handle(Api.deleteMyPhoto) {
        val old = dbQuery {
            val key = Users.select(Users.photoKey).where { Users.id eq user.userId }.single()[Users.photoKey]
            Users.update({ Users.id eq user.userId }) { it[photoKey] = null }
            key
        }
        old?.let { runCatching { s.storage.delete(it) } }
        OkResponse()
    }

    handle(Api.uploadParticipantPhoto) {
        val participantId = pathId("participantId")
        val req = body
        dbQuery {
            Images.requireParticipantPhotoAccess(context, participantId)
            Images.ticket(s, user.orgId, user.userId, ImageUploadPurpose.PARTICIPANT_PHOTO, participantId, req)
        }
    }

    handle(Api.deleteParticipantPhoto) {
        val participantId = pathId("participantId")
        val old = dbQuery {
            val row = Access.requireParticipant(context, participantId)
            Participants.update({ Participants.id eq participantId }) { it[photoKey] = null }
            row[Participants.photoKey]
        }
        old?.let { runCatching { s.storage.delete(it) } }
        OkResponse()
    }

    handle(Api.uploadEventCover) {
        val eventId = pathId("eventId")
        val req = body
        dbQuery {
            requireEditable(context, Events, eventId, Events.orgId, Events.groupId, Events.createdBy)
            Images.ticket(s, user.orgId, user.userId, ImageUploadPurpose.EVENT_COVER, eventId, req)
        }
    }

    handle(Api.setEventCoverPreset) {
        val eventId = pathId("eventId")
        val req = body
        val (dto, old) = dbQuery {
            val row = requireEditable(context, Events, eventId, Events.orgId, Events.groupId, Events.createdBy)
            Events.update({ Events.id eq eventId }) {
                it[coverPreset] = req.preset.name
                it[coverKey] = null
            }
            eventDtos(context, s, Events.selectAll().where { Events.id eq eventId }.toList()).single() to row[Events.coverKey]
        }
        old?.let { runCatching { s.storage.delete(it) } }
        dto
    }

    handle(Api.deleteEventCover) {
        val eventId = pathId("eventId")
        val old = dbQuery {
            val row = requireEditable(context, Events, eventId, Events.orgId, Events.groupId, Events.createdBy)
            Events.update({ Events.id eq eventId }) {
                it[coverPreset] = null
                it[coverKey] = null
            }
            row[Events.coverKey]
        }
        old?.let { runCatching { s.storage.delete(it) } }
        OkResponse()
    }

    handle(Api.uploadVideoThumbnail) {
        val mediaId = pathId("mediaId")
        val req = body
        dbQuery {
            Images.requireVideo(context, mediaId)
            Images.ticket(s, user.orgId, user.userId, ImageUploadPurpose.VIDEO_THUMBNAIL, mediaId, req)
        }
    }

    handle(Api.completeImageUpload) {
        val uploadId = pathId("uploadId")
        // Yüklemeyi yalnızca başlatan kişi tamamlar.
        val upload = dbQuery {
            ImageUploads.selectAll()
                .where { (ImageUploads.id eq uploadId) and (ImageUploads.createdBy eq user.userId) and (ImageUploads.orgId eq user.orgId) }
                .singleOrNull() ?: notFound("Yükleme bulunamadı")
        }
        val key = upload[ImageUploads.storageKey]
        val actual = s.storage.sizeOf(key) ?: badRequest("Dosya henüz yüklenmemiş", "upload_missing")
        if (actual != upload[ImageUploads.sizeBytes]) {
            runCatching { s.storage.delete(key) }
            dbQuery { ImageUploads.deleteWhere { id eq uploadId } }
            badRequest("Yüklenen dosyanın boyutu bildirilenle aynı değil; yeniden yükleyin", "upload_size_mismatch")
        }
        val purpose = ImageUploadPurpose.valueOf(upload[ImageUploads.purpose])
        val target = upload[ImageUploads.targetId]
        val old = dbQuery {
            // Yükleme sürerken hedefin yetkisi ya da varlığı değişmiş olabilir: yeniden doğrula.
            val previous = when (purpose) {
                ImageUploadPurpose.USER_PHOTO -> {
                    ensure(target == user.userId) { "Yükleme bulunamadı" }
                    Users.select(Users.photoKey).where { Users.id eq target }.single()[Users.photoKey]
                        .also { Users.update({ Users.id eq target }) { it[photoKey] = key } }
                }
                ImageUploadPurpose.PARTICIPANT_PHOTO -> {
                    val row = Images.requireParticipantPhotoAccess(context, target)
                    Participants.update({ Participants.id eq target }) { it[photoKey] = key }
                    row[Participants.photoKey]
                }
                ImageUploadPurpose.EVENT_COVER -> {
                    val row = requireEditable(context, Events, target, Events.orgId, Events.groupId, Events.createdBy)
                    Events.update({ Events.id eq target }) {
                        it[coverKey] = key
                        it[coverPreset] = null
                    }
                    row[Events.coverKey]
                }
                ImageUploadPurpose.VIDEO_THUMBNAIL -> {
                    val row = Images.requireVideo(context, target)
                    Media.update({ Media.id eq target }) { it[thumbnailKey] = key }
                    row[Media.thumbnailKey]
                }
            }
            ImageUploads.deleteWhere { id eq uploadId }
            previous
        }
        old?.takeIf { it != key }?.let { runCatching { s.storage.delete(it) } }
        ImageDto(purpose, s.storage.presignDownload(key))
    }
}

private object Images {
    fun ticket(s: Services, orgId: UUID, userId: UUID, purpose: ImageUploadPurpose, targetId: UUID, req: ImageUploadRequest): ImageUploadTicket {
        ensure(req.contentType in ImageRules.contentTypes) { "Desteklenmeyen görsel türü: ${req.contentType} (JPEG, PNG ya da WebP)" }
        val max = minOf(ImageRules.MAX_BYTES, s.config.storage.maxUploadBytes)
        ensure(req.sizeBytes in 1..max) { "Görsel en fazla ${max / 1024 / 1024} MB olabilir" }
        val id = UUID.randomUUID()
        val key = StorageKeys.image(orgId.toString(), purpose.name.lowercase(), id.toString(), req.contentType)
        ImageUploads.insert {
            it[ImageUploads.id] = id
            it[ImageUploads.orgId] = orgId
            it[ImageUploads.purpose] = purpose.name
            it[ImageUploads.targetId] = targetId
            it[storageKey] = key
            it[contentType] = req.contentType
            it[sizeBytes] = req.sizeBytes
            it[createdBy] = userId
            it[createdAt] = s.clock.now()
        }
        val ticket = s.storage.presignUpload(key, req.contentType, req.sizeBytes)
        return ImageUploadTicket(id.toString(), purpose, ticket.url, ticket.method, ticket.headers, ticket.expiresAt)
    }

    /**
     * Çocuk fotoğrafını velisi ya da fotoğraf modülü açık personel değiştirir. Personel için velinin fotoğraf / video
     * açık rızası gerekir (KVKK); veli kendi çocuğunun fotoğrafını kendisi koyar.
     */
    fun requireParticipantPhotoAccess(context: UserContext, participantId: UUID): ResultRow {
        val row = Access.requireActiveParticipant(context, participantId)
        val user = context.principal
        if (!user.isGuardian) {
            if (!context.has(StaffModule.MEDIA)) forbidden()
            if (Policy.mediaConsent(user.orgId, listOf(participantId))[participantId] != true) {
                conflict("Velinin fotoğraf izni olmadan çocuğun fotoğrafı eklenemez", "media_consent_missing")
            }
        }
        return row
    }

    fun requireVideo(context: UserContext, mediaId: UUID): ResultRow {
        val row = Media.selectAll().where { (Media.id eq mediaId) and (Media.orgId eq context.principal.orgId) }.singleOrNull()
            ?: notFound("Medya bulunamadı")
        ensure(row[Media.kind] == MediaKind.VIDEO.name) { "Küçük resim yalnızca videoya eklenir" }
        Access.requireStaffGroup(context, row[Media.groupId])
        Access.requireAuthorOrClassroom(context.principal, row[Media.uploadedBy])
        return row
    }
}
