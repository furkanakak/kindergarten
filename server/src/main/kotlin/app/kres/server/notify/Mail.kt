package app.kres.server.notify

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.slf4j.LoggerFactory
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Düz metin e-posta. Şablon yok: içerik [Emails] nesnesinde, okunabilir Türkçe metin olarak üretilir. */
data class EmailMessage(val to: String, val subject: String, val text: String)

/**
 * E-posta gönderiminin tek arayüzü. Uygulamanın geri kalanı hangi servisin kullanıldığını bilmez;
 * servis değiştirmek için yeni bir sınıf yazıp [app.kres.server.createServices] içinde seçmek yeter.
 *
 * - [LogMailer]: yerel geliştirme ve testler; e-posta gönderilmez, günlüğe yalnızca alıcının alanı ve konu yazılır.
 * - [ResendMailer]: Resend HTTP API'si (ücretsiz katmanı olan bir servis). Hesap canlıya geçişte açılır.
 */
interface Mailer {
    suspend fun send(message: EmailMessage)
}

class LogMailer : Mailer {
    private val log = LoggerFactory.getLogger(LogMailer::class.java)

    // Gövde yazılmaz: şifre linki gibi gizli bilgi taşıyabilir.
    override suspend fun send(message: EmailMessage) {
        log.info("E-posta (gönderilmedi, MAIL_DRIVER=log): *@{} · {}", message.to.substringAfter('@'), message.subject)
    }
}

/**
 * Resend (resend.com) ile gönderim: tek bir HTTPS isteği, ek kütüphane yok.
 *
 *   MAIL_DRIVER=resend
 *   MAIL_FROM="Kreş <bildirim@alanadi.com>"   (alan adı Resend'de doğrulanmış olmalı)
 *   RESEND_API_KEY=re_...
 */
class ResendMailer(
    private val apiKey: String,
    private val from: String,
    private val endpoint: String = "https://api.resend.com/emails",
) : Mailer {
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()

    override suspend fun send(message: EmailMessage) = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("from", from)
            putJsonArray("to") { add(message.to) }
            put("subject", message.subject)
            put("text", message.text)
        }
        val request = HttpRequest.newBuilder(URI.create(endpoint))
            .timeout(Duration.ofSeconds(20))
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(Json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), body)))
            .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        check(response.statusCode() in 200..299) { "Resend ${response.statusCode()}: ${response.body().take(200)}" }
    }
}

/**
 * E-postayı isteği bekletmeden gönderir. Gönderim hatası günlüğe yazılır, işlemi (ör. kurumu kapatmayı) bozmaz.
 * Testlerde [scope] olarak hemen çalışan bir kapsam verilir.
 */
class MailOutbox(private val mailer: Mailer, private val scope: CoroutineScope) {
    private val log = LoggerFactory.getLogger(MailOutbox::class.java)

    fun enqueue(message: EmailMessage) {
        scope.launch {
            runCatching { mailer.send(message) }
                .onFailure { log.warn("E-posta gönderilemedi (*@{} · {}): {}", message.to.substringAfter('@'), message.subject, it.message) }
        }
    }

    fun enqueueAll(messages: Collection<EmailMessage>) = messages.forEach(::enqueue)
}
