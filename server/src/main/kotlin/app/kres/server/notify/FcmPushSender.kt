package app.kres.server.notify

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.slf4j.LoggerFactory
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * Firebase Cloud Messaging HTTP v1. Android'e doğrudan, iOS'a APNs üzerinden gider.
 * Ek kütüphane gerektirmez: servis hesabı JSON'undan OAuth token'ı kendisi alır.
 *
 *   PUSH_DRIVER=fcm
 *   FCM_CREDENTIALS_FILE=/run/secrets/firebase-service-account.json
 */
class FcmPushSender(credentialsFile: Path) : PushSender {
    private val log = LoggerFactory.getLogger(FcmPushSender::class.java)
    private val http = HttpClient.newHttpClient()
    private val account: JsonObject = Json.parseToJsonElement(Files.readString(credentialsFile)).jsonObject
    private val projectId = account.string("project_id")
    private val clientEmail = account.string("client_email")
    private val tokenUri = account["token_uri"]?.jsonPrimitive?.content ?: "https://oauth2.googleapis.com/token"
    private val privateKey = run {
        val pem = account.string("private_key")
            .replace("-----BEGIN PRIVATE KEY-----", "").replace("-----END PRIVATE KEY-----", "").replace("\\s".toRegex(), "")
        KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)))
    }

    private val mutex = Mutex()
    private var accessToken: String? = null
    private var accessTokenExpiresAt: Long = 0

    override suspend fun send(messages: List<PushMessage>): Set<String> {
        val bearer = token()
        val invalid = mutableSetOf<String>()
        withContext(Dispatchers.IO) {
            messages.forEach { m ->
                val payload = buildJsonObject {
                    putJsonObject("message") {
                        put("token", m.token)
                        putJsonObject("notification") { put("title", m.title); put("body", m.body) }
                        putJsonObject("data") { m.data.forEach { (k, v) -> put(k, v) } }
                    }
                }
                val response = http.send(
                    HttpRequest.newBuilder(URI("https://fcm.googleapis.com/v1/projects/$projectId/messages:send"))
                        .header("Authorization", "Bearer $bearer")
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(payload.toString()))
                        .build(),
                    HttpResponse.BodyHandlers.ofString(),
                )
                when {
                    response.statusCode() in 200..299 -> Unit
                    response.statusCode() == 404 || response.body().contains("UNREGISTERED") -> invalid += m.token
                    else -> log.warn("FCM {}: {}", response.statusCode(), response.body().take(300))
                }
            }
        }
        return invalid
    }

    private suspend fun token(): String = mutex.withLock {
        val nowSeconds = System.currentTimeMillis() / 1000
        accessToken?.takeIf { nowSeconds < accessTokenExpiresAt - 60 }?.let { return it }

        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray())
        val claims = enc.encodeToString(
            buildJsonObject {
                put("iss", clientEmail)
                put("scope", "https://www.googleapis.com/auth/firebase.messaging")
                put("aud", tokenUri)
                put("iat", nowSeconds)
                put("exp", nowSeconds + 3600)
            }.toString().toByteArray()
        )
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey)
            update("$header.$claims".toByteArray())
        }.sign()
        val assertion = "$header.$claims.${enc.encodeToString(signature)}"

        val form = "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", Charsets.UTF_8) +
            "&assertion=" + assertion
        val response = withContext(Dispatchers.IO) {
            http.send(
                HttpRequest.newBuilder(URI(tokenUri))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build(),
                HttpResponse.BodyHandlers.ofString(),
            )
        }
        check(response.statusCode() == 200) { "FCM erişim token'ı alınamadı: ${response.statusCode()} ${response.body().take(200)}" }
        val json = Json.parseToJsonElement(response.body()).jsonObject
        accessTokenExpiresAt = nowSeconds + (json["expires_in"]?.jsonPrimitive?.long ?: 3600)
        json.string("access_token").also { accessToken = it }
    }

    private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.content ?: error("Servis hesabı JSON'unda '$key' yok")
}
