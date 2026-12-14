package app.kres.server.core

import io.ktor.http.HttpStatusCode

/** İstemciye `ErrorResponse(code, message)` olarak döner. Mesajlar kullanıcıya gösterilebilir Türkçe metindir. */
class ApiException(
    val status: HttpStatusCode,
    val code: String,
    override val message: String,
    /** Yanıta eklenecek başlıklar (ör. 429 için Retry-After). */
    val headers: Map<String, String> = emptyMap(),
) : RuntimeException(message)

fun badRequest(message: String, code: String = "bad_request"): Nothing = throw ApiException(HttpStatusCode.BadRequest, code, message)
fun unauthorized(message: String = "Oturum açmanız gerekiyor"): Nothing = throw ApiException(HttpStatusCode.Unauthorized, "unauthorized", message)
fun forbidden(message: String = "Bu işlem için yetkiniz yok"): Nothing = throw ApiException(HttpStatusCode.Forbidden, "forbidden", message)
fun notFound(message: String = "Kayıt bulunamadı"): Nothing = throw ApiException(HttpStatusCode.NotFound, "not_found", message)
fun conflict(message: String, code: String = "conflict"): Nothing = throw ApiException(HttpStatusCode.Conflict, code, message)

/** İstek doğrulaması: koşul sağlanmazsa 400 döner. */
fun ensure(condition: Boolean, message: () -> String) {
    if (!condition) badRequest(message())
}
