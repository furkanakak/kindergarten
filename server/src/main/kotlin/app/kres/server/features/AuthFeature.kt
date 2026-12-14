package app.kres.server.features

import app.kres.server.auth.Codes
import app.kres.server.auth.LoginThrottle
import app.kres.server.auth.Passwords
import app.kres.server.auth.UserPrincipal
import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import io.ktor.server.request.userAgent
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNull
import java.util.UUID
import kotlin.time.Duration.Companion.days

val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

/**
 * Kurum kullanıcısı için oturum açar ve son giriş zamanını yazar. Bir `dbQuery` içinden çağrılır.
 * Kurum askıdaysa oturum açılmaz.
 */
fun openUserSession(s: Services, row: ResultRow, userAgent: String?): AuthResponse {
    val orgStatus = Organizations.select(Organizations.status).where { Organizations.id eq row[Users.orgId] }.single()[Organizations.status]
    val role = Role.valueOf(row[Users.role])
    Policy.requireOrganizationOpen(orgStatus, role)
    val issued = Sessions.open(s, { sid -> UserPrincipal(row[Users.id], row[Users.orgId], role, sid) }, userAgent)
    Users.update({ Users.id eq row[Users.id] }) { it[lastLoginAt] = s.clock.now() }
    return AuthResponse(issued.token, issued.expiresAt, row.toUserDto(s.storage))
}

