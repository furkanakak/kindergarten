package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.PlatformApi
import app.kres.shared.model.*
import io.ktor.server.plugins.origin
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import java.util.UUID

private val PHONE_CHARS = Regex("^[+0-9 ()\\-]+$")

/**
 * Talepler / İletişim. Tanıtım sitesindeki "İletişime geçin" formu oturumsuz gönderilir ve Platform Yönetimi'ndeki
 * kutuya düşer; ekip talebi Yeni → Arandı → Tamamlandı diye ilerletir.
 *
 * Kurum verisi değildir. Formdaki kişisel bilgiler (ad, telefon, e-posta, mesaj) günlüğe ve değişiklik kaydına
 * yazılmaz; değişiklik kaydında yalnızca talebin kimliği ve yeni durumu durur.
 * Kötüye kullanıma karşı: dakikalık [app.kres.shared.api.RateLimit.SENSITIVE] sınırı ve adres başına saatlik
 * [ContactThrottle].
 */
fun ApiRegistry.contactRequestsFeature(s: Services) {

    handle(PlatformApi.submitContactRequest) {
        val address = ClientAddress.of(call.request.origin.remoteAddress, call.request.headers["X-Forwarded-For"], s.config.rateLimit.trustedProxies)
        s.contactThrottle.ensureAllowed(address)
        val req = body.validated()
        val id = UUID.randomUUID()
        val now = s.clock.now()
        dbQuery {
            ContactRequests.insert {
                it[ContactRequests.id] = id
                it[name] = req.name
                it[organizationName] = req.organizationName
                it[phone] = req.phone
                it[email] = req.email
                it[message] = req.message
                it[status] = ContactRequestStatus.NEW.name
                it[createdAt] = now
            }
        }
        s.contactThrottle.accepted(address)
        ContactRequestReceiptDto(id.toString(), now)
    }

    handle(PlatformApi.contactRequests) {
        val status = query("status")?.let { v -> ContactRequestStatus.entries.firstOrNull { it.name == v } ?: badRequest("Bilinmeyen durum: $v") }
        dbQuery {
            val rows = ContactRequests.selectAll()
                .where { if (status != null) ContactRequests.status eq status.name else Op.TRUE }
                .orderBy(ContactRequests.createdAt, SortOrder.DESC).limit(500).toList()
            contactRequestDtos(rows)
        }
    }

    handle(PlatformApi.updateContactRequestStatus) {
        val id = pathId("contactRequestId")
        val next = body.status
        dbQuery {
            val row = ContactRequests.selectAll().where { ContactRequests.id eq id }.singleOrNull() ?: notFound("Talep bulunamadı")
            if (row[ContactRequests.status] != next.name) {
                ContactRequests.update({ ContactRequests.id eq id }) {
                    it[status] = next.name
                    it[updatedAt] = s.clock.now()
                    it[updatedBy] = platform.principal.userId
                }
                PlatformAudit.record(s.clock.now(), platform.principal.userId, "contact_request.status", null, "İletişim talebi $id: ${next.title}")
            }
            contactRequestDtos(ContactRequests.selectAll().where { ContactRequests.id eq id }.toList()).single()
        }
    }
}

private fun SubmitContactRequest.validated(): SubmitContactRequest {
    fun optional(value: String?, label: String, max: Int): String? {
        val trimmed = value?.trim()?.ifBlank { null } ?: return null
        ensure(trimmed.length <= max) { "$label en fazla $max karakter olabilir" }
        return trimmed
    }
    val cleanName = name.trim()
    ensure(cleanName.isNotEmpty() && cleanName.length <= SubmitContactRequest.MAX_NAME) { "Adınız 1-${SubmitContactRequest.MAX_NAME} karakter olmalı" }
    val cleanMessage = message.trim()
    ensure(cleanMessage.isNotEmpty() && cleanMessage.length <= SubmitContactRequest.MAX_MESSAGE) { "Mesajınız 1-${SubmitContactRequest.MAX_MESSAGE} karakter olmalı" }
    val cleanPhone = optional(phone, "Telefon", SubmitContactRequest.MAX_PHONE)
    ensure(cleanPhone == null || (PHONE_CHARS.matches(cleanPhone) && cleanPhone.count(Char::isDigit) in 7..15)) { "Geçerli bir telefon numarası yazın" }
    val cleanEmail = optional(email, "E-posta", SubmitContactRequest.MAX_EMAIL)?.lowercase()
    ensure(cleanEmail == null || EMAIL.matches(cleanEmail)) { "Geçerli bir e-posta adresi yazın" }
    ensure(cleanPhone != null || cleanEmail != null) { "Size dönebilmemiz için telefon ya da e-posta yazın" }
    return SubmitContactRequest(
        name = cleanName,
        organizationName = optional(organizationName, "Kurum adı", SubmitContactRequest.MAX_ORGANIZATION),
        phone = cleanPhone,
        email = cleanEmail,
        message = cleanMessage,
    )
}

private fun contactRequestDtos(rows: List<ResultRow>): List<ContactRequestDto> {
    val ids = rows.mapNotNull { it[ContactRequests.updatedBy] }.distinct()
    val names = if (ids.isEmpty()) emptyMap() else PlatformUsers.select(PlatformUsers.id, PlatformUsers.displayName)
        .where { PlatformUsers.id inList ids }.associate { it[PlatformUsers.id] to it[PlatformUsers.displayName] }
    return rows.map { row ->
        ContactRequestDto(
            id = row[ContactRequests.id].toString(),
            name = row[ContactRequests.name],
            organizationName = row[ContactRequests.organizationName],
            phone = row[ContactRequests.phone],
            email = row[ContactRequests.email],
            message = row[ContactRequests.message],
            status = ContactRequestStatus.valueOf(row[ContactRequests.status]),
            createdAt = row[ContactRequests.createdAt],
            updatedAt = row[ContactRequests.updatedAt],
            updatedByName = row[ContactRequests.updatedBy]?.let { names[it] },
        )
    }
}
