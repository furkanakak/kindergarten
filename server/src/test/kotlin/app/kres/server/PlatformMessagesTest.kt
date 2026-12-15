package app.kres.server

import app.kres.server.core.Services
import app.kres.server.db.DeviceTokens
import app.kres.server.db.Notifications
import app.kres.server.db.Users
import app.kres.server.db.dbQuery
import app.kres.server.notify.Notifier
import app.kres.server.notify.PushMessage
import app.kres.server.notify.PushSender
import io.ktor.server.testing.testApplication
import kotlinx.datetime.Clock
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.util.UUID
import kotlin.test.*

/**
 * Platform Yönetimi ↔ kurum yöneticisi mesajlaşması: birden çok yöneticiye yazınca her birine ayrı konuşma, yalnızca alıcı
 * görür, alıcı cevap verir ve platform görür, alıcıya anlık bildirim gider (personel bildirimi kapalı olsa da), yönetici
 * olmayan / kapalı / başka kurumun alıcısı reddedilir, oturum alanları birbirine kapalıdır. Görüldü işaretleri.
 */
class PlatformMessagesTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.strOrNull(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private fun JsonElement.bool(key: String) = jsonObject[key]?.jsonPrimitive?.boolean ?: false
    private fun JsonElement.int(key: String) = jsonObject.getValue(key).jsonPrimitive.int

    private class RecordingPush : PushSender {
        val sent = mutableListOf<PushMessage>()
        override suspend fun send(messages: List<PushMessage>): Set<String> { sent += messages; return emptySet() }
    }

    /** Paylaşılan sunucu, ama anlık bildirimler [push]'a yazılır. */
    private fun runWithPush(push: RecordingPush, block: suspend ApiClient.() -> Unit) {
        val base = TestServer.services
        val services = Services(base.config, base.clock, base.storage, Notifier(push, base.clock), base.jwt, base.loginThrottle, base.mail, base.rateLimiter, base.sms)
        testApplication {
            application { kresModule(services) }
            ApiClient(client).block()
        }
    }

    private suspend fun ApiClient.meId(token: String): String = json(get("/api/me", token)).jsonObject.getValue("user").str("id")
    private suspend fun ApiClient.orgId(token: String): String = json(get("/api/me", token)).jsonObject.getValue("organization").str("id")

    /** Papatya'ya ikinci bir yönetici açar (platform destek akışıyla), e-postadaki linkle şifresini belirler ve girer. Dönüş: token, kimlik. */
    private suspend fun ApiClient.secondAdmin(platform: String, orgId: String): Pair<String, String> {
        val email = "mudur2.${System.nanoTime()}@papatya.test"
        val created = json(send("POST", "/api/platform/organizations/$orgId/admins", platform, """{"displayName":"İkinci Müdür","email":"$email"}"""))
        // Platform linki görmez; şifre linki yalnızca yöneticinin e-postasına gider.
        val token = TestServer.mailedPasswordToken(email)
        assertEquals(200, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$token","password":"IkinciSifre9"}""").status.value)
        val session = loginWith(email, "IkinciSifre9")
        json(get("/api/legal/documents", session)).jsonArray.forEach {
            send("POST", "/api/legal/decisions", session, """{"documentId":"${it.str("id")}","accepted":true}""")
        }
        return session to created.jsonObject.getValue("admin").str("id")
    }

    private suspend fun registerDevice(userId: String, token: String) = dbQuery {
        val row = Users.selectAll().where { Users.id eq UUID.fromString(userId) }.single()
        DeviceTokens.insert {
            it[DeviceTokens.token] = token; it[DeviceTokens.userId] = row[Users.id]; it[accountId] = row[Users.accountId]
            it[platform] = "android"; it[updatedAt] = Clock.System.now()
        }
    }

    @Test
    fun `birden cok yoneticiye ayri konusma, yalniz alici gorur, cevap ve goruldu iki yonlu`() {
        val push = RecordingPush()
        runWithPush(push) {
            val platform = platformLogin("platform@kres.test")
            val mudur = login("mudur@papatya.test")
            val mudurId = meId(mudur)
            val org = orgId(mudur)
            val (admin2, admin2Id) = secondAdmin(platform, org)
            val tokens = listOf("tok-pm-mudur", "tok-pm-admin2")
            registerDevice(mudurId, tokens[0])
            registerDevice(admin2Id, tokens[1])
            try {
                // Alıcı listesi: yalnızca hesabı açık yöneticiler; ad ve e-posta (çocuk verisi yok).
                val recipients = json(get("/api/platform/organizations/$org/message-recipients", platform)).jsonArray
                assertTrue(recipients.any { it.str("id") == mudurId } && recipients.any { it.str("id") == admin2Id })
                assertTrue(recipients.all { it.jsonObject.keys.all { k -> k in setOf("id", "displayName", "email") } })
                val elifId = meId(login("elif@papatya.test"))
                assertTrue(recipients.none { it.str("id") == elifId }, "Öğretmen alıcı listesinde yok")

                val sent = send("POST", "/api/platform/threads", platform,
                    """{"organizationId":"$org","recipientIds":["$mudurId","$admin2Id"],"body":"Yeni sürüm yarın yayında."}""")
                assertEquals(200, sent.status.value, sent.toString())
                val threads = json(sent).jsonArray
                assertEquals(2, threads.size)
                val mudurThread = threads.single { it.str("recipientId") == mudurId }.str("id")
                val admin2Thread = threads.single { it.str("recipientId") == admin2Id }.str("id")
                assertNotEquals(mudurThread, admin2Thread)

                // Anlık bildirim iki alıcıya da gitti; kutuya (personelin kutusu yok) yazılmadı.
                assertEquals(tokens.toSet(), push.sent.filter { it.data["type"] == "platform_message" }.map { it.token }.toSet())
                assertTrue(push.sent.all { it.data["threadId"] in setOf(mudurThread, admin2Thread) })
                assertFalse(dbQuery { Notifications.selectAll().where { Notifications.type eq "platform_message" }.any() })

                // Uygulamada: yalnızca alıcı görür, "Platform" olarak.
                val inList = json(get("/api/threads", mudur)).jsonArray.single { it.str("id") == mudurThread }
                assertTrue(inList.bool("platform"))
                assertTrue(inList.int("unreadCount") >= 1) // (başka testler aynı müdüre daha önce yazmış olabilir)
                assertTrue(json(get("/api/threads", mudur)).jsonArray.none { it.str("id") == admin2Thread })
                assertTrue(json(get("/api/threads", admin2)).jsonArray.none { it.str("id") == mudurThread })
                val elif = login("elif@papatya.test")
                val veli = login("veli@papatya.test")
                for (other in listOf(admin2, elif, veli)) {
                    assertEquals(404, get("/api/threads/$mudurThread/messages", other).status.value)
                    assertEquals(404, send("POST", "/api/threads/$mudurThread/messages", other, """{"body":"x"}""").status.value)
                }
                assertTrue(json(get("/api/threads", elif)).jsonArray.none { it.bool("platform") })

                // Platform tarafı: alıcı henüz açmadı, görüldü yok.
                val before = json(get("/api/platform/threads/$mudurThread", platform)).jsonObject
                assertNull(before.getValue("messages").jsonArray.last().strOrNull("seenAt"))

                // Müdür açar: platform mesajı "Platform" adıyla gelir; platform tarafında görüldü olur.
                val messages = json(get("/api/threads/$mudurThread/messages", mudur)).jsonArray
                val first = messages.last()
                assertTrue(first.bool("platform"))
                assertEquals("Platform", first.str("senderName"))
                assertEquals("platform", first.str("senderId"))
                val seen = json(get("/api/platform/threads/$mudurThread", platform)).jsonObject.getValue("messages").jsonArray.last()
                assertNotNull(seen.strOrNull("seenAt"), "Müdür açınca platform görüldüyü görür")
                assertEquals("Deniz Kaya", seen.str("senderName"), "Platform tarafında yazan çalışan görünür")
                assertNull(json(get("/api/platform/threads/$admin2Thread", platform)).jsonObject.getValue("messages").jsonArray.single().strOrNull("seenAt"))

                // Müdür cevap verir: platform listesinde okunmamış; platform açınca görüldü olur ve okunmamış sıfırlanır.
                assertEquals(200, send("POST", "/api/threads/$mudurThread/messages", mudur, """{"body":"Teşekkürler, hazırız."}""").status.value)
                val unread = json(get("/api/platform/threads?organizationId=$org", platform)).jsonArray.single { it.str("id") == mudurThread }
                assertEquals(1, unread.int("unreadCount"))
                assertFalse(unread.bool("lastFromPlatform"))
                assertEquals("Teşekkürler, hazırız.", unread.str("lastMessage"))
                assertNull(json(get("/api/threads/$mudurThread/messages", mudur)).jsonArray.last().strOrNull("seenAt"))
                val detail = json(get("/api/platform/threads/$mudurThread", platform)).jsonObject
                assertEquals(0, detail.getValue("thread").int("unreadCount"))
                assertEquals("Selin Aydın", detail.getValue("messages").jsonArray.last().str("senderName"))
                assertNotNull(json(get("/api/threads/$mudurThread/messages", mudur)).jsonArray.last().strOrNull("seenAt"), "Müdür platformun gördüğünü görür")

                // Platform cevabı aynı konuşmaya; yeni gönderim de aynı konuşmayı kullanır; her seferinde anlık bildirim.
                push.sent.clear()
                assertEquals(200, send("POST", "/api/platform/threads/$mudurThread/messages", platform, """{"body":"Harika."}""").status.value)
                val again = json(send("POST", "/api/platform/threads", platform, """{"organizationId":"$org","recipientIds":["$mudurId"],"body":"Bir şey daha."}""")).jsonArray
                assertEquals(mudurThread, again.single().str("id"))
                assertEquals(listOf(tokens[0], tokens[0]), push.sent.map { it.token })
                assertEquals(messages.size + 3, json(get("/api/threads/$mudurThread/messages", mudur)).jsonArray.size)

                val audit = json(get("/api/platform/audit?organizationId=$org", platform)).jsonArray
                assertTrue(audit.any { it.str("action") == "message.send" })
                assertTrue(audit.any { it.str("action") == "message.reply" })
                assertTrue(audit.none { it.str("summary").contains("Yeni sürüm") }, "Mesaj metni kayda yazılmaz")
            } finally {
                dbQuery { DeviceTokens.deleteWhere { token inList tokens } }
                // Diğer testler Papatya'nın tek açık yöneticisine dayanır ("son yönetici"); bu test için açılan kapatılır.
                dbQuery { Users.update({ Users.id eq UUID.fromString(admin2Id) }) { it[active] = false } }
            }
        }
    }

    @Test
    fun `yonetici olmayan, kapali, baska kurumun alicisi reddedilir`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val mudur = login("mudur@papatya.test")
        val org = orgId(mudur)
        val elifId = meId(login("elif@papatya.test"))
        val veliId = meId(login("veli@papatya.test"))
        val laleAdmin = meId(login("mudur@lale.test"))
        fun body(vararg ids: String) = """{"organizationId":"$org","recipientIds":[${ids.joinToString { "\"$it\"" }}],"body":"Merhaba"}"""

        val notAdmin = send("POST", "/api/platform/threads", platform, body(elifId))
        assertEquals(400, notAdmin.status.value)
        assertEquals("not_admin", json(notAdmin).str("code"))
        assertEquals(404, send("POST", "/api/platform/threads", platform, body(veliId)).status.value, "Veli alıcı olamaz")
        assertEquals(404, send("POST", "/api/platform/threads", platform, body(laleAdmin)).status.value, "Başka kurumun yöneticisi")
        assertEquals(400, send("POST", "/api/platform/threads", platform, body()).status.value, "Alıcısız")
        assertEquals(400, send("POST", "/api/platform/threads", platform, """{"organizationId":"$org","recipientIds":["${meId(mudur)}"],"body":"  "}""").status.value)
        assertEquals(404, send("POST", "/api/platform/threads", platform, """{"organizationId":"${UUID.randomUUID()}","recipientIds":["${meId(mudur)}"],"body":"x"}""").status.value)
        // Bir alıcı geçersizse hiçbir konuşma açılmaz.
        val beforeCount = json(get("/api/platform/threads?organizationId=$org", platform)).jsonArray.size
        assertEquals(400, send("POST", "/api/platform/threads", platform, body(meId(mudur), elifId)).status.value)
        assertEquals(beforeCount, json(get("/api/platform/threads?organizationId=$org", platform)).jsonArray.size)

        // Kapalı yönetici: yeni mesaj da cevap da reddedilir.
        val (_, admin2Id) = secondAdmin(platform, org)
        val thread = json(send("POST", "/api/platform/threads", platform, body(admin2Id))).jsonArray.single().str("id")
        // (Bu yönetici yalnızca bu test için açıldı; kapalı kalır.)
        dbQuery { Users.update({ Users.id eq UUID.fromString(admin2Id) }) { it[active] = false } }
        assertEquals(409, send("POST", "/api/platform/threads", platform, body(admin2Id)).status.value)
        assertEquals(409, send("POST", "/api/platform/threads/$thread/messages", platform, """{"body":"x"}""").status.value)
        assertFalse(json(get("/api/platform/threads/$thread", platform)).jsonObject.getValue("thread").bool("recipientActive"))
        assertTrue(json(get("/api/platform/organizations/$org/message-recipients", platform)).jsonArray.none { it.str("id") == admin2Id })
        // Kurum içi konuşmalar platform ucundan açılmaz.
        val elif = login("elif@papatya.test")
        val direct = json(send("POST", "/api/threads/direct", mudur, """{"userId":"$elifId"}""")).str("id")
        assertEquals(404, get("/api/platform/threads/$direct", platform).status.value)
        assertEquals(404, send("POST", "/api/platform/threads/$direct/messages", platform, """{"body":"x"}""").status.value)
        assertTrue(json(get("/api/platform/threads", platform)).jsonArray.none { it.str("id") == direct })
        assertEquals(200, get("/api/threads", elif).status.value)
    }

    @Test
    fun `mesajlar modulu kapaliyken yonetici platform konusmasini gorur ve cevaplar`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val mudur = login("mudur@papatya.test")
        val org = orgId(mudur)
        val thread = json(send("POST", "/api/platform/threads", platform,
            """{"organizationId":"$org","recipientIds":["${meId(mudur)}"],"body":"Modül kapalıyken de ulaşır"}""")).jsonArray.single().str("id")
        try {
            send("PUT", "/api/platform/organizations/$org/features", platform, """{"overrides":[{"feature":"MESSAGES","enabled":false}]}""")
            // Veli / personel mesajlaşması kapalı...
            assertEquals("feature_disabled", json(get("/api/threads", mudur)).str("code"))
            // ...ama platform konuşması açık: liste, okuma (görüldü), cevap.
            val inbox = json(get("/api/platform-inbox", mudur)).jsonArray
            val row = inbox.single { it.str("id") == thread }
            assertTrue(row.bool("platform"))
            assertTrue(row.int("unreadCount") >= 1)
            val messages = json(get("/api/platform-inbox/$thread/messages", mudur)).jsonArray
            assertEquals("Modül kapalıyken de ulaşır", messages.last().str("body"))
            assertTrue(messages.last().bool("platform"))
            val reply = send("POST", "/api/platform-inbox/$thread/messages", mudur, """{"body":"Cevabım"}""")
            assertEquals(200, reply.status.value)
            val detail = json(get("/api/platform/threads/$thread", platform)).jsonObject
            val platformMessages = detail.getValue("messages").jsonArray
            assertEquals("Cevabım", platformMessages.last().str("body"))
            assertNotNull(platformMessages.first { it.str("body") == "Modül kapalıyken de ulaşır" }.strOrNull("seenAt"), "Yönetici açınca görüldü")
            assertEquals(0, json(get("/api/platform-inbox", mudur)).jsonArray.single { it.str("id") == thread }.int("unreadCount"))
            // Kurum içi konuşmalar bu uçtan açılmaz; yönetici olmayan personel kullanamaz.
            val elif = login("elif@papatya.test")
            assertEquals(403, get("/api/platform-inbox", elif).status.value)
            assertEquals(404, get("/api/platform-inbox/${UUID.randomUUID()}/messages", mudur).status.value)
        } finally {
            send("PUT", "/api/platform/organizations/$org/features", platform, """{"overrides":[]}""")
        }
        assertEquals(200, get("/api/threads", mudur).status.value)
    }

    @Test
    fun `platform uclari kurum oturumunu, kurum uclari platform oturumunu reddeder`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val mudur = login("mudur@papatya.test")
        val org = orgId(mudur)
        listOf("/api/platform/threads", "/api/platform/organizations/$org/message-recipients").forEach {
            assertEquals(401, get(it, mudur).status.value, it)
        }
        assertEquals(401, send("POST", "/api/platform/threads", mudur, """{"organizationId":"$org","recipientIds":[],"body":"x"}""").status.value)
        val thread = json(send("POST", "/api/platform/threads", platform, """{"organizationId":"$org","recipientIds":["${meId(mudur)}"],"body":"Oturum testi"}""")).jsonArray.single().str("id")
        assertEquals(401, get("/api/platform/threads/$thread", mudur).status.value)
        assertEquals(401, get("/api/threads/$thread/messages", platform).status.value)
        assertEquals(401, send("POST", "/api/threads/$thread/messages", platform, """{"body":"x"}""").status.value)
        // Yalnızca yönetim ve destek ekibi: finans ne okur ne yazar; destek okur ve yazar.
        val finance = platformLogin("finans@kres.test")
        assertEquals(403, get("/api/platform/threads", finance).status.value)
        assertEquals(403, get("/api/platform/threads/$thread", finance).status.value)
        assertEquals(403, get("/api/platform/organizations/$org/message-recipients", finance).status.value)
        assertEquals(403, send("POST", "/api/platform/threads", finance, """{"organizationId":"$org","recipientIds":["${meId(mudur)}"],"body":"x"}""").status.value)
        assertEquals(403, send("POST", "/api/platform/threads/$thread/messages", finance, """{"body":"x"}""").status.value)
        val support = platformLogin("destek@kres.test")
        assertEquals(200, get("/api/platform/threads", support).status.value)
        assertEquals(200, send("POST", "/api/platform/threads/$thread/messages", support, """{"body":"Destekten"}""").status.value)
    }

    @Test
    fun `personel ve veli konusmalarinda goruldu karsi taraf acinca yazilir, ucuncu kisi yazamaz`() = TestServer.run {
        val mudur = login("mudur@papatya.test")
        val elif = login("elif@papatya.test")
        val zeynep = login("zeynep@papatya.test")
        val elifId = meId(elif)

        // Personel ↔ personel: Elif yazar; müdür açana kadar görülmedi, üçüncü kişinin denemesi işaretlemez.
        val direct = json(send("POST", "/api/threads/direct", mudur, """{"userId":"$elifId"}""")).str("id")
        val sent = json(send("POST", "/api/threads/$direct/messages", elif, """{"body":"Görüldü testi ${System.nanoTime()}"}"""))
        assertNull(sent.strOrNull("seenAt"))
        assertEquals(404, get("/api/threads/$direct/messages", zeynep).status.value)
        assertNull(json(get("/api/threads/$direct/messages", elif)).jsonArray.single { it.str("id") == sent.str("id") }.strOrNull("seenAt"))
        json(get("/api/threads/$direct/messages", mudur))
        assertNotNull(json(get("/api/threads/$direct/messages", elif)).jsonArray.single { it.str("id") == sent.str("id") }.strOrNull("seenAt"))

        // Veli ↔ sınıf: veli yazar, sınıfın öğretmeni açınca görüldü; öğretmenin mesajı başka öğretmen (müdür) açınca değil,
        // veli açınca görüldü olur.
        val veli = login("veli@papatya.test")
        val child = json(get("/api/me", veli)).jsonObject.getValue("children").jsonArray.first { it.str("firstName") == "Defne" }.str("id")
        val classThread = json(send("POST", "/api/threads", veli, """{"participantId":"$child"}""")).str("id")
        val fromVeli = json(send("POST", "/api/threads/$classThread/messages", veli, """{"body":"Veliden ${System.nanoTime()}"}""")).str("id")
        val teacher = listOf(elif, zeynep).first { get("/api/threads/$classThread/messages", it).status.value == 200 }
        assertNotNull(json(get("/api/threads/$classThread/messages", veli)).jsonArray.single { it.str("id") == fromVeli }.strOrNull("seenAt"))
        val fromTeacher = json(send("POST", "/api/threads/$classThread/messages", teacher, """{"body":"Öğretmenden ${System.nanoTime()}"}""")).str("id")
        json(get("/api/threads/$classThread/messages", mudur))
        assertNull(json(get("/api/threads/$classThread/messages", teacher)).jsonArray.single { it.str("id") == fromTeacher }.strOrNull("seenAt"))
        json(get("/api/threads/$classThread/messages", veli))
        assertNotNull(json(get("/api/threads/$classThread/messages", teacher)).jsonArray.single { it.str("id") == fromTeacher }.strOrNull("seenAt"))
    }
}
