package app.kres.server.notify

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.slf4j.LoggerFactory
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Duration
import java.util.Base64

/** APNs'e giden tek istek; testte sahte bir aktarımla değiştirilir. */
fun interface ApnsTransport {
    /** Dönüş: HTTP durum kodu ve gövde. */
    suspend fun post(url: String, headers: Map<String, String>, body: String): Pair<Int, String>
}

/** Java'nın HTTP/2 istemcisiyle gerçek aktarım (APNs yalnızca HTTP/2 konuşur). */
class HttpApnsTransport : ApnsTransport {
    private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_2).connectTimeout(Duration.ofSeconds(10)).build()

    override suspend fun post(url: String, headers: Map<String, String>, body: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        val request = HttpRequest.newBuilder(URI(url)).apply {
            headers.forEach { (k, v) -> header(k, v) }
            POST(HttpRequest.BodyPublishers.ofString(body))
        }.build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        response.statusCode() to response.body()
    }
}

/**
 * Apple Push Notification service, belirteç (.p8) tabanlı kimlik doğrulamayla. Ek kütüphane gerektirmez.
 * iOS cihazlarını FCM yerine doğrudan APNs'e göndermek için (bkz. [PlatformRoutingPushSender]).
 *
 *   APNS_KEY_FILE=/run/secrets/AuthKey_ABC123.p8   (Apple Developer → Keys)
 *   APNS_KEY_ID=ABC123
 *   APNS_TEAM_ID=TEAM123456
 *   APNS_TOPIC=com.ornek.kres                       (uygulamanın paket kimliği)
 *   APNS_SANDBOX=false                               (geliştirme derlemeleri için true)
 */
class ApnsPushSender(
    private val key: PrivateKey,
    private val keyId: String,
    private val teamId: String,
    private val topic: String,
    sandbox: Boolean,
    private val transport: ApnsTransport = HttpApnsTransport(),
    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
) : PushSender {
    private val log = LoggerFactory.getLogger(ApnsPushSender::class.java)
    private val host = if (sandbox) "https://api.sandbox.push.apple.com" else "https://api.push.apple.com"

    private val mutex = Mutex()
    private var token: String? = null
    private var tokenIssuedAt: Long = 0

    override suspend fun send(messages: List<PushMessage>): Set<String> {
        val bearer = providerToken()
        val invalid = mutableSetOf<String>()
        messages.forEach { m ->
            val payload = buildJsonObject {
                putJsonObject("aps") {
                    putJsonObject("alert") { put("title", m.title); put("body", m.body) }
                    put("sound", "default")
                }
                m.data.forEach { (k, v) -> if (k != "aps") put(k, v) }
            }
            val (status, body) = transport.post(
                "$host/3/device/${m.token}",
                mapOf(
                    "authorization" to "bearer $bearer",
                    "apns-topic" to topic,
                    "apns-push-type" to "alert",
                    "apns-priority" to "10",
                    "content-type" to "application/json",
                ),
                payload.toString(),
            )
            when {
                status in 200..299 -> Unit
                status == 410 || reasonOf(body) in INVALID_TOKEN_REASONS -> invalid += m.token
                else -> log.warn("APNs {}: {}", status, reasonOf(body) ?: body.take(200))
            }
        }
        return invalid
    }

    /** Apple belirteci 20-60 dakika arasında yenilenmesini ister; 50 dakikada bir yenilenir. */
    internal suspend fun providerToken(): String = mutex.withLock {
        val now = nowSeconds()
        token?.takeIf { now - tokenIssuedAt < TOKEN_TTL_SECONDS }?.let { return it }
        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"ES256","kid":"$keyId"}""".toByteArray())
        val claims = enc.encodeToString("""{"iss":"$teamId","iat":$now}""".toByteArray())
        // P1363 biçimi JWT'nin istediği 64 baytlık R||S imzasını doğrudan verir (DER dönüşümü gerekmez).
        val signature = Signature.getInstance("SHA256withECDSAinP1363Format").apply {
            initSign(key)
            update("$header.$claims".toByteArray())
        }.sign()
        "$header.$claims.${enc.encodeToString(signature)}".also {
            token = it
            tokenIssuedAt = now
        }
    }

    private fun reasonOf(body: String): String? =
        runCatching { Json.parseToJsonElement(body).jsonObject["reason"]?.jsonPrimitive?.content }.getOrNull()

    companion object {
        private const val TOKEN_TTL_SECONDS = 50 * 60
        private val INVALID_TOKEN_REASONS = setOf("BadDeviceToken", "Unregistered", "DeviceTokenNotForTopic")

        /** .p8 dosyası (PKCS#8, PEM) → EC anahtarı. */
        fun readKey(file: Path): PrivateKey {
            val pem = Files.readString(file)
                .replace("-----BEGIN PRIVATE KEY-----", "").replace("-----END PRIVATE KEY-----", "").replace("\\s".toRegex(), "")
            return KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)))
        }
    }
}

/**
 * Cihazın platformuna göre sağlayıcı seçer: ör. iOS → APNs, diğerleri → FCM. Eşleşmeyen platformlar [fallback]'e gider.
 */
class PlatformRoutingPushSender(private val routes: Map<String, PushSender>, private val fallback: PushSender) : PushSender {
    override suspend fun send(messages: List<PushMessage>): Set<String> =
        messages.groupBy { routes[it.platform] ?: fallback }
            .flatMap { (sender, batch) -> sender.send(batch) }
            .toSet()
}