fun ApiRegistry.authFeature(s: Services) {

    handle(Api.login) {
        val email = body.email.trim().lowercase()
        val agent = call.request.userAgent()
        val throttleKey = LoginThrottle.organizationKey(email)
        s.loginThrottle.ensureAllowed(throttleKey)
        dbQuery {
            val row = Users.selectAll().where { (Users.email.lowerCase() eq email) and (Users.active eq true) }.singleOrNull()
            if (!Passwords.verifyOrBurn(body.password, row?.get(Users.passwordHash))) {
                s.loginThrottle.failed(throttleKey)
                unauthorized("E-posta ya da şifre hatalı")
            }
            s.loginThrottle.succeeded(throttleKey)
            openUserSession(s, row!!, agent)
        }
    }

    handle(Api.invitePreview) {
        val code = pathString("code").uppercase()
        dbQuery {
            val invite = Invites.selectAll().where { Invites.code eq code }.singleOrNull() ?: notFound("Davet kodu bulunamadı")
            if (invite[Invites.usedAt] != null) conflict("Bu davet kodu daha önce kullanılmış", "invite_used")
            if (invite[Invites.expiresAt] < s.clock.now()) conflict("Davet kodunun süresi dolmuş", "invite_expired")
            val org = Organizations.selectAll().where { Organizations.id eq invite[Invites.orgId] }.single()
            val child = Participants.selectAll().where { Participants.id eq invite[Invites.participantId] }.single()
            // Silinen çocuğun daveti geçersizdir (adı da gösterilmez).
            if (child[Participants.deletedAt] != null) notFound("Davet kodu bulunamadı")
            InvitePreviewResponse(org[Organizations.name], child[Participants.firstName], invite[Invites.relation], invite[Invites.expiresAt])
        }
    }

    handle(Api.redeemInvite) {
        val req = body
        val email = req.email.trim().lowercase()
        ensure(req.displayName.isNotBlank()) { "Adınızı yazın" }
        ensure(EMAIL.matches(email)) { "Geçerli bir e-posta adresi yazın" }
        ensure(req.password.length >= PASSWORD_MIN_LENGTH) { "Şifre en az $PASSWORD_MIN_LENGTH karakter olmalı" }
        val agent = call.request.userAgent()
        dbQuery {
            // Aynı kodu iki kez kullanmayı önlemek için satırı kilitle.
            val invite = Invites.selectAll().where { Invites.code eq req.code.trim().uppercase() }.forUpdate().singleOrNull()
                ?: notFound("Davet kodu bulunamadı")
            if (invite[Invites.usedAt] != null) conflict("Bu davet kodu daha önce kullanılmış", "invite_used")
            if (invite[Invites.expiresAt] < s.clock.now()) conflict("Davet kodunun süresi dolmuş", "invite_expired")
            val deleted = Participants.select(Participants.deletedAt).where { Participants.id eq invite[Invites.participantId] }.single()[Participants.deletedAt]
            if (deleted != null) notFound("Davet kodu bulunamadı")

            val existing = Users.selectAll().where { Users.email.lowerCase() eq email }.singleOrNull()
            val userId = if (existing != null) {
                // İkinci çocuğun daveti: aynı veli hesabına bağla, şifresini doğrula.
                if (existing[Users.role] != Role.GUARDIAN.name || existing[Users.orgId] != invite[Invites.orgId])
                    conflict("Bu e-posta başka bir hesapta kullanılıyor", "email_taken")
                if (!Passwords.verify(req.password, existing[Users.passwordHash]))
                    unauthorized("Bu e-posta ile hesabınız var; mevcut şifrenizi yazın")
                if (!existing[Users.active]) forbidden("Hesabınız kurum tarafından kapatıldı; kurumla görüşün")
                val ended = !EndedGuardianships.selectAll()
                    .where { (EndedGuardianships.userId eq existing[Users.id]) and (EndedGuardianships.participantId eq invite[Invites.participantId]) }
                    .empty()
                // Müdürün ayırdığı bağlantıyı yalnızca müdür yeniden kurar (davet kodu bunu aşamaz).
                if (ended) conflict("Bu çocukla bağlantınız kurum tarafından kaldırıldı; kurumla görüşün", "guardian_unlinked")
                existing[Users.id]
            } else {
                UUID.randomUUID().also { id ->
                    Users.insert {
                        it[Users.id] = id
                        it[orgId] = invite[Invites.orgId]
                        it[role] = Role.GUARDIAN.name
                        it[displayName] = req.displayName.trim()
                        it[Users.email] = email
                        it[passwordHash] = Passwords.hash(req.password)
                        it[active] = true
                        it[createdAt] = s.clock.now()
                    }
                }
            }
            Guardianships.upsert {
                it[Guardianships.userId] = userId
                it[participantId] = invite[Invites.participantId]
                it[relation] = invite[Invites.relation]
            }
            Invites.update({ Invites.code eq invite[Invites.code] }) {
                it[usedAt] = s.clock.now()
                it[usedBy] = userId
            }
            openUserSession(s, Users.selectAll().where { Users.id eq userId }.single(), agent)
        }
    }

    handle(Api.branding) {
        val orgId = pathId("organizationId")
        dbQuery {
            Organizations.selectAll().where { Organizations.id eq orgId }.singleOrNull()?.let { Branding.toDto(it, s.storage) }
                ?: notFound("Kurum bulunamadı")
        }
    }

    handle(Api.brandingBySlug) {
        val slug = pathString("slug").lowercase()
        dbQuery {
            Organizations.selectAll().where { Organizations.slug eq slug }.singleOrNull()?.let { Branding.toDto(it, s.storage) }
                ?: notFound("Kurum bulunamadı")
        }
    }

    handle(Api.me) {
        val u = user
        dbQuery {
            val userRow = Users.selectAll().where { Users.id eq u.userId }.singleOrNull() ?: unauthorized()
            val org = Organizations.selectAll().where { Organizations.id eq u.orgId }.single()
            val children = if (u.isGuardian) {
                val ids = Access.childIds(u)
                if (ids.isEmpty()) emptyList()
                else participantDtos(Participants.selectAll().where { Participants.id inList ids }.orderBy(Participants.firstName).toList(), s.storage, context)
            } else emptyList()
            val unread = Notifications.selectAll()
                .where { (Notifications.userId eq u.userId) and Notifications.readAt.isNull() }.count().toInt()
            MeResponse(
                user = userRow.toUserDto(s.storage),
                organization = org.toOrganizationDto(s.storage),
                groups = groupsFor(context),
                assignedGroupIds = Access.assignedGroupIds(u.userId).map { it.toString() }.sorted(),
                children = children,
                unreadNotifications = unread,
                enabledFeatures = context.features.sorted(),
                consentRequired = context.consentRequired,
                closure = context.closure,
            )
        }
    }

    handle(Api.registerDevice) {
        val req = body
        ensure(req.token.isNotBlank()) { "Cihaz token'ı boş" }
        ensure(req.platform in setOf("android", "ios", "desktop", "web")) { "Bilinmeyen platform" }
        dbQuery {
            DeviceTokens.upsert {
                it[token] = req.token
                it[userId] = user.userId
                it[platform] = req.platform
                it[updatedAt] = s.clock.now()
                it[sessionId] = user.sessionId
            }
        }
        OkResponse()
    }

    // ---------- Kurum ----------

    handle(Api.groups) { dbQuery { groupsFor(context) } }

    handle(Api.groupParticipants) {
        val groupId = pathId("groupId")
        val includeInactive = query("includeInactive") == "true"
        if (includeInactive && !context.has(Permission.ENROLLMENT)) forbidden("Arşivdeki kayıtlar için \"${Permission.ENROLLMENT.title}\" izni gerekiyor")
        dbQuery {
            Access.requireStaffGroup(context, groupId)
            val rows = Access.visibleChildrenOf(context, groupId, includeInactive)
            participantDtos(rows, s.storage, context)
        }
    }

    handle(Api.participant) {
        val id = pathId("participantId")
        if (!AccessRules.canOpenParticipant(user.role, context.permissions)) forbidden()
        val showPhone = AccessRules.canSeeGuardianContact(user.role)
        dbQuery {
            val row = Access.requireParticipant(context, id)
            val guardians = Guardianships.join(Users, JoinType.INNER, Guardianships.userId, Users.id)
                .selectAll().where { Guardianships.participantId eq id }
                .map {
                    GuardianLinkDto(
                        userId = it[Users.id].toString(),
                        displayName = it[Users.displayName],
                        relation = it[Guardianships.relation],
                        phone = if (showPhone) it[Users.phone] else null,
                        // Hesabın kapalı olduğu yalnızca personele görünür (diğer veliye değil).
                        active = if (showPhone) it[Users.active] else true,
                    )
                }
            // Ayrılmış veliler yalnızca müdüre görünür (yeniden bağlayabilir).
            val ended = if (user.role != Role.ADMIN) emptyList() else {
                val rows = EndedGuardianships.join(Users, JoinType.INNER, EndedGuardianships.userId, Users.id)
                    .selectAll().where { EndedGuardianships.participantId eq id }
                    .orderBy(EndedGuardianships.endedAt, SortOrder.DESC).toList()
                val names = userNames(rows.map { it[EndedGuardianships.endedBy] })
                rows.map {
                    EndedGuardianLinkDto(
                        userId = it[Users.id].toString(),
                        displayName = it[Users.displayName],
                        relation = it[EndedGuardianships.relation],
                        endedAt = it[EndedGuardianships.endedAt],
                        endedByName = it[EndedGuardianships.endedBy]?.let { by -> names[by] },
                        reason = it[EndedGuardianships.reason],
                    )
                }
            }
            ParticipantDetailDto(
                participant = participantDtos(listOf(row), s.storage, context).single(),
                groupName = groupNames(listOf(row[Participants.groupId])).values.first(),
                guardians = guardians,
                emergencyContacts = if (showPhone) HealthCard.emergencyContacts(id) else emptyList(),
                endedGuardians = ended,
            )
        }
    }

    handle(Api.createParticipant) {
        val req = body
        ensure(req.firstName.isNotBlank() && req.lastName.isNotBlank()) { "Ad ve soyad gerekli" }
        // KVKK: alerji sağlık verisidir ve velinin açık rızasını ister; yeni kaydın henüz velisi yoktur.
        if (!req.allergies.isNullOrBlank()) {
            conflict("Alerji bilgisi, veli sağlık rızası verdikten sonra çocuğun sağlık kartına girilir", "health_consent_missing")
        }
        dbQuery {
            Access.requireStaffGroup(context, parseUuid(req.groupId, "groupId"))
            val id = UUID.randomUUID()
            Participants.insert {
                it[Participants.id] = id
                it[orgId] = user.orgId
                it[groupId] = UUID.fromString(req.groupId)
                it[firstName] = req.firstName.trim()
                it[lastName] = req.lastName.trim()
                it[birthDate] = req.birthDate
                it[notes] = req.notes?.trim()?.ifBlank { null }
                it[active] = true
                it[createdAt] = s.clock.now()
            }
            participantDtos(Participants.selectAll().where { Participants.id eq id }.toList(), s.storage, context).single()
        }
    }

    /*
     * Çocuk kaydını silme (yalnızca müdür): kayıt hemen herkesten gizlenir, 30 gün içinde geri alınabilir; sonra bakım
     * işi kaydı ve bütün verisini (yoklama, rapor, aidat, dosyalar) kalıcı siler. Ayrılan çocuk için arşivleme ayrıdır:
     * arşivlenen çocuğun geçmişi kalır.
     */
    handle(Api.deleteParticipant) {
        val id = pathId("participantId")
        dbQuery {
            val row = Access.requireParticipant(context, id)
            val now = s.clock.now()
            Participants.update({ Participants.id eq id }) {
                it[deletedAt] = now
                it[deletedBy] = user.userId
                it[activeBeforeDelete] = row[Participants.active]
                it[active] = false
            }
            // Kullanılmamış davetler kapanır: silinen çocuğa yeni veli bağlanamaz.
            Invites.deleteWhere { (Invites.participantId eq id) and (Invites.usedAt.isNull()) }
            RecordAuditLog.write(context, AuditEntity.PARTICIPANT, id, AuditAction.DELETED, now, id, row.participantName)
        }
        OkResponse()
    }

    handle(Api.deletedParticipants) {
        dbQuery {
            val rows = Participants.selectAll()
                .where { (Participants.orgId eq user.orgId) and Participants.deletedAt.isNotNull() }
                .orderBy(Participants.deletedAt, SortOrder.DESC).toList()
            val names = userNames(rows.map { it[Participants.deletedBy] })
            rows.map {
                val deletedAt = it[Participants.deletedAt]!!
                DeletedParticipantDto(
                    id = it[Participants.id].toString(),
                    firstName = it[Participants.firstName],
                    lastName = it[Participants.lastName],
                    groupId = it[Participants.groupId].toString(),
                    birthDate = it[Participants.birthDate],
                    deletedAt = deletedAt,
                    deletedByName = it[Participants.deletedBy]?.let { u -> names[u] },
                    restorableUntil = deletedAt + MaintenanceJob.PARTICIPANT_RESTORE_WINDOW,
                )
            }
        }
    }

    handle(Api.restoreParticipant) {
        val id = pathId("participantId")
        dbQuery {
            val row = Participants.selectAll()
                .where { (Participants.id eq id) and (Participants.orgId eq user.orgId) and Participants.deletedAt.isNotNull() }
                .singleOrNull() ?: notFound("Silinen kayıt bulunamadı")
            val now = s.clock.now()
            // Silinme anından 30 gün sonra bakım işi kaydı kalıcı siler; o ana kadar geri alınabilir.
            Participants.update({ Participants.id eq id }) {
                it[deletedAt] = null
                it[deletedBy] = null
                it[active] = row[Participants.activeBeforeDelete] ?: true
                it[activeBeforeDelete] = null
            }
            RecordAuditLog.write(context, AuditEntity.PARTICIPANT, id, AuditAction.RESTORED, now, id, row.participantName)
            participantDtos(Participants.selectAll().where { Participants.id eq id }.toList(), s.storage, context).single()
        }
    }

    handle(Api.updateParticipant) {
        val id = pathId("participantId")
        val req = body
        ensure(req.firstName.isNotBlank() && req.lastName.isNotBlank()) { "Ad ve soyad gerekli" }
        dbQuery {
            val current = Access.requireParticipant(context, id)
            val groupId = parseUuid(req.groupId, "groupId")
            Access.requireStaffGroup(context, groupId)
            // Sınıfa atama ve arşivleme (kayıt silme) yalnız müdürün işidir; öğretmen ve muhasebe bilgileri düzeltir.
            val assignmentChanged = groupId != current[Participants.groupId] || req.active != current[Participants.active]
            if (assignmentChanged && !AccessRules.canAssignOrArchiveParticipant(user.role)) {
                forbidden("Çocuğu sınıfa atama ve kaydı arşivleme yalnızca müdürün yetkisindedir")
            }
            // Sağlık alanlarını göremeyen personel (ör. muhasebe) onları istemeden silmesin: gönderilmezse eski değer kalır.
            val health = AccessRules.canSeeHealth(user.role, context.modules) && Access.healthScope(context)?.contains(id) != false
            if (!health && req.allergies != null) forbidden("Alerji bilgisini yalnızca sınıf personeli ve veli değiştirebilir")
            if (health) {
                // Alerjiler sağlık kartında tutulur; değişiyorsa velinin sağlık rızası gerekir.
                val requested = HealthCard.parseAllergyText(req.allergies).map { it.lowercase() }.toSet()
                if (requested != HealthCard.allergyNames(id)) {
                    Access.requireHealthConsent(user.orgId, id, current.participantName)
                    HealthCard.setAllergiesFromText(id, req.allergies, user.userId, s.clock.now())
                }
            }
            Participants.update({ Participants.id eq id }) {
                it[Participants.groupId] = groupId
                it[firstName] = req.firstName.trim()
                it[lastName] = req.lastName.trim()
                it[birthDate] = req.birthDate
                if (health || req.notes != null) it[notes] = req.notes?.trim()?.ifBlank { null }
                it[active] = req.active
            }
            participantDtos(Participants.selectAll().where { Participants.id eq id }.toList(), s.storage, context).single()
        }
    }

    handle(Api.createInvite) {
        val req = body
        ensure(req.relation.isNotBlank()) { "Yakınlık gerekli (ör. Anne, Baba)" }
        dbQuery {
            val participantId = parseUuid(req.participantId, "participantId")
            Access.requireActiveParticipant(context, participantId)
            createInvite(s, user.orgId, participantId, req.relation.trim(), createdBy = user.userId)
        }
    }

    handle(Api.invites) {
        val participantId = pathId("participantId")
        dbQuery {
            Access.requireParticipant(context, participantId)
            Invites.selectAll().where { Invites.participantId eq participantId }.orderBy(Invites.createdAt, SortOrder.DESC)
                .map {
                    InviteDto(it[Invites.code], participantId.toString(), it[Invites.relation], it[Invites.expiresAt], it[Invites.usedAt], inviteLink(s, it[Invites.code]))
                }
        }
    }
}

