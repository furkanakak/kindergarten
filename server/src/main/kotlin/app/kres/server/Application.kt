package app.kres.server

import app.kres.server.auth.JwtService
import app.kres.server.auth.UserPrincipal
import app.kres.server.config.AppConfig
import app.kres.server.config.PushDriver
import app.kres.server.config.StorageDriver
import app.kres.server.core.*
import app.kres.server.db.DatabaseFactory
import app.kres.server.features.*
import app.kres.server.notify.FcmPushSender
import app.kres.server.notify.LogPushSender
import app.kres.server.notify.Notifier
import app.kres.server.openapi.OpenApi
import app.kres.server.seed.DemoSeeder
import app.kres.server.storage.LocalObjectStorage
import app.kres.server.storage.ObjectStorage
import app.kres.server.storage.S3ObjectStorage
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.Role
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.*
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.autohead.AutoHeadResponse
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.defaultheaders.DefaultHeaders
import io.ktor.server.plugins.partialcontent.PartialContent
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.path
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import org.slf4j.event.Level
import java.util.TimeZone
import java.util.UUID

private val serverLog = LoggerFactory.getLogger("app.kres.server")

/**
 * Sunucunun giriş noktası. Neyin nereye bağlanacağına (gömülü ya da dış veritabanı, yerel disk ya da
 * Cloudflare R2, günlük ya da FCM) yalnızca ortam değişkenleri karar verir; kod her ortamda aynıdır.
 */
fun main() {
    // Tüm zaman damgaları UTC saklanır; "bugün" hesabı kurumun saat dilimiyle yapılır.
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    val config = AppConfig.fromEnv()
    serverLog.info("Ortam: {}, veritabanı: {}, depolama: {}, bildirim: {}", config.env, config.database.mode, config.storage.driver, config.push)

    val database = DatabaseFactory(config.database)
    database.start()
    val services = createServices(config)

    if (config.seedDemoData) runBlocking { DemoSeeder(services).seedIfEmpty() }

    embeddedServer(Netty, port = config.port, host = config.host) {
        kresModule(services)
        monitor.subscribe(ApplicationStopped) {
            (services.storage as? AutoCloseable)?.close()
            database.close()
        }
    }.start(wait = true)
}

fun createServices(config: AppConfig, clock: AppClock = SystemClock): Services {
    val storage: ObjectStorage = when (config.storage.driver) {
        StorageDriver.LOCAL -> LocalObjectStorage(
            root = config.storage.localDir,
            publicBaseUrl = config.publicBaseUrl,
            secret = config.auth.jwtSecret,
            ttlSeconds = config.storage.urlTtlSeconds,
            maxUploadBytes = config.storage.maxUploadBytes,
            clock = clock,
        )
        StorageDriver.S3 -> S3ObjectStorage(config.storage.s3!!, config.storage.urlTtlSeconds)
    }
    val push = when (config.push) {
        PushDriver.LOG -> LogPushSender()
        PushDriver.FCM -> FcmPushSender(config.fcmCredentialsFile!!)
    }
    return Services(config, clock, storage, Notifier(push, clock), JwtService(config.auth))
}

/** Ktor uygulaması. Testler de bunu kullanır. */
fun Application.kresModule(s: Services) {
    install(DefaultHeaders) { header("X-Content-Type-Options", "nosniff") }
    install(CallLogging) {
        level = Level.INFO
        filter { it.request.path().startsWith("/api") }
    }
    install(PartialContent)   // Video oynatıcıların ileri sarabilmesi için (yerel depolama)
    install(AutoHeadResponse)
    if (s.config.corsOrigins.isNotEmpty()) install(CORS) {
        s.config.corsOrigins.forEach { origin ->
            val (scheme, host) = origin.split("://", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            allowHost(host, schemes = listOf(scheme))
        }
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.ContentType)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Delete)
    }
    install(StatusPages) {
        exception<ApiException> { call, e ->
            call.respondText(ApiJson.encodeToString(ErrorResponse.serializer(), ErrorResponse(e.code, e.message)), ContentType.Application.Json, e.status)
        }
        exception<Throwable> { call, e ->
            serverLog.error("Beklenmeyen hata: {} {}", call.request.local.method.value, call.request.path(), e)
            call.respondText(
                ApiJson.encodeToString(ErrorResponse.serializer(), ErrorResponse("internal", "Beklenmeyen bir hata oluştu")),
                ContentType.Application.Json, HttpStatusCode.InternalServerError,
            )
        }
    }
    install(Authentication) {
        jwt(AUTH_JWT) {
            verifier(s.jwt.verifier)
            validate { credential ->
                val p = credential.payload
                runCatching {
                    UserPrincipal(UUID.fromString(p.subject), UUID.fromString(p.getClaim("org").asString()), Role.valueOf(p.getClaim("role").asString()))
                }.getOrNull()
            }
            challenge { _, _ ->
                call.respondText(
                    ApiJson.encodeToString(ErrorResponse.serializer(), ErrorResponse("unauthorized", "Oturumunuzun süresi doldu, yeniden giriş yapın")),
                    ContentType.Application.Json, HttpStatusCode.Unauthorized,
                )
            }
        }
    }

    val registry = ApiRegistry().apply {
        authFeature(s)
        settingsFeature(s)
        dailyFeature(s)
        mediaFeature(s)
        communityFeature(s)
        messagesFeature(s)
        feesFeature(s)
        notificationsFeature(s)
        verifyComplete()
    }

    val openApi = ApiJson.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), OpenApi.document(s.config.publicBaseUrl))
    routing {
        get("/health") { call.respondText("""{"status":"ok"}""", ContentType.Application.Json) }
        get("/openapi.json") { call.respondText(openApi, ContentType.Application.Json) }
        (s.storage as? LocalObjectStorage)?.routes(this)
        registry.install(this, AUTH_JWT)
    }
}

private const val AUTH_JWT = "jwt"
