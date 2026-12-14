package app.kres.server.core

import app.kres.server.auth.AuthPrincipal
import app.kres.server.auth.PlatformPrincipal
import app.kres.server.auth.UserPrincipal
import app.kres.server.db.Users
import app.kres.server.db.dbQuery
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.selectAll
import app.kres.shared.api.Api
import app.kres.shared.api.Endpoint
import app.kres.shared.api.HttpVerb
import app.kres.shared.api.Realm
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.principal
import io.ktor.server.plugins.origin
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.util.UUID

val ApiJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

/** Bir işleyicinin gördüğü istek bağlamı. */
class ApiCall<Req : Any>(
    val call: ApplicationCall,
    private val contextOrNull: UserContext?,
    private val platformOrNull: PlatformContext?,
    private val bodyOrNull: Req?,
    private val accountOrNull: AccountScope? = null,
) {
    /** Oturumdaki kurum kullanıcısının izinleri, açık modülleri ve KVKK durumu. */
    val context: UserContext get() = contextOrNull ?: unauthorized()
    val user: UserPrincipal get() = contextOrNull?.principal ?: accountOrNull?.principal ?: unauthorized()

    /** Hesap düzeyindeki uç noktada oturumun hesabı (bkz. [app.kres.shared.api.Endpoint.accountLevel]). */
    val account: AccountScope get() = accountOrNull ?: unauthorized()

    /** Oturumdaki platform ekibi üyesi (yalnızca Platform Yönetimi uç noktalarında). */
    val platform: PlatformContext get() = platformOrNull ?: unauthorized()
    val body: Req get() = bodyOrNull ?: badRequest("İstek gövdesi eksik")

    fun pathId(name: String): UUID = parseUuid(call.parameters[name] ?: notFound(), name)
    fun pathString(name: String): String = call.parameters[name] ?: notFound()
    fun query(name: String): String? = call.request.queryParameters[name]?.takeIf { it.isNotBlank() }
    fun queryId(name: String): UUID? = query(name)?.let { parseUuid(it, name) }
    fun queryDate(name: String): LocalDate? = query(name)?.let {
        runCatching { LocalDate.parse(it) }.getOrElse { badRequest("$name tarihi YYYY-AA-GG biçiminde olmalı") }
    }
    fun queryInt(name: String): Int? = query(name)?.let { it.toIntOrNull() ?: badRequest("$name sayı olmalı") }
}

/** Hesap düzeyindeki isteğin sahibi: hesap ve token'daki (son seçili) üyelik. */
data class AccountScope(val accountId: UUID, val principal: UserPrincipal)

fun parseUuid(value: String, name: String = "id"): UUID =
    runCatching { UUID.fromString(value) }.getOrElse { notFound("Geçersiz $name") }

typealias Handler<Req, Res> = suspend ApiCall<Req>.() -> Res

/**
 * İşleyicileri [Api] sözleşmesine bağlar. Oturum, rol, izin, modül ve KVKK denetimi; gövde çözme ve
 * yanıt kodlama burada yapılır. Böylece her özellik dosyası yalnızca kendi iş mantığını yazar.
 */
class ApiRegistry(private val clock: AppClock, private val limiter: RateLimiter, private val trustedProxies: Set<String> = emptySet()) {
    private class Entry(val endpoint: Endpoint<*, *>, val handler: Handler<Any, Any>)

    private val entries = LinkedHashMap<Endpoint<*, *>, Entry>()

    @Suppress("UNCHECKED_CAST")
    fun <Req : Any, Res : Any> handle(endpoint: Endpoint<Req, Res>, handler: Handler<Req, Res>) {
        check(endpoint !in entries) { "${endpoint.method} ${endpoint.path} iki kez tanımlandı" }
        entries[endpoint] = Entry(endpoint, handler as Handler<Any, Any>)
    }

    /** Sözleşmedeki her uç noktanın bir işleyicisi olmalı; eksik varsa sunucu açılmaz. */
    fun verifyComplete() {
        val missing = Api.all.filter { it !in entries }
        check(missing.isEmpty()) { "İşleyicisi olmayan uç noktalar: " + missing.joinToString { "${it.method} ${it.path}" } }
    }

    fun install(root: Route, authName: String) {
        val (secured, open) = entries.values.partition { it.endpoint.authenticated }
        open.forEach { root.mount(it) }
        root.authenticate(authName) { secured.forEach { mount(it) } }
    }

