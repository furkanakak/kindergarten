package app.kres.server.core

import app.kres.server.auth.JwtService
import app.kres.server.auth.LoginThrottle
import app.kres.server.config.AppConfig
import app.kres.server.notify.Notifier
import app.kres.server.storage.ObjectStorage

/** Özellik işleyicilerinin ihtiyaç duyduğu ortak servisler. Testlerde sahteleri verilebilir. */
class Services(
    val config: AppConfig,
    val clock: AppClock,
    val storage: ObjectStorage,
    val notifier: Notifier,
    val jwt: JwtService,
    val loginThrottle: LoginThrottle = LoginThrottle(clock),
)
