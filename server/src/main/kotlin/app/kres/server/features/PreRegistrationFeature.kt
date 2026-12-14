package app.kres.server.features

import app.kres.server.notify.SmsText
import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.server.notify.Emails
import app.kres.shared.api.Api
import app.kres.shared.model.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import java.util.UUID

/**
 * Ön kayıt. Aday veli kurumun bağlantısından (ör. /on-kayit/papatya) giriş yapmadan başvurur; aydınlatma metnini
 * onaylamadan başvuru alınmaz. Başvurular kayıt bilgisi açık olanlara (öğretmen, müdür, muhasebe) listelenir;
 * onay ve ret yalnız müdürdedir. Onayda çocuk kaydı istenen sınıfa açılır ve veliye davet linki gider.
 *
 * Saklama: karar verilmiş başvurular 180 gün, karara bağlanmamışlar 365 gün sonra silinir ([MaintenanceJob]).
 */
fun ApiRegistry.preRegistrationFeature(s: Services) {

    handle(Api.preRegistrationForm) {
        val slug = pathString("slug").lowercase()
        dbQuery {
            val org = PreRegistrationGate.requireOpenOrganization(slug)
            val orgId = org[Organizations.id]
            val notice = Policy.currentDocuments(orgId).firstOrNull { it[LegalDocuments.kind] == LegalDocumentKind.PRIVACY_NOTICE.name }
            PreRegistrationFormDto(
                organizationName = org[Organizations.name],
                groups = Groups.selectAll().where { Groups.orgId eq orgId }.orderBy(Groups.name)
                    .map { PreRegistrationGroupDto(it[Groups.id].toString(), it[Groups.name], it[Groups.ageRange]) },
                privacyNoticeTitle = notice?.get(LegalDocuments.title),
                privacyNoticeBody = notice?.get(LegalDocuments.body),
            )
        }
    }

    handle(Api.submitPreRegistration) {
        val slug = pathString("slug").lowercase()
        val req = body.validated()
        val (receipt, admins) = dbQuery {
            val org = PreRegistrationGate.requireOpenOrganization(slug)
            val orgId = org[Organizations.id]
            val group = req.desiredGroupId?.let { parseUuid(it, "desiredGroupId") }
            if (group != null) {
                ensure(!Groups.selectAll().where { (Groups.id eq group) and (Groups.orgId eq orgId) }.empty()) { "Seçilen sınıf bulunamadı" }
            }
            val id = UUID.randomUUID()
            val now = s.clock.now()
            PreRegistrations.insert {
                it[PreRegistrations.id] = id
                it[PreRegistrations.orgId] = orgId
                it[status] = PreRegistrationStatus.PENDING.name
                it[childFirstName] = req.childFirstName
                it[childLastName] = req.childLastName
                it[childBirthDate] = req.childBirthDate
                it[desiredGroupId] = group
                it[desiredStartDate] = req.desiredStartDate
                it[guardianName] = req.guardianName
                it[guardianRelation] = req.guardianRelation
                it[guardianPhone] = req.guardianPhone
                it[guardianEmail] = req.guardianEmail
                it[note] = req.note
                it[privacyAcceptedAt] = now
                it[createdAt] = now
            }
            val admins = Users.select(Users.id)
                .where { (Users.orgId eq orgId) and (Users.role eq Role.ADMIN.name) and (Users.active eq true) }
                .map { it[Users.id] }
            PreRegistrationReceiptDto(id.toString(), now) to admins
        }
        // Bildirimde çocuğun adı yazmaz: başvuru henüz kurumun kaydı değildir, ayrıntı panelde görülür.
        s.notifier.notify(admins, NotificationType.PRE_REGISTRATION, "Yeni ön kayıt başvurusu", "Ön kayıt listesinde onayınızı bekliyor.", mapOf("preRegistrationId" to receipt.id))
        receipt
    }

    handle(Api.preRegistrations) {
        val status = query("status")?.let { value ->
            PreRegistrationStatus.entries.firstOrNull { it.name == value } ?: badRequest("status: PENDING, APPROVED veya REJECTED")
        }
        dbQuery {
            val rows = PreRegistrations.selectAll()
                .where {
                    val base = PreRegistrations.orgId eq user.orgId
                    if (status != null) base and (PreRegistrations.status eq status.name) else base
                }
                .orderBy(PreRegistrations.createdAt, SortOrder.DESC).limit(500).toList()
            preRegistrationDtos(s, rows)
        }
    }

    handle(Api.approvePreRegistration) {
        val id = pathId("preRegistrationId")
        val req = body
        val (dto, email, invite) = dbQuery {
            val row = requirePending(user.orgId, id)
            val groupId = parseUuid(req.groupId, "groupId")
            Access.requireStaffGroup(context, groupId)
            val now = s.clock.now()
            val participantId = UUID.randomUUID()
            Participants.insert {
                it[Participants.id] = participantId
                it[orgId] = user.orgId
                it[Participants.groupId] = groupId
                it[firstName] = row[PreRegistrations.childFirstName]
                it[lastName] = row[PreRegistrations.childLastName]
                it[birthDate] = row[PreRegistrations.childBirthDate]
                it[active] = true
                it[createdAt] = now
            }
            val invite = GuardianInvites.addGuardian(
                s, user.orgId, participantId, row[PreRegistrations.guardianRelation],
                phone = SmsText.normalizeTurkishMobile(row[PreRegistrations.guardianPhone]),
                guardianName = row[PreRegistrations.guardianName], createdBy = user.userId,
            )
            PreRegistrations.update({ PreRegistrations.id eq id }) {
                it[status] = PreRegistrationStatus.APPROVED.name
                it[decidedBy] = user.userId
                it[decidedAt] = now
                it[PreRegistrations.participantId] = participantId
                it[inviteCode] = invite.code
            }
            val orgName = Organizations.select(Organizations.name).where { Organizations.id eq user.orgId }.single()[Organizations.name]
            val email = row[PreRegistrations.guardianEmail]?.let { Emails.preRegistrationApproved(it, row[PreRegistrations.guardianName], orgName, invite.link) }
            Triple(preRegistrationDtos(s, PreRegistrations.selectAll().where { PreRegistrations.id eq id }.toList()).single(), email, invite)
        }
        email?.let { s.mail.enqueue(it) }
        runCatching { GuardianInvites.deliver(s, invite, sms = true) }
        dto
    }

    handle(Api.rejectPreRegistration) {
        val id = pathId("preRegistrationId")
        val note = body.note?.trim()?.ifBlank { null }
        ensure(note == null || note.length <= SubmitPreRegistrationRequest.MAX_TEXT) { "Not en fazla ${SubmitPreRegistrationRequest.MAX_TEXT} karakter olabilir" }
        val (dto, email) = dbQuery {
            val row = requirePending(user.orgId, id)
            PreRegistrations.update({ PreRegistrations.id eq id }) {
                it[status] = PreRegistrationStatus.REJECTED.name
                it[decidedBy] = user.userId
                it[decidedAt] = s.clock.now()
                it[decisionNote] = note
            }
            val orgName = Organizations.select(Organizations.name).where { Organizations.id eq user.orgId }.single()[Organizations.name]
            val email = row[PreRegistrations.guardianEmail]?.let { Emails.preRegistrationRejected(it, row[PreRegistrations.guardianName], orgName) }
            preRegistrationDtos(s, PreRegistrations.selectAll().where { PreRegistrations.id eq id }.toList()).single() to email
        }
        email?.let { s.mail.enqueue(it) }
        dto
    }
}

