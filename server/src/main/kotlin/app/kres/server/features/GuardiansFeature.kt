package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNull
import org.jetbrains.exposed.sql.SqlExpressionBuilder.like
import java.util.UUID

/*
 * Veli bağlantılarının yönetimi (yalnızca müdür):
 * - Veliyi çocuktan ayırma: bağlantı etkin listeden çıkar, o çocuğun verisine (sağlık, ilaç, aidat, fotoğraf,
 *   mesaj, onay, teslim) erişim hemen kapanır, o çocukla ilgili bildirim gitmez. Bütün erişim denetimi etkin
 *   bağlantılardan okunduğu için ayrı bir "pasif" bayrağı denetlemeye gerek kalmaz. Geçmiş silinmez; müdür
 *   yeniden bağlayabilir.
 * - Veli hesabını pasife alma: giriş yapamaz, oturumları kapanır, cihazlarına bildirim gitmez. Çocuk bağlantıları
 *   durur; hesap yeniden açılınca her şey kaldığı yerden sürer.
 * Her işlem işlem kaydına (record_audit) yazılır.
 */
fun ApiRegistry.guardiansFeature(s: Services) {

    // Personelin veli listesi: yalnızca kapsamındaki çocukların velileri, yalnızca o çocuklarla (KVKK ölçülülük).
    handle(Api.guardians) {
        if (!AccessRules.canOpenParticipant(user.role, context.permissions)) forbidden()
        dbQuery { GuardianDirectory.list(context, s, guardianId = null) }
    }

    handle(Api.guardian) {
        if (!AccessRules.canOpenParticipant(user.role, context.permissions)) forbidden()
        val guardianId = pathId("userId")
        dbQuery { GuardianDirectory.list(context, s, guardianId).singleOrNull() ?: notFound("Veli bulunamadı") }
    }


    handle(Api.unlinkGuardian) {
        val participantId = pathId("participantId")
        val guardianId = pathId("userId")
        val reason = guardianReason(body)
        dbQuery {
            val child = Access.requireParticipant(context, participantId)
            val link = Guardianships.selectAll()
                .where { (Guardianships.participantId eq participantId) and (Guardianships.userId eq guardianId) }
                .singleOrNull() ?: notFound("Bu veli bu çocuğa bağlı değil")
            val now = s.clock.now()
            Guardianships.deleteWhere { (Guardianships.participantId eq participantId) and (Guardianships.userId eq guardianId) }
            EndedGuardianships.upsert {
                it[EndedGuardianships.userId] = guardianId
                it[EndedGuardianships.participantId] = participantId
                it[relation] = link[Guardianships.relation]
                it[endedAt] = now
                it[endedBy] = user.userId
                it[EndedGuardianships.reason] = reason
            }
            removeChildNotifications(guardianId, participantId)
            RecordAuditLog.write(
                context, AuditEntity.GUARDIANSHIP, guardianId, AuditAction.UNLINKED, now, participantId,
                detail(guardianName(guardianId), link[Guardianships.relation], child.participantName, reason),
            )
        }
        OkResponse()
    }

    handle(Api.relinkGuardian) {
        val participantId = pathId("participantId")
        val guardianId = pathId("userId")
        val reason = guardianReason(body)
        dbQuery {
            val child = Access.requireParticipant(context, participantId)
            requireGuardian(user.orgId, guardianId)
            val ended = EndedGuardianships.selectAll()
                .where { (EndedGuardianships.participantId eq participantId) and (EndedGuardianships.userId eq guardianId) }
                .singleOrNull() ?: notFound("Bu velinin bu çocuktan ayrılmış bir bağlantısı yok")
            Guardianships.insertIgnore {
                it[Guardianships.userId] = guardianId
                it[Guardianships.participantId] = participantId
                it[relation] = ended[EndedGuardianships.relation]
            }
            EndedGuardianships.deleteWhere { (EndedGuardianships.participantId eq participantId) and (EndedGuardianships.userId eq guardianId) }
            RecordAuditLog.write(
                context, AuditEntity.GUARDIANSHIP, guardianId, AuditAction.RELINKED, s.clock.now(), participantId,
                detail(guardianName(guardianId), ended[EndedGuardianships.relation], child.participantName, reason),
            )
        }
        OkResponse()
    }

    handle(Api.deactivateGuardian) {
        val guardianId = pathId("userId")
        val reason = guardianReason(body)
        dbQuery {
            val guardian = requireGuardian(user.orgId, guardianId)
            if (!guardian[Users.active]) conflict("Bu veli hesabı zaten pasif", "already_inactive")
            val now = s.clock.now()
            Users.update({ Users.id eq guardianId }) { it[active] = false }
            Sessions.endMembership(guardianId, now)
            PasswordTokens.update({ (PasswordTokens.userId eq guardianId) and PasswordTokens.usedAt.isNull() }) { it[usedAt] = now }
            RecordAuditLog.write(
                context, AuditEntity.GUARDIAN_ACCOUNT, guardianId, AuditAction.DEACTIVATED, now,
                detail = listOfNotNull(guardian[Users.displayName], reason).joinToString(": "),
            )
        }
        OkResponse()
    }

    // Hesabı açık veliye şifre sıfırlama: bağlantı YALNIZCA velinin kendi e-postasına gider, yanıtta bağlantı yoktur.
    // Personel bağlantıyı görmez; böylece veli hesabını devralıp onay veremez. "Şifremi unuttum" ile aynı kurallar:
    // 1 saat geçerli, tek kullanımlık, önceki bağlantıyı geçersiz kılar, aynı hesaba kısa sürede tekrar gitmez.
    // Kapalı hesaba gönderilmez (yeniden kayıt davet linkiyle).
    handle(Api.guardianPasswordReset) {
        val guardianId = pathId("userId")
        dbQuery {
            val guardian = requireGuardian(user.orgId, guardianId)
            if (!guardian[Users.active]) conflict("Hesap kapalı; şifre sıfırlanamaz", "account_inactive")
            val account = Accounts.selectAll().where { Accounts.id eq guardian[Users.accountId] }.forUpdate().single()
            val email = account[Accounts.email] ?: conflict("Velinin kayıtlı e-postası yok", "no_email")
            if (SelfServiceReset.tooSoon(s, guardian[Users.accountId])) {
                conflict("Bu veliye az önce bağlantı gönderildi; biraz sonra yeniden deneyin", "reset_too_soon")
            }
            PasswordLinks.mailReset(s, guardianId, SelfServiceReset.TTL)
            RecordAuditLog.write(
                context, AuditEntity.GUARDIAN_ACCOUNT, guardianId, AuditAction.PASSWORD_RESET, s.clock.now(),
                detail = "${guardian[Users.displayName]}: bağlantı velinin e-postasına gönderildi",
            )
            PasswordResetSentResponse(AccountStore.maskEmail(email), "Şifre yenileme bağlantısı velinin e-postasına gönderildi")
        }
    }

    handle(Api.reactivateGuardian) {
        val guardianId = pathId("userId")
        val reason = guardianReason(body)
        dbQuery {
            val guardian = requireGuardian(user.orgId, guardianId)
            if (guardian[Users.active]) conflict("Bu veli hesabı zaten açık", "already_active")
            Users.update({ Users.id eq guardianId }) { it[active] = true }
            RecordAuditLog.write(
                context, AuditEntity.GUARDIAN_ACCOUNT, guardianId, AuditAction.REACTIVATED, s.clock.now(),
                detail = listOfNotNull(guardian[Users.displayName], reason).joinToString(": "),
            )
        }
        OkResponse()
    }
}

