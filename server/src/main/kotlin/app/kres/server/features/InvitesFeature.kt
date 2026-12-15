package app.kres.server.features

import app.kres.server.auth.Codes
import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.server.notify.SmsMessage
import app.kres.server.notify.SmsText
import app.kres.shared.api.Api
import app.kres.shared.model.*
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import java.util.UUID
import kotlin.time.Duration.Companion.days

/**
 * Veli davetleri ve telefon doğrulaması.
 *
 * Bir çocuğa birden çok veli bağlanabilir (anne, baba, babaanne ...); her veli kendi hesabıyla aynı uygulamayı kullanır.
 * Davet çocuk başına değil, kurumdaki veli numarası başınadır:
 *  - Aynı kurumda aynı numara iki çocuğa eklenirse tek davet olur; kabul edilince iki çocuk da bağlanır.
 *  - Veli kurumda zaten bağlıysa (kardeş sonradan eklendi) link gitmez; veli uygulamada onaylar ([Invites.targetUserId]).
 *  - Başka kurum kendi davetini gönderir; kabulde o numaraya kod gider ve çocuk aynı hesapta görünür.
 * Daveti yalnızca müdür açar, yeniden gönderir ya da iptal eder. Link tek kullanımlıktır, 14 gün geçerlidir ve SMS ile
 * kendiliğinden gider; panelden kopyalanıp WhatsApp vb. ile de paylaşılabilir. SMS kanalı açıksa kabulden önce
 * davetteki numaraya kod gider; çocuk ancak numaranın sahibi kodu yazınca bağlanır.
 */
