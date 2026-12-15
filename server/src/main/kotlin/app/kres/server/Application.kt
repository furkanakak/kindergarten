package app.kres.server

import app.kres.server.auth.JwtService
import app.kres.server.config.AppConfig
import app.kres.server.config.AppEnv
import app.kres.server.config.MailDriver
import app.kres.server.config.PushDriver
import app.kres.server.config.SmsDriver
import app.kres.server.config.StorageDriver
import app.kres.server.core.*
import app.kres.server.db.DatabaseFactory
import app.kres.server.db.dbQuery
import app.kres.server.features.*
import app.kres.server.notify.ApnsPushSender
import app.kres.server.notify.FcmPushSender
import app.kres.server.notify.PlatformRoutingPushSender
import app.kres.server.notify.LogMailer
import app.kres.server.notify.LogPushSender
import app.kres.server.notify.MailOutbox
import app.kres.server.notify.Mailer
import app.kres.server.notify.ResendMailer
import app.kres.server.notify.Notifier
import app.kres.server.notify.LogSmsSender
import app.kres.server.notify.SmsSender
import app.kres.server.openapi.OpenApi
import app.kres.server.seed.DemoSeeder
import app.kres.server.features.FeeScheduler
import app.kres.server.storage.LocalObjectStorage
import app.kres.server.storage.ObjectStorage
import app.kres.server.storage.S3ObjectStorage
import app.kres.shared.model.ErrorResponse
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
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.time.Duration.Companion.hours
import org.slf4j.LoggerFactory
import org.slf4j.event.Level
import java.util.TimeZone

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
        // Saatlik işler (açılışta da hemen çalışır): deneme bitişi, uyarılar ve zamanı gelen kalıcı silmeler; yarım kalan
        // yüklemeler ve saklama süresi dolan kayıtların temizliği; ayın aidat borçlarının yazılması; kurumların platforma
        // ödeme dönemlerinin açılması. Biri hata verse de diğeri çalışır.
        launch {
            val jobs = listOf<Pair<String, suspend () -> Unit>>(
                "Yaşam döngüsü" to { LifecycleJob(services).runOnce() },
                "Bakım" to { MaintenanceJob(services).runOnce() },
                "Aylık aidat" to { FeeScheduler(services).runOnce() },
                "Platform ödeme dönemleri" to { dbQuery { PlatformBilling.ensurePeriods(services.clock.now()) } },
            )
            while (isActive) {
                for ((name, job) in jobs) {
                    try {
                        job()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        serverLog.error("$name işi başarısız", e)
                    }
                }
                delay(1.hours)
            }
        }
        monitor.subscribe(ApplicationStopped) {
            (services.storage as? AutoCloseable)?.close()
            database.close()
        }
    }.start(wait = true)
}

fun createServices(
    config: AppConfig,
    clock: AppClock = SystemClock,
    mailer: Mailer? = null,
    mailScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    smsSender: SmsSender? = null,
): Services {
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
    val base = when (config.push) {
        PushDriver.LOG -> LogPushSender()
        PushDriver.FCM -> FcmPushSender(config.fcmCredentialsFile!!)
    }
    val push = config.apns?.let { a ->
        val apns = ApnsPushSender(ApnsPushSender.readKey(a.keyFile), a.keyId, a.teamId, a.topic, a.sandbox)
        PlatformRoutingPushSender(mapOf("ios" to apns), fallback = base)
    } ?: base
    val mail = mailer ?: when (config.mail.driver) {
        MailDriver.LOG -> LogMailer()
        MailDriver.RESEND -> ResendMailer(config.mail.resendApiKey, config.mail.from)
    }
    val sms = smsSender ?: when (config.sms) {
        SmsDriver.NONE -> null
        SmsDriver.LOG -> LogSmsSender(showText = config.env == AppEnv.LOCAL)
    }
    return Services(config, clock, storage, Notifier(push, clock), JwtService(config.auth), mail = MailOutbox(mail, mailScope), sms = sms)
}

