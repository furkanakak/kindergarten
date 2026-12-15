package app.kres.server.core

import app.kres.server.db.*
import app.kres.shared.model.Role
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNull
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNotNull
import java.util.UUID

/**
 * Hesap (kişi) ve üyelik (kişinin bir kurumdaki bağlamı) kayıtları. Kurallar:
 *  - Giriş kimliği (e-posta, şifre) hesaptadır; kurum içi yetkiler üyeliktedir.
 *  - Bir hesabın bir kurumda en fazla bir veli ve bir personel üyeliği olur.
 *  - Kurum, bir e-postanın başka kurumda hesabı olup olmadığını öğrenemez; kurumun ürettiği şifre linki
 *    başka kurumlarda üyeliği olan bir hesabın şifresini değiştiremez (bkz. [orgMayManagePassword]).
 * Bu fonksiyonlar bir `dbQuery` içinden çağrılır.
 */
object AccountStore {

    fun byEmail(email: String): ResultRow? =
        Accounts.selectAll().where { Accounts.email.lowerCase() eq email.trim().lowercase() }.singleOrNull()

    fun emailTaken(email: String): Boolean = byEmail(email) != null

    /** Kayıtlarda ve günlükte e-postanın maskeli hâli: "ayse@ornek.com" → "a***@ornek.com". */
    fun maskEmail(email: String?): String {
        if (email.isNullOrBlank()) return "—"
        val local = email.substringBefore('@')
        val domain = email.substringAfter('@', "")
        return "${local.take(1)}***@$domain"
    }

    fun accountIdOf(userId: UUID): UUID =
        Users.select(Users.accountId).where { Users.id eq userId }.singleOrNull()?.get(Users.accountId) ?: notFound("Kullanıcı bulunamadı")

    fun createAccount(displayName: String, email: String?, phone: String?, passwordHash: String?, now: Instant): UUID {
        if (email != null && emailTaken(email)) conflict("Bu e-posta başka bir hesapta kullanılıyor", "email_taken")
        val id = UUID.randomUUID()
        Accounts.insert {
            it[Accounts.id] = id
            it[Accounts.displayName] = displayName
            it[Accounts.email] = email
            it[Accounts.phone] = phone
            it[Accounts.passwordHash] = passwordHash
            it[createdAt] = now
        }
        return id
    }

    /** Hesaba bir kurumda üyelik açar. Ad ve iletişim bilgisi kurumun göreceği kopyadır. */
    fun addMembership(accountId: UUID, orgId: UUID, role: Role, displayName: String, email: String?, phone: String?, now: Instant): UUID {
        // Hesap artık birden çok kurumda: kurumların ya da platformun daha önce ürettiği, kullanılmamış şifre linkleri geçersiz olur.
        val memberships = Users.select(Users.id).where { (Users.accountId eq accountId) and (Users.orgId neq orgId) }.map { it[Users.id] }
        if (memberships.isNotEmpty()) {
            PasswordTokens.update({
                (PasswordTokens.userId inList memberships) and PasswordTokens.usedAt.isNull() and (PasswordTokens.createdByUser.isNotNull() or PasswordTokens.createdByPlatform.isNotNull())
            }) { it[usedAt] = now }
        }
        val id = UUID.randomUUID()
        Users.insert {
            it[Users.id] = id
            it[Users.accountId] = accountId
            it[Users.orgId] = orgId
            it[Users.role] = role.name
            it[Users.displayName] = displayName
            it[Users.email] = email
            it[Users.phone] = phone
            it[active] = true
            it[createdAt] = now
        }
        return id
    }

    /** Yeni kişi: hesap ve kurumdaki ilk üyeliği birlikte (e-posta hesapta benzersizdir). */
    fun createWithMembership(orgId: UUID, role: Role, displayName: String, email: String?, phone: String?, passwordHash: String?, now: Instant): UUID {
        val accountId = createAccount(displayName, email, phone, passwordHash, now)
        return addMembership(accountId, orgId, role, displayName, email, phone, now)
    }

    /** Hesabın veli üyeliği (bu kurumda); yoksa null. */
    fun guardianMembership(accountId: UUID, orgId: UUID): ResultRow? =
        Users.selectAll().where { (Users.accountId eq accountId) and (Users.orgId eq orgId) and (Users.role eq Role.GUARDIAN.name) }.singleOrNull()

    /** Hesabın girişte açılabilecek üyelikleri: açık üyelik, kişiye kapalı olmayan kurum. Son kullanılan önce. */
    fun openMemberships(accountId: UUID): List<ResultRow> =
        Users.join(Organizations, JoinType.INNER, Users.orgId, Organizations.id)
            .selectAll()
            .where { (Users.accountId eq accountId) and (Users.active eq true) }
            .orderBy(Users.lastLoginAt to SortOrder.DESC_NULLS_LAST, Users.createdAt to SortOrder.ASC)
            .toList()
            .filter { Policy.isOrganizationOpen(it[Organizations.status], Role.valueOf(it[Users.role])) }

    /**
     * Kurum (müdür) bu üyeliğin hesabına şifre linki üretebilir mi? Hesabın başka kurumda da üyeliği varsa hayır:
     * aksi hâlde bir kurumun yöneticisi kişinin şifresini belirleyip öbür kurumdaki çocuklarının verisine girebilirdi.
     */
    fun orgMayManagePassword(userId: UUID): Boolean {
        val row = Users.select(Users.accountId, Users.orgId).where { Users.id eq userId }.singleOrNull() ?: return false
        return Users.select(Users.id).where { (Users.accountId eq row[Users.accountId]) and (Users.orgId neq row[Users.orgId]) }.empty()
    }

    fun passwordHashOf(accountId: UUID): String? =
        Accounts.select(Accounts.passwordHash).where { Accounts.id eq accountId }.singleOrNull()?.get(Accounts.passwordHash)

    fun setPassword(accountId: UUID, hash: String) {
        Accounts.update({ Accounts.id eq accountId }) { it[passwordHash] = hash }
    }

    /** Üyeliklerin "şifresi belirlenmiş mi" bilgisi (personel listeleri için). */
    fun passwordSet(userIds: Collection<UUID>): Set<UUID> =
        if (userIds.isEmpty()) emptySet()
        else Users.join(Accounts, JoinType.INNER, Users.accountId, Accounts.id)
            .select(Users.id).where { (Users.id inList userIds) and Accounts.passwordHash.isNotNull() }
            .map { it[Users.id] }.toSet()
}
