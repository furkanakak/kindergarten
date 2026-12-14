package app.kres.app.data.network

import app.kres.shared.i18n.AppText
import app.kres.app.data.storage.TokenStore
import app.kres.shared.api.Endpoint
import app.kres.shared.api.HttpVerb
import app.kres.shared.model.ErrorResponse
import app.kres.shared.model.UploadTicket
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Sunucuyla konuşan tek sınıf.
 *
 * Uç noktalar `:shared` modülündeki [app.kres.shared.api.Api] nesnesinden gelir: yol, HTTP metodu,
 * istek ve yanıt tipi orada tek kez tanımlıdır. Bu yüzden burada hiçbir URL ya da JSON alan adı yazılmaz:
 *
 * ```
 * val today = api.get(Api.childToday, path = mapOf("participantId" to id))
 * api.send(Api.reportAbsence, ReportAbsenceRequest(date), path = mapOf("participantId" to id))
 * ```
 *
 * [engine] platforma göre değişir (Android: OkHttp, masaüstü: Java, iOS: Darwin); testlerde MockEngine verilir.
 */
class ApiClient(
    engine: HttpClientEngine,
    private val baseUrl: String,
    private val tokens: TokenStore,
) {
    private val json = Json {
        ignoreUnknownKeys = true // sunucu geriye uyumlu yeni alanlar ekleyebilir
        encodeDefaults = true
    }

    private val http = HttpClient(engine) {
        expectSuccess = false // hata yanıtlarını kendimiz ErrorResponse olarak okuyoruz
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 60_000
        }
    }

    private val _sessionExpired = MutableSharedFlow<SessionEnd>(extraBufferCapacity = 1)

    /**
     * Oturumlu bir istek oturumu bitirirse yayılır: 401 (çıkış yapılmış, şifre değişmiş, hesap kapatılmış) ya da
     * 403 `organization_suspended`. Oturum yöneticisi kullanıcıyı giriş ekranına döndürür.
     */
    val sessionExpired: SharedFlow<SessionEnd> = _sessionExpired.asSharedFlow()

    /** Gövdesiz (GET) uç nokta. [query] içindeki null değerler gönderilmez. */
    suspend fun <Res : Any> get(
        endpoint: Endpoint<Nothing, Res>,
        path: Map<String, String> = emptyMap(),
        query: Map<String, Any?> = emptyMap(),
    ): Res = execute(endpoint, body = null, path, query)

    /** Silme uç noktası (gövdesiz DELETE). */
    suspend fun <Res : Any> delete(endpoint: Endpoint<Nothing, Res>, path: Map<String, String>): Res =
        execute(endpoint, body = null, path, emptyMap())

    /** Gövdeli (POST / PUT) uç nokta. */
    suspend fun <Req : Any, Res : Any> send(
        endpoint: Endpoint<Req, Res>,
        body: Req,
        path: Map<String, String> = emptyMap(),
    ): Res = execute(endpoint, body, path, emptyMap())

    /**
     * Medya yüklemesinin ikinci adımı: dosya, sunucunun verdiği süreli adrese doğrudan gönderilir
     * (yerelde sunucunun kendisi, canlıda S3 / R2). Bu istek oturum anahtarı taşımaz; yetki adresin imzasındadır.
     */
    suspend fun upload(ticket: UploadTicket, bytes: ByteArray, contentType: String) =
        upload(ticket.uploadUrl, ticket.method, ticket.headers, bytes, contentType)

    /** Görsel yüklemesinin ([app.kres.shared.model.ImageUploadTicket]) ikinci adımı; aynı doğrudan gönderim. */
    suspend fun upload(uploadUrl: String, httpMethod: String, uploadHeaders: Map<String, String>, bytes: ByteArray, contentType: String) {
        val response = guard {
            http.request(uploadUrl) {
                method = HttpMethod.parse(httpMethod)
                uploadHeaders
                    .filterKeys { !it.equals(HttpHeaders.ContentType, ignoreCase = true) } // gövdenin tipiyle gönderilir
                    .forEach { (name, value) -> header(name, value) }
                setBody(ByteArrayContent(bytes, ContentType.parse(contentType)))
            }
        }
        if (!response.status.isSuccess()) {
            throw ApiException(response.status.value, "upload_failed", AppText.commonDosyaYuklenemedi(response.status.value))
        }
    }

    private suspend fun <Req : Any, Res : Any> execute(
        endpoint: Endpoint<Req, Res>,
        body: Req?,
        path: Map<String, String>,
        query: Map<String, Any?>,
    ): Res {
        val url = baseUrl + endpoint.fill(*path.toList().toTypedArray())
        val token = if (endpoint.authenticated) tokens.read() else null

        val response = guard {
            http.request(url) {
                method = endpoint.method.toKtor()
                token?.let { bearerAuth(it) }
                query.forEach { (name, value) -> if (value != null) parameter(name, value.toString()) }
                if (body != null) {
                    val serializer = checkNotNull(endpoint.request) { "${endpoint.path} gövde almıyor" }
                    setBody(TextContent(json.encodeToString(serializer, body), ContentType.Application.Json))
                }
            }
        }
        val text = guard { response.bodyAsText() }

        if (response.status.isSuccess()) {
            return try {
                json.decodeFromString(endpoint.response, text)
            } catch (e: SerializationException) {
                throw ApiException(response.status.value, ApiException.BAD_RESPONSE, AppText.commonSunucudanBeklenmeyenBirYanitGeldi())
            }
        }
        throw errorFrom(response, text, endpoint)
    }

    private fun errorFrom(response: HttpResponse, text: String, endpoint: Endpoint<*, *>): ApiException {
        val status = response.status.value
        val error = runCatching { json.decodeFromString(ErrorResponse.serializer(), text) }.getOrNull()
        if (endpoint.authenticated) {
            when {
                status == 401 && error?.code == ApiException.CONTEXT_CLOSED -> _sessionExpired.tryEmit(SessionEnd(notice = error.message, contextClosed = true))
                status == 401 -> _sessionExpired.tryEmit(SessionEnd(notice = null))
                error?.code == ApiException.ORGANIZATION_SUSPENDED -> _sessionExpired.tryEmit(SessionEnd(notice = error.message))
            }
        }
        return ApiException(
            status = status,
            code = error?.code ?: "http_$status",
            message = error?.message ?: AppText.commonIstekBasarisizOldu(status),
        )
    }

    /** Bağlantı hatalarını (sunucu kapalı, internet yok, zaman aşımı) tek tip [ApiException]'a çevirir. */
    private suspend fun <T> guard(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e // ekrandan çıkınca iptal edilen istekler hata sayılmaz
    } catch (e: ApiException) {
        throw e
    } catch (e: Exception) {
        throw ApiException(0, ApiException.NETWORK, AppText.commonSunucuyaUlasilamadiInternetBaglantiniziKontrol())
    }

    private fun HttpVerb.toKtor(): HttpMethod = when (this) {
        HttpVerb.GET -> HttpMethod.Get
        HttpVerb.POST -> HttpMethod.Post
        HttpVerb.PUT -> HttpMethod.Put
        HttpVerb.DELETE -> HttpMethod.Delete
    }
}

