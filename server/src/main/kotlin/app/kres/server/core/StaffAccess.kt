package app.kres.server.core

import app.kres.server.db.*
import app.kres.server.notify.Emails
import app.kres.shared.model.*
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNull
import java.util.UUID

/** Personelin yetkisini değiştiren kişi. */
sealed interface AccessActor {
    val name: String

    /** Kurum içinden, personel yönetimi izniyle ([Permission.STAFF]). */
    data class Institution(val context: UserContext, override val name: String) : AccessActor {
        val userId: UUID get() = context.principal.userId
        val role: Role get() = context.principal.role
    }

    /** Platform Yönetimi'nden (platform yöneticisi). Kurum içi izin gerekmez; kurumun her personeline dokunabilir. */
    data class Platform(val platformUserId: UUID, override val name: String) : AccessActor
}

/** Kaydı kimin okuduğu: kurum tarafı platform çalışanının adını görmez. */
enum class AccessViewer { INSTITUTION, PLATFORM }

/**
 * Personel yetkilerinin tek kuralı: rol atama, izin verme / geri alma, sistemden çıkarma ve geri açma.
 * Kurum Paneli ve Platform Yönetimi bu fonksiyonları çağırır; denetimlerin hepsi buradadır, arayüz yalnızca gizler.
 *
 * Kurallar:
 *  - Kurum içinden yalnızca müdür yapabilir (uç nokta düzeyinde [Permission.STAFF], rolden gelir, devredilemez).
 *  - Verilebilen yalnızca paketlerdir (muhasebe, servis); diğer yetkiler rolden hesaplanır (bkz. [effectivePermissions]).
 *  - Müdür, yalnız muhasebe / yalnız servis olan kişide gizli bir modülü tek tek açabilir ([changeModules]); öğretmen
 *    ve müdür bütün modülleri zaten görür, onlarda kişiye özel modül tutulmaz.
 *  - Kurumda en az bir etkin yönetici kalır: son yöneticiyi kimse (platform dahil) yöneticilikten alamaz ya da
 *    çıkaramaz. Müdür ayrıldığında önce yeni yönetici atanır, sonra eskisi çıkarılır.
 *  - Kimse kendini sistemden çıkaramaz ve kendi yöneticiliğini kaldıramaz.
 *  - Çıkarma hesabı silmez: pasife alır, oturumları ve bildirim cihazlarını, bekleyen şifre linklerini iptal eder.
 *    Sınıf ve izin atamaları korunur; geri açılınca kişi kaldığı yerden devam eder.
 *  - Her değişiklik [StaffAccessLog] tablosuna kim, kimin, neyini, ne zaman satırı olarak yazılır.
 *
 * Bu fonksiyonlar bir `dbQuery` içinden çağrılır.
 */
object StaffAccess {

    /** Kurum tarafında platform çalışanının adı yerine görünen etiket. */
    const val PLATFORM_ACTOR_LABEL = "Platform Yönetimi"

    /** Hesap açarken: istenen rol ve izinler verilebilir mi? Yazılacak izin kümesini döner. */
    fun permissionsForNewAccount(actor: AccessActor, role: Role, requested: Set<Permission>): Set<Permission> =
        resolvePermissions(actor, role, requested, current = emptySet())

    fun logCreated(s: Services, orgId: UUID, userId: UUID, actor: AccessActor, role: Role, permissions: Set<Permission>) {
        val now = s.clock.now()
        log(orgId, userId, StaffAccessAction.CREATED, role.title, actor, null, now)
        permissions.sorted().forEach { log(orgId, userId, StaffAccessAction.PERMISSION_GRANTED, it.title, actor, null, now) }
    }

