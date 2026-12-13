package app.kres.server

import app.kres.server.config.AppConfig
import app.kres.server.core.ApiJson
import app.kres.server.core.Services
import app.kres.server.db.DatabaseFactory
import app.kres.server.seed.DemoData
import app.kres.server.seed.DemoSeeder
import app.kres.shared.model.LoginRequest
import app.kres.shared.model.AuthResponse
import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import java.nio.file.Files

/**
 * Testlerin hepsi tek bir sunucu kurulumunu paylaşır: geçici klasörde gömülü PostgreSQL açılır,
 * şema Flyway ile kurulur ve demo kreş yüklenir. Böylece testler gerçek veriye karşı çalışır.
 */
object TestServer {
    val services: Services by lazy {
        val dir = Files.createTempDirectory("kres-test")
        val config = AppConfig.fromEnv(
            mapOf(
                "APP_ENV" to "local",
                "LOCAL_DATA_DIR" to dir.toString(),
                "EMBEDDED_DB_PORT" to "54339", // Yerelde çalışan sunucuyla (54329) çakışmasın.
            )
        )
        val database = DatabaseFactory(config.database)
        database.start()
        Runtime.getRuntime().addShutdownHook(Thread { database.close(); dir.toFile().deleteRecursively() })
        createServices(config).also { runBlocking { DemoSeeder(it).seedIfEmpty() } }
    }

    /** Ktor'un bellek içi test sunucusunda [block]'u çalıştırır. */
    fun run(block: suspend ApiClient.() -> Unit) = testApplication {
        application { kresModule(services) }
        ApiClient(client).block()
    }
}

/** Testlerde kısa ve okunur istek yazmak için ince bir yardımcı. */
class ApiClient(private val http: HttpClient) {
    suspend fun login(email: String): String {
        val response = http.post("/api/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(ApiJson.encodeToString(LoginRequest.serializer(), LoginRequest(email, DemoData.PASSWORD)))
        }
        check(response.status.value == 200) { "Giriş başarısız: $email → ${response.bodyAsText()}" }
        return ApiJson.decodeFromString(AuthResponse.serializer(), response.bodyAsText()).token
    }

    suspend fun get(path: String, token: String): HttpResponse = http.get(path) { bearerAuth(token) }

    suspend fun send(method: String, path: String, token: String, json: String): HttpResponse = http.request(path) {
        this.method = io.ktor.http.HttpMethod.parse(method)
        bearerAuth(token)
        contentType(ContentType.Application.Json)
        setBody(json)
    }

    suspend fun json(response: HttpResponse): JsonElement = ApiJson.parseToJsonElement(response.bodyAsText())
}