/**
 * Sunucunun döndürdüğü hata. [message] Türkçedir ve kullanıcıya doğrudan gösterilebilir.
 * [code] için bkz. api/README.md ("Bilinen kodlar").
 */
class ApiException(
    val status: Int,
    val code: String,
    override val message: String,
) : Exception(message) {
    companion object {
        /** Sunucuya hiç ulaşılamadı. */
        const val NETWORK = "network"

        /** Yanıt sözleşmeye uymuyor (sunucu ile uygulama sürümleri uyumsuz olabilir). */
        const val BAD_RESPONSE = "bad_response"

        /** Kurum askıya alındı ya da kapatıldı; kullanıcı giriş ekranına döner, mesaj orada gösterilir. */
        const val ORGANIZATION_SUSPENDED = "organization_suspended"

        /** Token'ın kurumdaki erişimi kapandı; hesabın başka açık bağlamı var (oturum sürüyor). */
        const val CONTEXT_CLOSED = "context_closed"

        /** Velinin güncel sağlık açık rızası yok; ilaç ya da aşı girilemez. */
        const val HEALTH_CONSENT_MISSING = "health_consent_missing"
    }
}

/** Sunucunun bitirdiği oturum. [notice] giriş ekranında gösterilecek açıklamadır (ör. kurum askıya alındı). */
data class SessionEnd(
    val notice: String?,
    /** Bu bağlam kapandı ama hesabın açık başka bağlamı var: çıkış yerine oraya geçilir. */
    val contextClosed: Boolean = false,
)