    /** Bu kişi hedef hesaba dokunabilir mi? Hedefin satırını döner; değilse 403 / 404. */
    fun requireManageable(actor: AccessActor, orgId: UUID, userId: UUID): ResultRow {
        val member = Users.selectAll()
            .where { (Users.id eq userId) and (Users.orgId eq orgId) and (Users.role neq Role.GUARDIAN.name) }
            .singleOrNull() ?: notFound("Personel bulunamadı")
        if (actor is AccessActor.Institution && !AccessRules.canManageStaff(actor.role, Role.valueOf(member[Users.role]))) {
            forbidden("Yönetici hesaplarını yalnızca kurum yöneticisi yönetebilir")
        }
        return member
    }

    /**
     * Rolü ve izinleri değiştirir. Kurum içinden düzenleyenin veremediği izinler (ör. aidat izni olmayan
     * öğretmenin düzenlediği kişideki aidat izni) olduğu gibi kalır.
     */
    fun changeAccess(
        s: Services, orgId: UUID, userId: UUID, actor: AccessActor,
        role: Role, requested: Set<Permission>, reason: String?,
    ) {
        ensure(role != Role.GUARDIAN) { "Veli hesabı davet koduyla açılır" }
        ensure(role != Role.ADMIN || requested.isEmpty()) { "Yönetici için ayrıca izin seçilmez" }
        val member = requireManageable(actor, orgId, userId)
        val oldRole = Role.valueOf(member[Users.role])
        val current = permissionsOf(userId)
        val permissions = resolvePermissions(actor, role, requested, current)

        if (oldRole == Role.ADMIN && role != Role.ADMIN) {
            if (actor is AccessActor.Institution && actor.userId == userId) {
                conflict("Kendi yönetici yetkinizi kaldıramazsınız; başka bir yöneticiden isteyin", "self_demotion")
            }
            if (member[Users.active]) requireAnotherActiveAdmin(orgId, userId)
        }

        val now = s.clock.now()
        if (oldRole != role) {
            Users.update({ Users.id eq userId }) { it[Users.role] = role.name }
            // Sınıf ataması yalnızca sınıfa bağlı çalışan roller için anlamlıdır.
            if (role != Role.TEACHER) StaffGroups.deleteWhere { StaffGroups.userId eq userId }
            // Öğretmen ve müdür bütün modülleri görür: kişiye özel açılmış modüller anlamsızlaşır, kaldırılır.
            if (role == Role.TEACHER || role == Role.ADMIN) {
                Policy.grantedModulesOf(userId).sorted().forEach { log(orgId, userId, StaffAccessAction.MODULE_REVOKED, it.title, actor, reason, now) }
                UserModules.deleteWhere { UserModules.userId eq userId }
            }
            // Rol değişince açık oturumlar kapanır; izin değişikliği zaten her istekte okunur.
            Sessions.endMembership(userId, now)
            log(orgId, userId, StaffAccessAction.ROLE_CHANGED, "${oldRole.title} → ${role.title}", actor, reason, now)
        }
        if (permissions != current) {
            UserPermissions.deleteWhere { UserPermissions.userId eq userId }
            UserPermissions.batchInsert(permissions) { p ->
                this[UserPermissions.userId] = userId
                this[UserPermissions.permission] = p.name
            }
            (permissions - current).sorted().forEach { log(orgId, userId, StaffAccessAction.PERMISSION_GRANTED, it.title, actor, reason, now) }
            (current - permissions).sorted().forEach { log(orgId, userId, StaffAccessAction.PERMISSION_REVOKED, it.title, actor, reason, now) }
        }
    }

