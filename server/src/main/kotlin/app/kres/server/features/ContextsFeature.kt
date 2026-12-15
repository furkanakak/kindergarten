package app.kres.server.features

import app.kres.server.auth.LoginThrottle
import app.kres.server.auth.Passwords
import app.kres.server.auth.UserPrincipal
import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import java.util.UUID

/*
 * Bağlamlar: hesabın kurum üyelikleri. Kişi bir kez giriş yapar, kurum sorulmaz; uygulama bağlamlar arasında
 * çıkış yapmadan geçer. Kurum her zaman sunucunun imzaladığı token'daki üyelikten gelir, istemci kurum kimliği
 * göndermez. Aynı kurumdaki kardeşler aynı bağlamdadır (geçişte token değişmez); başka kurumdaki çocuğa geçmek
 * yeni bir token alır ve uygulamanın teması o kurumunkine döner.
 */
fun ApiRegistry.contextsFeature(s: Services) {

    handle(Api.contexts) {
        val scope = account
        dbQuery { Contexts.list(s, scope.accountId, scope.principal.userId) }
    }

    handle(Api.switchContext) {
        val scope = account
        val membershipId = parseUuid(body.membershipId, "membershipId")
        dbQuery { Contexts.switchTo(s, scope, membershipId) }
    }

    handle(Api.acceptInvite) {
        val scope = account
        val code = body.code
        // Kurumda bağlı velinin kardeş onayı uygulama içindedir: hesabın kendisi o veli, kod gerekmez.
        val inApp = dbQuery { Invitations.isInAppFor(Invitations.requireUsable(code, s.clock.now()), scope.accountId) }
        val verified = if (inApp) null else Invitations.verifyPhone(s, code, body.phoneCode)
        dbQuery {
            val membershipId = Invitations.redeem(s, code, scope.accountId, verified, allowInApp = true)
            Contexts.switchTo(s, scope, membershipId)
        }
    }
}

object Contexts {

    /** Hesabın açık bağlamları; [current] bu isteği yapan token'ın üyeliği. Bir `dbQuery` içinden çağrılır. */
    fun list(s: Services, accountId: UUID, current: UUID?): List<ContextDto> {
        val memberships = AccountStore.openMemberships(accountId)
        if (memberships.isEmpty()) return emptyList()
        val ids = memberships.map { it[Users.id] }
        val guardianIds = memberships.filter { it[Users.role] == Role.GUARDIAN.name }.map { it[Users.id] }
        val children = if (guardianIds.isEmpty()) emptyMap() else
            Guardianships.join(Participants, JoinType.INNER, Guardianships.participantId, Participants.id)
                .selectAll()
                .where { (Guardianships.userId inList guardianIds) and Participants.deletedAt.isNull() }
                .orderBy(Participants.firstName)
                .groupBy({ it[Guardianships.userId] }) {
                    ContextChildDto(
                        id = it[Participants.id].toString(),
                        firstName = it[Participants.firstName],
                        lastName = it[Participants.lastName],
                        photoUrl = it[Participants.photoKey]?.let { key -> s.storage.presignDownload(key) },
                    )
                }
        val unread = Notifications.select(Notifications.userId, Notifications.id.count())
            .where { (Notifications.userId inList ids) and Notifications.readAt.isNull() }
            .groupBy(Notifications.userId)
            .associate { it[Notifications.userId] to it[Notifications.id.count()].toInt() }
        return memberships
            // Çocuğu kalmamış veli bağlamı seçicide görünmez (müdür bütün çocuklarından ayırdı).
            .filter { it[Users.role] != Role.GUARDIAN.name || children[it[Users.id]].orEmpty().isNotEmpty() || it[Users.id] == current }
            .map { row ->
                ContextDto(
                    membershipId = row[Users.id].toString(),
                    role = Role.valueOf(row[Users.role]),
                    organization = ContextOrganizationDto(
                        id = row[Organizations.id].toString(),
                        name = row[Organizations.name],
                        logoUrl = row[Organizations.logoKey]?.let { s.storage.presignDownload(it) },
                        brandVersion = row[Organizations.brandVersion],
                    ),
                    children = children[row[Users.id]].orEmpty(),
                    // Personel bağlamının bildirim alanı yok; okunmamış sayısı yalnızca veli bağlamında.
                    unreadNotifications = if (row[Users.role] == Role.GUARDIAN.name) unread[row[Users.id]] ?: 0 else 0,
                    current = row[Users.id] == current,
                )
            }
    }

