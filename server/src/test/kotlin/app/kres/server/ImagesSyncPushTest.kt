package app.kres.server

import app.kres.server.core.FixedClock
import app.kres.server.core.SystemClock
import app.kres.server.db.*
import app.kres.server.notify.*
import app.kres.shared.model.MediaKind
import app.kres.shared.model.NotificationType
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.*
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.UUID
import kotlin.test.*
import kotlin.time.Duration.Companion.minutes

/** Görsel yüklemeleri, çevrimdışı yoklama eşitlemesi, APNs ve anlık bildirim yönlendirmesi. */
class ImagesSyncPushTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private val JsonElement.arr get() = jsonArray
    private val png = ByteArray(2048) { (it % 251).toByte() }

    /** Yükleme linki al, dosyayı yükle, tamamla. */
    private suspend fun ApiClient.uploadImage(path: String, token: String, bytes: ByteArray = png): JsonElement {
        val ticket = json(send("POST", path, token, """{"contentType":"image/png","sizeBytes":${bytes.size}}"""))
        val headers = ticket.jsonObject.getValue("headers").jsonObject.mapValues { it.value.jsonPrimitive.content }
        assertTrue(upload(ticket.str("uploadUrl"), headers, bytes).status.value in 200..299)
        return json(send("POST", "/api/uploads/${ticket.str("uploadId")}/complete", token, "{}"))
    }

    // ---------- Görseller ----------

    @Test
    fun `profil fotografi yuklenir, degisince eskisi silinir, kaldirilir`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val first = uploadImage("/api/me/photo", elif)
        assertEquals("USER_PHOTO", first.str("purpose"))
        assertContentEquals(png, download(first.str("url")))
        assertEquals(first.str("url").substringBefore('?'), json(get("/api/me", elif)).jsonObject.getValue("user").optStr("photoUrl")?.substringBefore('?'))

        val second = uploadImage("/api/me/photo", elif, ByteArray(1024) { 7 })
        assertNotEquals(first.str("url").substringBefore('?'), second.str("url").substringBefore('?'))
        assertEquals(404, getRaw(first.str("url")), "Eski fotoğraf depolamadan silinir")

        assertEquals(200, send("DELETE", "/api/me/photo", elif, "").status.value)
        assertNull(json(get("/api/me", elif)).jsonObject.getValue("user").optStr("photoUrl"))

        // Tür ve boyut sınırları; yüklemeyi başkası tamamlayamaz; boyut tutmazsa reddedilir.
        assertEquals(400, send("POST", "/api/me/photo", elif, """{"contentType":"image/gif","sizeBytes":100}""").status.value)
        assertEquals(400, send("POST", "/api/me/photo", elif, """{"contentType":"image/png","sizeBytes":${10L * 1024 * 1024}}""").status.value)
        val ticket = json(send("POST", "/api/me/photo", elif, """{"contentType":"image/png","sizeBytes":${png.size}}"""))
        assertEquals(404, send("POST", "/api/uploads/${ticket.str("uploadId")}/complete", login("burak@papatya.test"), "{}").status.value)
        val headers = ticket.jsonObject.getValue("headers").jsonObject.mapValues { it.value.jsonPrimitive.content }
        upload(ticket.str("uploadUrl"), headers, png.copyOf(100))
        assertEquals(400, send("POST", "/api/uploads/${ticket.str("uploadId")}/complete", elif, "{}").status.value)
    }

    @Test
    fun `cocuk fotografini veli koyar, personel ancak fotograf izniyle`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = json(get("/api/me", veli)).jsonObject.getValue("children").arr.first()
        val image = uploadImage("/api/participants/${child.str("id")}/photo", veli)
        assertEquals("PARTICIPANT_PHOTO", image.str("purpose"))

        val admin = login("mudur@papatya.test")
        val roster = json(get("/api/groups", admin)).arr.flatMap { g -> json(get("/api/groups/${g.str("id")}/participants", admin)).arr }
        val withoutConsent = roster.first { it.str("mediaConsent") == "false" }
        val refused = send("POST", "/api/participants/${withoutConsent.str("id")}/photo", admin, """{"contentType":"image/png","sizeBytes":10}""")
        assertEquals(409, refused.status.value)
        val withConsent = roster.first { it.str("mediaConsent") == "true" }
        assertEquals("PARTICIPANT_PHOTO", uploadImage("/api/participants/${withConsent.str("id")}/photo", admin).str("purpose"))
        // Veli başka bir çocuğa fotoğraf koyamaz (çocuk ona görünmez).
        val other = roster.first { it.str("id") != child.str("id") }
        assertEquals(404, send("POST", "/api/participants/${other.str("id")}/photo", veli, """{"contentType":"image/png","sizeBytes":10}""").status.value)
        assertEquals(403, send("POST", "/api/participants/${withConsent.str("id")}/photo", login("muhasebe@papatya.test"),
            """{"contentType":"image/png","sizeBytes":10}""").status.value)
    }

    @Test
    fun `etkinlik kapagi hazir setten ya da yuklemeyle`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val start = Clock.System.now() + (24 * 60).minutes
        val event = json(send("POST", "/api/events", admin, """{"title":"Bahar şenliği","description":"Bahçede","startsAt":"$start","coverPreset":"NATURE"}"""))
        assertEquals("NATURE", event.str("coverPreset"))
        val id = event.str("id")

        val cover = uploadImage("/api/events/$id/cover", admin)
        val withCover = json(get("/api/events", admin)).arr.first { it.str("id") == id }
        assertNull(withCover.optStr("coverPreset"))
        assertEquals(cover.str("url").substringBefore('?'), withCover.optStr("coverUrl")?.substringBefore('?'))

        val preset = json(send("PUT", "/api/events/$id/cover", admin, """{"preset":"CELEBRATION"}"""))
        assertEquals("CELEBRATION", preset.str("coverPreset"))
        assertNull(preset.optStr("coverUrl"))
        assertEquals(404, getRaw(cover.str("url")), "Yüklenen kapak hazır sete geçince silinir")

        assertEquals(403, send("PUT", "/api/events/$id/cover", login("veli@papatya.test"), """{"preset":"ART"}""").status.value)
        assertEquals(200, send("DELETE", "/api/events/$id/cover", admin, "").status.value)
        assertNull(json(get("/api/events", admin)).arr.first { it.str("id") == id }.optStr("coverPreset"))
    }

    @Test
    fun `video kucuk resmi yalnizca videoya eklenir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val group = json(get("/api/groups", admin)).arr.first().str("id")
        val (videoId, photoId) = dbQuery {
            val org = Groups.selectAll().where { Groups.id eq UUID.fromString(group) }.single()[Groups.orgId]
            val adminId = Users.selectAll().where { Users.email eq "mudur@papatya.test" }.single()[Users.id]
            val post = UUID.randomUUID()
            Posts.insert {
                it[id] = post; it[orgId] = org; it[wholeSchool] = false; it[status] = "READY"; it[uploadedBy] = adminId; it[createdAt] = Clock.System.now()
            }
            PostGroups.insert { it[postId] = post; it[groupId] = UUID.fromString(group) }
            listOf(MediaKind.VIDEO, MediaKind.PHOTO).map { kind ->
                UUID.randomUUID().also { id ->
                    Media.insert {
                        it[Media.id] = id; it[orgId] = org; it[postId] = post; it[position] = 0
                        it[groupId] = UUID.fromString(group); it[Media.kind] = kind.name
                        it[storageKey] = "org/$org/media/test/$id.bin"; it[contentType] = if (kind == MediaKind.VIDEO) "video/mp4" else "image/jpeg"
                        it[sizeBytes] = 10; it[status] = "READY"; it[uploadedBy] = adminId; it[createdAt] = Clock.System.now()
                    }
                }
            }
        }
        assertEquals("VIDEO_THUMBNAIL", uploadImage("/api/media/$videoId/thumbnail", admin).str("purpose"))
        assertNotNull(dbQuery { Media.selectAll().where { Media.id eq videoId }.single()[Media.thumbnailKey] })
        assertEquals(400, send("POST", "/api/media/$photoId/thumbnail", admin, """{"contentType":"image/png","sizeBytes":10}""").status.value)
        dbQuery {
            val post = Media.selectAll().where { Media.id eq videoId }.single()[Media.postId]
            Posts.deleteWhere { id eq post }
        }
    }

    // ---------- Çevrimdışı yoklama ----------

    @Test
    fun `cevrimdisi yoklama bir kez uygulanir, sonradan degisen kayit ezilmez`() {
        // Sunucu saati birkaç gün önceye sabitlenir: eşitleme yalnızca kurumun bugününü kabul eder (geçmiş gün kilidi)
        // ve testin gerçek bugünün demo yoklamasını değiştirmemesi gerekir.
        val istanbul = TimeZone.of("Europe/Istanbul")
        val day = Clock.System.now().toLocalDateTime(istanbul).date.minus(DatePeriod(days = 7))
        val clock = FixedClock(LocalDateTime(day.year, day.month, day.dayOfMonth, 11, 0).toInstant(istanbul))
        TestServer.runAt(clock) { offlineSync(day, recordedAt = clock.instant - 30.minutes) }
    }

    private suspend fun ApiClient.offlineSync(day: LocalDate, recordedAt: Instant) {
        val elif = login("elif@papatya.test")
        val group = json(get("/api/me", login("veli@papatya.test"))).jsonObject.getValue("children").arr.first().str("groupId")
        val children = json(get("/api/groups/$group/participants", elif)).arr.map { it.str("id") }

        // Cihaz çevrimdışıyken başka bir öğretmen ilk çocuğu çevrimiçi işaretledi (cihazdakinden sonra).
        send("PUT", "/api/groups/$group/attendance", elif, """{"date":"$day","marks":[{"participantId":"${children[0]}","status":"ABSENT","note":"çevrimiçi"}]}""")

        val opId = "op-" + UUID.randomUUID()
        val ops = """{"ops":[
            {"opId":"$opId","groupId":"$group","date":"$day","recordedAt":"$recordedAt",
             "marks":[{"participantId":"${children[0]}","status":"PRESENT"},{"participantId":"${children[1]}","status":"PRESENT"}]},
            {"opId":"$opId-future","groupId":"$group","date":"${day.plus(DatePeriod(days = 1))}","recordedAt":"$recordedAt","marks":[]},
            {"opId":"$opId-old","groupId":"$group","date":"${day.minus(DatePeriod(days = 1))}","recordedAt":"$recordedAt","marks":[]}
        ]}"""
        val results = json(send("POST", "/api/sync/attendance", elif, ops)).arr
        assertEquals("PARTIAL", results[0].str("status"))
        assertEquals(listOf(children[0]), results[0].jsonObject.getValue("conflicts").arr.map { it.jsonPrimitive.content })
        assertEquals("REJECTED", results[1].str("status"))
        assertEquals("future_day", results[1].str("errorCode"))
        assertEquals("REJECTED", results[2].str("status"))
        assertEquals("past_day_locked", results[2].str("errorCode"))

        val attendance = json(get("/api/groups/$group/attendance?date=$day", elif)).arr
        assertEquals("ABSENT", attendance.first { it.str("participantId") == children[0] }.str("status"), "Sonraki çevrimiçi kayıt ezilmez")
        assertEquals("PRESENT", attendance.first { it.str("participantId") == children[1] }.str("status"))

        // Aynı işlem yeniden gelirse uygulanmaz (ör. yanıt cihaza ulaşmadan bağlantı koptu).
        send("PUT", "/api/groups/$group/attendance", elif, """{"date":"$day","marks":[{"participantId":"${children[1]}","status":"ABSENT"}]}""")
        val again = json(send("POST", "/api/sync/attendance", elif, ops)).arr
        assertEquals("DUPLICATE", again[0].str("status"))
        assertEquals("ABSENT", json(get("/api/groups/$group/attendance?date=$day", elif)).arr.first { it.str("participantId") == children[1] }.str("status"))

        assertEquals(400, send("POST", "/api/sync/attendance", elif, """{"ops":[]}""").status.value)
        assertEquals(400, send("POST", "/api/sync/attendance", elif,
            """{"ops":[{"opId":"a b","groupId":"$group","date":"$day","recordedAt":"$recordedAt","marks":[]}]}""").status.value)
        assertEquals(403, send("POST", "/api/sync/attendance", login("veli@papatya.test"), ops).status.value)
    }

    // ---------- Anlık bildirim ----------

    private class RecordingPush(private val invalid: Set<String> = emptySet()) : PushSender {
        val sent = mutableListOf<PushMessage>()
        override suspend fun send(messages: List<PushMessage>): Set<String> { sent += messages; return messages.map { it.token }.filter { it in invalid }.toSet() }
    }

    @Test
    fun `iOS cihazlari APNs'e, digerleri FCM'e gider`() = runBlocking {
        val apns = RecordingPush(invalid = setOf("ios-eski"))
        val fcm = RecordingPush()
        val router = PlatformRoutingPushSender(mapOf("ios" to apns), fallback = fcm)
        val invalid = router.send(listOf(
            PushMessage("ios-1", "t", "b", emptyMap(), "ios"),
            PushMessage("ios-eski", "t", "b", emptyMap(), "ios"),
            PushMessage("android-1", "t", "b", emptyMap(), "android"),
            PushMessage("web-1", "t", "b", emptyMap(), "web"),
        ))
        assertEquals(listOf("ios-1", "ios-eski"), apns.sent.map { it.token })
        assertEquals(listOf("android-1", "web-1"), fcm.sent.map { it.token })
        assertEquals(setOf("ios-eski"), invalid)
    }

    @Test
    fun `APNs istegi imzali belirtecle gider, gecersiz cihaz bildirilir`() = runBlocking {
        val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val calls = mutableListOf<Triple<String, Map<String, String>, String>>()
        val transport = ApnsTransport { url, headers, body ->
            calls += Triple(url, headers, body)
            when {
                url.endsWith("/gone") -> 410 to """{"reason":"Unregistered"}"""
                url.endsWith("/bad") -> 400 to """{"reason":"BadDeviceToken"}"""
                url.endsWith("/busy") -> 429 to """{"reason":"TooManyRequests"}"""
                else -> 200 to ""
            }
        }
        var now = 1_800_000_000L
        val sender = ApnsPushSender(keys.private, "KEY123", "TEAM123", "app.kres.veli", sandbox = true, transport = transport, nowSeconds = { now })
        val invalid = sender.send(listOf("ok", "gone", "bad", "busy").map { PushMessage(it, "Başlık", "Metin", mapOf("pollId" to "p1"), "ios") })
        assertEquals(setOf("gone", "bad"), invalid)

        val (url, headers, body) = calls.first()
        assertEquals("https://api.sandbox.push.apple.com/3/device/ok", url)
        assertEquals("app.kres.veli", headers["apns-topic"])
        val payload = Json.parseToJsonElement(body).jsonObject
        assertEquals("Başlık", payload.getValue("aps").jsonObject.getValue("alert").jsonObject.getValue("title").jsonPrimitive.content)
        assertEquals("p1", payload.getValue("pollId").jsonPrimitive.content)

        // Belirteç ES256 ile imzalı; açık anahtarla doğrulanır.
        val jwt = headers.getValue("authorization").removePrefix("bearer ")
        val (h, c, sig) = jwt.split('.')
        val verified = Signature.getInstance("SHA256withECDSAinP1363Format").apply {
            initVerify(keys.public)
            update("$h.$c".toByteArray())
        }.verify(Base64.getUrlDecoder().decode(sig))
        assertTrue(verified)
        assertTrue(String(Base64.getUrlDecoder().decode(h)).contains("\"kid\":\"KEY123\""))
        assertTrue(String(Base64.getUrlDecoder().decode(c)).contains("\"iss\":\"TEAM123\""))

        // 50 dakika içinde aynı belirteç, sonra yenisi.
        assertEquals(jwt, sender.providerToken())
        now += 51 * 60
        assertNotEquals(jwt, sender.providerToken())
    }

    @Test
    fun `kategoride anlik bildirimi kapatan kullaniciya push gitmez, kutuya yine duser`() = TestServer.run {
        val push = RecordingPush()
        val notifier = Notifier(push, SystemClock)
        val (on, off) = dbQuery {
            // Demo velinin Lale'de de üyeliği var; testin konusu Papatya üyelikleri.
            val rows = Users.selectAll().where { Users.email inList listOf("veli@papatya.test", "veli2@papatya.test") }.toList()
            val papatya = rows.first { it[Users.email] == "veli2@papatya.test" }[Users.orgId]
            val users = rows.filter { it[Users.orgId] == papatya }.associate { it[Users.email] to (it[Users.id] to it[Users.accountId]) }
            val (on, onAccount) = users.getValue("veli2@papatya.test")
            val (off, offAccount) = users.getValue("veli@papatya.test")
            listOf(Triple(on, onAccount, "tok-on"), Triple(off, offAccount, "tok-off")).forEach { (user, account, token) ->
                DeviceTokens.insert { it[DeviceTokens.token] = token; it[userId] = user; it[accountId] = account; it[platform] = "ios"; it[updatedAt] = Clock.System.now() }
            }
            NotificationPreferences.insert { it[userId] = off; it[category] = "COMMUNITY"; it[NotificationPreferences.push] = false }
            on to off
        }
        try {
            notifier.notify(listOf(on, off), NotificationType.BULLETIN, "Bülten", "Yeni sayı", mapOf("bulletinId" to "b1"))
            assertEquals(listOf("tok-on"), push.sent.map { it.token })
            assertEquals("ios", push.sent.single().platform)
            assertTrue(dbQuery { Notifications.selectAll().where { (Notifications.userId eq off) and (Notifications.type eq "bulletin") }.any() })
        } finally {
            dbQuery {
                DeviceTokens.deleteWhere { token inList listOf("tok-on", "tok-off") }
                NotificationPreferences.deleteWhere { userId eq off }
            }
        }
    }
}
