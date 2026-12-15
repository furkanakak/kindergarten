package app.kres.server.features

import app.kres.server.auth.Passwords
import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import io.ktor.server.request.userAgent
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import java.util.UUID
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** Çıkış, şifre linkleri, sözleşme sabitleri (meta), personel yönetimi ve platform duyuruları. */
fun ApiRegistry.accountsFeature(s: Services) {

    handle(Api.logout) {
        dbQuery { Sessions.revoke(user.sessionId, s.clock.now()) }
        OkResponse()
    }

    handle(Api.meta) {
        MetaDto(
            labels = EnumLabels.all,
            upload = UploadRulesDto(
                UploadRules.photoContentTypes, UploadRules.videoContentTypes, s.config.storage.maxUploadBytes, UploadRules.CAPTION_MAX_LENGTH,
                videoMaxBytes = minOf(UploadRules.VIDEO_MAX_BYTES, s.config.storage.maxUploadBytes),
            ),
            notificationTypes = NotificationType.entries.map { NotificationTypeDto(it.wire, it.title, it.dataKeys) },
            surfaces = AppSurface.entries.associate { it.name to it.title },
            passwordMinLength = PASSWORD_MIN_LENGTH,
        )
    }

    // ---------- Şifre linki ----------

    handle(Api.passwordTokenPreview) {
        val token = pathString("token")
        dbQuery {
            val row = PasswordLinks.requireValid(token, s.clock.now())
            val user = Users.selectAll().where { Users.id eq row[PasswordTokens.userId] }.single()
            val org = Organizations.select(Organizations.name).where { Organizations.id eq user[Users.orgId] }.single()
            PasswordTokenPreview(user[Users.displayName], org[Organizations.name], PasswordTokenPurpose.valueOf(row[PasswordTokens.purpose]), row[PasswordTokens.expiresAt])
        }
    }

    handle(Api.completePassword) {
        val req = body
        ensure(req.password.length >= PASSWORD_MIN_LENGTH) { "Şifre en az $PASSWORD_MIN_LENGTH karakter olmalı" }
        val agent = call.request.userAgent()
        val hash = Passwords.hash(req.password)
        dbQuery {
            val now = s.clock.now()
            val row = PasswordLinks.requireValid(req.token, now)
            val userId = row[PasswordTokens.userId]
            val user = Users.selectAll().where { Users.id eq userId }.single()
            if (!user[Users.active]) conflict("Hesap kapatılmış", "account_inactive")
            // Kurumun ya da platformun ürettiği link, hesap o arada başka bir kuruma da bağlandıysa artık kullanılamaz:
            // başka kurumdaki çocuklara da erişen hesabın şifresi böyle belirlenemez (link üretilirken de denetlenir).
            val issuedForHolder = row[PasswordTokens.createdByUser] != null || row[PasswordTokens.createdByPlatform] != null
            if (issuedForHolder && !AccountStore.orgMayManagePassword(userId)) {
                conflict("Bu hesap başka kurumlarda da kullanılıyor; şifreyi hesap sahibi kendisi sıfırlamalı", "account_shared")
            }
            val accountId = user[Users.accountId]
            AccountStore.setPassword(accountId, hash)
            // Bu link ve hesabın bütün üyeliklerindeki bekleyen öbür linkler (şifremi unuttum, kurum linki) kapanır.
            val memberships = Users.select(Users.id).where { Users.accountId eq accountId }.map { it[Users.id] }
            PasswordTokens.update({ (PasswordTokens.userId inList memberships) and PasswordTokens.usedAt.isNull() }) { it[usedAt] = now }
            // Şifre değişti: başka cihazlarda açık kalan oturumlar kapanır.
            Sessions.revokeAllForAccount(accountId, now)
            openUserSession(s, Users.selectAll().where { Users.id eq userId }.single(), agent)
        }
    }

    // "Şifremi unuttum": yanıt her durumda aynıdır; hesabın varlığı, kapalı olduğu ya da sınıra takıldığı anlaşılmaz.
    handle(Api.forgotPassword) {
        val email = body.email.trim().lowercase()
        if (EMAIL.matches(email)) dbQuery { SelfServiceReset.request(s, email) }
        OkResponse()
    }

    // ---------- Personel ve izin yönetimi ----------
    // Uç noktalar personel yönetimi yetkisini ister (Permission.STAFF): yalnızca müdürde, rolden gelir.
    // Rol, izin ve çıkarma kuralları StaffAccess'tedir; Platform Yönetimi aynı kuralı kullanır.

    handle(Api.staff) {
        dbQuery {
            val rows = Users.selectAll().where { (Users.orgId eq user.orgId) and (Users.role neq Role.GUARDIAN.name) }
                .orderBy(Users.displayName).toList()
            staffDtos(rows)
        }
    }

    handle(Api.createStaff) {
        val req = body
        val email = req.email.trim().lowercase()
        ensure(req.displayName.isNotBlank()) { "Ad gerekli" }
        ensure(req.role != Role.GUARDIAN) { "Veli hesabı davet koduyla açılır" }
        ensure(req.role != Role.ADMIN || req.permissions.isEmpty()) { "Yönetici için ayrıca izin seçilmez" }
        ensure(EMAIL.matches(email)) { "Geçerli bir e-posta adresi yazın" }
        dbQuery {
            val actor = institutionActor(context)
            val permissions = StaffAccess.permissionsForNewAccount(actor, req.role, req.permissions.toSet())
            val groups = requireOwnGroups(user.orgId, req.groupIds)
            // Yeni personel yeni bir hesaptır; şifresini müdürün ürettiği linkle kendisi belirler.
            val id = AccountStore.createWithMembership(
                user.orgId, req.role, req.displayName.trim(), email, req.phone?.trim()?.ifBlank { null }, null, s.clock.now(),
            )
            UserPermissions.batchInsert(permissions) { p ->
                this[UserPermissions.userId] = id
                this[UserPermissions.permission] = p.name
            }
            writeGroups(id, req.role, groups)
            StaffAccess.logCreated(s, user.orgId, id, actor, req.role, permissions)
            val link = PasswordLinks.create(s, id, PasswordTokenPurpose.SETUP, createdByUser = user.userId)
            StaffAccountResponse(staffDtos(Users.selectAll().where { Users.id eq id }.toList()).single(), link)
        }
    }

    handle(Api.updateStaff) {
        val id = pathId("userId")
        val req = body
        ensure(req.displayName.isNotBlank()) { "Ad gerekli" }
        // E-posta girişteki gibi normalize edilir; null değiştirmez (eski istemciler alanı göndermez).
        val email = req.email?.trim()?.lowercase()
        ensure(email == null || EMAIL.matches(email)) { "Geçerli bir e-posta adresi yazın" }
        dbQuery {
            val actor = institutionActor(context)
            StaffAccess.requireManageable(actor, user.orgId, id)
            val groups = requireOwnGroups(user.orgId, req.groupIds)
            StaffAccess.changeAccess(s, user.orgId, id, actor, req.role, req.permissions.toSet(), reason = null)
            Users.update({ Users.id eq id }) {
                it[displayName] = req.displayName.trim()
                it[phone] = req.phone?.trim()?.ifBlank { null }
            }
            writeGroups(id, req.role, groups)
            // En sonda: e-posta bildirimleri ancak öbür denetimler geçtikten sonra kuyruğa girer.
            if (email != null) StaffAccess.changeEmail(s, user.orgId, id, actor, email, createdByUser = user.userId)
            staffDtos(Users.selectAll().where { Users.id eq id }.toList()).single()
        }
    }

    handle(Api.deactivateStaff) {
        val id = pathId("userId")
        val reason = StaffAccess.validReason(body.reason)
        dbQuery {
            StaffAccess.deactivate(s, user.orgId, id, institutionActor(context), reason)
            staffDtos(Users.selectAll().where { Users.id eq id }.toList()).single()
        }
    }

    handle(Api.reactivateStaff) {
        val id = pathId("userId")
        val reason = StaffAccess.validReason(body.reason)
        dbQuery {
            StaffAccess.reactivate(s, user.orgId, id, institutionActor(context), reason)
            staffDtos(Users.selectAll().where { Users.id eq id }.toList()).single()
        }
    }

    handle(Api.saveStaffModules) {
        val id = pathId("userId")
        val req = body
        val reason = StaffAccess.validReason(req.reason)
        dbQuery {
            StaffAccess.changeModules(s, user.orgId, id, institutionActor(context), req.modules.toSet(), reason)
            staffDtos(Users.selectAll().where { Users.id eq id }.toList()).single()
        }
    }

    handle(Api.staffAccessLog) {
        dbQuery { StaffAccess.history(user.orgId, AccessViewer.INSTITUTION) }
    }

    handle(Api.staffPasswordReset) {
        val id = pathId("userId")
        dbQuery {
            val member = StaffAccess.requireManageable(institutionActor(context), user.orgId, id)
            if (!member[Users.active]) conflict("Hesap kapalı; önce hesabı açın", "account_inactive")
            PasswordLinks.create(s, id, PasswordTokenPurpose.RESET, createdByUser = user.userId)
        }
    }

    // ---------- Platform duyuruları ----------

    handle(Api.institutionNotices) {
        dbQuery {
            PlatformAnnouncements.selectAll()
                .where { PlatformAnnouncements.orgId.isNull() or (PlatformAnnouncements.orgId eq user.orgId) }
                .orderBy(PlatformAnnouncements.publishedAt, SortOrder.DESC).limit(50)
                .map { InstitutionNoticeDto(it[PlatformAnnouncements.id].toString(), it[PlatformAnnouncements.title], it[PlatformAnnouncements.body], it[PlatformAnnouncements.publishedAt]) }
        }
    }
}

