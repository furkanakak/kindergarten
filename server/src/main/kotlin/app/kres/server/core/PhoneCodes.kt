package app.kres.server.core

import app.kres.server.auth.Codes
import app.kres.server.db.PhoneCodesTable
import app.kres.server.db.dbQuery
import app.kres.server.notify.SmsMessage
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Telefon numarasının sahibini doğrulayan tek kullanımlık SMS kodları.
 *
 *  - Davet kabulü ([Purpose.INVITE], konu = davet kodu): çocuk, ancak davetteki numaranın sahibi koda onay verince bağlanır.
 *  - Numara değiştirme ([Purpose.PHONE_CHANGE], konu = hesap kimliği): yeni numaraya gelen kodla hesap yeni numaraya geçer.
 *  - E-posta değiştirme ([Purpose.EMAIL_CHANGE], konu = hesap kimliği): kod yeni adrese e-postayla gider; hedef adres
 *    `phone` sütunundadır ([Verified.phone]). Geçerlilik [EMAIL_VALIDITY] (e-posta geç ulaşabilir).
 *
 * Kod 6 hanedir, 10 dakika geçerlidir, en çok 5 kez denenebilir ve bir kez kullanılır. Veritabanında yalnızca özeti durur.
 * Yeni kod istenince öncekiler geçersiz olur; iki istek arasında en az 60 saniye beklenir.
 *
 * Tahmine karşı konu başına toplam sınır da vardır: 24 saatte en çok [DAILY_CODES] kod ve toplam [MAX_TOTAL_FAILURES]
 * yanlış deneme. Davet bu sınıra takılırsa kilitlenir; müdür daveti yeniden gönderince (yeni link, yeni konu) açılır.
 */
object PhoneCodes {
    enum class Purpose { INVITE, PHONE_CHANGE, EMAIL_CHANGE }

    val VALIDITY = 10.minutes
    val EMAIL_VALIDITY = 30.minutes
    val RESEND_AFTER = 60.seconds
    const val MAX_ATTEMPTS = 5
    const val DAILY_CODES = 5
    const val MAX_TOTAL_FAILURES = 15

    private val random = SecureRandom()

    /** "+905321112233" → "+90 5•• ••• •• 33". */
    fun mask(phone: String): String = "${phone.take(3)} ${phone.drop(3).take(1)}•• ••• •• ${phone.takeLast(2)}"

    /** Yeni kod üretip kaydeder; kodu ve son geçerlilik zamanını döner. Bir `dbQuery` içinden çağrılır. */
    fun issue(purpose: Purpose, subject: String, phone: String, now: Instant): Pair<String, Instant> {
        val last = PhoneCodesTable.selectAll()
            .where { (PhoneCodesTable.purpose eq purpose.name) and (PhoneCodesTable.subject eq subject) }
            .orderBy(PhoneCodesTable.createdAt, SortOrder.DESC).limit(1).singleOrNull()
        if (last != null && last[PhoneCodesTable.createdAt] + RESEND_AFTER > now) {
            conflict("Yeni kod istemeden önce bir dakika bekleyin", "phone_code_too_soon")
        }
        val subjectRows = PhoneCodesTable.selectAll().where { (PhoneCodesTable.purpose eq purpose.name) and (PhoneCodesTable.subject eq subject) }.toList()
        if (subjectRows.count { it[PhoneCodesTable.createdAt] > now - 1.days } >= DAILY_CODES ||
            subjectRows.sumOf { it[PhoneCodesTable.attempts] } >= MAX_TOTAL_FAILURES
        ) {
            conflict("Çok fazla kod istendi; kurumdan yeni davet isteyin ya da yarın yeniden deneyin", "phone_code_limit")
        }
        // Önceki kodlar geçersiz olur: aynı anda yalnızca en son gönderilen kod çalışır.
        PhoneCodesTable.update({
            (PhoneCodesTable.purpose eq purpose.name) and (PhoneCodesTable.subject eq subject) and PhoneCodesTable.consumedAt.isNull()
        }) { it[consumedAt] = now }
        val code = (1..6).map { random.nextInt(10) }.joinToString("")
        val expiresAt = now + if (purpose == Purpose.EMAIL_CHANGE) EMAIL_VALIDITY else VALIDITY
        PhoneCodesTable.insert {
            it[id] = UUID.randomUUID()
            it[PhoneCodesTable.purpose] = purpose.name
            it[PhoneCodesTable.subject] = subject
            it[PhoneCodesTable.phone] = phone
            it[codeHash] = Codes.sha256(code)
            it[createdAt] = now
            it[PhoneCodesTable.expiresAt] = expiresAt
            it[attempts] = 0
        }
        return code to expiresAt
    }

