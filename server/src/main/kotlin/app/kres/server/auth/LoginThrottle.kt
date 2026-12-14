package app.kres.server.auth

import app.kres.server.core.ApiException
import app.kres.server.core.AppClock
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Hesap başına başarısız giriş sınırı (şifre denemeye karşı). Pencere içinde [maxFailures] hatalı denemeden
 * sonra o hesap için giriş [window] dolana kadar reddedilir; doğru şifre sayacı sıfırlar.
 *
 * Anahtar IP değil e-postadır: web girişleri BFF üzerinden tek adresten gelir, IP sınırı herkesi birlikte keserdi.
 * Sayaç bu sunucunun belleğindedir; birden çok sunucuya geçilince [AttemptStore] paylaşımlı bir depoyla değiştirilir.
 */
class LoginThrottle(
    private val clock: AppClock,
    private val store: AttemptStore = InMemoryAttemptStore(),
    private val maxFailures: Int = 10,
    private val window: Duration = 15.minutes,
) {
    /** Hesap kilitliyse 429 fırlatır. Şifre denetlenmeden önce çağrılır. */
    fun ensureAllowed(key: String) {
        val attempts = store.get(key) ?: return
        if (clock.now() - attempts.firstAt >= window) {
            store.clear(key)
            return
        }
        if (attempts.failures >= maxFailures) {
            throw ApiException(
                HttpStatusCode.TooManyRequests,
                "too_many_attempts",
                "Çok fazla hatalı deneme yapıldı. ${window.inWholeMinutes} dakika sonra yeniden deneyin.",
            )
        }
    }

    fun failed(key: String) {
        val now = clock.now()
        store.update(key) { old ->
            if (old == null || now - old.firstAt >= window) Attempts(1, now) else old.copy(failures = old.failures + 1)
        }
    }

    fun succeeded(key: String) = store.clear(key)

    companion object {
        fun organizationKey(email: String) = "org:$email"
        fun platformKey(email: String) = "platform:$email"
    }
}

data class Attempts(val failures: Int, val firstAt: Instant)

/** Deneme sayaçlarının deposu. Tek sunucuda bellek yeter; yatay ölçekte Redis ya da Postgres uygulaması yazılır. */
interface AttemptStore {
    fun get(key: String): Attempts?
    fun update(key: String, change: (Attempts?) -> Attempts)
    fun clear(key: String)
}

class InMemoryAttemptStore : AttemptStore {
    private val map = ConcurrentHashMap<String, Attempts>()
    override fun get(key: String): Attempts? = map[key]
    override fun update(key: String, change: (Attempts?) -> Attempts) { map.compute(key) { _, old -> change(old) } }
    override fun clear(key: String) { map.remove(key) }
}
