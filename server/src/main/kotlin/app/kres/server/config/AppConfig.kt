package app.kres.server.config

import java.nio.file.Path
import java.nio.file.Paths

enum class AppEnv { LOCAL, PRODUCTION }
enum class DatabaseMode { EMBEDDED, EXTERNAL }
enum class StorageDriver { LOCAL, S3 }
enum class PushDriver { LOG, FCM }

/** SMS sağlayıcısı. NONE: SMS kanalı kapalı. LOG: yerel geliştirme, gönderilmez. */
enum class SmsDriver { NONE, LOG }

data class DatabaseConfig(
    val mode: DatabaseMode,
    val url: String,
    val user: String,
    val password: String,
    val embeddedPort: Int,
    val embeddedDataDir: Path,
    val maxPoolSize: Int,
)

data class S3Config(
    /** Cloudflare R2: https://<hesap-id>.r2.cloudflarestorage.com */
    val endpoint: String,
    /** R2 için "auto". */
    val region: String,
    val bucket: String,
    val accessKeyId: String,
    val secretAccessKey: String,
    /** R2 ve MinIO için true. */
    val pathStyle: Boolean,
)

data class StorageConfig(
    val driver: StorageDriver,
    val localDir: Path,
    val s3: S3Config?,
    /** Yükleme ve görüntüleme linklerinin geçerlilik süresi. */
    val urlTtlSeconds: Long,
    val maxUploadBytes: Long,
)

data class AuthConfig(
    val jwtSecret: String,
    val jwtIssuer: String,
    val tokenTtlDays: Long,
)

