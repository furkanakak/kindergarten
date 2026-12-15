package app.kres.server

import app.kres.server.core.LifecycleJob
import app.kres.server.db.Organizations
import app.kres.server.db.dbQuery
import app.kres.server.storage.StorageKeys
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.io.ByteArrayInputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.test.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

/**
 * Kurum yaşam döngüsü: deneme uyarısı ve bitişi, kapatma, 30 günlük bekleme, dışa aktarma, geri açma,
 * zamanlı ve hemen silme, KVKK silme kaydı. Her test kendi kurumunu açar; demo kurumlara dokunulmaz.
 * Zaman, işin `runOnce(now)` parametresiyle ileri alınır.
 */
class LifecycleTest {
    private val s get() = TestServer.services
    private val job get() = LifecycleJob(s)

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.strOrNull(key: String) = jsonObject[key]?.takeUnless { it is JsonNull }?.jsonPrimitive?.content

    /** Yeni kurum açar; yöneticinin şifresini belirleyip oturum açar. */
    private suspend fun ApiClient.newOrganization(platform: String, trialDays: Int = 14): Triple<String, String, String> {
        val tag = UUID.randomUUID().toString().take(8)
        val name = "Yaşam Döngüsü $tag"
        val email = "mudur-$tag@ornek.test"
        val created = json(
            send("POST", "/api/platform/organizations", platform, """{"name":"$name","trialDays":$trialDays,"adminName":"Müdür $tag","adminEmail":"$email"}"""),
        )
        val token = TestServer.mailedPasswordToken(email)
        assertEquals(200, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$token","password":"Gizli-Sifre-2026"}""").status.value)
        val id = created.jsonObject.getValue("organization").str("id")
        return Triple(id, name, email)
    }

    private suspend fun ApiClient.adminLogin(email: String) = loginWith(email, "Gizli-Sifre-2026")

    private fun status(orgId: String) = runBlocking {
        dbQuery { Organizations.selectAll().where { Organizations.id eq UUID.fromString(orgId) }.singleOrNull()?.get(Organizations.status) }
    }

    @Test
    fun `yeni kurum yoneticisine sifre linki e-postayla da gider`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val (_, _, email) = newOrganization(platform)
        val mail = TestServer.mails.to(email).single()
        assertEquals("Şifrenizi belirleyin", mail.subject)
        assertTrue("/sifre/" in mail.text)
    }

    @Test
    fun `deneme bitmeden uyari bir kez gider, bitince kurum pasife duser`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val (id, name, email) = newOrganization(platform, trialDays = 10)
        val orgId = UUID.fromString(id)
        val today = Clock.System.now().toLocalDateTime(TimeZone.of("Europe/Istanbul")).date
        val endsOn = today.plus(10, DateTimeUnit.DAY)
        val warnAt = Clock.System.now() + 8.days

        // Bitişe 3 günden fazla var: uyarı yok.
        assertEquals(0, job.runOnce(Clock.System.now(), only = listOf(orgId)).trialWarnings)
        // Bitişe 2 gün kala: kuruma ve platform yöneticisine uyarı; ikinci turda tekrar gitmez.
        assertEquals(1, job.runOnce(warnAt, only = listOf(orgId)).trialWarnings)
        assertEquals(0, job.runOnce(warnAt + 1.hours, only = listOf(orgId)).trialWarnings)
        assertTrue(TestServer.mails.to(email).any { "deneme süreniz" in it.subject && name in it.subject })
        assertTrue(TestServer.mails.to("platform@kres.test").any { it.subject == "Deneme bitiyor: $name (${endsOn.dayOfMonth.toString().padStart(2, '0')}.${endsOn.monthNumber.toString().padStart(2, '0')}.${endsOn.year})" })

        val session = adminLogin(email)
        val report = job.runOnce(Clock.System.now() + 12.days, only = listOf(orgId))
        assertEquals(1, report.trialsExpired)
        assertEquals("SUSPENDED", status(id))
        // Oturum düştü, yeniden giriş kapalı; veri duruyor.
        assertEquals(401, get("/api/me", session).status.value)
        assertEquals(403, send("POST", "/api/auth/login", "", """{"email":"$email","password":"Gizli-Sifre-2026"}""").status.value)
        val audit = json(get("/api/platform/audit?organizationId=$id", platform)).jsonArray
        assertTrue(audit.any { it.str("action") == "organization.trial_expired" && it.str("actorName") == "Sistem" })

        // Platform yöneticisi deneme bitişini uzatıp kurumu elle tekrar açabilir.
        val longer = today.plus(30, DateTimeUnit.DAY)
        val reopened = send("PUT", "/api/platform/organizations/$id", platform, """{"name":"$name","status":"TRIAL","trialEndsAt":"$longer"}""")
        assertEquals(200, reopened.status.value, reopened.toString())
        assertEquals(longer.toString(), json(reopened).str("trialEndsAt"))
        assertEquals(200, send("POST", "/api/auth/login", "", """{"email":"$email","password":"Gizli-Sifre-2026"}""").status.value)
    }

    @Test
    fun `kapatilan kurumda yalnizca yonetici girer ve yalnizca disa aktarabilir, geri acilabilir`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val (id, name, email) = newOrganization(platform, trialDays = 0)
        val before = adminLogin(email)

        // Destek kapatamaz; genel güncelleme ile de kapatılamaz.
        assertEquals(403, send("POST", "/api/platform/organizations/$id/close", platformLogin("destek@kres.test"), """{"reason":"deneme"}""").status.value)
        val viaUpdate = send("PUT", "/api/platform/organizations/$id", platform, """{"name":"$name","status":"CANCELLED"}""")
        assertEquals("use_close", json(viaUpdate).str("code"))
        assertEquals(400, send("POST", "/api/platform/organizations/$id/close", platform, """{"reason":"  "}""").status.value)

        val closed = json(send("POST", "/api/platform/organizations/$id/close", platform, """{"reason":"Kurum sözleşmeyi bitirdi"}"""))
        assertEquals("CANCELLED", closed.str("status"))
        val due = kotlinx.datetime.Instant.parse(closed.str("deletionDueAt"))
        assertTrue(due - kotlinx.datetime.Instant.parse(closed.str("closedAt")) == 30.days)
        assertTrue(TestServer.mails.to(email).any { it.subject == "$name hesabı kapatıldı" })
        assertEquals(401, get("/api/me", before).status.value, "açık oturumlar kapanır")

        val admin = adminLogin(email)
        val me = json(get("/api/me", admin)).jsonObject
        assertEquals(due.toString(), me.getValue("closure").str("deletionDueAt"))
        val blocked = get("/api/groups", admin)
        assertEquals(403, blocked.status.value)
        assertEquals("organization_closed", json(blocked).str("code"))

        // Dışa aktarma: ZIP'te kayıtlar ve logo var; şifre özeti yok.
        s.storage.put(StorageKeys.logo(id, 9, "image/png"), byteArrayOf(1, 2, 3), "image/png")
        dbQuery { Organizations.update({ Organizations.id eq UUID.fromString(id) }) { it[logoKey] = StorageKeys.logo(id, 9, "image/png") } }
        val export = json(send("POST", "/api/organization/export", admin, "{}"))
        val entries = unzip(download(export.str("url")))
        assertTrue("BENIOKU.txt" in entries)
        val users = Json.parseToJsonElement(entries.getValue("kayitlar/users.json").decodeToString()).jsonArray
        assertEquals(email, users.single().str("email"))
        assertTrue(users.single().jsonObject.keys.none { it == "password_hash" })
        assertTrue(entries.keys.any { it.startsWith("dosyalar/") && it.endsWith("logo-v9.png") })
        assertEquals(1, export.jsonObject.getValue("mediaFiles").jsonPrimitive.int)

        // Geri açma: kurum aktif olur, kapanış bilgisi silinir.
        val reopened = json(send("POST", "/api/platform/organizations/$id/reopen", platform, "{}"))
        assertEquals("ACTIVE", reopened.str("status"))
        assertNull(reopened.strOrNull("deletionDueAt"))
        assertEquals(200, get("/api/groups", adminLogin(email)).status.value)
        assertEquals(409, send("POST", "/api/platform/organizations/$id/reopen", platform, "{}").status.value)
    }

    @Test
    fun `bekleme suresi dolunca kurum dosyalariyla kalici silinir, silme kaydi kalir`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val (id, name, email) = newOrganization(platform, trialDays = 0)
        val orgId = UUID.fromString(id)
        val mediaKey = StorageKeys.media(id, UUID.randomUUID().toString(), "image/jpeg", 2026, 12)
        s.storage.put(mediaKey, ByteArray(10), "image/jpeg")
        // Denemesiz kurumun ilk ödeme dönemi hemen açılır; ödendi işaretlenir.
        val payment = json(get("/api/platform/payments?organizationId=$id", platform)).jsonArray.single().str("id")
        assertEquals(200, send("POST", "/api/platform/payments/$payment/status", platform, """{"paid":true}""").status.value)

        send("POST", "/api/platform/organizations/$id/close", platform, """{"reason":"Ayrıldı"}""")
        val closedAt = Clock.System.now()

        // Silmeye 3 günden az kala platform yöneticilerine uyarı (bir kez).
        assertEquals(1, job.runOnce(closedAt + 28.days, only = listOf(orgId)).deletionWarnings)
        assertEquals(0, job.runOnce(closedAt + 28.days + 2.hours, only = listOf(orgId)).deletionWarnings)
        assertTrue(TestServer.mails.to("platform@kres.test").any { it.subject.startsWith("Kalıcı silme yaklaşıyor: $name") })
        assertEquals(0, job.runOnce(closedAt + 29.days, only = listOf(orgId)).deleted, "süre dolmadan silinmez")

        // İki sunucu aynı anda silerse kayıt, değişiklik kaydı ve e-posta bir kez yazılır.
        val reports = coroutineScope {
            listOf(async { job.runOnce(closedAt + 31.days, only = listOf(orgId)) }, async { job.runOnce(closedAt + 31.days, only = listOf(orgId)) }).awaitAll()
        }
        assertEquals(1, reports.sumOf { it.deleted })
        assertNull(status(id))
        assertNull(s.storage.sizeOf(mediaKey), "medya dosyası da silinir")
        assertEquals(401, send("POST", "/api/auth/login", "", """{"email":"$email","password":"Gizli-Sifre-2026"}""").status.value)

        val record = json(get("/api/platform/deletions", platform)).jsonArray.single { it.str("organizationId") == id }
        assertEquals("SCHEDULED", record.str("mode"))
        assertEquals("Sistem", record.str("deletedBy"))
        assertEquals("Ayrıldı", record.str("closedReason"))
        assertTrue("dosya: 1" in record.str("summary"), record.str("summary"))
        val audit = json(get("/api/platform/audit", platform)).jsonArray
        assertEquals(1, audit.count { it.str("action") == "organization.delete" && it.strOrNull("organizationName") == name })
        assertEquals(1, TestServer.mails.to("platform@kres.test").count { it.subject.startsWith("Kurum kalıcı silindi: $name") })
        // Ödeme kaydı platformda kalır, kurum adıyla.
        val kept = json(get("/api/platform/payments", platform)).jsonArray.single { it.str("id") == payment }
        assertEquals(name, kept.str("organizationName"))
        assertNull(kept.strOrNull("organizationId"))
    }

    @Test
    fun `platform yoneticisi kurum adini yazarak hemen silebilir`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val (id, name, _) = newOrganization(platform)

        val wrong = send("POST", "/api/platform/organizations/$id/delete", platform, """{"confirmName":"${name.lowercase()}"}""")
        assertEquals("confirm_mismatch", json(wrong).str("code"))
        assertEquals(403, send("POST", "/api/platform/organizations/$id/delete", platformLogin("destek@kres.test"), """{"confirmName":"$name"}""").status.value)
        assertNotNull(status(id))

        val record = json(send("POST", "/api/platform/organizations/$id/delete", platform, """{"confirmName":"$name"}"""))
        assertEquals("IMMEDIATE", record.str("mode"))
        assertEquals("Deniz Kaya", record.str("deletedBy"))
        assertNull(status(id))
        assertEquals(404, send("POST", "/api/platform/organizations/$id/delete", platform, """{"confirmName":"$name"}""").status.value)
    }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> = buildMap {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            generateSequence { zip.nextEntry }.forEach { put(it.name, zip.readBytes()) }
        }
    }
}