fun inviteLink(s: Services, code: String) = "${s.config.webBaseUrl}/davet/$code"

/** Veli daveti: 14 gün geçerli, tek kullanımlık kod. Bir `dbQuery` içinden çağrılır. */
fun createInvite(s: Services, orgId: UUID, participantId: UUID, relation: String, createdBy: UUID): InviteDto {
    val code = generateSequence { Codes.invite() }.first { c -> Invites.selectAll().where { Invites.code eq c }.empty() }
    val now = s.clock.now()
    val expiresAt = now + 14.days
    Invites.insert {
        it[Invites.code] = code
        it[Invites.orgId] = orgId
        it[Invites.participantId] = participantId
        it[Invites.relation] = relation
        it[Invites.createdBy] = createdBy
        it[createdAt] = now
        it[Invites.expiresAt] = expiresAt
    }
    return InviteDto(code, participantId.toString(), relation, expiresAt, null, inviteLink(s, code))
}

/** Rolüne göre kullanıcının görebildiği gruplar, öğretmen adları ve çocuk sayılarıyla. */
fun groupsFor(context: UserContext): List<GroupDto> {
    val ids = Access.groupIds(context)
    if (ids.isEmpty()) return emptyList()
    val counts = Participants.select(Participants.groupId, Participants.id.count())
        .where { (Participants.groupId inList ids) and (Participants.active eq true) }
        .groupBy(Participants.groupId)
        .associate { it[Participants.groupId] to it[Participants.id.count()].toInt() }
    val teachers = StaffGroups.join(Users, JoinType.INNER, StaffGroups.userId, Users.id)
        .select(StaffGroups.groupId, Users.displayName)
        .where { (StaffGroups.groupId inList ids) and (Users.role eq Role.TEACHER.name) }
        .groupBy({ it[StaffGroups.groupId] }, { it[Users.displayName] })
    return Groups.selectAll().where { Groups.id inList ids }.orderBy(Groups.name).map {
        val id = it[Groups.id]
        GroupDto(id.toString(), it[Groups.name], it[Groups.ageRange], it[Groups.color], counts[id] ?: 0, teachers[id].orEmpty().sorted())
    }
}