    @Suppress("UNCHECKED_CAST")
    private fun Route.mount(entry: Entry) {
        val ep = entry.endpoint as Endpoint<Any, Any>
        route(ep.path, ep.method.toKtor()) {
            handle {
                val principal = call.principal<AuthPrincipal>()
                val subject = when (principal) {
                    is UserPrincipal -> "u:${principal.userId}"
                    is PlatformPrincipal -> "p:${principal.userId}"
                    null -> "ip:" + ClientAddress.of(call.request.origin.remoteAddress, call.request.headers["X-Forwarded-For"], trustedProxies)
                }
                limiter.check(ep.rateLimit, subject)
                val account = if (ep.accountLevel) authorizeAccount(principal as? UserPrincipal) else null
                val context = if (ep.authenticated && ep.realm == Realm.ORGANIZATION && !ep.accountLevel) authorize(ep, principal as? UserPrincipal) else null
                val platform = if (ep.authenticated && ep.realm == Realm.PLATFORM) authorizePlatform(ep, principal as? PlatformPrincipal) else null
                val body: Any? = ep.request?.let { serializer ->
                    val text = call.receiveText()
                    if (text.isBlank()) badRequest("İstek gövdesi eksik")
                    try {
                        ApiJson.decodeFromString(serializer, text)
                    } catch (e: SerializationException) {
                        badRequest("İstek gövdesi okunamadı: ${e.message?.lineSequence()?.firstOrNull()}")
                    } catch (e: IllegalArgumentException) {
                        badRequest("İstek gövdesi okunamadı: ${e.message?.lineSequence()?.firstOrNull()}")
                    }
                }
                val result = entry.handler(ApiCall(call, context, platform, body, account))
                call.respondText(ApiJson.encodeToString(ep.response, result), ContentType.Application.Json, HttpStatusCode.OK)
            }
        }
    }

    /**
     * Hesap düzeyi: cihaz oturumu açık ve token'daki üyelik o oturumun hesabına ait olmalı. Üyeliğin kendisi
     * kapanmış olabilir (kişi o kurumdan çıkarıldı): kişi yine de öbür bağlamlarına geçebilir.
     */
    private suspend fun authorizeAccount(principal: UserPrincipal?): AccountScope {
        if (principal == null) unauthorized()
        val accountId = dbQuery {
            val session = Sessions.activeAccount(principal.sessionId, clock.now())
            val owner = Users.select(Users.accountId).where { Users.id eq principal.userId }.singleOrNull()?.get(Users.accountId)
            // Üyelik silinmişse (kurum kalıcı silindi) imzalı oturum hesabın kendisidir: kişi öbür bağlamına geçebilir.
            session?.takeIf { owner == null || it == owner }
        } ?: unauthorized("Oturumunuz kapanmış, yeniden giriş yapın")
        return AccountScope(accountId, principal)
    }

    /** Sözleşmedeki kuralları sırayla uygular; ilk uymayan kural isteği reddeder. */
    private suspend fun authorize(ep: Endpoint<*, *>, principal: UserPrincipal?): UserContext {
        // Platform oturumu kurum uç noktasında hiç tanınmaz: aynı yanıt, oturum yokmuş gibi.
        if (principal == null) unauthorized()
        val context = dbQuery { Policy.load(principal, clock.now()) } ?: unauthorized("Oturumunuz kapanmış, yeniden giriş yapın")
        // Roller birleşir: servis paketli öğretmen hem TEACHER hem DRIVER uç noktalarını çağırabilir.
        ep.roles?.let { roles -> if (context.roles.none { it in roles }) forbidden() }
        ep.permission?.let { if (!context.has(it)) forbidden("Bu işlem için \"${it.title}\" izni gerekiyor") }
        ep.feature?.let { if (!context.has(it)) throw ApiException(HttpStatusCode.Forbidden, "feature_disabled", "${it.title} modülü kurumunuzda kapalı") }
        ep.module?.let { if (!context.has(it)) throw ApiException(HttpStatusCode.Forbidden, "module_hidden", "${it.title} modülü size açık değil; müdürünüz açabilir") }
        if (context.closure != null && !ep.allowWhenClosed) {
            throw ApiException(HttpStatusCode.Forbidden, "organization_closed", "Kurumunuz kapatıldı. Bu sürede yalnızca verilerinizi dışa aktarabilirsiniz.")
        }
        if (context.consentRequired && !ep.allowWithoutConsent) {
            throw ApiException(HttpStatusCode.Forbidden, "consent_required", "Devam etmek için KVKK metinlerini onaylamanız gerekiyor")
        }
        return context
    }

    private suspend fun authorizePlatform(ep: Endpoint<*, *>, principal: PlatformPrincipal?): PlatformContext {
        if (principal == null) unauthorized()
        val context = dbQuery { Policy.loadPlatform(principal, clock.now()) } ?: unauthorized("Oturumunuz kapanmış, yeniden giriş yapın")
        ep.platformRoles?.let { roles -> if (principal.role !in roles) forbidden("Bu işlem için platform rolünüz yetmiyor") }
        return context
    }

    private fun HttpVerb.toKtor() = when (this) {
        HttpVerb.GET -> HttpMethod.Get
        HttpVerb.POST -> HttpMethod.Post
        HttpVerb.PUT -> HttpMethod.Put
        HttpVerb.DELETE -> HttpMethod.Delete
    }
}
