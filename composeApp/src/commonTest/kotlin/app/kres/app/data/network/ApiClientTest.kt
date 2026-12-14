package app.kres.app.data.network

import app.kres.app.data.storage.InMemoryTokenStore
import app.kres.shared.api.Api
import app.kres.shared.model.LoginRequest
import app.kres.shared.model.ReportAbsenceRequest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ApiClientTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    private fun client(token: String? = "t0k3n", handler: (HttpRequestData) -> Pair<HttpStatusCode, String>): ApiClient {
        val engine = MockEngine { request ->
            val (status, body) = handler(request)
            respond(body, status, json)
        }
        return ApiClient(engine, "http://test", InMemoryTokenStore(token))
    }

    @Test
    fun fillsPathAndQueryAndSendsBearerToken() = runTest {
        var seen: HttpRequestData? = null
        val api = client { request ->
            seen = request
            HttpStatusCode.OK to """[{"date":"2026-12-01","breakfast":"Peynir","lunch":"Çorba","snack":"Meyve"}]"""
        }

        val days = api.get(Api.menus, query = mapOf("month" to "2026-12", "unused" to null))

        assertEquals("Peynir", days.single().breakfast)
        val request = seen!!
        assertEquals("/api/menus", request.url.encodedPath)
        assertEquals("2026-12", request.url.parameters["month"])
        assertNull(request.url.parameters["unused"])
        assertEquals("Bearer t0k3n", request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun encodesRequestBodyWithContractSerializer() = runTest {
        var seen: HttpRequestData? = null
        val api = client { request ->
            seen = request
            HttpStatusCode.OK to """{"participantId":"p1","participantName":"Defne","date":"2026-12-14","status":"REPORTED_ABSENT"}"""
        }

        api.send(Api.reportAbsence, ReportAbsenceRequest(LocalDate(2026, 12, 14), "Ateşi var"), path = mapOf("participantId" to "p1"))

        val request = seen!!
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/participants/p1/absence", request.url.encodedPath)
        val body = (request.body as TextContent).text
        assertTrue(body.contains("\"reason\":\"Ateşi var\""), body)
    }

    @Test
    fun unauthenticatedEndpointDoesNotSendToken() = runTest {
        var seen: HttpRequestData? = null
        val api = client { request ->
            seen = request
            HttpStatusCode.OK to """{"token":"x","expiresAt":"2027-01-01T00:00:00Z","user":{"id":"u","displayName":"A","role":"GUARDIAN"}}"""
        }
        api.send(Api.login, LoginRequest("a@b.c", "p"))
        assertNull(seen!!.headers[HttpHeaders.Authorization])
    }

    @Test
    fun serverErrorBecomesApiExceptionWithTurkishMessage() = runTest {
        val api = client { HttpStatusCode.Forbidden to """{"code":"consent_required","message":"Devam etmek için KVKK metinlerini onaylamanız gerekiyor"}""" }

        val error = assertFailsWith<ApiException> { api.get(Api.polls) }

        assertEquals(403, error.status)
        assertEquals("consent_required", error.code)
        assertEquals("Devam etmek için KVKK metinlerini onaylamanız gerekiyor", error.message)
    }

    @Test
    fun unauthorizedResponseSignalsSessionExpiry() = runTest {
        val api = client { HttpStatusCode.Unauthorized to """{"code":"unauthorized","message":"Oturum süresi doldu"}""" }
        // UNDISPATCHED: dinleyici, istek gitmeden önce abone olsun
        val expired = async(start = CoroutineStart.UNDISPATCHED) { api.sessionExpired.first() }

        assertFailsWith<ApiException> { api.get(Api.me) }

        expired.await() // 401 geldiğinde oturum yöneticisine haber verildi
    }

    @Test
    fun suspendedOrganizationEndsSessionWithServerMessage() = runTest {
        val api = client { HttpStatusCode.Forbidden to """{"code":"organization_suspended","message":"Kurumunuzun hesabı askıya alındı"}""" }
        val expired = async(start = CoroutineStart.UNDISPATCHED) { api.sessionExpired.first() }

        assertFailsWith<ApiException> { api.get(Api.me) }

        assertEquals("Kurumunuzun hesabı askıya alındı", expired.await().notice)
    }

    @Test
    fun connectionFailureBecomesNetworkError() = runTest {
        val api = ApiClient(MockEngine { error("bağlantı yok") }, "http://test", InMemoryTokenStore())

        val error = assertFailsWith<ApiException> { api.get(Api.announcements) }

        assertEquals(ApiException.NETWORK, error.code)
    }
}