    /** Aynı cihaz oturumunda [membershipId] bağlamına geçer. Üyelik bu hesabın açık üyeliklerinden biri olmalı. */
    fun switchTo(s: Services, scope: AccountScope, membershipId: UUID): AuthResponse {
        val row = AccountStore.openMemberships(scope.accountId).firstOrNull { it[Users.id] == membershipId }
            // Başka hesabın ya da kapanmış üyelik: varlığı belli edilmez.
            ?: notFound("Bağlam bulunamadı")
        val principal = UserPrincipal(row[Users.id], row[Users.orgId], Role.valueOf(row[Users.role]), scope.principal.sessionId)
        val issued = Sessions.switchContext(s, principal)
        Users.update({ Users.id eq membershipId }) { it[lastLoginAt] = s.clock.now() }
        return AuthResponse(issued.token, issued.expiresAt, Users.selectAll().where { Users.id eq membershipId }.single().toUserDto(s.storage))
    }

    /**
     * Girişte açılacak üyelik: istenen (bu hesabın açık üyeliği olmalı) ya da en son kullanılan. Hiç açık üyelik
     * yoksa kurum kapalıysa 403, değilse giriş bilgisi hatalıymış gibi 401.
     */
    fun forLogin(accountId: UUID, requested: String?, audience: LoginAudience? = null): ResultRow {
        val all = AccountStore.openMemberships(accountId)
        // Sekme verildiyse yalnız ona uyan üyelikler (en son kullanılan önce). Hesapta açık üyelik olup hiçbiri uymuyorsa
        // kişi yanlış sekmededir; bu, şifre doğrulandıktan sonra çağrıldığı için hesabın varlığını ayrıca ele vermez.
        val open = if (audience == null) all else all.filter { audience.matches(Role.valueOf(it[Users.role])) }
        if (open.isEmpty() && all.isNotEmpty()) wrongLoginTab(audience!!)
        if (open.isEmpty()) {
            val closedOrg = Users.join(Organizations, JoinType.INNER, Users.orgId, Organizations.id)
                .select(Organizations.status, Users.role)
                .where { (Users.accountId eq accountId) and (Users.active eq true) }
                .firstOrNull()
            if (closedOrg != null) Policy.requireOrganizationOpen(closedOrg[Organizations.status], Role.valueOf(closedOrg[Users.role]))
            unauthorized("E-posta ya da şifre hatalı")
        }
        if (requested == null) return open.first()
        val id = parseUuid(requested, "membershipId")
        return open.firstOrNull { it[Users.id] == id }
            ?: if (audience != null && all.any { it[Users.id] == id }) wrongLoginTab(audience) else notFound("Bağlam bulunamadı")
    }

    private fun wrongLoginTab(audience: LoginAudience): Nothing = throw ApiException(
        HttpStatusCode.Forbidden,
        WRONG_LOGIN_TAB,
        when (audience) {
            LoginAudience.GUARDIAN -> "Bu hesap personel hesabı. Lütfen Personel girişini kullanın."
            LoginAudience.STAFF -> "Bu hesap veli hesabı. Lütfen Veli girişini kullanın."
        },
    )

    const val WRONG_LOGIN_TAB = "wrong_login_tab"
}