/** Kurum ön kayda açık mı? (Saklama süreleri [MaintenanceJob] içindedir.) */
object PreRegistrationGate {
    /** Kurum açık (aktif ya da denemede) ve ön kayıt modülü açık olmalı; değilse kurum yokmuş gibi 404. */
    fun requireOpenOrganization(slug: String): ResultRow {
        val org = Organizations.selectAll().where { Organizations.slug eq slug }.singleOrNull() ?: notFound("Kurum bulunamadı")
        val open = org[Organizations.status] in setOf(OrganizationStatus.ACTIVE.name, OrganizationStatus.TRIAL.name)
        if (!open || Feature.PRE_REGISTRATION !in Policy.enabledFeatures(org[Organizations.id])) notFound("Bu kurum şu an ön kayıt almıyor")
        return org
    }
}

private fun requirePending(orgId: UUID, id: UUID): ResultRow {
    val row = PreRegistrations.selectAll().where { (PreRegistrations.id eq id) and (PreRegistrations.orgId eq orgId) }.singleOrNull()
        ?: notFound("Başvuru bulunamadı")
    if (row[PreRegistrations.status] != PreRegistrationStatus.PENDING.name) conflict("Bu başvuru zaten karara bağlanmış", "already_decided")
    return row
}

private fun SubmitPreRegistrationRequest.validated(): SubmitPreRegistrationRequest {
    ensure(privacyNoticeAccepted) { "Başvuru için aydınlatma metnini onaylamanız gerekiyor" }
    fun required(value: String, label: String, max: Int = 100): String {
        val trimmed = value.trim()
        ensure(trimmed.isNotEmpty() && trimmed.length <= max) { "$label 1-$max karakter olmalı" }
        return trimmed
    }
    val email = guardianEmail?.trim()?.lowercase()?.ifBlank { null }
    ensure(email == null || EMAIL.matches(email)) { "Geçerli bir e-posta adresi yazın" }
    val cleanNote = note?.trim()?.ifBlank { null }
    ensure(cleanNote == null || cleanNote.length <= SubmitPreRegistrationRequest.MAX_TEXT) { "Not en fazla ${SubmitPreRegistrationRequest.MAX_TEXT} karakter olabilir" }
    return copy(
        childFirstName = required(childFirstName, "Çocuğun adı"),
        childLastName = required(childLastName, "Çocuğun soyadı"),
        guardianName = required(guardianName, "Velinin adı"),
        guardianRelation = required(guardianRelation, "Yakınlık", 50),
        guardianPhone = HealthCard.validPhone(guardianPhone, "Veli"),
        guardianEmail = email,
        note = cleanNote,
    )
}