fun ApiRegistry.invitesFeature(s: Services) {

    handle(Api.createInvite) {
        val req = body
        ensure(req.relation.isNotBlank()) { "Yakınlık gerekli (ör. Anne, Baba)" }
        val phone = SmsText.normalizeMobile(req.phone)
            ?: badRequest("Velinin geçerli bir telefon numarasını yazın", "invalid_phone")
        val invite = dbQuery {
            val participantId = parseUuid(req.participantId, "participantId")
            Access.requireActiveParticipant(context, participantId)
            GuardianInvites.addGuardian(s, user.orgId, participantId, req.relation.trim(), phone, req.guardianName?.trim()?.ifBlank { null }, createdBy = user.userId)
        }
        GuardianInvites.deliver(s, invite, sms = req.sendSms)
    }

    handle(Api.resendInvite) {
        val code = pathString("code").uppercase()
        val invite = dbQuery {
            val old = GuardianInvites.requireInOrg(user.orgId, code)
            if (old[Invites.usedAt] != null) conflict("Bu davet kabul edilmiş", "invite_used")
            // Numarasız eski davet numarasız yenilenmez: yeni link velinin numarasına bağlanır.
            val phone = body.phone?.let { SmsText.normalizeMobile(it) ?: badRequest("Geçerli bir telefon numarası girin", "invalid_phone") }
                ?: old[Invites.phone]
                ?: badRequest("Bu eski davette numara yok; velinin cep numarasını yazın", "invalid_phone")
            GuardianInvites.reissue(s, old, phone, createdBy = user.userId)
        }
        GuardianInvites.deliver(s, invite, sms = body.sendSms)
    }

    handle(Api.cancelInvite) {
        val code = pathString("code").uppercase()
        dbQuery {
            val row = GuardianInvites.requireInOrg(user.orgId, code)
            if (row[Invites.usedAt] != null) conflict("Bu davet kabul edilmiş; veliyi çocuğun sayfasından ayırabilirsiniz", "invite_used")
            Invites.update({ (Invites.code eq code) and Invites.canceledAt.isNull() }) { it[canceledAt] = s.clock.now() }
            GuardianInvites.toDtos(s, Invites.selectAll().where { Invites.code eq code }.toList()).single()
        }
    }

    // Veli profilinden yeni davet linki: hesabı kapatılmış (sistemden çıkarılmış) veli yeniden kayıt olur.
    handle(Api.guardianInvite) {
        val guardianId = pathId("userId")
        val req = body
        val invite = dbQuery {
            val guardian = Users.selectAll()
                .where { (Users.id eq guardianId) and (Users.orgId eq user.orgId) and (Users.role eq Role.GUARDIAN.name) }
                .forUpdate().singleOrNull() ?: notFound("Veli bulunamadı")
            if (guardian[Users.active]) {
                conflict("Velinin hesabı açık; davet yerine şifre sıfırlama linki gönderin", "guardian_account_active")
            }
            val phone = req.phone?.let { SmsText.normalizeMobile(it) ?: badRequest("Geçerli bir telefon numarası girin", "invalid_phone") }
                ?: guardian[Users.phone]?.let(SmsText::normalizeMobile)
                ?: badRequest("Velinin kayıtlı cep numarası yok; numarayı yazın", "invalid_phone")
            val dto = GuardianInvites.reinviteGuardian(s, guardian, phone, createdBy = user.userId)
            RecordAuditLog.write(
                context, AuditEntity.GUARDIAN_ACCOUNT, guardianId, AuditAction.INVITED, s.clock.now(),
                detail = "${guardian[Users.displayName]} · ${dto.children.joinToString(", ") { it.firstName }}",
            )
            dto
        }
        GuardianInvites.deliver(s, invite, sms = req.sendSms)
    }

    handle(Api.invites) {
        val participantId = pathId("participantId")
        dbQuery {
            Access.requireParticipant(context, participantId)
            val codes = InviteChildren.select(InviteChildren.code).where { InviteChildren.participantId eq participantId }.map { it[InviteChildren.code] }
            val dtos = GuardianInvites.toDtos(
                s,
                Invites.selectAll().where { (Invites.code inList codes) and (Invites.orgId eq user.orgId) }.orderBy(Invites.createdAt, SortOrder.DESC).toList(),
            )
            // Kardeş başka sınıftaysa ve bu personel o sınıfı görmüyorsa adı listede çıkmaz.
            val visible = dtos.flatMap { d -> d.children.map { it.participantId } }.distinct()
                .filter { id -> runCatching { Access.requireParticipant(context, UUID.fromString(id)) }.isSuccess }.toSet()
            dtos.map { d -> d.copy(children = d.children.filter { it.participantId in visible }) }
        }
    }

    // ---- Velinin uygulama içi onayı (kardeş sonradan eklendi) ----

    handle(Api.pendingInvites) {
        val now = s.clock.now()
        dbQuery {
            val rows = Invites.selectAll().where {
                (Invites.targetUserId eq user.userId) and Invites.usedAt.isNull() and Invites.canceledAt.isNull() and (Invites.expiresAt greater now)
            }.orderBy(Invites.createdAt, SortOrder.DESC).toList()
            val children = GuardianInvites.children(rows.map { it[Invites.code] })
            rows.mapNotNull { row ->
                val list = children[row[Invites.code]].orEmpty().map { InvitedChild(it.firstName, it.relation) }
                list.takeIf { it.isNotEmpty() }?.let { PendingInviteDto(row[Invites.code], it, row[Invites.createdAt]) }
            }
        }
    }

    handle(Api.declineInvite) {
        val code = pathString("code").uppercase()
        dbQuery {
            val updated = Invites.update({
                (Invites.code eq code) and (Invites.targetUserId eq user.userId) and Invites.usedAt.isNull() and Invites.canceledAt.isNull()
            }) { it[canceledAt] = s.clock.now() }
            if (updated == 0) notFound("İstek bulunamadı")
        }
        OkResponse()
    }

    // ---- Telefon doğrulaması ----

    handle(Api.invitePhoneCode) {
        val code = pathString("code").uppercase()
        val now = s.clock.now()
        val (phone, sent) = dbQuery {
            val invite = Invitations.requireUsable(code, now)
            val phone = invite[Invites.phone] ?: conflict("Bu davet bir numaraya bağlı değil; kod gerekmez", "phone_not_required")
            if (s.sms == null) conflict("SMS gönderimi bu kurulumda kapalı", "sms_unavailable")
            phone to PhoneCodes.issue(PhoneCodes.Purpose.INVITE, invite[Invites.code], phone, now)
        }
        PhoneCodes.deliver(s, phone, sent.first)
        PhoneCodeSentResponse(PhoneCodes.mask(phone), sent.second)
    }

    handle(Api.phoneChangeCode) {
        val accountId = account.accountId
        val phone = SmsText.normalizeMobile(body.phone) ?: badRequest("Geçerli bir telefon numarası girin", "invalid_phone")
        if (s.sms == null) conflict("SMS gönderimi bu kurulumda kapalı", "sms_unavailable")
        val now = s.clock.now()
        val sent = dbQuery {
            // Aynı hesabın eşzamanlı iki isteği iki kod göndermesin: hesap satırı kilitlenir.
            Accounts.selectAll().where { Accounts.id eq accountId }.forUpdate().single()
            PhoneCodes.issue(PhoneCodes.Purpose.PHONE_CHANGE, accountId.toString(), phone, now)
        }
        PhoneCodes.deliver(s, phone, sent.first)
        PhoneCodeSentResponse(PhoneCodes.mask(phone), sent.second)
    }

    handle(Api.changePhone) {
        val accountId = account.accountId
        val now = s.clock.now()
        val verified = PhoneCodes.verify(PhoneCodes.Purpose.PHONE_CHANGE, accountId.toString(), body.code, now)
        dbQuery {
            PhoneCodes.consume(verified, now)
            // Numara hesaba aittir; kurum üyeliklerindeki iletişim numarası da güncellenir. Hesap, çocuklar ve oturumlar aynı kalır.
            Accounts.update({ Accounts.id eq accountId }) {
                it[phone] = verified.phone
                it[phoneVerifiedAt] = now
            }
            Users.update({ Users.accountId eq accountId }) { it[phone] = verified.phone }
        }
        OkResponse()
    }
}

