package app.kres.server.core

import app.kres.server.notify.Emails
import app.kres.server.auth.AuthPrincipal
import app.kres.server.auth.Codes
import app.kres.server.auth.PlatformPrincipal
import app.kres.server.auth.UserPrincipal
import app.kres.server.db.*
import app.kres.shared.model.PasswordLinkDto
import app.kres.shared.model.PasswordMailDto
import app.kres.shared.model.PasswordTokenPurpose
import kotlinx.datetime.Instant
import kotlin.time.Duration
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inSubQuery
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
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
                is UserPrincipal -> {
                    it[userId] = principal.userId
                    it[accountId] = AccountStore.accountIdOf(principal.userId)
                }
                is PlatformPrincipal -> it[platformUserId] = principal.userId
            }
            it[createdAt] = now
            it[AuthSessions.expiresAt] = expiresAt
            it[AuthSessions.userAgent] = userAgent?.take(300)
        }
        return Issued(s.jwt.issue(principal, now, expiresAt), expiresAt)
    }

    /**
     * Aynı cihaz oturumunda başka bir üyeliğe (bağlama) geçiş: yeni token aynı oturum kimliğini taşır, süresi
     * oturumun kalan süresidir. Üyeliğin oturumun hesabına ait olduğunu çağıran denetler.
     */
    fun switchContext(s: Services, principal: UserPrincipal): Issued {
        val expiresAt = AuthSessions.select(AuthSessions.expiresAt).where { AuthSessions.id eq principal.sessionId }.single()[AuthSessions.expiresAt]
        AuthSessions.update({ AuthSessions.id eq principal.sessionId }) { it[userId] = principal.userId }
        return Issued(s.jwt.issue(principal, s.clock.now(), expiresAt), expiresAt)
    }

    /** Oturum açık ve süresi dolmamışsa sahibi olan hesap. */
    fun activeAccount(sessionId: UUID, now: Instant): UUID? =
        AuthSessions.select(AuthSessions.accountId)
            .where { (AuthSessions.id eq sessionId) and AuthSessions.revokedAt.isNull() and (AuthSessions.expiresAt greater now) }
            .singleOrNull()?.get(AuthSessions.accountId)

    fun isActive(sessionId: UUID, now: Instant): Boolean =
        AuthSessions.select(AuthSessions.id)
            .where { (AuthSessions.id eq sessionId) and AuthSessions.revokedAt.isNull() and (AuthSessions.expiresAt greater now) }
            .any()

    fun revoke(sessionId: UUID, now: Instant) {
        AuthSessions.update({ (AuthSessions.id eq sessionId) and AuthSessions.revokedAt.isNull() }) { it[revokedAt] = now }
        // Çıkış yapan cihaz bir daha bildirim almaz.
        DeviceTokens.deleteWhere { DeviceTokens.sessionId eq sessionId }
    }

    /** Şifre değişince: hesabın bütün cihazlarındaki oturumlar düşer ([except] hariç). */
    fun revokeAllForAccount(accountId: UUID, now: Instant, except: UUID? = null) {
        AuthSessions.update({
            (AuthSessions.accountId eq accountId) and AuthSessions.revokedAt.isNull() and
                (if (except == null) Op.TRUE else AuthSessions.id neq except)
        }) { it[revokedAt] = now }
        DeviceTokens.deleteWhere { (DeviceTokens.accountId eq accountId) and (if (except == null) Op.TRUE else (DeviceTokens.sessionId neq except)) }
    }

    /**
     * Bir üyelik kapanınca (kişi kurumdan çıkarıldı, rolü değişti) ya da kurum kapanınca oturum düşürülmez: oturum
     * hesabındır ve kişinin başka kurumlardaki bağlamlarını da taşır. O üyelikle gelen ilk istek reddedilir
     * (bkz. [Policy.load]); bildirimler üyelik kapalıyken zaten gönderilmez. Yalnızca üyeliğin tek bağlam olduğu
     * hesaplarda oturumlar da kapatılır (cihaz bir daha bildirim almasın).
     */
    fun endMembership(userId: UUID, now: Instant) {
        val accountId = AccountStore.accountIdOf(userId)
        if (AccountStore.openMemberships(accountId).none { it[Users.id] != userId }) revokeAllForAccount(accountId, now)
    }

    /** Kurum askıya alınınca ya da iptal edilince yalnızca o kurumdan başka bağlamı olmayan hesapların oturumları düşer. */
    fun revokeAllForOrganization(orgId: UUID, now: Instant) {
        Users.select(Users.id).where { Users.orgId eq orgId }.map { it[Users.id] }.forEach { endMembership(it, now) }
    }
}