private fun requireOwnGroups(orgId: UUID, ids: List<String>): Set<UUID> {
    val groups = ids.map { parseUuid(it, "groupId") }.toSet()
    if (groups.isEmpty()) return groups
    val found = Groups.select(Groups.id).where { (Groups.id inList groups) and (Groups.orgId eq orgId) }.count()
    ensure(found.toInt() == groups.size) { "Sınıflardan biri bulunamadı" }
    return groups
}

/**
 * Öğretmeni sınıfa atama (yalnızca müdür). Öğretmen bütün sınıfları görür; atama sınıfın öğretmeni olarak adının
 * görünmesini ve bildirimlerin yönlenmesini sağlar. Servis görevlisi sınıfa değil rotaya atanır.
 */
private fun writeGroups(userId: UUID, role: Role, groups: Set<UUID>) {
    ensure(role == Role.TEACHER || groups.isEmpty()) { "Sınıfa yalnızca öğretmen atanır; servis görevlisi rotaya atanır" }
    StaffGroups.deleteWhere { StaffGroups.userId eq userId }
    if (role == Role.TEACHER) StaffGroups.batchInsert(groups) { g ->
        this[StaffGroups.userId] = userId
        this[StaffGroups.groupId] = g
    }
}

private fun staffDtos(rows: List<ResultRow>): List<StaffMemberDto> {
    if (rows.isEmpty()) return emptyList()
    val ids = rows.map { it[Users.id] }
    val withPassword = AccountStore.passwordSet(ids)
    val permissions = UserPermissions.selectAll().where { UserPermissions.userId inList ids }
        .groupBy({ it[UserPermissions.userId] }, { row -> Permission.entries.firstOrNull { it.name == row[UserPermissions.permission] } })
    val groups = StaffGroups.selectAll().where { StaffGroups.userId inList ids }
        .groupBy({ it[StaffGroups.userId] }, { it[StaffGroups.groupId].toString() })
    val statusChanges = StaffAccess.lastStatusChanges(ids, AccessViewer.INSTITUTION)
    val grantedModules = UserModules.selectAll().where { UserModules.userId inList ids }
        .groupBy({ it[UserModules.userId] }, { row -> StaffModule.entries.firstOrNull { it.name == row[UserModules.module] } })
    return rows.map {
        val id = it[Users.id]
        val role = Role.valueOf(it[Users.role])
        val granted = grantedModules[id].orEmpty().filterNotNull()
        val packages = permissions[id].orEmpty().filterNotNull()
        StaffMemberDto(
            id = id.toString(),
            displayName = it[Users.displayName],
            role = Role.valueOf(it[Users.role]),
            email = it[Users.email],
            phone = it[Users.phone],
            grantedPermissions = permissions[id].orEmpty().filterNotNull().sorted(),
            groupIds = groups[id].orEmpty().sorted(),
            active = it[Users.active],
            passwordSet = id in withPassword,
            lastLoginAt = it[Users.lastLoginAt],
            lastStatusChange = statusChanges[id],
            modules = staffModules(role, effectivePermissions(role, packages, granted), granted).sorted(),
            grantedModules = granted.sorted(),
        )
    }
}

