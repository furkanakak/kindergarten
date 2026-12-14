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

/** Çıkış, şifre linkleri, sözleşme sabitleri (meta), personel yönetimi ve platform duyuruları. */
fun ApiRegistry.accountsFeature(s: Services) {

    handle(Api.logout) {
        dbQuery { Sessions.revoke(user.sessionId, s.clock.now()) }
        OkResponse()
    }

    handle(Api.meta) {
        MetaDto(
            labels = EnumLabels.all,
            upload = UploadRulesDto(UploadRules.photoContentTypes, UploadRules.videoContentTypes, s.config.storage.maxUploadBytes, UploadRules.CAPTION_MAX_LENGTH),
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
            Users.update({ Users.id eq userId }) { it[passwordHash] = hash }
            PasswordTokens.update({ PasswordTokens.tokenHash eq row[PasswordTokens.tokenHash] }) { it[usedAt] = now }
            // Şifre değişti: başka cihazlarda açık kalan oturumlar kapanır.
            Sessions.revokeAllForUser(userId, now)
            openUserSession(s, Users.selectAll().where { Users.id eq userId }.single(), agent)
        }
    }

    // ---------- Personel ve izin yönetimi ----------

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
        validateStaff(req.displayName, req.role, req.permissions)
        ensure(EMAIL.matches(email)) { "Geçerli bir e-posta adresi yazın" }
        dbQuery {
            val groups = requireOwnGroups(user.orgId, req.groupIds)
            if (!Users.selectAll().where { Users.email.lowerCase() eq email }.empty()) conflict("Bu e-posta başka bir hesapta kullanılıyor", "email_taken")
            val id = UUID.randomUUID()
            Users.insert {
                it[Users.id] = id
                it[orgId] = user.orgId
                it[role] = req.role.name
                it[displayName] = req.displayName.trim()
                it[Users.email] = email
                it[phone] = req.phone?.trim()?.ifBlank { null }
                it[passwordHash] = null
                it[active] = true
                it[createdAt] = s.clock.now()
            }
            writeAssignments(id, req.role, req.permissions, groups)
            val link = PasswordLinks.create(s, id, PasswordTokenPurpose.SETUP, createdByUser = user.userId)
            StaffAccountResponse(staffDtos(Users.selectAll().where { Users.id eq id }.toList()).single(), link)
        }
    }

    handle(Api.updateStaff) {
        val id = pathId("userId")
        val req = body
        validateStaff(req.displayName, req.role, req.permissions)
        dbQuery {
            val existing = requireStaffMember(user.orgId, id)
            val groups = requireOwnGroups(user.orgId, req.groupIds)
            val demotesAdmin = existing[Users.role] == Role.ADMIN.name && (req.role != Role.ADMIN || !req.active)
            if (demotesAdmin) {
                if (id == user.userId) conflict("Kendi yönetici yetkinizi kaldıramazsınız; başka bir yöneticiden isteyin", "self_demotion")
                val admins = Users.selectAll().where { (Users.orgId eq user.orgId) and (Users.role eq Role.ADMIN.name) and (Users.active eq true) }.count()
                if (admins <= 1) conflict("Kurumda en az bir yönetici kalmalı", "last_admin")
            }
            Users.update({ Users.id eq id }) {
                it[displayName] = req.displayName.trim()
                it[role] = req.role.name
                it[phone] = req.phone?.trim()?.ifBlank { null }
                it[active] = req.active
            }
            writeAssignments(id, req.role, req.permissions, groups)
            // Rol ya da hesap durumu değişince açık oturumlar kapanır; izin ve sınıf değişikliği zaten her istekte okunur.
            if (!req.active || existing[Users.role] != req.role.name) Sessions.revokeAllForUser(id, s.clock.now())
            staffDtos(Users.selectAll().where { Users.id eq id }.toList()).single()
        }
    }

    handle(Api.staffPasswordReset) {
        val id = pathId("userId")
        dbQuery {
            val member = requireStaffMember(user.orgId, id)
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

private fun validateStaff(name: String, role: Role, permissions: List<Permission>) {
    ensure(name.isNotBlank()) { "Ad gerekli" }
    ensure(role != Role.GUARDIAN) { "Veli hesabı davet koduyla açılır" }
    // Yönetici zaten tüm izinlere sahip; izin listesi yalnızca diğer personel için anlamlı.
    ensure(role != Role.ADMIN || permissions.isEmpty()) { "Yönetici için ayrıca izin seçilmez" }
}

private fun requireStaffMember(orgId: UUID, id: UUID): ResultRow =
    Users.selectAll().where { (Users.id eq id) and (Users.orgId eq orgId) and (Users.role neq Role.GUARDIAN.name) }.singleOrNull()
        ?: notFound("Personel bulunamadı")

private fun requireOwnGroups(orgId: UUID, ids: List<String>): Set<UUID> {
    val groups = ids.map { parseUuid(it, "groupId") }.toSet()
    if (groups.isEmpty()) return groups
    val found = Groups.select(Groups.id).where { (Groups.id inList groups) and (Groups.orgId eq orgId) }.count()
    ensure(found.toInt() == groups.size) { "Sınıflardan biri bulunamadı" }
    return groups
}

private fun writeAssignments(userId: UUID, role: Role, permissions: List<Permission>, groups: Set<UUID>) {
    UserPermissions.deleteWhere { UserPermissions.userId eq userId }
    if (role != Role.ADMIN) UserPermissions.batchInsert(permissions.toSet()) { p ->
        this[UserPermissions.userId] = userId
        this[UserPermissions.permission] = p.name
    }
    StaffGroups.deleteWhere { StaffGroups.userId eq userId }
    // Sınıf ataması yalnızca sınıfa bağlı çalışan roller için anlamlıdır.
    if (role == Role.TEACHER || role == Role.DRIVER) StaffGroups.batchInsert(groups) { g ->
        this[StaffGroups.userId] = userId
        this[StaffGroups.groupId] = g
    }
}

private fun staffDtos(rows: List<ResultRow>): List<StaffMemberDto> {
    if (rows.isEmpty()) return emptyList()
    val ids = rows.map { it[Users.id] }
    val permissions = UserPermissions.selectAll().where { UserPermissions.userId inList ids }
        .groupBy({ it[UserPermissions.userId] }, { row -> Permission.entries.firstOrNull { it.name == row[UserPermissions.permission] } })
    val groups = StaffGroups.selectAll().where { StaffGroups.userId inList ids }
        .groupBy({ it[StaffGroups.userId] }, { it[StaffGroups.groupId].toString() })
    return rows.map {
        val id = it[Users.id]
        StaffMemberDto(
            id = id.toString(),
            displayName = it[Users.displayName],
            role = Role.valueOf(it[Users.role]),
            email = it[Users.email],
            phone = it[Users.phone],
            grantedPermissions = permissions[id].orEmpty().filterNotNull().sorted(),
            groupIds = groups[id].orEmpty().sorted(),
            active = it[Users.active],
            passwordSet = it[Users.passwordHash] != null,
            lastLoginAt = it[Users.lastLoginAt],
        )
    }
}
