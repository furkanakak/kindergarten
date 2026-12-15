package app.kres.server

import app.kres.server.config.AppConfig
import app.kres.server.core.ApiJson
import app.kres.server.core.AppClock
import app.kres.server.core.Services
import app.kres.server.db.DatabaseFactory
import app.kres.server.seed.DemoData
import app.kres.server.seed.DemoSeeder
import app.kres.shared.model.LoginRequest
import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import app.kres.server.notify.EmailMessage
import app.kres.server.notify.Mailer
import app.kres.server.notify.SmsMessage
import app.kres.server.notify.SmsSender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
                // Boş bir port: yerelde çalışan sunucuyla (54329) ve aynı anda başka bir çalışma kopyasında koşan
                // testlerle çakışmasın (sabit port, iki test sürecini aynı veritabanına bağlıyordu).
                "EMBEDDED_DB_PORT" to java.net.ServerSocket(0).use { it.localPort }.toString(),
                // Testler aynı adresten yüzlerce giriş yapar; sınır kendi testinde ayrı sunucuyla denenir (RateLimitTest).
                "RATE_LIMIT_ENABLED" to "false",
                // İletişim formu sınırı RATE_LIMIT_ENABLED'dan bağımsızdır; kendi testinde ayrı sunucuyla denenir (ContactRequestsTest).
                "RATE_LIMIT_CONTACT_PER_HOUR" to "1000",
            )
        )
        val database = DatabaseFactory(config.database)
        database.start()
        Runtime.getRuntime().addShutdownHook(Thread { database.close(); dir.toFile().deleteRecursively() })
        createServices(config, mailer = mails, mailScope = CoroutineScope(Dispatchers.Unconfined), smsSender = sms)
            .also { runBlocking { DemoSeeder(it).seedIfEmpty() } }
    }

    /** Gönderilen e-postalar (testler gönderilmesi gerekeni buradan denetler). */
    val mails = RecordingMailer()

    /** [email] adresine giden son şifre linkindeki token (platformun ürettiği linkler yalnızca e-postayla gider). */
    fun mailedPasswordToken(email: String): String =
        Regex("/sifre/(\\S+)").find(mails.to(email).last { "/sifre/" in it.text }.text)!!.groupValues[1]

    /** Gönderilen SMS'ler (sağlayıcı yok; testler içeriği buradan denetler). */
    val sms = RecordingSms()

    /**
     * Ktor'un bellek içi test sunucusunda [block]'u çalıştırır. Paylaşılan kurulum (gömülü PostgreSQL, şema, demo
     * kreş) `testApplication`'dan önce yapılır: yoksa ilk testin 1 dakikalık süre sınırına sayılır ve yavaş
     * makinede ilk test zaman aşımına düşer.
     */
    fun run(block: suspend ApiClient.() -> Unit) {
        val services = services
        testApplication {
            application { kresModule(services) }
            ApiClient(client).block()
        }
    }

    /**
     * [run] gibi; ama sunucu saati [clock]'tan okunur (ör. gün sınırı testleri). Veritabanı ve diğer servisler
     * paylaşılır. Giriş tokenı gerçek saatle doğrulandığı için saat son birkaç güne kurulmalıdır.
     */
    fun runAt(clock: AppClock, block: suspend ApiClient.() -> Unit) {
        // Veritabanı kurulumu testin bir dakikalık süresine sayılmasın diye önce yapılır.
        val base = services
        val timed = Services(base.config, clock, base.storage, base.notifier, base.jwt, base.loginThrottle, base.mail, base.rateLimiter, base.sms)
        testApplication {
            application { kresModule(timed) }
            ApiClient(client).block()
        }
    }
}

/** Testlerde kısa ve okunur istek yazmak için ince bir yardımcı. */
class ApiClient(private val http: HttpClient) {
    /** Demo kurum kullanıcısı olarak girer; token döner. */
    suspend fun login(email: String): String = loginWith(email, DemoData.PASSWORD)

    suspend fun loginWith(email: String, password: String, path: String = "/api/auth/login"): String {
        val response = http.post(path) {
            contentType(ContentType.Application.Json)
            setBody(ApiJson.encodeToString(LoginRequest.serializer(), LoginRequest(email, password)))
        }
        check(response.status.value == 200) { "Giriş başarısız: $email → ${response.bodyAsText()}" }
        return ApiJson.parseToJsonElement(response.bodyAsText()).jsonObject.getValue("token").jsonPrimitive.content
    }