private fun institutionActor(context: UserContext): AccessActor.Institution =
    AccessActor.Institution(context, Users.select(Users.displayName).where { Users.id eq context.principal.userId }.single()[Users.displayName])

/**
 * Kişinin kendi istediği şifre sıfırlama linki (oturumsuz). Link hesabın girişte açılan üyeliğine bağlanır ve
 * e-postasına gider ([PasswordLinks.create]); 1 saat geçerlidir, veritabanında yalnızca özeti durur.
 * Aynı hesaba kısa sürede tekrar tekrar e-posta gitmez: son istekten [COOLDOWN] geçmeden ya da son bir saatte
 * [MAX_PER_HOUR] istek varsa sessizce atlanır (uç noktanın IP başına sınırı ayrıca vardır).
 */
internal object SelfServiceReset {
    val TTL = 1.hours
    val COOLDOWN = 1.minutes
    const val MAX_PER_HOUR = 5

    /**
     * Hesaba son [COOLDOWN] içinde ya da son bir saatte [MAX_PER_HOUR] kez e-postayla sıfırlama bağlantısı gitti mi
     * (kişinin kendi isteği ya da müdürün veli profilinden gönderdiği; ikisi de yalnızca hesabın e-postasına gider).
     */
    fun tooSoon(s: Services, accountId: UUID): Boolean {
        val now = s.clock.now()
        val memberships = Users.select(Users.id).where { Users.accountId eq accountId }.map { it[Users.id] }
        val recent = PasswordTokens.select(PasswordTokens.createdAt).where {
            (PasswordTokens.userId inList memberships) and (PasswordTokens.purpose eq PasswordTokenPurpose.RESET.name) and
                PasswordTokens.createdByUser.isNull() and PasswordTokens.createdByPlatform.isNull() and
                (PasswordTokens.createdAt greater now - 1.hours)
        }.map { it[PasswordTokens.createdAt] }
        return recent.size >= MAX_PER_HOUR || recent.any { it > now - COOLDOWN }
    }

    fun request(s: Services, email: String) {
        val now = s.clock.now()
        val account = AccountStore.byEmail(email) ?: return
        val accountId = account[Accounts.id]
        // Aynı hesabın eşzamanlı istekleri sınırı aşmasın: hesap satırı kilitlenir.
        Accounts.selectAll().where { Accounts.id eq accountId }.forUpdate().single()
        val membership = AccountStore.openMemberships(accountId).firstOrNull() ?: return
        if (tooSoon(s, accountId)) return
        val userId = membership[Users.id]
        PasswordLinks.mailReset(s, userId, TTL)
        if (membership[Users.role] == Role.GUARDIAN.name) {
            RecordAudit.insert {
                it[id] = UUID.randomUUID()
                it[orgId] = membership[Users.orgId]
                it[entity] = AuditEntity.GUARDIAN_ACCOUNT.name
                it[entityId] = userId
                it[action] = AuditAction.PASSWORD_RESET.name
                it[detail] = "${membership[Users.displayName]}: şifremi unuttum"
                it[actorId] = userId
                it[actorName] = membership[Users.displayName]
                it[at] = now
            }
        }
    }
}