/**
 * Tek kullanımlık şifre belirleme / sıfırlama linkleri.
 *
 * - Kurum yöneticisinin ürettiği link ([create], `createdByUser`) ona döner; kullanıcının e-postası varsa ayrıca
 *   e-postayla da gönderilir.
 * - Platform ekibinin başlattığı link ([mailToOwner], `createdByPlatform`) YALNIZCA hesap sahibinin e-postasına
 *   gider; platform kullanıcısına link ya da token dönmez. Aksi hâlde platform ekibi kurum yöneticisinin hesabını
 *   devralıp çocuk verisini görebilirdi (KVKK).
 *
 * Her iki yolda da başka kurumlarda üyeliği olan hesabın şifresine dokunulmaz (bkz. [AccountStore.orgMayManagePassword]).
 */
object PasswordLinks {
    private val SETUP_TTL = 7.days
    private val RESET_TTL = 24.hours

    /** Kurum yöneticisinin ürettiği link: link yanıtta ona döner, e-posta varsa ayrıca gönderilir. */
    fun create(
        s: Services,
        userId: UUID,
        purpose: PasswordTokenPurpose,
        createdByUser: UUID,
    ): PasswordLinkDto {
        ensureMayManage(userId)
        val issued = issue(s, userId, purpose, createdByUser = createdByUser, createdByPlatform = null)
        ownerOf(userId)?.let { (email, name) -> s.mail.enqueue(Emails.passwordLink(email, name, issued.link, purpose == PasswordTokenPurpose.SETUP)) }
        return issued
    }

    /**
     * Platform ekibinin başlattığı şifre belirleme / sıfırlama: link yalnızca hesap sahibinin e-postasına gider.
     * Yanıtta link yoktur; yalnızca maskeli adres ve son geçerlilik anı döner.
     */
    fun mailToOwner(s: Services, userId: UUID, purpose: PasswordTokenPurpose, createdByPlatform: UUID): PasswordMailDto {
        ensureMayManage(userId)
        val (email, name) = ownerOf(userId)
            ?: conflict("Bu hesabın e-posta adresi yok; şifre linki gönderilemez", "no_email")
        val issued = issue(s, userId, purpose, createdByUser = null, createdByPlatform = createdByPlatform)
        s.mail.enqueue(Emails.passwordLink(email, name, issued.link, purpose == PasswordTokenPurpose.SETUP))
        return PasswordMailDto(AccountStore.maskEmail(email), issued.expiresAt)
    }

    /**
     * "Şifremi unuttum" ve personelin veli için başlattığı sıfırlama: link yalnızca hesap sahibinin e-postasına gider,
     * kimseye dönmez. Hesap sahibi kendi şifresini yenilediği için paylaşılan hesap denetimi ([ensureMayManage]) yoktur.
     * E-postası olmayan hesapta hiçbir şey yapılmaz.
     */
    fun mailReset(s: Services, userId: UUID, ttl: Duration) {
        val (email, name) = ownerOf(userId) ?: return
        val issued = issue(s, userId, PasswordTokenPurpose.RESET, createdByUser = null, createdByPlatform = null, ttl = ttl)
        s.mail.enqueue(Emails.passwordLink(email, name, issued.link, false))
    }

    // Kurumun ya da platformun ürettiği link, başka kurumlarda da üyeliği olan bir hesabın şifresini değiştiremez.
    private fun ensureMayManage(userId: UUID) {
        if (!AccountStore.orgMayManagePassword(userId))
            conflict("Bu kişinin hesabı başka kurumlarda da kullanılıyor; şifresini kendisi değiştirmeli", "account_shared")
    }

    private fun ownerOf(userId: UUID): Pair<String, String>? =
        Users.join(Accounts, JoinType.INNER, Users.accountId, Accounts.id).select(Accounts.email, Users.displayName)
            .where { Users.id eq userId }.singleOrNull()
            ?.let { row -> row[Accounts.email]?.let { it to row[Users.displayName] } }

    private fun issue(s: Services, userId: UUID, purpose: PasswordTokenPurpose, createdByUser: UUID?, createdByPlatform: UUID?, ttl: Duration? = null): PasswordLinkDto {
        val now = s.clock.now()
        val token = Codes.secretToken()
        val expiresAt = now + (ttl ?: if (purpose == PasswordTokenPurpose.SETUP) SETUP_TTL else RESET_TTL)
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
        // MAIL_DRIVER=log iken e-posta yalnızca günlüğe yazılır.
        return PasswordLinkDto("${s.config.webBaseUrl}/sifre/$token", expiresAt)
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