data class AppConfig(
    val env: AppEnv,
    val host: String,
    val port: Int,
    /** İstemcilerin sunucuya ulaştığı adres; imzalı yerel depolama linkleri ve davet linkleri bunu kullanır. */
    val publicBaseUrl: String,
    /** Davet linklerinin açılacağı web adresi. */
    val webBaseUrl: String,
    val corsOrigins: List<String>,
    val database: DatabaseConfig,
    val storage: StorageConfig,
    val auth: AuthConfig,
    val push: PushDriver,
    /** Firebase servis hesabı JSON dosyasının yolu (PUSH_DRIVER=fcm). */
    val fcmCredentialsFile: Path?,
    val mail: MailConfig = MailConfig(),
    val rateLimit: RateLimitConfig = RateLimitConfig(),
    val sms: SmsDriver = SmsDriver.NONE,
    /** Verilirse iOS cihazları doğrudan APNs'e gider; verilmezse iOS da [push] sağlayıcısından (FCM) gider. */
    val apns: ApnsConfig? = null,
    val seedDemoData: Boolean,
) {
    companion object {
        private const val DEV_JWT_SECRET = "yerel-gelistirme-icin-gizli-olmayan-anahtar-degistirin"

        /**
         * Tüm ayarlar ortam değişkenlerinden okunur. Yerel profilde her şeyin çalışan bir varsayılanı vardır;
         * canlı profilde gerekli değerler eksikse sunucu açılmaz (bkz. [validate]).
         * Tam liste ve açıklamalar: server/.env.example
         */
        fun fromEnv(env: Map<String, String> = System.getenv()): AppConfig {
            fun v(key: String): String? = env[key]?.takeIf { it.isNotBlank() }
            fun req(key: String, default: String): String = v(key) ?: default

            val appEnv = AppEnv.valueOf(req("APP_ENV", "local").uppercase())
            val local = appEnv == AppEnv.LOCAL
            val port = req("PORT", "8080").toInt()
            val dataDir = Paths.get(req("LOCAL_DATA_DIR", ".data")).toAbsolutePath()

            val dbMode = DatabaseMode.valueOf(req("DATABASE_MODE", if (local) "embedded" else "external").uppercase())
            val embeddedPort = req("EMBEDDED_DB_PORT", "54329").toInt()
            val database = DatabaseConfig(
                mode = dbMode,
                // Gömülü modda adres bellidir; dış veritabanında adres verilmezse boş kalır ve validate() uyarır.
                url = if (dbMode == DatabaseMode.EMBEDDED) "jdbc:postgresql://localhost:$embeddedPort/postgres" else req("DATABASE_URL", ""),
                user = req("DATABASE_USER", "postgres"),
                password = req("DATABASE_PASSWORD", if (dbMode == DatabaseMode.EMBEDDED) "postgres" else ""),
                embeddedPort = embeddedPort,
                embeddedDataDir = dataDir.resolve("postgres"),
                maxPoolSize = req("DATABASE_POOL_SIZE", "10").toInt(),
            )

            val storageDriver = StorageDriver.valueOf(req("STORAGE_DRIVER", "local").uppercase())
            val s3 = if (storageDriver == StorageDriver.S3) S3Config(
                endpoint = req("S3_ENDPOINT", ""),
                region = req("S3_REGION", "auto"),
                bucket = req("S3_BUCKET", ""),
                accessKeyId = req("S3_ACCESS_KEY_ID", ""),
                secretAccessKey = req("S3_SECRET_ACCESS_KEY", ""),
                pathStyle = req("S3_PATH_STYLE", "true").toBoolean(),
            ) else null

            val publicBaseUrl = req("PUBLIC_BASE_URL", "http://localhost:$port").trimEnd('/')
            return AppConfig(
                env = appEnv,
                host = req("HOST", "0.0.0.0"),
                port = port,
                publicBaseUrl = publicBaseUrl,
                webBaseUrl = req("WEB_BASE_URL", "http://localhost:3000").trimEnd('/'),
                corsOrigins = req("CORS_ORIGINS", if (local) "http://localhost:3000" else "")
                    .split(',').map { it.trim() }.filter { it.isNotEmpty() },
                database = database,
                storage = StorageConfig(
                    driver = storageDriver,
                    localDir = dataDir.resolve("storage"),
                    s3 = s3,
                    urlTtlSeconds = req("STORAGE_URL_TTL_SECONDS", "900").toLong(),
                    maxUploadBytes = req("STORAGE_MAX_UPLOAD_MB", "200").toLong() * 1024 * 1024,
                ),
                auth = AuthConfig(
                    jwtSecret = req("JWT_SECRET", if (local) DEV_JWT_SECRET else ""),
                    jwtIssuer = req("JWT_ISSUER", "kres"),
                    tokenTtlDays = req("TOKEN_TTL_DAYS", "30").toLong(),
                ),
                push = PushDriver.valueOf(req("PUSH_DRIVER", "log").uppercase()),
                fcmCredentialsFile = v("FCM_CREDENTIALS_FILE")?.let { Paths.get(it) },
                mail = MailConfig(
                    driver = MailDriver.valueOf(req("MAIL_DRIVER", "log").uppercase()),
                    from = req("MAIL_FROM", ""),
                    resendApiKey = req("RESEND_API_KEY", ""),
                ),
                rateLimit = RateLimitConfig(
                    enabled = req("RATE_LIMIT_ENABLED", "true").toBoolean(),
                    standardPerMinute = req("RATE_LIMIT_STANDARD_PER_MINUTE", "600").toInt(),
                    publicPerMinute = req("RATE_LIMIT_PUBLIC_PER_MINUTE", "120").toInt(),
                    sensitivePerMinute = req("RATE_LIMIT_SENSITIVE_PER_MINUTE", "20").toInt(),
                    bulkPerMinute = req("RATE_LIMIT_BULK_PER_MINUTE", "10").toInt(),
                    contactPerHour = req("RATE_LIMIT_CONTACT_PER_HOUR", "5").toInt(),
                    trustedProxies = req("RATE_LIMIT_TRUSTED_PROXIES", "").split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
                ),
                sms = SmsDriver.valueOf(req("SMS_DRIVER", if (local) "log" else "none").uppercase()),
                apns = v("APNS_KEY_FILE")?.let {
                    ApnsConfig(
                        keyFile = Paths.get(it),
                        keyId = req("APNS_KEY_ID", ""),
                        teamId = req("APNS_TEAM_ID", ""),
                        topic = req("APNS_TOPIC", ""),
                        sandbox = req("APNS_SANDBOX", "false").toBoolean(),
                    )
                },
                seedDemoData = req("SEED_DEMO_DATA", if (local) "true" else "false").toBoolean(),
            ).also { it.validate() }
        }
    }

    /** Canlıya yanlış ayarla çıkmayı engeller: sorunları toplar ve sunucuyu başlatmaz. */
    fun validate() {
        val problems = buildList {
            if (auth.jwtSecret.length < 32) add("JWT_SECRET en az 32 karakter olmalı")
            if (database.mode == DatabaseMode.EXTERNAL && database.url.isBlank())
                add("DATABASE_MODE=external için DATABASE_URL gerekli (ör. jdbc:postgresql://sunucu:5432/kres)")
            if (mail.driver == MailDriver.RESEND && (mail.from.isBlank() || mail.resendApiKey.isBlank()))
                add("MAIL_DRIVER=resend için MAIL_FROM ve RESEND_API_KEY gerekli")
            if (storage.driver == StorageDriver.S3) {
                val s = storage.s3
                if (s == null || s.endpoint.isBlank() || s.bucket.isBlank() || s.accessKeyId.isBlank() || s.secretAccessKey.isBlank())
                    add("STORAGE_DRIVER=s3 için S3_ENDPOINT, S3_BUCKET, S3_ACCESS_KEY_ID, S3_SECRET_ACCESS_KEY gerekli")
            }
            if (push == PushDriver.FCM && (fcmCredentialsFile == null || !java.nio.file.Files.isReadable(fcmCredentialsFile)))
                add("PUSH_DRIVER=fcm için okunabilir bir FCM_CREDENTIALS_FILE gerekli")
            apns?.let { a ->
                if (!java.nio.file.Files.isReadable(a.keyFile)) add("APNS_KEY_FILE okunamıyor: ${a.keyFile}")
                if (a.keyId.isBlank() || a.teamId.isBlank() || a.topic.isBlank()) add("APNS_KEY_FILE için APNS_KEY_ID, APNS_TEAM_ID ve APNS_TOPIC gerekli")
            }
            if (env == AppEnv.PRODUCTION) {
                if (auth.jwtSecret == DEV_JWT_SECRET) add("Canlıda yerel JWT_SECRET kullanılamaz")
                if (seedDemoData) add("Canlıda SEED_DEMO_DATA=true olamaz: demo verisi yalnızca yerelde yüklenir")
                if (database.mode == DatabaseMode.EMBEDDED) add("Canlıda DATABASE_MODE=embedded olamaz; DATABASE_URL ile PostgreSQL verin")
                if (storage.driver == StorageDriver.LOCAL) add("Canlıda STORAGE_DRIVER=s3 olmalı (ör. Cloudflare R2)")
                if (!publicBaseUrl.startsWith("https://")) add("Canlıda PUBLIC_BASE_URL https:// ile başlamalı")
                if (push == PushDriver.LOG) add("Canlıda PUSH_DRIVER=fcm olmalı")
                if (!webBaseUrl.startsWith("https://")) add("Canlıda WEB_BASE_URL https:// ile başlamalı (davet ve şifre linkleri buraya gider)")
                if (corsOrigins.isEmpty()) add("Canlıda CORS_ORIGINS web adresini içermeli (web'den doğrudan medya yükleme)")
                if (corsOrigins.any { !it.startsWith("https://") }) add("Canlıda CORS_ORIGINS adresleri https:// ile başlamalı")
                if (!rateLimit.enabled) add("Canlıda RATE_LIMIT_ENABLED=false olamaz")
                if (rateLimit.trustedProxies.isEmpty()) add("Canlıda RATE_LIMIT_TRUSTED_PROXIES web ara katmanının adresini içermeli; yoksa bütün ziyaretçiler tek adresten görünür ve giriş ile iletişim formu sınırı herkesi birlikte kilitler")
                if (sms == SmsDriver.LOG) add("Canlıda SMS_DRIVER=log olamaz: SMS gönderilmiş gibi görünür; sağlayıcı yoksa none bırakın")
            }
        }
        require(problems.isEmpty()) { "Yapılandırma hatalı:\n - " + problems.joinToString("\n - ") }
    }

}

