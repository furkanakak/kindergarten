package app.kres.server.auth

import app.kres.server.config.AuthConfig
import app.kres.shared.model.Role
import at.favre.lib.crypto.bcrypt.BCrypt
import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import kotlinx.datetime.Instant
import java.security.SecureRandom
import java.util.Date
import java.util.UUID
import kotlin.time.Duration.Companion.days

/** Oturumdaki kullanıcı. Token'dan gelir; veri düzeyi yetkiler her istekte veritabanından denetlenir. */
data class UserPrincipal(val userId: UUID, val orgId: UUID, val role: Role) {
    val isAdmin get() = role == Role.ADMIN
    val isStaff get() = role == Role.ADMIN || role == Role.TEACHER
    val isGuardian get() = role == Role.GUARDIAN
}

class JwtService(private val config: AuthConfig) {
    private val algorithm = Algorithm.HMAC256(config.jwtSecret)
    val verifier: JWTVerifier = JWT.require(algorithm).withIssuer(config.jwtIssuer).build()

    fun issue(user: UserPrincipal, now: Instant): Pair<String, Instant> {
        val expiresAt = now + config.tokenTtlDays.days
        val token = JWT.create()
            .withIssuer(config.jwtIssuer)
            .withSubject(user.userId.toString())
            .withClaim("org", user.orgId.toString())
            .withClaim("role", user.role.name)
            .withIssuedAt(Date(now.toEpochMilliseconds()))
            .withExpiresAt(Date(expiresAt.toEpochMilliseconds()))
            .sign(algorithm)
        return token to expiresAt
    }
}

object Passwords {
    private const val COST = 11
    fun hash(plain: String): String = BCrypt.withDefaults().hashToString(COST, plain.toCharArray())
    fun verify(plain: String, hash: String?): Boolean =
        hash != null && BCrypt.verifyer().verify(plain.toCharArray(), hash).verified
}

object Codes {
    private val random = SecureRandom()
    // Karışabilecek harfler (0/O, 1/I/L) yok; veli kodu elle de yazabilir.
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    fun invite(): String = (1..8).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")
}
