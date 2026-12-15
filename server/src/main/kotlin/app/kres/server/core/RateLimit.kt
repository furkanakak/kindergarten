package app.kres.server.core

import app.kres.server.config.RateLimitConfig
import app.kres.shared.api.RateLimit
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** Bir sınıfın sınırı: [window] içinde en çok [limit] istek. */
data class RateRule(val limit: Int, val window: Duration)

/**
 * Sayaçların deposu. Tek sunucuda bellek yeter; birden çok sunucuya geçince paylaşımlı bir depo
 * (Redis, Postgres) bu arayüzle yazılır ve [RateLimiter]'a verilir; başka hiçbir kod değişmez.
 */
interface RateLimitStore {
    /** [key] için [windowStart] ile başlayan pencerede sayacı bir artırır ve yeni değeri döner. */
    fun increment(key: String, windowStart: Instant, window: Duration): Int
}

/** Sabit pencereli bellek içi sayaç. Süresi geçen pencereler ara ara temizlenir. */
class InMemoryRateLimitStore : RateLimitStore {
    private data class Slot(val windowStart: Instant, val count: AtomicInteger)

    private val slots = ConcurrentHashMap<String, Slot>()
    private val calls = AtomicInteger()

    override fun increment(key: String, windowStart: Instant, window: Duration): Int {
        if (calls.incrementAndGet() % 1000 == 0) slots.entries.removeIf { it.value.windowStart + window < windowStart }
        val slot = slots.compute(key) { _, old -> if (old == null || old.windowStart != windowStart) Slot(windowStart, AtomicInteger()) else old }!!
        return slot.count.incrementAndGet()
    }
}

/**
 * Uç nokta sınıfına göre istek sınırı (bkz. sözleşmedeki [RateLimit]). Sınır aşılırsa 429 `rate_limited`;
 * yanıtta `Retry-After` başlığı pencerenin bitmesine kalan saniyeyi verir.
 *
 * Sayaç kimin adına tutulur: oturumlu istekte kullanıcı, oturumsuzda istemci adresi (bkz. [ClientAddress]).
 */
class RateLimiter(
    private val config: RateLimitConfig,
    private val clock: AppClock,
    private val store: RateLimitStore = InMemoryRateLimitStore(),
) {
    fun rule(tier: RateLimit): RateRule = when (tier) {
        RateLimit.STANDARD -> RateRule(config.standardPerMinute, 1.minutes)
        RateLimit.PUBLIC -> RateRule(config.publicPerMinute, 1.minutes)
        RateLimit.SENSITIVE -> RateRule(config.sensitivePerMinute, 1.minutes)
        RateLimit.BULK -> RateRule(config.bulkPerMinute, 1.minutes)
    }

    /** Sınır aşılmışsa 429 fırlatır. [subject]: "u:<kullanıcı>" ya da "ip:<adres>". */
    fun check(tier: RateLimit, subject: String) {
        if (!config.enabled) return
        val rule = rule(tier)
        val now = clock.now()
        val windowMillis = rule.window.inWholeMilliseconds
        val windowStart = Instant.fromEpochMilliseconds(now.toEpochMilliseconds() / windowMillis * windowMillis)
        val count = store.increment("${tier.name}:$subject", windowStart, rule.window)
        if (count > rule.limit) {
            val retryAfter = ((windowStart + rule.window) - now).inWholeSeconds.coerceAtLeast(1)
            throw ApiException(
                HttpStatusCode.TooManyRequests, "rate_limited",
                "Çok fazla istek gönderildi. $retryAfter saniye sonra yeniden deneyin.",
                mapOf("Retry-After" to retryAfter.toString()),
            )
        }
    }
}

/**
 * İstemcinin adresi. Sunucunun önünde bir vekil (web ara katmanı, yük dengeleyici) varsa bağlantı adresi vekilindir;
 * o durumda gerçek adres vekilin eklediği `X-Forwarded-For` başlığının en sağındaki değerdir. Başlığa yalnızca
 * [trustedProxies] listesindeki adreslerden gelen isteklerde güvenilir; aksi halde herkes başlığı uydurabilirdi.
 */
object ClientAddress {
    fun of(remoteAddress: String, forwardedFor: String?, trustedProxies: Set<String>): String {
        if (forwardedFor.isNullOrBlank() || remoteAddress !in trustedProxies) return remoteAddress
        return forwardedFor.split(',').map { it.trim() }.lastOrNull { it.isNotEmpty() && it !in trustedProxies } ?: remoteAddress
    }
}

/**
 * İletişim formu sınırı: istemci adresi başına [window] içinde en çok [limit] kabul edilen talep. Dakikalık
 * [RateLimit.SENSITIVE] sınırının üstüne gelir; formu doldurup art arda gönderen botun kutuyu doldurmasını engeller.
 * Yalnızca kabul edilen talepler sayılır (geçersiz form sayacı artırmaz). Sayaç bu sunucunun belleğindedir.
 */
class ContactThrottle(
    private val clock: AppClock,
    private val limit: Int,
    private val window: Duration = 1.hours,
) {
    private val counts = ConcurrentHashMap<String, Pair<Instant, Int>>()

    /** Adres sınırı doldurduysa 429 fırlatır. Talep kaydedilmeden önce çağrılır. */
    fun ensureAllowed(address: String) {
        val now = clock.now()
        val entry = counts[address] ?: return
        if (now - entry.first >= window) { counts.remove(address, entry); return }
        if (entry.second >= limit) {
            val retryAfter = ((entry.first + window) - now).inWholeSeconds.coerceAtLeast(1)
            throw ApiException(
                HttpStatusCode.TooManyRequests, "rate_limited",
                "Kısa sürede çok fazla talep gönderildi. Biraz sonra yeniden deneyin.",
                mapOf("Retry-After" to retryAfter.toString()),
            )
        }
    }

    /** Kabul edilen talebi sayar. */
    fun accepted(address: String) {
        val now = clock.now()
        counts.compute(address) { _, old -> if (old == null || now - old.first >= window) now to 1 else old.first to old.second + 1 }
        if (counts.size > 10_000) counts.entries.removeIf { now - it.value.first >= window }
    }
}