object GuardianInvites {
    val VALIDITY = 14.days

    fun link(s: Services, code: String) = "${s.config.webBaseUrl}/davet/$code"

    /**
     * Çocuğa veli ekler; bir `dbQuery` içinden çağrılır.
     *  - Bu kurumda bu numaranın açık daveti varsa çocuk ona eklenir (tek link, tüm kardeşler) ve süresi uzar.
     *  - Yoksa yeni davet açılır.
     *  - Numara kurumda bağlı bir veliye aitse davet uygulama içi onaydır (link gönderilmez).
     */
    fun addGuardian(s: Services, orgId: UUID, participantId: UUID, relation: String, phone: String?, guardianName: String?, createdBy: UUID): InviteDto {
        val now = s.clock.now()
        val target = phone?.let { guardianByPhone(orgId, it) }
        if (target != null) {
            val linked = !Guardianships.selectAll()
                .where { (Guardianships.userId eq target) and (Guardianships.participantId eq participantId) }.empty()
            if (linked) conflict("Bu veli bu çocuğa zaten bağlı", "guardian_already_linked")
            val ended = !EndedGuardianships.selectAll()
                .where { (EndedGuardianships.userId eq target) and (EndedGuardianships.participantId eq participantId) }.empty()
            if (ended) conflict("Bu veliyi çocuktan daha önce ayırdınız; çocuğun sayfasından \"Yeniden bağla\" ile bağlayın", "guardian_unlinked")
        }
        val open = phone?.let {
            Invites.selectAll().where {
                (Invites.orgId eq orgId) and (Invites.phone eq it) and Invites.usedAt.isNull() and Invites.canceledAt.isNull()
            }.forUpdate().singleOrNull()
        }
        val code = if (open != null) {
            Invites.update({ Invites.code eq open[Invites.code] }) {
                it[expiresAt] = now + VALIDITY
                it[targetUserId] = target
                if (open[Invites.guardianName] == null && guardianName != null) it[Invites.guardianName] = guardianName
            }
            open[Invites.code]
        } else {
            insert(s, orgId, phone, guardianName, target, createdBy)
        }
        InviteChildren.upsert {
            it[InviteChildren.code] = code
            it[InviteChildren.participantId] = participantId
            it[InviteChildren.relation] = relation
        }
        return toDtos(s, Invites.selectAll().where { Invites.code eq code }.toList()).single()
    }