/** Ktor uygulaması. Testler de bunu kullanır. */
fun Application.kresModule(s: Services) {
    install(DefaultHeaders) { header("X-Content-Type-Options", "nosniff") }
    install(CallLogging) {
        level = Level.INFO
        filter { it.request.path().startsWith("/api") }
        // Adresteki şifre linki token'ı ve davet kodu günlüğe yazılmaz (bkz. LogRedaction).
        format { call -> "${call.response.status()}: ${call.request.httpMethod.value} - ${LogRedaction.path(call.request.path())}" }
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
            e.headers.forEach { (name, value) -> call.response.headers.append(name, value) }
            call.respondText(ApiJson.encodeToString(ErrorResponse.serializer(), ErrorResponse(e.code, e.message)), ContentType.Application.Json, e.status)
        }
        exception<Throwable> { call, e ->
            // Eşzamanlı iki istek aynı benzersiz kaydı açmaya çalıştı (ör. aynı e-postayla iki kayıt): 500 değil 409.
            if (generateSequence(e) { it.cause }.any { it is java.sql.SQLException && it.sqlState == "23505" }) {
                call.respondText(
                    ApiJson.encodeToString(ErrorResponse.serializer(), ErrorResponse("conflict", "Bu kayıt az önce başka bir istekle oluşturuldu; yeniden deneyin")),
                    ContentType.Application.Json, HttpStatusCode.Conflict,
                )
                return@exception
            }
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
            // Kurum ya da platform kimliği; oturumun iptal edilmediği her istekte ApiRegistry'de denetlenir.
            validate { credential -> s.jwt.principalOf(credential.payload) }
            challenge { _, _ ->
                call.respondText(
                    ApiJson.encodeToString(ErrorResponse.serializer(), ErrorResponse("unauthorized", "Oturumunuzun süresi doldu, yeniden giriş yapın")),
                    ContentType.Application.Json, HttpStatusCode.Unauthorized,
                )
            }
        }
    }

    val registry = ApiRegistry(s.clock, s.rateLimiter, s.config.rateLimit.trustedProxies).apply {
        authFeature(s)
        accountsFeature(s)
        emailChangeFeature(s)
        settingsFeature(s)
        guardiansFeature(s)
        contextsFeature(s)
    invitesFeature(s)
        dailyFeature(s)
        mediaFeature(s)
        sharingFeature(s)
        composerFeature(s)
        imagesFeature(s)
        communityFeature(s)
        announcementReadsFeature(s)
        lessonPlanFeature(s)
        messagesFeature(s)
        platformInboxFeature(s)
        feesFeature(s)
        notificationsFeature(s)
        vaccinationsFeature(s)
        transportFeature(s)
        childCareFeature(s)
        preRegistrationFeature(s)
        developmentReportsFeature(s)
        textsFeature(s)
        platformFeature(s)
        platformMessagesFeature(s)
        contactRequestsFeature(s)
        homeworkFeature(s)
        meetingsFeature(s)
        lifecycleFeature(s)
        verifyComplete()
    }

    val openApi = ApiJson.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), OpenApi.document(s.config.publicBaseUrl))
    routing {
        // Yük dengeleyici ve konteyner sağlık denetimi: veritabanına ulaşılamıyorsa 503 döner.
        get("/health") {
            val databaseUp = runCatching { dbQuery { exec("SELECT 1") { it.next() } } }.getOrNull() == true
            call.respondText(
                if (databaseUp) """{"status":"ok"}""" else """{"status":"database_unavailable"}""",
                ContentType.Application.Json,
                if (databaseUp) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable,
            )
        }
        get("/openapi.json") { call.respondText(openApi, ContentType.Application.Json) }
        (s.storage as? LocalObjectStorage)?.routes(this)
        registry.install(this, AUTH_JWT)
    }
}

private const val AUTH_JWT = "jwt"