private fun guardianReason(req: GuardianActionRequest): String? {
    val reason = req.reason?.trim()?.ifBlank { null } ?: return null
    ensure(reason.length <= GuardianActionRequest.MAX_REASON) { "Gerekçe en fazla ${GuardianActionRequest.MAX_REASON} karakter olabilir" }
    return reason
}

/** Kurumun veli hesabı; başka kurumun ya da personelin kimliği "bulunamadı" döner. */
private fun requireGuardian(orgId: UUID, userId: UUID): ResultRow =
    Users.selectAll().where { (Users.id eq userId) and (Users.orgId eq orgId) and (Users.role eq Role.GUARDIAN.name) }.singleOrNull()
        ?: notFound("Veli bulunamadı")

private fun guardianName(userId: UUID): String =
    Users.select(Users.displayName).where { Users.id eq userId }.single()[Users.displayName]

private fun detail(guardian: String, relation: String, child: String, reason: String?) =
    "$guardian ($relation) · $child" + (reason?.let { ": $it" } ?: "")

/**
 * Ayrılan velinin bildirim kutusundan o çocukla ilgili bildirimler kalkar (ad, sağlık ya da mesaj özeti
 * taşıyabilirler). Bildirimin verisi çocuğun ya da çocuğun konuşmalarından birinin kimliğini içerir.
 */
