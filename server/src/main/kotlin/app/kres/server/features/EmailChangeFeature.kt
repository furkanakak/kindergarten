package app.kres.server.features

import app.kres.server.auth.LoginThrottle
import app.kres.server.auth.Passwords
import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.server.notify.Emails
import app.kres.shared.api.Api
import app.kres.shared.model.*
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNull
import java.util.UUID

/**
 * Kişinin kendi giriş e-postasını Profil'den değiştirmesi (veli, öğretmen, müdür; giriş kimliği hesaptadır).
 *
 *  1. Mevcut şifre ve yeni adres: şifre yanlışsa reddedilir ve girişteki hatalı deneme sayacına yazılır (aynı sınır,
 *     aynı kilit). Adres girişteki gibi normalize edilir; başka hesapta ya da Platform Yönetimi hesabında kullanılıyorsa
 *     409. Yeni adrese 6 haneli kod gider (30 dakika, en çok 5 deneme, tek kullanım, yalnız özeti saklanır; bkz.
 *     [PhoneCodes]). Yeniden istemek bekleyen değişikliğin yerine geçer. Giriş adresi henüz değişmez.
 *  2. Kod uygulamada yazılır: doğruysa giriş adresi değişir, eski adrese "E-postanız değişti" bilgisi gider, hesabın
 *     kullanılmamış şifre kurulum / sıfırlama linkleri (eski adrese gönderilmişlerdi) iptal olur. Oturumlar kalır
 *     (kişi zaten şifresini ve yeni adresin sahipliğini kanıtladı).
 * Her iki adım da hesap kaydına ([AccountAuditLog]) maskeli adresle yazılır.
 */
fun ApiRegistry.emailChangeFeature(s: Services) {

    handle(Api.emailChangeCode) {
        val accountId = account.accountId
        val actor = account.principal.userId
        val newEmail = body.newEmail.trim().lowercase()
        val password = body.currentPassword
        ensure(EMAIL.matches(newEmail)) { "Geçerli bir e-posta adresi yazın" }
        val current = dbQuery { Accounts.selectAll().where { Accounts.id eq accountId }.single() }
        val currentEmail = current[Accounts.email]
        val throttleKey = currentEmail?.let { LoginThrottle.organizationKey(it.lowercase()) }
        throttleKey?.let(s.loginThrottle::ensureAllowed)
        if (!Passwords.verifyOrBurn(password, current[Accounts.passwordHash])) {
            throttleKey?.let(s.loginThrottle::failed)
            badRequest("Mevcut şifreniz hatalı", "wrong_password")
        }
        throttleKey?.let(s.loginThrottle::succeeded)
        if (currentEmail?.lowercase() == newEmail) badRequest("Bu zaten giriş adresiniz", "email_unchanged")
        val now = s.clock.now()
        val (code, expiresAt) = dbQuery {
            // Aynı hesabın eşzamanlı iki isteği iki kod göndermesin: hesap satırı kilitlenir.
            Accounts.selectAll().where { Accounts.id eq accountId }.forUpdate().single()
            requireEmailFree(newEmail, accountId)
            val issued = PhoneCodes.issue(PhoneCodes.Purpose.EMAIL_CHANGE, accountId.toString(), newEmail, now)
            audit(accountId, "EMAIL_CHANGE_REQUESTED", "${AccountStore.maskEmail(currentEmail)} → ${AccountStore.maskEmail(newEmail)}", actor, now)
            issued
        }
        s.mail.enqueue(Emails.emailChangeCode(newEmail, current[Accounts.displayName], code))
        EmailCodeSentResponse(AccountStore.maskEmail(newEmail), expiresAt)
    }

    handle(Api.changeEmail) {
        val accountId = account.accountId
        val actor = account.principal.userId
        val now = s.clock.now()
        val verified = PhoneCodes.verify(PhoneCodes.Purpose.EMAIL_CHANGE, accountId.toString(), body.code, now)
        val newEmail = verified.phone
        val (oldEmail, name) = dbQuery {
            PhoneCodes.consume(verified, now)
            val account = Accounts.selectAll().where { Accounts.id eq accountId }.forUpdate().single()
            // Kod gönderildikten sonra adres başka bir hesaba geçmiş olabilir.
            requireEmailFree(newEmail, accountId)
            val old = account[Accounts.email]
            Accounts.update({ Accounts.id eq accountId }) { it[email] = newEmail }
            Users.update({ Users.accountId eq accountId }) { it[email] = newEmail }
            // Eski adrese gitmiş, kullanılmamış şifre linkleri artık geçersiz.
            val memberships = Users.select(Users.id).where { Users.accountId eq accountId }.map { it[Users.id] }
            if (memberships.isNotEmpty()) {
                PasswordTokens.update({ (PasswordTokens.userId inList memberships) and PasswordTokens.usedAt.isNull() }) { it[usedAt] = now }
            }
            audit(accountId, "EMAIL_CHANGED", "${AccountStore.maskEmail(old)} → ${AccountStore.maskEmail(newEmail)}", actor, now)
            old to account[Accounts.displayName]
        }
        oldEmail?.let { s.mail.enqueue(Emails.emailChangedNotice(it, name, AccountStore.maskEmail(newEmail))) }
        OkResponse()
    }
}

/** Adres başka bir hesapta ya da Platform Yönetimi hesabında kullanılıyorsa 409. */
private fun requireEmailFree(email: String, accountId: UUID) {
    val owner = AccountStore.byEmail(email)
    val platformTaken = !PlatformUsers.select(PlatformUsers.id).where { PlatformUsers.email.lowerCase() eq email }.empty()
    if ((owner != null && owner[Accounts.id] != accountId) || platformTaken) {
        conflict("Bu e-posta başka bir hesapta kullanılıyor", "email_taken")
    }
}

private fun audit(accountId: UUID, action: String, detail: String?, actor: UUID?, now: Instant) {
    AccountAuditLog.insert {
        it[id] = UUID.randomUUID()
        it[AccountAuditLog.accountId] = accountId
        it[AccountAuditLog.action] = action
        it[AccountAuditLog.detail] = detail
        it[actorUserId] = actor
        it[at] = now
    }
}
