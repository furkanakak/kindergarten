package app.kres.server.features

import app.kres.server.auth.Codes
import app.kres.server.auth.LoginThrottle
import app.kres.server.auth.Passwords
import app.kres.server.auth.UserPrincipal
import app.kres.server.core.*
import app.kres.server.notify.SmsText
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import io.ktor.server.request.userAgent
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNull
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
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
    Accounts.update({ Accounts.id eq row[Users.accountId] }) { it[lastLoginAt] = s.clock.now() }
    return AuthResponse(issued.token, issued.expiresAt, row.toUserDto(s.storage))
}

fun ApiRegistry.authFeature(s: Services) {

    handle(Api.login) {
        val email = body.email.trim().lowercase()
        val agent = call.request.userAgent()
        val throttleKey = LoginThrottle.organizationKey(email)
        s.loginThrottle.ensureAllowed(throttleKey)
        val requested = body.membershipId
        dbQuery {
            // Giriş hesabadır; kurum sorulmaz. Açılacak bağlam istenen ya da en son kullanılandır.
            val account = AccountStore.byEmail(email)
            if (!Passwords.verifyOrBurn(body.password, account?.get(Accounts.passwordHash))) {
                s.loginThrottle.failed(throttleKey)
                unauthorized("E-posta ya da şifre hatalı")
            }
            s.loginThrottle.succeeded(throttleKey)
            openUserSession(s, Contexts.forLogin(account!![Accounts.id], requested, body.audience), agent)
        }
    }

    handle(Api.invitePreview) {
        val code = pathString("code").uppercase()
        dbQuery {
            // Kullanılmış, iptal edilmiş, süresi dolmuş ya da çocuğu silinmiş davet hata döner (çocuğun adı da gösterilmez).
            val invite = Invitations.requireUsable(code, s.clock.now())
            val org = Organizations.selectAll().where { Organizations.id eq invite[Invites.orgId] }.single()
            InvitePreviewResponse(
                org[Organizations.name],
                GuardianInvites.children(listOf(code))[code].orEmpty().map { InvitedChild(it.firstName, it.relation) },
                invite[Invites.expiresAt],
                phoneVerification = Invitations.needsPhoneCode(s, invite),
                maskedPhone = invite[Invites.phone]?.let(PhoneCodes::mask),
            )
        }
    }

    handle(Api.redeemInvite) {
        val req = body
        val email = req.email.trim().lowercase()
        ensure(req.displayName.isNotBlank()) { "Adınızı yazın" }
        ensure(EMAIL.matches(email)) { "Geçerli bir e-posta adresi yazın" }
        ensure(req.password.length >= PASSWORD_MIN_LENGTH) { "Şifre en az $PASSWORD_MIN_LENGTH karakter olmalı" }
        val agent = call.request.userAgent()
        val verified = Invitations.verifyPhone(s, req.code, req.phoneCode)
        dbQuery {
            val membershipId = Invitations.redeemWithCredentials(s, req, email, verified)
            openUserSession(s, Users.selectAll().where { Users.id eq membershipId }.single(), agent)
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
            // Kurum tarafının (personel) bildirim alanı yok; okunmamış sayısı yalnızca velide.
            val unread = if (!u.isGuardian) 0 else Notifications.selectAll()
                .where { (Notifications.userId eq u.userId) and Notifications.readAt.isNull() }.count().toInt()
            MeResponse(
                user = userRow.toUserDto(s.storage),
                organization = org.toOrganizationDto(s.storage),
                contexts = Contexts.list(s, userRow[Users.accountId], u.userId),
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
                it[accountId] = AccountStore.accountIdOf(user.userId)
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
                fee = if (FeeLedger.canSeeFees(context)) FeeLedger.childFees(s, user.orgId, listOf(id))[id] else null,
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
        // Kayıtla birlikte girilen veliler: numaralar önceden denetlenir; davetler kayıtla aynı işlemde açılır.
        val guardians = req.guardians.map { g ->
            ensure(g.relation.isNotBlank()) { "Velinin yakınlığını yazın (ör. Anne, Baba)" }
            val phone = SmsText.normalizeMobile(g.phone)
                ?: badRequest("Velinin geçerli bir telefon numarasını yazın", "invalid_phone")
            Triple(g.relation.trim(), phone, g.name?.trim()?.ifBlank { null })
        }
        ensure(guardians.map { it.second }.toSet().size == guardians.size) { "Aynı numara iki kez yazılmış" }
        val fee = FeeLedger.requestedPlan(context, req.monthlyFeeKurus, req.feeDueDay)
        val (dto, invites) = dbQuery {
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
            fee?.let { (amount, day) -> FeeLedger.savePlan(s, context, Participants.selectAll().where { Participants.id eq id }.single(), amount, day) }
            val invites = guardians.map { (relation, phone, name) ->
                GuardianInvites.addGuardian(s, user.orgId, id, relation, phone, name, createdBy = user.userId)
            }
            participantDtos(Participants.selectAll().where { Participants.id eq id }.toList(), s.storage, context).single() to invites
        }
        // Kayıt kaydedildi: davet linkleri SMS ile kendiliğinden gider (veli kurumda bağlıysa uygulamada onay ister).
        // Kayıt tamamlandı; gönderim hatası kaydı geri almaz (müdür linki çocuğun sayfasından yeniden gönderebilir).
        invites.forEach { runCatching { GuardianInvites.deliver(s, it, sms = true) } }
        dto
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
            // Kullanılmamış davetlerden çocuk çıkarılır (silinen çocuğa yeni veli bağlanamaz); çocuksuz kalan davet silinir.
            val open = InviteChildren.join(Invites, JoinType.INNER, InviteChildren.code, Invites.code)
                .select(InviteChildren.code).where { (InviteChildren.participantId eq id) and Invites.usedAt.isNull() }
                .map { it[InviteChildren.code] }
            if (open.isNotEmpty()) {
                InviteChildren.deleteWhere { (participantId eq id) and (code inList open) }
                Invites.deleteWhere {
                    (code inList open) and notExists(InviteChildren.selectAll().where { InviteChildren.code eq Invites.code })
                }
            }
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
        val fee = FeeLedger.requestedPlan(context, req.monthlyFeeKurus, req.feeDueDay)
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
            fee?.let { (amount, day) -> FeeLedger.savePlan(s, context, Participants.selectAll().where { Participants.id eq id }.single(), amount, day) }
            participantDtos(Participants.selectAll().where { Participants.id eq id }.toList(), s.storage, context).single()
        }
    }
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