    /**
     * Kişiye özel modül izni: [requested] kişide açık olması istenen ek modüllerin tam kümesidir (rol ve paketten
     * gelenler ayrıca yazılmaz). Yalnızca öğretmen olmayan personelde anlamlıdır.
     */
    fun changeModules(s: Services, orgId: UUID, userId: UUID, actor: AccessActor, requested: Set<StaffModule>, reason: String?) {
        val member = requireManageable(actor, orgId, userId)
        val role = Role.valueOf(member[Users.role])
        if (role == Role.ADMIN || role == Role.TEACHER) {
            conflict("Müdür ve öğretmen bütün modülleri zaten görür; kişiye özel modül yalnızca muhasebe ve servis için açılır", "modules_not_applicable")
        }
        // Aidat tek başına açılmaz: ödeme ve kayıt bilgisiyle birlikte gelir, bunun için muhasebe paketi verilir.
        if (StaffModule.FEES in requested && Permission.FEES !in permissionsOf(userId)) {
            badRequest("Aidat modülü kişiye tek başına açılmaz; muhasebe paketini verin")
        }
        val permissions = permissionsOf(userId)
        // Paketten zaten gelenler yazılmaz: paket geri alınırsa kişiye özel açılan da kendiliğinden kapanmasın diye
        // yalnızca gerçekten ek olanlar tutulur.
        val fromPackages = staffModules(role, effectivePermissions(role, permissions), emptyList())
        val wanted = requested - fromPackages
        val current = Policy.grantedModulesOf(userId)
        if (wanted == current) return
        val now = s.clock.now()
        UserModules.deleteWhere { UserModules.userId eq userId }
        UserModules.batchInsert(wanted) { m ->
            this[UserModules.userId] = userId
            this[UserModules.module] = m.name
            this[UserModules.grantedBy] = (actor as? AccessActor.Institution)?.userId
            this[UserModules.grantedAt] = now
        }
        (wanted - current).sorted().forEach { log(orgId, userId, StaffAccessAction.MODULE_GRANTED, it.title, actor, reason, now) }
        (current - wanted).sorted().forEach { log(orgId, userId, StaffAccessAction.MODULE_REVOKED, it.title, actor, reason, now) }
    }

    /**
     * Müdürün personelin giriş e-postasını değiştirmesi ([newEmail] normalize edilmiş, biçimi denetlenmiş olarak gelir).
     * Kurallar:
     *  - Aynı adres (büyük/küçük harf farkı dahil) değişiklik sayılmaz.
     *  - Hesap başka kurumda da kullanılıyorsa değiştirilemez: giriş kimliği kişinindir, bir kurum öbür kurumdaki
     *    hesabın girişini değiştiremez (şifre linki kuralıyla aynı). Kişi kendi profilinden değiştirir.
     *  - Adres başka bir hesapta (herhangi bir kurumda) ya da Platform Yönetimi hesabında kullanılıyorsa 409.
     *  - Giriş hemen yeni adresle olur. Açık oturumlar kalır (şifre değişmedi); eski adrese gitmiş, kullanılmamış
     *    şifre linkleri iptal olur. Şifresini henüz belirlememiş kişiye yeni adrese yeni kurulum linki gider; şifresi
     *    olan kişiye iki adrese de bilgi e-postası gider.
     *  - Kayda eski → yeni adres maskeli yazılır.
     */
    fun changeEmail(s: Services, orgId: UUID, userId: UUID, actor: AccessActor, newEmail: String, createdByUser: UUID?) {
        val member = requireManageable(actor, orgId, userId)
        val accountId = member[Users.accountId]
        val account = Accounts.selectAll().where { Accounts.id eq accountId }.single()
        val oldEmail = account[Accounts.email]
        if (oldEmail?.trim()?.lowercase() == newEmail) return
        if (!AccountStore.orgMayManagePassword(userId)) {
            conflict("Bu kişi e-postasını kendi profilinden değiştirebilir", "email_profile_only")
        }
        val owner = AccountStore.byEmail(newEmail)
        val platformTaken = !PlatformUsers.select(PlatformUsers.id).where { PlatformUsers.email.lowerCase() eq newEmail }.empty()
        if ((owner != null && owner[Accounts.id] != accountId) || platformTaken) {
            conflict("Bu e-posta başka bir hesapta kullanılıyor", "email_taken")
        }
        val now = s.clock.now()
        Accounts.update({ Accounts.id eq accountId }) { it[email] = newEmail }
        // Üyeliklerdeki kopya (hepsi bu kurumda; yukarıdaki kural) da güncellenir.
        Users.update({ Users.accountId eq accountId }) { it[email] = newEmail }
        val memberships = Users.select(Users.id).where { Users.accountId eq accountId }.map { it[Users.id] }
        PasswordTokens.update({ (PasswordTokens.userId inList memberships) and PasswordTokens.usedAt.isNull() }) { it[usedAt] = now }
        log(orgId, userId, StaffAccessAction.EMAIL_CHANGED, "${AccountStore.maskEmail(oldEmail)} → ${AccountStore.maskEmail(newEmail)}", actor, null, now)

        val name = member[Users.displayName]
        if (account[Accounts.passwordHash] == null) {
            // Kurulum linki yeni adrese gider (PasswordLinks.create e-postayı hesaptaki adrese yollar).
            if (member[Users.active]) PasswordLinks.create(s, userId, PasswordTokenPurpose.SETUP, createdByUser = createdByUser)
        } else {
            val orgName = Organizations.select(Organizations.name).where { Organizations.id eq orgId }.single()[Organizations.name]
            s.mail.enqueue(Emails.loginEmailChanged(newEmail, name, orgName, AccountStore.maskEmail(newEmail), toNewAddress = true))
            oldEmail?.let { s.mail.enqueue(Emails.loginEmailChanged(it, name, orgName, AccountStore.maskEmail(newEmail), toNewAddress = false)) }
        }
    }

