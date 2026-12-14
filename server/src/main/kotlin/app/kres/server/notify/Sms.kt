package app.kres.server.notify

import org.slf4j.LoggerFactory

/** Tek bir SMS. [to] uluslararası biçimde (ör. +905321112233). */
data class SmsMessage(val to: String, val text: String)

/**
 * SMS gönderiminin tek arayüzü. Uygulamanın geri kalanı hangi sağlayıcının kullanıldığını bilmez;
 * sağlayıcı eklemek için bu arayüzü uygulayan bir sınıf yazıp [app.kres.server.createServices] içinde seçmek yeter.
 *
 *  - SMS_DRIVER=none (canlı varsayılanı): SMS kanalı kapalıdır; mesaj oluşturucu SMS seçeneğini göstermez.
 *  - SMS_DRIVER=log (yerel varsayılanı): SMS gönderilmez, günlüğe yalnızca alıcının son hanesi ve uzunluk yazılır.
 *
 * Ücretli bir sağlayıcı (Netgsm, İleti Merkezi, Twilio ...) canlıya geçişte, hesap açılınca eklenir.
 */
interface SmsSender {
    /** Dönüş: gönderilemeyen mesajların alıcıları. */
    suspend fun send(messages: List<SmsMessage>): Set<String>
}

/**
 * [showText]: yalnızca yerel geliştirmede (APP_ENV=local) metin de günlüğe yazılır; böylece doğrulama kodu ve davet
 * linki gerçek SMS olmadan denenebilir. Diğer ortamlarda numara ve metin yazılmaz: kişisel veri.
 */
class LogSmsSender(private val showText: Boolean = false) : SmsSender {
    private val log = LoggerFactory.getLogger(LogSmsSender::class.java)

    override suspend fun send(messages: List<SmsMessage>): Set<String> {
        messages.forEach {
            if (showText) log.info("SMS (gönderilmedi, yerel): ***{} · {}", it.to.takeLast(2), it.text)
            else log.info("SMS (gönderilmedi, SMS_DRIVER=log): ***{} · {} karakter", it.to.takeLast(2), it.text.length)
        }
        return emptySet()
    }
}

object SmsText {
    /** GSM 7 bit alfabesi (Türkçe tek kaydırma tablosu hariç); dışında bir karakter varsa mesaj UCS-2 sayılır. */
    private const val GSM7 = "@£\$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà"

    /** Bir SMS'in karakter sınırı; Türkçe karakterli (ğ, ş, ı ...) metin UCS-2'dir. */
    fun segmentLength(text: String): Int = if (text.all { it in GSM7 }) 160 else 70

    /** Metnin kaç SMS tuttuğu (birleşik SMS'te parça başına 153 / 67 karakter). */
    fun segments(text: String): Int {
        if (text.isEmpty()) return 0
        val single = segmentLength(text)
        if (text.length <= single) return 1
        val part = if (single == 160) 153 else 67
        return (text.length + part - 1) / part
    }

    /**
     * Uygulamaların gönderdiği numara: ülke kodu seçiciden gelir ("+49 151 2345 6789"). Türkiye numarası
     * [normalizeTurkishMobile] kuralıyla (eski "0532 ..." yazımı dahil), başka ülke uluslararası biçimde (+ ya da 00 ile,
     * 8-15 hane) kabul edilir. Geçersizse null.
     */
    fun normalizeMobile(phone: String?): String? {
        val raw = phone?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val digits = raw.filter(Char::isDigit)
        val international = when {
            raw.startsWith("+") -> digits
            raw.startsWith("00") -> digits.drop(2)
            else -> null
        }
        if (international == null || international.startsWith("90")) return normalizeTurkishMobile(raw)
        return if (international.length in 8..15 && !international.startsWith("0")) "+$international" else null
    }

    /** "0532 111 22 33" → "+905321112233"; Türkiye cep numarası değilse null. */
    fun normalizeTurkishMobile(phone: String?): String? {
        val digits = phone?.filter(Char::isDigit) ?: return null
        val national = when {
            digits.startsWith("90") && digits.length == 12 -> digits.drop(2)
            digits.startsWith("0") && digits.length == 11 -> digits.drop(1)
            digits.length == 10 -> digits
            else -> return null
        }
        return if (national.startsWith("5")) "+90$national" else null
    }
}