    /** Kodu SMS ile gönderir. SMS kanalı kapalıysa ya da gönderilemezse hata. */
    suspend fun deliver(s: Services, phone: String, code: String) {
        val sms = s.sms ?: conflict("SMS gönderimi bu kurulumda kapalı", "sms_unavailable")
        val failed = runCatching { sms.send(listOf(SmsMessage(phone, "Doğrulama kodunuz: $code. Bu kodu kimseyle paylaşmayın."))) }
            .getOrElse { setOf(phone) }
        if (phone in failed) throw ApiException(HttpStatusCode.BadGateway, "sms_failed", "Kod gönderilemedi; biraz sonra yeniden deneyin")
    }

    /** Doğrulanmış kod: kaydın kimliği ve kodun gönderildiği numara. */
    data class Verified(val id: UUID, val phone: String)

    /**
     * Kodu denetler; her deneme sayılır (yanlış denemeler kalıcıdır, bu yüzden kendi işleminde çalışır).
     * Doğruysa kaydı döner; kod asıl işlemle birlikte [consume] ile harcanır.
     */
    suspend fun verify(purpose: Purpose, subject: String, code: String?, now: Instant): Verified {
        val digits = code?.filter(Char::isDigit).orEmpty()
        if (digits.length != 6) {
            badRequest(if (purpose == Purpose.EMAIL_CHANGE) "E-postanıza gelen 6 haneli kodu yazın" else "Telefonunuza gelen 6 haneli kodu yazın", "phone_code_required")
        }
        val outcome = dbQuery {
            val row = PhoneCodesTable.selectAll()
                .where { (PhoneCodesTable.purpose eq purpose.name) and (PhoneCodesTable.subject eq subject) and PhoneCodesTable.consumedAt.isNull() }
                .orderBy(PhoneCodesTable.createdAt, SortOrder.DESC).limit(1).forUpdate().singleOrNull()
            when {
                row == null || row[PhoneCodesTable.expiresAt] < now -> "expired"
                row[PhoneCodesTable.attempts] >= MAX_ATTEMPTS -> "locked"
                totalFailures(purpose, subject) >= MAX_TOTAL_FAILURES -> "locked"
                else -> {
                    val ok = MessageDigest.isEqual(Codes.sha256(digits).toByteArray(), row[PhoneCodesTable.codeHash].toByteArray())
                    if (ok) Verified(row[PhoneCodesTable.id], row[PhoneCodesTable.phone])
                    else {
                        PhoneCodesTable.update({ PhoneCodesTable.id eq row[PhoneCodesTable.id] }) { it[attempts] = row[PhoneCodesTable.attempts] + 1 }
                        "wrong"
                    }
                }
            }
        }
        return when (outcome) {
            is Verified -> outcome
            "locked" -> conflict("Çok fazla hatalı deneme; yeni kod isteyin", "phone_code_locked")
            "wrong" -> badRequest("Kod hatalı", "phone_code_wrong")
            else -> conflict("Kodun süresi doldu; yeni kod isteyin", "phone_code_expired")
        }
    }

    private fun totalFailures(purpose: Purpose, subject: String): Int =
        PhoneCodesTable.select(PhoneCodesTable.attempts)
            .where { (PhoneCodesTable.purpose eq purpose.name) and (PhoneCodesTable.subject eq subject) }
            .sumOf { it[PhoneCodesTable.attempts] }

    /** Doğrulanmış kodu harcar (asıl işlemle aynı `dbQuery` içinde). İkinci kez harcanamaz. */
    fun consume(verified: Verified, now: Instant) {
        val updated = PhoneCodesTable.update({ (PhoneCodesTable.id eq verified.id) and PhoneCodesTable.consumedAt.isNull() }) { it[consumedAt] = now }
        if (updated != 1) conflict("Kodun süresi doldu; yeni kod isteyin", "phone_code_expired")
    }
}