    fun deactivate(s: Services, orgId: UUID, userId: UUID, actor: AccessActor, reason: String?) {
        val member = requireManageable(actor, orgId, userId)
        if (!member[Users.active]) conflict("Bu kişi zaten sistemden çıkarılmış", "already_inactive")
        if (actor is AccessActor.Institution && actor.userId == userId) {
            conflict("Kendinizi sistemden çıkaramazsınız; başka bir yetkiliden isteyin", "self_deactivation")
        }
        if (member[Users.role] == Role.ADMIN.name) requireAnotherActiveAdmin(orgId, userId)
        val now = s.clock.now()
        Users.update({ Users.id eq userId }) { it[active] = false }
        Sessions.endMembership(userId, now)
        PasswordTokens.update({ (PasswordTokens.userId eq userId) and PasswordTokens.usedAt.isNull() }) { it[usedAt] = now }
        log(orgId, userId, StaffAccessAction.DEACTIVATED, null, actor, reason, now)
    }

    fun reactivate(s: Services, orgId: UUID, userId: UUID, actor: AccessActor, reason: String?) {
        val member = requireManageable(actor, orgId, userId)
        if (member[Users.active]) conflict("Bu kişinin hesabı zaten açık", "already_active")
        Users.update({ Users.id eq userId }) { it[active] = true }
        log(orgId, userId, StaffAccessAction.REACTIVATED, null, actor, reason, s.clock.now())
    }

    fun permissionsOf(userId: UUID): Set<Permission> =
        UserPermissions.selectAll().where { UserPermissions.userId eq userId }
            .mapNotNull { row -> Permission.entries.firstOrNull { it.name == row[UserPermissions.permission] } }
            .toSet()

    /** Kişilerin son çıkarma / geri açma işlemi. */
    fun lastStatusChanges(userIds: Collection<UUID>, viewer: AccessViewer): Map<UUID, StaffStatusChangeDto> {
        if (userIds.isEmpty()) return emptyMap()
        val statusActions = listOf(StaffAccessAction.DEACTIVATED.name, StaffAccessAction.REACTIVATED.name)
        return StaffAccessLog.selectAll()
            .where { (StaffAccessLog.userId inList userIds) and (StaffAccessLog.action inList statusActions) }
            .orderBy(StaffAccessLog.at, SortOrder.DESC)
            .toList()
            .distinctBy { it[StaffAccessLog.userId] }
            .associate {
                it[StaffAccessLog.userId] to StaffStatusChangeDto(
                    active = it[StaffAccessLog.action] == StaffAccessAction.REACTIVATED.name,
                    by = it.actorLabel(viewer),
                    at = it[StaffAccessLog.at],
                    reason = it[StaffAccessLog.reason],
                )
            }
    }