private fun removeChildNotifications(guardianId: UUID, participantId: UUID) {
    val keys = listOf(participantId) + Threads.select(Threads.id)
        .where { (Threads.participantId eq participantId) and (Threads.guardianId eq guardianId) }
        .map { it[Threads.id] }
    val mentions: Op<Boolean> = keys.map { key: UUID -> Notifications.data.like("%\"$key\"%") }.reduce { a: Op<Boolean>, b: Op<Boolean> -> a or b }
    Notifications.deleteWhere { (Notifications.userId eq guardianId) and mentions }
}

/**
 * Personelin gördüğü veliler. Kapsam çocuktan okunur ([Access.staffChildScope]): servis yalnız rotasındaki çocukların
 * velilerini, sınıfına daraltılmış öğretmen yalnız sınıfının velilerini görür. Silinen çocuk hiç görünmez; arşivlenen
 * çocuk "ayrıldı" olarak görünür. Kapsam dışı veli "bulunamadı" döner.
 */
private object GuardianDirectory {
    fun list(context: UserContext, s: Services, guardianId: UUID?): List<GuardianSummaryDto> {
        val user = context.principal
        val scope = Access.staffChildScope(context)
        if (scope != null && scope.isEmpty()) return emptyList()
        val rows = Guardianships
            .join(Participants, JoinType.INNER, Guardianships.participantId, Participants.id)
            .join(Users, JoinType.INNER, Guardianships.userId, Users.id)
            .selectAll()
            .where {
                var op = (Participants.orgId eq user.orgId) and Participants.deletedAt.isNull() and (Users.orgId eq user.orgId)
                if (scope != null) op = op and (Participants.id inList scope)
                if (guardianId != null) op = op and (Users.id eq guardianId)
                op
            }
            .toList()
        val groups = groupNames(rows.map { it[Participants.groupId] })
        val showPhone = AccessRules.canSeeGuardianContact(user.role)
        // Aidat özeti yalnızca tek velinin ayrıntısında ve aidat izni olana.
        val fees = if (guardianId != null && FeeLedger.canSeeFees(context)) FeeLedger.childFees(s, user.orgId, rows.map { it[Participants.id] }.toSet())
        else emptyMap()
        return rows.groupBy { it[Users.id] }.map { (id, links) ->
            val first = links.first()
            GuardianSummaryDto(
                userId = id.toString(),
                displayName = first[Users.displayName],
                phone = if (showPhone) first[Users.phone] else null,
                photoUrl = first[Users.photoKey]?.let { s.storage.presignDownload(it) },
                active = first[Users.active],
                children = links
                    .sortedWith(compareBy({ it[Participants.firstName] }, { it[Participants.lastName] }))
                    .map {
                        GuardianChildDto(
                            participantId = it[Participants.id].toString(),
                            firstName = it[Participants.firstName],
                            lastName = it[Participants.lastName],
                            groupName = groups[it[Participants.groupId]].orEmpty(),
                            relation = it[Guardianships.relation],
                            photoUrl = it[Participants.photoKey]?.let { key -> s.storage.presignDownload(key) },
                            active = it[Participants.active],
                            fee = fees[it[Participants.id]],
                        )
                    },
            )
        }.sortedBy { it.displayName.lowercase() }
    }
}
