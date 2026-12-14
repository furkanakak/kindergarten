package app.kres.server.auth

import app.kres.server.config.AuthConfig
import app.kres.shared.model.PlatformRole
import app.kres.shared.model.Role
import at.favre.lib.crypto.bcrypt.BCrypt
import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.interfaces.Payload
import kotlinx.datetime.Instant
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Date
import java.util.UUID

/**
 * Token'dan çözülen kimlik. İki tür vardır ve birbirinin yerine geçemez:
 * kurum kullanıcısı ([UserPrincipal]) ve platform ekibi ([PlatformPrincipal]).
 * Her ikisi de bir oturum satırına ([sessionId]) bağlıdır; oturum sunucuda iptal edilince token geçersizleşir.
 */
sealed interface AuthPrincipal {
    val sessionId: UUID
}

/** Oturumdaki kurum kullanıcısı. Veri düzeyi yetkiler her istekte veritabanından denetlenir. */
data class UserPrincipal(val userId: UUID, val orgId: UUID, val role: Role, override val sessionId: UUID) : AuthPrincipal {
    val isAdmin get() = role == Role.ADMIN
    val isGuardian get() = role == Role.GUARDIAN
}

/** Oturumdaki platform ekibi üyesi. Kurum uç noktalarına erişemez. */
data class PlatformPrincipal(val userId: UUID, val role: PlatformRole, override val sessionId: UUID) : AuthPrincipal

class JwtService(private val config: AuthConfig) {
    private val algorithm = Algorithm.HMAC256(config.jwtSecret)
    val verifier: JWTVerifier = JWT.require(algorithm).withIssuer(config.jwtIssuer).build()
    val ttlDays: Long get() = config.tokenTtlDays

    fun issue(principal: AuthPrincipal, now: Instant, expiresAt: Instant): String {
        val builder = JWT.create()
            .withIssuer(config.jwtIssuer)
            .withSubject(principalUserId(principal).toString())
            .withClaim(CLAIM_SESSION, principal.sessionId.toString())
            .withIssuedAt(Date(now.toEpochMilliseconds()))
            .withExpiresAt(Date(expiresAt.toEpochMilliseconds()))
        when (principal) {
            is UserPrincipal -> builder
                .withClaim(CLAIM_REALM, REALM_ORGANIZATION)
                .withClaim(CLAIM_ORG, principal.orgId.toString())
                .withClaim(CLAIM_ROLE, principal.role.name)
            is PlatformPrincipal -> builder
                .withClaim(CLAIM_REALM, REALM_PLATFORM)
                .withClaim(CLAIM_ROLE, principal.role.name)
        }
        return builder.sign(algorithm)
    }

    private fun principalUserId(p: AuthPrincipal): UUID = when (p) {
        is UserPrincipal -> p.userId
        is PlatformPrincipal -> p.userId
    }

    /** Doğrulanmış token içeriğinden kimlik; beklenmeyen içerikte null (istek 401 alır). */
    fun principalOf(payload: Payload): AuthPrincipal? = runCatching {
        val userId = UUID.fromString(payload.subject)
        val sessionId = UUID.fromString(payload.getClaim(CLAIM_SESSION).asString())
        val role = payload.getClaim(CLAIM_ROLE).asString()
        when (payload.getClaim(CLAIM_REALM).asString()) {
            REALM_ORGANIZATION -> UserPrincipal(userId, UUID.fromString(payload.getClaim(CLAIM_ORG).asString()), Role.valueOf(role), sessionId)
            REALM_PLATFORM -> PlatformPrincipal(userId, PlatformRole.valueOf(role), sessionId)
            else -> null
        }
    }.getOrNull()

    private companion object {
        const val CLAIM_SESSION = "sid"
        const val CLAIM_REALM = "realm"
        const val CLAIM_ORG = "org"
        const val CLAIM_ROLE = "role"
        const val REALM_ORGANIZATION = "organization"
        const val REALM_PLATFORM = "platform"
    }
}

object Passwords {
    private const val COST = 11
    fun hash(plain: String): String = BCrypt.withDefaults().hashToString(COST, plain.toCharArray())
    fun verify(plain: String, hash: String?): Boolean =
        hash != null && BCrypt.verifyer().verify(plain.toCharArray(), hash).verified

    /** Kullanıcı yokken de aynı süre harcanır; e-postanın kayıtlı olup olmadığı yanıt süresinden anlaşılmaz. */
    private val dummyHash: String by lazy { hash("zamanlama-esitleme") }
    fun verifyOrBurn(plain: String, hash: String?): Boolean =
        if (hash == null) { verify(plain, dummyHash); false } else verify(plain, hash)
}

object Codes {
    private val random = SecureRandom()
    // Karışabilecek harfler (0/O, 1/I/L) yok; veli kodu elle de yazabilir.
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    fun invite(): String = (1..8).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")

    /** Şifre linki için tahmin edilemez token (256 bit). Veritabanına yalnızca [sha256] özeti yazılır. */
    fun secretToken(): String = ByteArray(32).also(random::nextBytes).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}