    /** Kurumun yetki değişiklik kaydı, yeniden eskiye. */
    fun history(orgId: UUID, viewer: AccessViewer, limit: Int = 300): List<StaffAccessEventDto> =
        StaffAccessLog.join(Users, JoinType.INNER, StaffAccessLog.userId, Users.id)
            .selectAll()
            .where { StaffAccessLog.orgId eq orgId }
            .orderBy(StaffAccessLog.at to SortOrder.DESC, StaffAccessLog.action to SortOrder.ASC)
            .limit(limit)
            .map {
                StaffAccessEventDto(
                    id = it[StaffAccessLog.id].toString(),
                    userId = it[StaffAccessLog.userId].toString(),
                    userName = it[Users.displayName],
                    action = StaffAccessAction.valueOf(it[StaffAccessLog.action]),
                    detail = it[StaffAccessLog.detail],
                    by = it.actorLabel(viewer),
                    at = it[StaffAccessLog.at],
                    reason = it[StaffAccessLog.reason],
                )
            }

    fun validReason(reason: String?): String? {
        val trimmed = reason?.trim()?.ifBlank { null } ?: return null
        ensure(trimmed.length <= StaffStatusRequest.MAX_REASON_LENGTH) { "Gerekçe en fazla ${StaffStatusRequest.MAX_REASON_LENGTH} karakter olabilir" }
        return trimmed
    }

    private fun resolvePermissions(actor: AccessActor, role: Role, requested: Set<Permission>, current: Set<Permission>): Set<Permission> {
        val notPackages = requested.filterNot { it.grantable }
        if (notPackages.isNotEmpty()) badRequest("Yalnızca paket verilebilir (${Permission.packages.joinToString { it.title }}); ${notPackages.joinToString { it.title }} rolden gelir")
        if (actor is AccessActor.Institution) {
            if (role !in AccessRules.assignableRoles(actor.role)) forbidden("Yönetici hesabını yalnızca kurum yöneticisi açabilir ya da atayabilir")
            val grantable = AccessRules.grantablePermissions(actor.role, actor.context.permissions)
            val keep = current - grantable
            val notAllowed = requested - grantable - keep
            if (notAllowed.isNotEmpty()) forbidden("Sahip olmadığınız izni veremezsiniz: ${notAllowed.joinToString { it.title }}")
            return if (role == Role.ADMIN) emptySet() else (requested intersect grantable) + keep
        }
        return if (role == Role.ADMIN) emptySet() else requested
    }

    private fun requireAnotherActiveAdmin(orgId: UUID, exceptUserId: UUID) {
        val others = Users.selectAll()
            .where { (Users.orgId eq orgId) and (Users.role eq Role.ADMIN.name) and (Users.active eq true) and (Users.id neq exceptUserId) }
            .count()
        if (others == 0L) conflict("Kurumda en az bir yönetici kalmalı; önce başka birini yönetici yapın", "last_admin")
    }

    private fun log(orgId: UUID, userId: UUID, action: StaffAccessAction, detail: String?, actor: AccessActor, reason: String?, now: Instant) {
        StaffAccessLog.insert {
            it[id] = UUID.randomUUID()
            it[StaffAccessLog.orgId] = orgId
            it[StaffAccessLog.userId] = userId
            it[StaffAccessLog.action] = action.name
            it[StaffAccessLog.detail] = detail
            it[actorUserId] = (actor as? AccessActor.Institution)?.userId
            it[actorPlatformId] = (actor as? AccessActor.Platform)?.platformUserId
            it[actorName] = actor.name
            it[StaffAccessLog.reason] = validReason(reason)
            it[at] = now
        }
    }

    private fun ResultRow.actorLabel(viewer: AccessViewer): String =
        if (viewer == AccessViewer.INSTITUTION && this[StaffAccessLog.actorPlatformId] != null) PLATFORM_ACTOR_LABEL
        else this[StaffAccessLog.actorName]
}