    /** Daveti yeniden gönder: eski link geçersiz olur, aynı veliye aynı çocuklarla yeni link üretilir. */
    fun reissue(s: Services, old: ResultRow, phone: String, createdBy: UUID): InviteDto {
        val now = s.clock.now()
        val orgId = old[Invites.orgId]
        // Bu numaranın kurumdaki açık daveti başka kardeşleri kapsıyorsa onlar da yeni linke taşınır (tek davet kuralı).
        val replaced = Invites.select(Invites.code).where {
            (Invites.orgId eq orgId) and (Invites.phone eq phone) and Invites.usedAt.isNull() and Invites.canceledAt.isNull()
        }.forUpdate().map { it[Invites.code] } + old[Invites.code]
        val children = InviteChildren.join(Participants, JoinType.INNER, InviteChildren.participantId, Participants.id)
            .select(InviteChildren.participantId, InviteChildren.relation)
            .where { (InviteChildren.code inList replaced) and Participants.active and Participants.deletedAt.isNull() }
            .associate { it[InviteChildren.participantId] to it[InviteChildren.relation] }
            .toList()
        if (children.isEmpty()) conflict("Davetteki çocukların kaydı kapalı", "invite_no_children")
        Invites.update({ (Invites.code inList replaced) and Invites.canceledAt.isNull() }) { it[canceledAt] = now }
        val code = insert(s, orgId, phone, old[Invites.guardianName], guardianByPhone(orgId, phone), createdBy)
        InviteChildren.batchInsert(children) { (participantId, relation) ->
            this[InviteChildren.code] = code
            this[InviteChildren.participantId] = participantId
            this[InviteChildren.relation] = relation
        }
        return toDtos(s, Invites.selectAll().where { Invites.code eq code }.toList()).single()
    }

    /**
     * Hesabı kapatılmış veliye yeni davet linki (veli profilinden). Davet velinin kayıtlı (silinmemiş, arşivlenmemiş)
     * çocuklarını aynı yakınlıkla kapsar. Velinin önceki kullanılmamış linkleri ve bu numaranın kurumdaki açık daveti
     * iptal olur: geçerli tek link yenisidir. Uygulama içi onay değildir; link paylaşılır ya da SMS ile gider.
     */
    fun reinviteGuardian(s: Services, guardian: ResultRow, phone: String, createdBy: UUID): InviteDto {
        val now = s.clock.now()
        val orgId = guardian[Users.orgId]
        val guardianId = guardian[Users.id]
        val children = Guardianships.join(Participants, JoinType.INNER, Guardianships.participantId, Participants.id)
            .select(Guardianships.participantId, Guardianships.relation)
            .where {
                (Guardianships.userId eq guardianId) and (Participants.orgId eq orgId) and Participants.active and Participants.deletedAt.isNull()
            }
            .map { it[Guardianships.participantId] to it[Guardianships.relation] }
        if (children.isEmpty()) conflict("Velinin kayıtlı çocuğu yok; çocuğun sayfasından veli ekleyin", "invite_no_children")
        Invites.update({
            (Invites.orgId eq orgId) and Invites.usedAt.isNull() and Invites.canceledAt.isNull() and
                ((Invites.phone eq phone) or (Invites.guardianUserId eq guardianId))
        }) { it[canceledAt] = now }
        val code = insert(s, orgId, phone, guardian[Users.displayName], target = null, createdBy = createdBy, guardianUserId = guardianId)
        InviteChildren.batchInsert(children) { (participantId, relation) ->
            this[InviteChildren.code] = code
            this[InviteChildren.participantId] = participantId
            this[InviteChildren.relation] = relation
        }
        return toDtos(s, Invites.selectAll().where { Invites.code eq code }.toList()).single()
    }

    private fun insert(
        s: Services, orgId: UUID, phone: String?, guardianName: String?, target: UUID?, createdBy: UUID, guardianUserId: UUID? = null,
    ): String {
        val now = s.clock.now()
        val code = generateSequence { Codes.invite() }.first { c -> Invites.selectAll().where { Invites.code eq c }.empty() }
        Invites.insert {
            it[Invites.code] = code
            it[Invites.orgId] = orgId
            it[Invites.phone] = phone
            it[Invites.guardianName] = guardianName
            it[targetUserId] = target
            it[Invites.guardianUserId] = guardianUserId
            it[Invites.createdBy] = createdBy
            it[createdAt] = now
            it[expiresAt] = now + VALIDITY
        }
        return code
    }

