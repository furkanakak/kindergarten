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
 * Bir çocuğa birden çok veli bağlanabilir (anne, baba, babaanne ...). Her velinin daveti ayrıdır ve kendi numarasına
 * bağlıdır; her veli kendi hesabıyla aynı uygulamayı kullanır. Daveti yalnızca müdür açar, yeniden gönderir ya da
 * iptal eder. Link tek kullanımlıktır, 14 gün geçerlidir; SMS kanalı açıksa kabulden önce davetteki numaraya kod
 * gider ve çocuk ancak numaranın sahibi kodu yazınca bağlanır. Link panelden kopyalanıp WhatsApp vb. ile paylaşılabilir.
 */
fun ApiRegistry.invitesFeature(s: Services) {

    handle(Api.createInvite) {
        val req = body
        ensure(req.relation.isNotBlank()) { "Yakınlık gerekli (ör. Anne, Baba)" }
        val phone = SmsText.normalizeTurkishMobile(req.phone)
            ?: badRequest("Velinin cep numarasını yazın (ör. 0532 111 22 33)", "invalid_phone")
        val invite = dbQuery {
            val participantId = parseUuid(req.participantId, "participantId")
            Access.requireActiveParticipant(context, participantId)
            GuardianInvites.create(s, user.orgId, participantId, req.relation.trim(), phone, req.guardianName?.trim()?.ifBlank { null }, createdBy = user.userId)
        }
        if (req.sendSms) GuardianInvites.sendLink(s, invite) else invite
    }

    handle(Api.resendInvite) {
        val code = pathString("code").uppercase()
        val invite = dbQuery {
            val old = GuardianInvites.requireInOrg(user.orgId, code)
            if (old[Invites.usedAt] != null) conflict("Bu davet kabul edilmiş", "invite_used")
            Access.requireActiveParticipant(context, old[Invites.participantId])
            // Numarasız eski davet numarasız yenilenmez: yeni link velinin numarasına bağlanır.
            val phone = body.phone?.let { SmsText.normalizeTurkishMobile(it) ?: badRequest("Geçerli bir cep numarası yazın", "invalid_phone") }
                ?: old[Invites.phone]
                ?: badRequest("Bu eski davette numara yok; velinin cep numarasını yazın", "invalid_phone")
            Invites.update({ (Invites.code eq code) and Invites.canceledAt.isNull() }) { it[canceledAt] = s.clock.now() }
            GuardianInvites.create(
                s, user.orgId, old[Invites.participantId], old[Invites.relation], phone, old[Invites.guardianName], createdBy = user.userId,
            )
        }
        if (body.sendSms) GuardianInvites.sendLink(s, invite) else invite
    }

    handle(Api.cancelInvite) {
        val code = pathString("code").uppercase()
        dbQuery {
            val row = GuardianInvites.requireInOrg(user.orgId, code)
            if (row[Invites.usedAt] != null) conflict("Bu davet kabul edilmiş; veliyi çocuğun sayfasından ayırabilirsiniz", "invite_used")
            Access.requireParticipant(context, row[Invites.participantId])
            Invites.update({ (Invites.code eq code) and Invites.canceledAt.isNull() }) { it[canceledAt] = s.clock.now() }
            GuardianInvites.toDto(s, Invites.selectAll().where { Invites.code eq code }.single())
        }
    }

    handle(Api.invites) {
        val participantId = pathId("participantId")
        dbQuery {
            Access.requireParticipant(context, participantId)
            Invites.selectAll().where { Invites.participantId eq participantId }.orderBy(Invites.createdAt, SortOrder.DESC)
                .map { GuardianInvites.toDto(s, it) }
        }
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
        val phone = SmsText.normalizeTurkishMobile(body.phone) ?: badRequest("Geçerli bir cep numarası yazın (ör. 0532 111 22 33)", "invalid_phone")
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
            Accounts.update({ Accounts.id eq accountId }) { it[phone] = verified.phone }
            Users.update({ Users.accountId eq accountId }) { it[phone] = verified.phone }
        }
        OkResponse()
    }
}

object GuardianInvites {
    val VALIDITY = 14.days

    fun link(s: Services, code: String) = "${s.config.webBaseUrl}/davet/$code"

    /**
     * Yeni davet. Aynı çocuk ve aynı numara için açık bir davet varsa o iptal edilir: her velinin tek bir geçerli
     * linki olur. Bir `dbQuery` içinden çağrılır.
     */
    fun create(s: Services, orgId: UUID, participantId: UUID, relation: String, phone: String?, guardianName: String?, createdBy: UUID): InviteDto {
        val now = s.clock.now()
        if (phone != null) {
            Invites.update({
                (Invites.participantId eq participantId) and (Invites.phone eq phone) and Invites.usedAt.isNull() and Invites.canceledAt.isNull()
            }) { it[canceledAt] = now }
        }
        val code = generateSequence { Codes.invite() }.first { c -> Invites.selectAll().where { Invites.code eq c }.empty() }
        Invites.insert {
            it[Invites.code] = code
            it[Invites.orgId] = orgId
            it[Invites.participantId] = participantId
            it[Invites.relation] = relation
            it[Invites.phone] = phone
            it[Invites.guardianName] = guardianName
            it[Invites.createdBy] = createdBy
            it[createdAt] = now
            it[expiresAt] = now + VALIDITY
        }
        return toDto(s, Invites.selectAll().where { Invites.code eq code }.single())
    }

    fun requireInOrg(orgId: UUID, code: String): ResultRow =
        Invites.selectAll().where { (Invites.code eq code) and (Invites.orgId eq orgId) }.forUpdate().singleOrNull()
            ?: notFound("Davet bulunamadı")

    fun status(row: ResultRow, now: Instant): InviteStatus = when {
        row[Invites.usedAt] != null -> InviteStatus.USED
        row[Invites.canceledAt] != null -> InviteStatus.CANCELED
        row[Invites.expiresAt] < now -> InviteStatus.EXPIRED
        else -> InviteStatus.OPEN
    }

    fun toDto(s: Services, row: ResultRow) = InviteDto(
        code = row[Invites.code],
        participantId = row[Invites.participantId].toString(),
        relation = row[Invites.relation],
        expiresAt = row[Invites.expiresAt],
        usedAt = row[Invites.usedAt],
        link = link(s, row[Invites.code]),
        phone = row[Invites.phone],
        guardianName = row[Invites.guardianName],
        canceledAt = row[Invites.canceledAt],
        status = status(row, s.clock.now()),
        requiresPhoneCode = row[Invites.phone] != null && s.sms != null,
    )

    /** Linki davetteki numaraya SMS ile gönderir; SMS kapalıysa ya da gönderilemezse `smsSent = false` (link yine paylaşılabilir). */
    suspend fun sendLink(s: Services, invite: InviteDto): InviteDto {
        val sms = s.sms ?: return invite
        val phone = invite.phone ?: return invite
        val orgName = dbQuery {
            val orgId = Invites.select(Invites.orgId).where { Invites.code eq invite.code }.single()[Invites.orgId]
            Organizations.select(Organizations.name).where { Organizations.id eq orgId }.single()[Organizations.name]
        }
        val failed = runCatching { sms.send(listOf(SmsMessage(phone, "$orgName sizi veli olarak davet etti: ${invite.link}"))) }.getOrElse { setOf(phone) }
        return invite.copy(smsSent = phone !in failed)
    }
}
