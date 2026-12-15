package app.kres.shared.model

import app.kres.shared.i18n.TextPackDto
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Sözleşme DTO'larının JSON biçimi. Sunucu ve istemci aynı sınıfları kullanır ama sürümleri ayrı yayınlanır:
 * alan adı ya da enum değeri değişirse eski uygulamalar bozulur. Bu testler tel biçimini sabitler.
 */
class SerializationTest {

    /** Sunucunun ayarı (server/core/ApiRouting.kt ApiJson). */
    private val server = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    /** İstemcinin ayarı (composeApp ApiClient). */
    private val client = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun <T> roundTrip(serializer: KSerializer<T>, value: T) {
        assertEquals(value, client.decodeFromString(serializer, server.encodeToString(serializer, value)))
        assertEquals(value, server.decodeFromString(serializer, client.encodeToString(serializer, value)))
    }

    private val user = UserDto(
        id = "u1", displayName = "Ayşe Öğretmen", role = Role.TEACHER, email = "ayse@example.com",
        permissions = listOf(Permission.ENROLLMENT, Permission.FEES), roles = listOf(Role.TEACHER, Role.DRIVER),
        modules = listOf(StaffModule.ATTENDANCE),
    )

    @Test
    fun auth_response_round_trips() {
        roundTrip(AuthResponse.serializer(), AuthResponse("tok", Instant.parse("2026-01-02T03:04:05Z"), user))
    }

    @Test
    fun login_request_round_trips_with_and_without_membership() {
        roundTrip(LoginRequest.serializer(), LoginRequest("a@b.c", "secret123"))
        roundTrip(LoginRequest.serializer(), LoginRequest("a@b.c", "secret123", membershipId = "m1"))
        roundTrip(LoginRequest.serializer(), LoginRequest("a@b.c", "secret123", audience = LoginAudience.STAFF))
    }

    @Test
    fun invite_preview_round_trips_with_children() {
        roundTrip(
            InvitePreviewResponse.serializer(),
            InvitePreviewResponse(
                organizationName = "Papatya", children = listOf(InvitedChild("Ela", "Anne"), InvitedChild("Can", "Anne")),
                expiresAt = Instant.parse("2026-02-01T00:00:00Z"), phoneVerification = true, maskedPhone = "+90 5•• ••• •• 33",
            ),
        )
    }

    @Test
    fun attendance_request_uses_iso_dates_and_enum_names() {
        val req = BulkAttendanceRequest(LocalDate(2026, 3, 9), listOf(AttendanceMark("p1", AttendanceStatus.PRESENT), AttendanceMark("p2", AttendanceStatus.ABSENT, "ateş")))
        val json = server.encodeToString(BulkAttendanceRequest.serializer(), req)
        assertTrue("\"date\":\"2026-03-09\"" in json, json)
        assertTrue("\"status\":\"PRESENT\"" in json, json)
        roundTrip(BulkAttendanceRequest.serializer(), req)
    }

    @Test
    fun server_omits_nulls_and_client_still_reads_defaults() {
        val json = server.encodeToString(UserDto.serializer(), user.copy(email = null))
        assertFalse("\"email\"" in json, json)
        assertEquals(user.copy(email = null), client.decodeFromString(UserDto.serializer(), json))
    }

    @Test
    fun client_ignores_fields_added_by_a_newer_server() {
        val json = """{"code":"not_found","message":"Bulunamadı","traceId":"abc","extra":{"a":1}}"""
        assertEquals(ErrorResponse("not_found", "Bulunamadı"), client.decodeFromString(ErrorResponse.serializer(), json))
    }

    @Test
    fun user_roles_default_to_base_role_for_old_payloads() {
        val old = """{"id":"u1","displayName":"Veli","role":"GUARDIAN"}"""
        val decoded = client.decodeFromString(UserDto.serializer(), old)
        assertEquals(listOf(Role.GUARDIAN), decoded.roles)
        assertTrue(decoded.permissions.isEmpty())
    }

    @Test
    fun ok_response_defaults_to_true() {
        assertEquals(OkResponse(true), client.decodeFromString(OkResponse.serializer(), "{}"))
        val ok = server.parseToJsonElement(server.encodeToString(OkResponse.serializer(), OkResponse())).jsonObject
        assertEquals("true", ok["ok"]?.jsonPrimitive?.content)
    }

    @Test
    fun text_pack_round_trip() {
        roundTrip(TextPackDto.serializer(), TextPackDto("en", 3, full = false, entries = mapOf("a.b" to "Hi {0}"), removed = listOf("c.d")))
    }

    @Test
    fun context_round_trips() {
        roundTrip(
            ContextDto.serializer(),
            ContextDto(membershipId = "m1", role = Role.GUARDIAN, organization = sampleContextOrganization(), unreadNotifications = 2, current = true),
        )
    }

    private fun sampleContextOrganization() = ContextOrganizationDto(
        id = "o1", name = "Papatya",
    )

    @Test
    fun branding_has_no_colors_and_ignores_legacy_color_fields() {
        val dto = BrandingDto(displayName = "Papatya", logoUrl = "https://cdn/logo.png", version = 3, slug = "papatya")
        roundTrip(BrandingDto.serializer(), dto)
        val keys = server.parseToJsonElement(server.encodeToString(BrandingDto.serializer(), dto)).jsonObject.keys
        assertTrue(keys.none { it in setOf("primaryColor", "palette", "paletteId", "paletteAuto", "logoColor") }, keys.toString())
        // Eski sunucunun ya da önbelleğin renkli yanıtı yeni istemcide sorunsuz okunur; renkler atılır.
        val legacy = """{"displayName":"Papatya","primaryColor":"#C2185B","palette":{"primary":"#C2185B"},"paletteId":"gul","paletteAuto":false,"logoColor":"#FF0000","version":3,"slug":"papatya","logoUrl":"https://cdn/logo.png"}"""
        assertEquals(dto, client.decodeFromString(BrandingDto.serializer(), legacy))
        val legacyOrg = """{"id":"o1","name":"Papatya","primaryColor":"#2F7D6D","palette":{"primary":"#2F7D6D"},"brandVersion":2}"""
        assertEquals(ContextOrganizationDto("o1", "Papatya", brandVersion = 2), client.decodeFromString(ContextOrganizationDto.serializer(), legacyOrg))
    }
}