    /**
     * Kurumda, hesabının numarası SMS koduyla doğrulanmış ve bu numara olan açık veli üyeliği. Yalnızca böyle bir veliye
     * kod sormadan uygulama içi onay gider; kurumun ya da başka bir kurumun elle yazdığı numaraya güvenilmez.
     */
    fun guardianByPhone(orgId: UUID, phone: String): UUID? =
        Users.join(Accounts, JoinType.INNER, Users.accountId, Accounts.id)
            .select(Users.id)
            .where {
                (Users.orgId eq orgId) and (Users.role eq Role.GUARDIAN.name) and Users.active and
                    (Accounts.phone eq phone) and Accounts.phoneVerifiedAt.isNotNull()
            }
            .orderBy(Users.createdAt)
            .firstOrNull()?.get(Users.id)

    fun requireInOrg(orgId: UUID, code: String): ResultRow =
        Invites.selectAll().where { (Invites.code eq code) and (Invites.orgId eq orgId) }.forUpdate().singleOrNull()
            ?: notFound("Davet bulunamadı")

    fun status(row: ResultRow, now: Instant): InviteStatus = when {
        row[Invites.usedAt] != null -> InviteStatus.USED
        row[Invites.canceledAt] != null -> InviteStatus.CANCELED
        row[Invites.expiresAt] < now -> InviteStatus.EXPIRED
        else -> InviteStatus.OPEN
    }

    /** Davetlerin kapsadığı (silinmemiş) çocuklar, davet koduna göre. */
    fun children(codes: List<String>): Map<String, List<InviteChildDto>> =
        if (codes.isEmpty()) emptyMap()
        else InviteChildren.join(Participants, JoinType.INNER, InviteChildren.participantId, Participants.id)
            .select(InviteChildren.code, InviteChildren.participantId, InviteChildren.relation, Participants.firstName)
            .where { (InviteChildren.code inList codes) and Participants.deletedAt.isNull() }
            .orderBy(Participants.firstName)
            .groupBy({ it[InviteChildren.code] }) {
                InviteChildDto(it[InviteChildren.participantId].toString(), it[Participants.firstName], it[InviteChildren.relation])
            }

    fun toDtos(s: Services, rows: List<ResultRow>): List<InviteDto> {
        val children = children(rows.map { it[Invites.code] })
        return rows.map { row ->
            InviteDto(
                code = row[Invites.code],
                children = children[row[Invites.code]].orEmpty(),
                expiresAt = row[Invites.expiresAt],
                usedAt = row[Invites.usedAt],
                link = link(s, row[Invites.code]),
                phone = row[Invites.phone],
                guardianName = row[Invites.guardianName],
                canceledAt = row[Invites.canceledAt],
                status = status(row, s.clock.now()),
                requiresPhoneCode = row[Invites.phone] != null && s.sms != null,
                inApp = row[Invites.targetUserId] != null,
            )
        }
    }

    /**
     * Daveti veliye ulaştırır (kayıt işlemi bittikten sonra). Veli kurumda bağlıysa uygulamaya bildirim gider;
     * değilse [sms] istendiyse link SMS ile gider. SMS kapalıysa ya da gönderilemezse `smsSent = false` (link paylaşılır).
     */
    suspend fun deliver(s: Services, invite: InviteDto, sms: Boolean): InviteDto {
        val names = invite.children.joinToString(", ") { it.firstName }
        if (invite.inApp) {
            val target = dbQuery { Invites.select(Invites.targetUserId).where { Invites.code eq invite.code }.single()[Invites.targetUserId] }
            if (target != null) {
                s.notifier.notify(
                    listOf(target), NotificationType.CHILD_INVITE, "Çocuk ekleme onayınız bekleniyor",
                    "$names hesabınıza eklensin mi? Uygulamadan onaylayın.", mapOf("inviteCode" to invite.code),
                )
            }
            return invite
        }
        if (!sms) return invite
        val sender = s.sms ?: return invite
        val phone = invite.phone ?: return invite
        val orgName = dbQuery {
            val orgId = Invites.select(Invites.orgId).where { Invites.code eq invite.code }.single()[Invites.orgId]
            Organizations.select(Organizations.name).where { Organizations.id eq orgId }.single()[Organizations.name]
        }
        val text = "$orgName sizi $names için veli olarak davet etti: ${invite.link}"
        val failed = runCatching { sender.send(listOf(SmsMessage(phone, text))) }.getOrElse { setOf(phone) }
        return invite.copy(smsSent = phone !in failed)
    }
}