/**
 * Veli davet kodu. Kod tek kullanımlıktır ve süreli. Kodu giren hesap (yeni ya da şifresini doğrulamış mevcut
 * hesap) çocuğa bağlanır: davetin kurumunda veli üyeliği yoksa açılır (başka kurumdaki hesap için yeni bağlam),
 * varsa çocuk aynı bağlama eklenir. Bir kurum, davet ettiği kişinin başka kurumlarda hesabı olduğunu öğrenmez.
 */
object Invitations {

    /** Daveti doğrular ve kilitler; geçersizse hata. Bir `dbQuery` içinden çağrılır. */
    fun requireUsable(code: String, now: Instant): ResultRow {
        val invite = Invites.selectAll().where { Invites.code eq code.trim().uppercase() }.forUpdate().singleOrNull()
            ?: notFound("Davet kodu bulunamadı")
        if (invite[Invites.usedAt] != null) conflict("Bu davet kodu daha önce kullanılmış", "invite_used")
        if (invite[Invites.canceledAt] != null) conflict("Bu davet iptal edildi; kurumdan yeni davet isteyin", "invite_canceled")
        if (invite[Invites.expiresAt] < now) conflict("Davet kodunun süresi dolmuş", "invite_expired")
        if (children(invite[Invites.code]).isEmpty()) notFound("Davet kodu bulunamadı")
        return invite
    }

    /** Davetin kapsadığı, silinmemiş çocuklar ve yakınlık. */
    fun children(code: String): List<Pair<UUID, String>> =
        InviteChildren.join(Participants, JoinType.INNER, InviteChildren.participantId, Participants.id)
            .select(InviteChildren.participantId, InviteChildren.relation)
            .where { (InviteChildren.code eq code) and Participants.deletedAt.isNull() }
            .map { it[InviteChildren.participantId] to it[InviteChildren.relation] }

    /** Davet, bu hesabın kurumdaki açık veli üyeliğine yönelik uygulama içi onay mı. */
    fun isInAppFor(invite: ResultRow, accountId: UUID): Boolean {
        val target = invite[Invites.targetUserId] ?: return false
        return !Users.selectAll()
            .where { (Users.id eq target) and (Users.accountId eq accountId) and Users.active and (Users.orgId eq invite[Invites.orgId]) }
            .empty()
    }

    /** Kabulden önce davetteki numaraya gelen kod istenir mi: davet bir numaraya bağlı ve SMS kanalı açık. */
    fun needsPhoneCode(s: Services, invite: ResultRow) = invite[Invites.phone] != null && s.sms != null

    /**
     * Davet numaraya bağlıysa kodu doğrular (yanlış denemeler kalıcı olarak sayılır); gerekmiyorsa null.
     * Kod, kabul işleminde [redeem] ile harcanır.
     */
    suspend fun verifyPhone(s: Services, code: String, phoneCode: String?): PhoneCodes.Verified? {
        val now = s.clock.now()
        val invite = dbQuery { requireUsable(code, now) }
        if (!needsPhoneCode(s, invite)) return null
        return PhoneCodes.verify(PhoneCodes.Purpose.INVITE, invite[Invites.code], phoneCode, now)
    }