/**
 * İstek sınırları (dakikada, sınıf başına; bkz. server/core/RateLimit.kt). Oturumlu isteklerde kullanıcı,
 * oturumsuzlarda istemci adresi başına sayılır. Web ara katmanı gibi vekillerin adresleri [trustedProxies]'e yazılır;
 * yalnızca onlardan gelen isteklerde X-Forwarded-For'a güvenilir.
 */
data class RateLimitConfig(
    val enabled: Boolean = true,
    val standardPerMinute: Int = 600,
    val publicPerMinute: Int = 120,
    val sensitivePerMinute: Int = 20,
    val bulkPerMinute: Int = 10,
    /** Tanıtım sitesindeki iletişim formu: istemci adresi başına saatte en çok bu kadar talep (RATE_LIMIT_ENABLED'dan bağımsız). */
    val contactPerHour: Int = 5,
    val trustedProxies: Set<String> = emptySet(),
)

enum class MailDriver { LOG, RESEND }

/** Otomatik e-posta (şifre linkleri, kurum uyarıları). Varsayılan: gönderme, günlüğe yaz. */
data class MailConfig(
    val driver: MailDriver = MailDriver.LOG,
    val from: String = "",
    val resendApiKey: String = "",
)

/** APNs belirteç (.p8) ayarları; bkz. [app.kres.server.notify.ApnsPushSender]. */
data class ApnsConfig(val keyFile: Path, val keyId: String, val teamId: String, val topic: String, val sandbox: Boolean)
