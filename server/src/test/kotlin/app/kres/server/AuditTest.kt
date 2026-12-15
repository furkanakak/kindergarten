package app.kres.server

import app.kres.server.config.RateLimitConfig
import app.kres.server.core.ClientAddress
import app.kres.server.core.MaintenanceJob
import app.kres.server.core.OrganizationExport
import app.kres.server.db.*
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Clock
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.selectAll
import java.util.UUID
import kotlin.test.*
import kotlin.time.Duration.Companion.days

/** Uçtan uca denetimde bulunan eksiklerin düzeltmeleri. */
class AuditTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content

    @Test
    fun `cikis yapan cihaza bildirim gitmez`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val token = "cihaz-" + UUID.randomUUID()
        assertEquals(200, send("POST", "/api/me/devices", veli, """{"token":"$token","platform":"android"}""").status.value)
        assertTrue(dbQuery { DeviceTokens.selectAll().where { DeviceTokens.token eq token }.any() })
        assertEquals(200, send("POST", "/api/auth/logout", veli, "{}").status.value)
        assertFalse(dbQuery { DeviceTokens.selectAll().where { DeviceTokens.token eq token }.any() })
    }

    @Test
    fun `arsivlenen cocuga yeni kayit acilmaz, velisi eski sinifin duyurularini gormez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val group = json(get("/api/groups", admin)).jsonArray.first().str("id")
        val child = json(send("POST", "/api/participants", admin, """{"groupId":"$group","firstName":"Ayrılan","lastName":"Çocuk"}""")).str("id")
        val code = invite(admin, "$child", "Anne")
        val email = "ayrilan-${UUID.randomUUID().toString().take(8)}@papatya.test"
        val redeemed = send("POST", "/api/auth/invites/redeem", "", """{"code":"$code","phoneCode":"${phoneCode(code)}","displayName":"Ayrılan Velisi","email":"$email","password":"Sifre1234"}""")
        assertEquals(200, redeemed.status.value, redeemed.toString())
        val veli = json(redeemed).str("token")
        json(get("/api/legal/documents", veli)).jsonArray.forEach {
            send("POST", "/api/legal/decisions", veli, """{"documentId":"${it.str("id")}","accepted":true}""")
        }
        assertTrue(json(get("/api/groups", veli)).jsonArray.isNotEmpty())

        send("PUT", "/api/participants/$child", admin, """{"groupId":"$group","firstName":"Ayrılan","lastName":"Çocuk","active":false}""")

        val absence = send("POST", "/api/participants/$child/absence", veli, """{"date":"2099-01-01"}""")
        assertEquals(409, absence.status.value)
        assertEquals("participant_archived", json(absence).str("code"))
        assertEquals(409, send("POST", "/api/invites", admin, """{"participantId":"$child","relation":"Baba","phone":"05321112233"}""").status.value)
        // Çocuğun kendi geçmişi açık kalır; eski sınıfın kitlesi kapanır.
        assertEquals(200, get("/api/participants/$child", veli).status.value)
        assertTrue(json(get("/api/groups", veli)).jsonArray.isEmpty())
    }

    @Test
    fun `veli cok uzak bir gun icin devamsizlik bildiremez`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = json(get("/api/me", veli)).jsonObject.getValue("children").jsonArray.first().str("id")
        assertEquals(400, send("POST", "/api/participants/$child/absence", veli, """{"date":"2099-01-01"}""").status.value)
    }

    @Test
    fun `yarim kalan yukleme bakimda silinir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val groupId = UUID.fromString(json(get("/api/groups", admin)).jsonArray.first().str("id"))
        val now = Clock.System.now()
        val (orgId, uploader) = dbQuery {
            Users.selectAll().where { Users.email eq "mudur@papatya.test" }.single().let { it[Users.orgId] to it[Users.id] }
        }
        val stale = UUID.randomUUID()
        val fresh = UUID.randomUUID()
        dbQuery {
            listOf(stale to now - 2.days, fresh to now).forEach { (id, at) ->
                Posts.insert {
                    it[Posts.id] = id; it[Posts.orgId] = orgId; it[wholeSchool] = false; it[Posts.status] = "PENDING"
                    it[Posts.uploadedBy] = uploader; it[Posts.createdAt] = at
                }
                Media.insert {
                    it[Media.id] = id; it[Media.orgId] = orgId; it[Media.postId] = id; it[position] = 0; it[Media.groupId] = groupId; it[kind] = "PHOTO"
                    it[storageKey] = "org/$orgId/media/test/$id.jpg"; it[contentType] = "image/jpeg"; it[sizeBytes] = 10
                    it[status] = "PENDING"; it[uploadedBy] = uploader; it[createdAt] = at
                }
            }
        }
        val report = MaintenanceJob(TestServer.services).runOnce(now)
        assertTrue(report.abandonedUploads >= 1)
        assertFalse(dbQuery { Media.selectAll().where { Media.id eq stale }.any() })
        assertFalse(dbQuery { Posts.selectAll().where { Posts.id eq stale }.any() }, "Yayınlanmadan bırakılan boş gönderi de silinir")
        assertTrue(dbQuery { Media.selectAll().where { Media.id eq fresh }.any() })
        dbQuery { Posts.deleteWhere { Posts.id eq fresh } }
    }

    @Test
    fun `kuruma ya da kisiye bagli her tablo disa aktarilir ya da gerekcesiyle disarida birakilir`() {
        TestServer.services
        val scoped = runBlocking { dbQuery {
            exec(
                """SELECT DISTINCT table_name FROM information_schema.columns
                   WHERE table_schema = 'public' AND column_name IN ('org_id', 'participant_id', 'user_id')""",
            ) { rs -> generateSequence { if (rs.next()) rs.getString(1) else null }.toList() }.orEmpty()
        } }
        val missing = scoped.toSet() - OrganizationExport.exportedTables - OrganizationExport.excludedTables.keys
        assertTrue(missing.isEmpty(), "Dışa aktarımda unutulan tablolar: $missing")
    }

    @Test
    fun `istek siniri asilinca 429 ve Retry-After doner`() {
        TestServer.services
        val limited = createServices(
            TestServer.services.config.copy(rateLimit = RateLimitConfig(enabled = true, sensitivePerMinute = 3)),
            mailer = TestServer.mails,
        )
        testApplication {
            application { kresModule(limited) }
            val api = ApiClient(client)
            val codes = (1..5).map { api.send("GET", "/api/auth/invites/YOKBOYLE", "", "").status.value }
            assertEquals(listOf(404, 404, 404, 429, 429), codes)
            val response = api.send("GET", "/api/auth/invites/YOKBOYLE", "", "")
            assertNotNull(response.headers["Retry-After"])
            assertEquals("rate_limited", api.json(response).str("code"))
        }
    }

    @Test
    fun `istemci adresine yalnizca guvenilen vekilden gelince bakilir`() {
        val proxies = setOf("10.0.0.5")
        assertEquals("1.2.3.4", ClientAddress.of("1.2.3.4", "9.9.9.9", proxies))
        assertEquals("9.9.9.9", ClientAddress.of("10.0.0.5", "8.8.8.8, 9.9.9.9", proxies))
        assertEquals("10.0.0.5", ClientAddress.of("10.0.0.5", null, proxies))
    }
}