    /**
     * Daveti [accountId] hesabına bağlar; çocuğun bağlandığı veli üyeliğinin kimliğini döner.
     * [verified]: davetteki numaraya gelen doğrulanmış kod (bkz. [verifyPhone]); gerekiyorsa yoksa hata.
     * [allowInApp]: girişli kabulde, davet hesabın kurumdaki veli üyeliğine yönelikse kod istenmez (kardeş onayı).
     * Davetin kapsadığı tüm çocuklar bağlanır; müdürün ayırdığı bağlantılar atlanır.
     */
    fun redeem(s: Services, code: String, accountId: UUID, verified: PhoneCodes.Verified?, allowInApp: Boolean = false): UUID {
        val now = s.clock.now()
        val invite = requireUsable(code, now)
        val inApp = allowInApp && isInAppFor(invite, accountId)
        if (!inApp && needsPhoneCode(s, invite)) {
            if (verified == null || verified.phone != invite[Invites.phone]) badRequest("Telefonunuza gelen kodu yazın", "phone_code_required")
            PhoneCodes.consume(verified, now)
            // Numaranın sahibi doğrulandı. Hesabın doğrulanmış numarası yoksa bu numara yazılır ve doğrulanmış sayılır
            // (müdürün personel kaydında yazdığı, doğrulanmamış numara bunun yerini tutmaz).
            Accounts.update({ (Accounts.id eq accountId) and Accounts.phoneVerifiedAt.isNull() }) {
                it[phone] = verified.phone
                it[phoneVerifiedAt] = now
            }
        }
        val orgId = invite[Invites.orgId]
        // Aynı hesabın eşzamanlı iki kabulü aynı kurumda iki üyelik açmasın: hesap satırı kilitlenir.
        Accounts.selectAll().where { Accounts.id eq accountId }.forUpdate().single()
        val existing = AccountStore.guardianMembership(accountId, orgId)
        if (existing != null && !existing[Users.active]) {
            // Müdür bu kapalı üyeliğe veli profilinden yeni davet gönderdiyse aynı hesapla kabul üyeliği yeniden açar.
            if (invite[Invites.guardianUserId] != existing[Users.id]) forbidden("Hesabınız kurum tarafından kapatıldı; kurumla görüşün")
            Users.update({ Users.id eq existing[Users.id] }) { it[active] = true }
        }
        // Müdürün ayırdığı bağlantıyı yalnızca müdür yeniden kurar (davet kodu bunu aşamaz): o çocuklar atlanır.
        val ended = existing?.let { e ->
            EndedGuardianships.select(EndedGuardianships.participantId).where { EndedGuardianships.userId eq e[Users.id] }
                .map { it[EndedGuardianships.participantId] }.toSet()
        }.orEmpty()
        val children = children(invite[Invites.code]).filter { (id, _) -> id !in ended }
        if (children.isEmpty()) conflict("Bu çocukla bağlantınız kurum tarafından kaldırıldı; kurumla görüşün", "guardian_unlinked")
        val membershipId = existing?.get(Users.id) ?: run {
            val account = Accounts.selectAll().where { Accounts.id eq accountId }.single()
            AccountStore.addMembership(accountId, orgId, Role.GUARDIAN, account[Accounts.displayName], account[Accounts.email], account[Accounts.phone], now)
        }
        children.forEach { (participantId, relation) ->
            Guardianships.upsert {
                it[Guardianships.userId] = membershipId
                it[Guardianships.participantId] = participantId
                it[Guardianships.relation] = relation
            }
        }
        Invites.update({ Invites.code eq invite[Invites.code] }) {
            it[usedAt] = now
            it[usedBy] = membershipId
        }
        return membershipId
    }

    /**
     * Oturumsuz kabul: e-postanın hesabı varsa şifresi doğrulanır (yanlışsa 401), yoksa yeni hesap açılır.
     * Davetin geçerliliği hesap açılmadan önce denetlenir.
     */
    fun redeemWithCredentials(s: Services, req: RedeemInviteRequest, email: String, verified: PhoneCodes.Verified?): UUID {
        requireUsable(req.code, s.clock.now())
        val account = AccountStore.byEmail(email)
        val accountId = if (account != null) {
            // Girişle aynı e-posta başına deneme sınırı: davet kodu, başka hesapların şifresini denemeye açılmaz.
            val throttleKey = LoginThrottle.organizationKey(email)
            s.loginThrottle.ensureAllowed(throttleKey)
            if (!Passwords.verifyOrBurn(req.password, account[Accounts.passwordHash])) {
                s.loginThrottle.failed(throttleKey)
                unauthorized("Bu e-posta ile hesabınız var; mevcut şifrenizi yazın")
            }
            s.loginThrottle.succeeded(throttleKey)
            account[Accounts.id]
        } else {
            AccountStore.createAccount(req.displayName.trim(), email, null, Passwords.hash(req.password), s.clock.now())
        }
        return redeem(s, req.code, accountId, verified)
    }
}