    /** Platform Yönetimi hesabıyla girer. */
    suspend fun platformLogin(email: String): String = loginWith(email, DemoData.PASSWORD, "/api/platform/auth/login")

    /** [token] boşsa oturumsuz istek. */
    suspend fun get(path: String, token: String): HttpResponse = http.get(path) { if (token.isNotEmpty()) bearerAuth(token) }

    suspend fun send(method: String, path: String, token: String, json: String): HttpResponse = http.request(path) {
        this.method = io.ktor.http.HttpMethod.parse(method)
        if (token.isNotEmpty()) bearerAuth(token)
        contentType(ContentType.Application.Json)
        setBody(json)
    }

    /** Süreli indirme linkinden dosyayı indirir (yerel depolama; adresin yalnızca yolu kullanılır). */
    suspend fun download(url: String): ByteArray =
        http.get(java.net.URI(url).let { it.rawPath + "?" + it.rawQuery }).let { response ->
            check(response.status.value == 200) { "İndirme başarısız: ${response.status}" }
            response.readRawBytes()
        }

    /** Süreli indirme linkinin yalnızca durum kodu (ör. dosya silindi mi). */
    suspend fun getRaw(url: String): Int =
        http.get(java.net.URI(url).let { it.rawPath + "?" + it.rawQuery }).status.value

    /** Süreli yükleme linkine ham dosya gönderir (yerel depolama; adresin yalnızca yolu kullanılır). */
    suspend fun upload(url: String, headers: Map<String, String>, bytes: ByteArray): HttpResponse =
        http.request(java.net.URI(url).let { it.rawPath + "?" + it.rawQuery }) {
            method = io.ktor.http.HttpMethod.Put
            headers.forEach { (name, value) -> if (!name.equals("Content-Type", true)) header(name, value) }
            contentType(ContentType.parse(headers["Content-Type"] ?: "application/octet-stream"))
            setBody(bytes)
        }

    suspend fun json(response: HttpResponse): JsonElement = ApiJson.parseToJsonElement(response.bodyAsText())

    /** Müdürün [participantId] için velinin numarasına bağlı davet açması; davet kodunu döner. */
    suspend fun invite(token: String, participantId: String, relation: String, phone: String = nextPhone()): String {
        val r = send("POST", "/api/invites", token, """{"participantId":"$participantId","relation":"$relation","phone":"$phone"}""")
        check(r.status.value == 200) { "Davet açılamadı: ${r.bodyAsText()}" }
        return ApiJson.parseToJsonElement(r.bodyAsText()).jsonObject.getValue("code").jsonPrimitive.content
    }

    /** Davetteki numaraya doğrulama kodu ister ve (test SMS kutusundan) okur. */
    suspend fun phoneCode(inviteCode: String): String {
        val r = send("POST", "/api/auth/invites/$inviteCode/phone-code", "", "{}")
        check(r.status.value == 200) { "Kod gönderilemedi: ${r.bodyAsText()}" }
        return lastSmsCode()
    }

    /** Test SMS kutusundaki son doğrulama kodu. */
    fun lastSmsCode(): String =
        TestServer.sms.all().last { it.text.startsWith("Doğrulama kodunuz") }.text.filter(Char::isDigit).take(6)

    companion object {
        private val phones = java.util.concurrent.atomic.AtomicLong(System.nanoTime() % 1_000_000)

        /** Her çağrıda farklı bir test cep numarası (+90 555 ...). */
        fun nextPhone(): String = "+90555" + (phones.incrementAndGet() % 10_000_000).toString().padStart(7, '0')
    }
}

/** Gönderilecek SMS'leri bellekte toplar. */
class RecordingSms : SmsSender {
    private val sent = java.util.concurrent.CopyOnWriteArrayList<SmsMessage>()
    override suspend fun send(messages: List<SmsMessage>): Set<String> { sent += messages; return emptySet() }
    fun all(): List<SmsMessage> = sent.toList()
}

/** Gönderilecek e-postaları bellekte toplar. */
class RecordingMailer : Mailer {
    private val sent = java.util.concurrent.CopyOnWriteArrayList<EmailMessage>()
    override suspend fun send(message: EmailMessage) { sent += message }
    fun to(address: String): List<EmailMessage> = sent.filter { it.to == address }
    fun all(): List<EmailMessage> = sent.toList()
}
