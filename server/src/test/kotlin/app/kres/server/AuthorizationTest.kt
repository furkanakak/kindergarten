package app.kres.server

import app.kres.server.config.AppConfig
import app.kres.server.openapi.OpenApi
import app.kres.shared.api.Api
import app.kres.shared.model.Feature
import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * Ürünün temel güvenlik kuralları. Her test bir kuralı adıyla anlatır; kural bozulursa
 * hangi sözün çiğnendiği test adından okunur.
 */
class AuthorizationTest {

    private val JsonElement.obj get() = jsonObject
    private val JsonElement.arr get() = jsonArray
    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.bool(key: String) = jsonObject.getValue(key).jsonPrimitive.boolean

    @Test
    fun `veli yalnizca kendi cocuklarini gorur`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val me = json(get("/api/me", veli))
        val ownIds = me.obj.getValue("children").arr.map { it.str("id") }.toSet()
        assertEquals(setOf("Can", "Defne"), me.obj.getValue("children").arr.map { it.str("firstName") }.toSet())

        val admin = login("mudur@papatya.test")
        val group = json(get("/api/groups", admin)).arr.first()
        val stranger = json(get("/api/groups/${group.str("id")}/participants", admin)).arr.first { it.str("id") !in ownIds }

        // Başka bir çocuğun varlığı bile sızmaz: 403 değil 404.
        assertEquals(404, get("/api/participants/${stranger.str("id")}", veli).status.value)
        assertEquals(404, get("/api/participants/${stranger.str("id")}/today", veli).status.value)
        assertEquals(403, get("/api/groups/${group.str("id")}/attendance", veli).status.value)
    }

    @Test
    fun `veli galeride yalnizca kendi cocugunun etiketli oldugu fotograflari gorur`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val names = json(get("/api/me", veli)).obj.getValue("children").arr.map { "${it.str("firstName")} ${it.str("lastName")}" }.toSet()
        val items = json(get("/api/media", veli)).obj.getValue("items").arr
        assertTrue(items.isNotEmpty())
        items.forEach { item ->
            val tagged = item.obj.getValue("taggedNames").arr.map { it.jsonPrimitive.content }
            assertTrue(tagged.isNotEmpty() && tagged.all { it in names }, "Başka çocuğun adı göründü: $tagged")
        }
    }

    @Test
    fun `KVKK onayi olmadan uygulama kullanilamaz, onaydan sonra acilir`() = TestServer.run {
        val veli2 = login("veli2@papatya.test")
        assertTrue(json(get("/api/me", veli2)).bool("consentRequired"))
        val blocked = get("/api/announcements", veli2)
        assertEquals(403, blocked.status.value)
        assertEquals("consent_required", json(blocked).str("code"))

        json(get("/api/legal/documents", veli2)).arr.forEach { doc ->
            val body = """{"documentId":"${doc.str("id")}","accepted":true}"""
            assertEquals(200, send("POST", "/api/legal/decisions", veli2, body).status.value)
        }
        assertFalse(json(get("/api/me", veli2)).bool("consentRequired"))
        assertEquals(200, get("/api/announcements", veli2).status.value)
    }

    @Test
    fun `ogretmen butun siniflari ve aidati gorur`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val me = json(get("/api/me", elif)).obj
        val ownGroup = me.getValue("assignedGroupIds").arr.single().jsonPrimitive.content
        val admin = login("mudur@papatya.test")
        val allGroups = json(get("/api/groups", admin)).arr.map { it.str("id") }
        assertEquals(allGroups.toSet(), me.getValue("groups").arr.map { it.str("id") }.toSet())
        val otherGroup = allGroups.first { it != ownGroup }

        assertEquals(200, get("/api/groups/$ownGroup/attendance", elif).status.value)
        assertEquals(200, get("/api/groups/$otherGroup/attendance", elif).status.value)
        assertEquals(200, get("/api/fees/charges", elif).status.value)
    }

    @Test
    fun `aidat ekranlari aidat iznine baglidir, izin sinif verisi acmaz`() = TestServer.run {
        val muhasebe = login("muhasebe@papatya.test")
        val me = json(get("/api/me", muhasebe))
        assertEquals(
            setOf("FEES", "ENROLLMENT", "ORG_BROADCAST", "MENU", "REPORTS"),
            me.obj.getValue("user").obj.getValue("permissions").arr.map { it.jsonPrimitive.content }.toSet(),
        )
        assertEquals(200, get("/api/fees/charges", muhasebe).status.value)

        val admin = login("mudur@papatya.test")
        val group = json(get("/api/groups", admin)).arr.first().str("id")
        assertEquals(403, get("/api/groups/$group/daily-reports", muhasebe).status.value)
    }

    @Test
    fun `kurumun kapattigi modul sunucuda da kapanir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val veli = login("veli@papatya.test")
        val withoutPolls = Feature.entries.filter { it != Feature.POLLS }.joinToString(",") { "\"${it.name}\"" }
        try {
            assertEquals(200, send("PUT", "/api/organization/features", admin, """{"enabled":[$withoutPolls]}""").status.value)
            val response = get("/api/polls", veli)
            assertEquals(403, response.status.value)
            assertEquals("feature_disabled", json(response).str("code"))
            assertFalse("POLLS" in json(get("/api/me", veli)).obj.getValue("enabledFeatures").arr.map { it.jsonPrimitive.content })
        } finally {
            val all = Feature.entries.joinToString(",") { "\"${it.name}\"" }
            send("PUT", "/api/organization/features", admin, """{"enabled":[$all]}""")
        }
        assertEquals(200, get("/api/polls", veli).status.value)
    }

    @Test
    fun `fotograf rizasi olmayan cocuk etiketlenemez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val (group, child) = json(get("/api/groups", admin)).arr.firstNotNullOf { g ->
            json(get("/api/groups/${g.str("id")}/participants", admin)).arr
                .firstOrNull { !it.bool("mediaConsent") }?.let { g.str("id") to it.str("id") }
        }
        val body = """{"groupId":"$group","kind":"PHOTO","contentType":"image/jpeg","sizeBytes":1000,"participantIds":["$child"]}"""
        val response = send("POST", "/api/media/uploads", admin, body)
        assertEquals(409, response.status.value)
        assertEquals("media_consent_missing", json(response).str("code"))
    }

    @Test
    fun `token olmadan ve sahte tokenla girilemez`() = TestServer.run {
        assertEquals(401, get("/api/me", "gecersiz-token").status.value)
    }

    @Test
    fun `sozlesmedeki her uc nokta OpenAPI semasinda yer alir`() {
        val paths = OpenApi.document("http://localhost").getValue("paths").jsonObject
        Api.all.forEach { endpoint ->
            val operations = paths[endpoint.path]?.jsonObject
            assertNotNull(operations?.get(endpoint.method.name.lowercase()), "${endpoint.method} ${endpoint.path} şemada yok")
        }
    }

    @Test
    fun `canliya yerel ayarlarla cikilamaz`() {
        val error = assertFailsWith<IllegalArgumentException> { AppConfig.fromEnv(mapOf("APP_ENV" to "production")) }
        val message = error.message.orEmpty()
        listOf("JWT_SECRET", "DATABASE_URL", "STORAGE_DRIVER", "PUBLIC_BASE_URL", "PUSH_DRIVER").forEach {
            assertTrue(it in message, "Beklenen uyarı yok: $it\n$message")
        }
        // Demo verisi canlıda açık unutulursa da sunucu açılmaz.
        val seeded = assertFailsWith<IllegalArgumentException> { AppConfig.fromEnv(mapOf("APP_ENV" to "production", "SEED_DEMO_DATA" to "true")) }
        assertTrue("SEED_DEMO_DATA" in seeded.message.orEmpty())
    }
}