private fun preRegistrationDtos(s: Services, rows: List<ResultRow>): List<PreRegistrationDto> {
    val groups = groupNames(rows.map { it[PreRegistrations.desiredGroupId] })
    val deciders = userNames(rows.map { it[PreRegistrations.decidedBy] })
    val invites = rows.mapNotNull { it[PreRegistrations.inviteCode] }.let { codes ->
        if (codes.isEmpty()) emptyMap()
        else GuardianInvites.toDtos(s, Invites.selectAll().where { Invites.code inList codes }.toList()).associateBy { it.code }
    }
    return rows.map { row ->
        PreRegistrationDto(
            id = row[PreRegistrations.id].toString(),
            status = PreRegistrationStatus.valueOf(row[PreRegistrations.status]),
            childFirstName = row[PreRegistrations.childFirstName],
            childLastName = row[PreRegistrations.childLastName],
            childBirthDate = row[PreRegistrations.childBirthDate],
            desiredGroupId = row[PreRegistrations.desiredGroupId]?.toString(),
            desiredGroupName = row[PreRegistrations.desiredGroupId]?.let { groups[it] },
            desiredStartDate = row[PreRegistrations.desiredStartDate],
            guardianName = row[PreRegistrations.guardianName],
            guardianRelation = row[PreRegistrations.guardianRelation],
            guardianPhone = row[PreRegistrations.guardianPhone],
            guardianEmail = row[PreRegistrations.guardianEmail],
            note = row[PreRegistrations.note],
            createdAt = row[PreRegistrations.createdAt],
            decidedAt = row[PreRegistrations.decidedAt],
            decidedByName = row[PreRegistrations.decidedBy]?.let { deciders[it] },
            decisionNote = row[PreRegistrations.decisionNote],
            participantId = row[PreRegistrations.participantId]?.toString(),
            invite = row[PreRegistrations.inviteCode]?.let { code -> invites[code] },
        )
    }
}
