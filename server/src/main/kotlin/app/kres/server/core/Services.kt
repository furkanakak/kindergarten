package app.kres.server.core

import app.kres.server.auth.JwtService
import app.kres.server.auth.LoginThrottle
import app.kres.server.config.AppConfig
import app.kres.server.notify.LogMailer
import app.kres.server.notify.MailOutbox
import app.kres.server.notify.Notifier
import app.kres.server.notify.SmsSender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import app.kres.server.storage.ObjectStorage

/** Özellik işleyicilerinin ihtiyaç duyduğu ortak servisler. Testlerde sahteleri verilebilir. */
class Services(
    val config: AppConfig,
    val clock: AppClock,
    val storage: ObjectStorage,
    val notifier: Notifier,
    val jwt: JwtService,
    val loginThrottle: LoginThrottle = LoginThrottle(clock),
    val mail: MailOutbox = MailOutbox(LogMailer(), CoroutineScope(SupervisorJob() + Dispatchers.IO)),
    val rateLimiter: RateLimiter = RateLimiter(config.rateLimit, clock),
    /** SMS kanalı; null ise kapalı (SMS_DRIVER=none). */
    val sms: SmsSender? = null,
    /** Tanıtım sitesindeki iletişim formunun adres başına saatlik sınırı. */
    val contactThrottle: ContactThrottle = ContactThrottle(clock, config.rateLimit.contactPerHour),
)
