package app.kres.server.core

import app.kres.server.notify.Emails
import app.kres.server.auth.AuthPrincipal
import app.kres.server.auth.Codes
import app.kres.server.auth.PlatformPrincipal
import app.kres.server.auth.UserPrincipal
import app.kres.server.db.*
import app.kres.shared.model.PasswordLinkDto
import app.kres.shared.model.PasswordTokenPurpose
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inSubQuery
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

/**
 * Oturumlar. Girişte bir satır açılır, token yalnızca satırın kimliğini taşır. Her istekte satırın
 * iptal edilmemiş ve süresi dolmamış olduğu denetlenir (bkz. [Policy.load]).
 *
 * Bu fonksiyonlar bir `dbQuery` içinden çağrılır.
 */
object Sessions {

    data class Issued(val token: String, val expiresAt: Instant)

    fun open(s: Services, principalFor: (sessionId: UUID) -> AuthPrincipal, userAgent: String?): Issued {
        val now = s.clock.now()
        val expiresAt = now + s.jwt.ttlDays.days
        val sessionId = UUID.randomUUID()
        val principal = principalFor(sessionId)
        AuthSessions.insert {
            it[id] = sessionId
            when (principal) {
                is UserPrincipal -> it[userId] = principal.userId
                is PlatformPrincipal -> it[platformUserId] = principal.userId
            }
            it[createdAt] = now
            it[AuthSessions.expiresAt] = expiresAt
            it[AuthSessions.userAgent] = userAgent?.take(300)
        }
        return Issued(s.jwt.issue(principal, now, expiresAt), expiresAt)
    }

    fun isActive(sessionId: UUID, now: Instant): Boolean =
        AuthSessions.select(AuthSessions.id)
            .where { (AuthSessions.id eq sessionId) and AuthSessions.revokedAt.isNull() and (AuthSessions.expiresAt greater now) }
            .any()

    fun revoke(sessionId: UUID, now: Instant) {
        AuthSessions.update({ (AuthSessions.id eq sessionId) and AuthSessions.revokedAt.isNull() }) { it[revokedAt] = now }
        // Çıkış yapan cihaz bir daha bildirim almaz.
        DeviceTokens.deleteWhere { DeviceTokens.sessionId eq sessionId }
    }

    /** Şifre değişince, hesap kapatılınca: kullanıcının bütün cihazlarındaki oturumlar düşer. */
    fun revokeAllForUser(userId: UUID, now: Instant) {
        AuthSessions.update({ (AuthSessions.userId eq userId) and AuthSessions.revokedAt.isNull() }) { it[revokedAt] = now }
        DeviceTokens.deleteWhere { DeviceTokens.userId eq userId }
    }

    /** Kurum askıya alınınca ya da iptal edilince bütün kullanıcılarının oturumları düşer. */
    fun revokeAllForOrganization(orgId: UUID, now: Instant) {
        val users = Users.select(Users.id).where { Users.orgId eq orgId }
        AuthSessions.update({ (AuthSessions.userId inSubQuery users) and AuthSessions.revokedAt.isNull() }) { it[revokedAt] = now }
        DeviceTokens.deleteWhere { DeviceTokens.userId inSubQuery users }
    }
}

/**
 * Tek kullanımlık şifre belirleme / sıfırlama linkleri. Link onu üreten kişiye (kurum yöneticisi ya da platform
 * destek ekibi) döner; kullanıcının e-postası varsa ayrıca e-postayla da gönderilir.
 */
object PasswordLinks {
    private val SETUP_TTL = 7.days
    private val RESET_TTL = 24.hours

    fun create(
        s: Services,
        userId: UUID,
        purpose: PasswordTokenPurpose,
        createdByUser: UUID? = null,
        createdByPlatform: UUID? = null,
    ): PasswordLinkDto {
        val now = s.clock.now()
        val token = Codes.secretToken()
        val expiresAt = now + if (purpose == PasswordTokenPurpose.SETUP) SETUP_TTL else RESET_TTL
        // Kullanıcının önceki, kullanılmamış linkleri geçersiz olur: aynı anda tek geçerli link.
        PasswordTokens.update({ (PasswordTokens.userId eq userId) and PasswordTokens.usedAt.isNull() }) { it[usedAt] = now }
        PasswordTokens.insert {
            it[tokenHash] = Codes.sha256(token)
            it[PasswordTokens.userId] = userId
            it[PasswordTokens.purpose] = purpose.name
            it[createdAt] = now
            it[PasswordTokens.expiresAt] = expiresAt
            it[PasswordTokens.createdByUser] = createdByUser
            it[PasswordTokens.createdByPlatform] = createdByPlatform
        }
        val link = PasswordLinkDto("${s.config.webBaseUrl}/sifre/$token", expiresAt)
        // E-posta adresi varsa link ayrıca e-postayla gider (MAIL_DRIVER=log iken yalnızca günlüğe yazılır).
        Users.select(Users.email, Users.displayName).where { Users.id eq userId }.singleOrNull()?.let { user ->
            user[Users.email]?.let { email ->
                s.mail.enqueue(Emails.passwordLink(email, user[Users.displayName], link.link, setup = purpose == PasswordTokenPurpose.SETUP))
            }
        }
        return link
    }

    /** Geçerli (kullanılmamış, süresi dolmamış) token satırı; yoksa 404/409. */
    fun requireValid(token: String, now: Instant): ResultRow {
        val row = PasswordTokens.selectAll().where { PasswordTokens.tokenHash eq Codes.sha256(token) }.forUpdate().singleOrNull()
            ?: notFound("Link geçersiz")
        if (row[PasswordTokens.usedAt] != null) conflict("Bu link kullanılmış ya da yerine yenisi üretilmiş", "token_used")
        if (row[PasswordTokens.expiresAt] < now) conflict("Linkin süresi dolmuş; yeni link isteyin", "token_expired")
        return row
    }
}
