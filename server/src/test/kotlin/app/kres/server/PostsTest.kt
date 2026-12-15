package app.kres.server

import app.kres.server.db.*
import kotlinx.datetime.Clock
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import java.util.UUID
import kotlin.test.*

/**
 * Gönderiler: birden fazla fotoğraf / video, kitle sınıflar ya da tüm okul. Veli çocuğunun sınıfına ve tüm okula
 * gidenleri görür; eski etiketli paylaşımlar etiketli çocuğun velisine görünmeye devam eder.
 */
class PostsTest {
    private val JsonElement.arr get() = jsonArray
    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.list(key: String) = jsonObject.getValue(key).jsonArray

    private fun item(kind: String, type: String, size: Long) = """{"kind":"$kind","contentType":"$type","sizeBytes":$size}"""

    private fun postBody(groups: List<String>, wholeSchool: Boolean, vararg items: String, caption: String = "Test") =
        """{"groupIds":[${groups.joinToString { "\"$it\"" }}],"wholeSchool":$wholeSchool,"caption":"$caption","items":[${items.joinToString(",")}]}"""

    /** Gönderiyi açar, dosyaları yükler, yayınlar; yayınlanan gönderiyi döner. */
    private suspend fun ApiClient.publish(token: String, body: String, sizes: List<Int>): JsonElement {
        val created = send("POST", "/api/posts", token, body)
        assertEquals(200, created.status.value, created.toString())
        val ticket = json(created)
        ticket.list("uploads").zip(sizes).forEach { (u, size) ->
            val headers = u.jsonObject.getValue("headers").jsonObject.mapValues { it.value.jsonPrimitive.content }
            assertTrue(upload(u.str("uploadUrl"), headers, ByteArray(size)).status.value in 200..299)
        }
        val done = send("POST", "/api/posts/${ticket.str("postId")}/complete", token, "{}")
        assertEquals(200, done.status.value)
        return json(done)
    }

    private suspend fun ApiClient.feedIds(token: String, query: String = ""): Set<String> =
        json(get("/api/posts?limit=50$query", token)).list("items").map { it.str("id") }.toSet()

    private suspend fun ApiClient.groupsByName(token: String): Map<String, String> =
        json(get("/api/groups", token)).arr.associate { it.str("name") to it.str("id") }

    @Test
    fun `bir gonderiye birden fazla fotograf ve video eklenir, sira korunur`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val papatya = groupsByName(elif).getValue("Papatyalar")
        val post = publish(
            elif,
            postBody(listOf(papatya), false, item("PHOTO", "image/jpeg", 10), item("VIDEO", "video/mp4", 20), item("PHOTO", "image/png", 30), item("VIDEO", "video/quicktime", 40)),
            listOf(10, 20, 30, 40),
        )
        val media = post.list("media")
        assertEquals(listOf("PHOTO", "VIDEO", "PHOTO", "VIDEO"), media.map { it.str("kind") })
        assertEquals(listOf("image/jpeg", "video/mp4", "image/png", "video/quicktime"), media.map { it.str("contentType") })
        assertEquals(listOf("Papatyalar"), post.list("groupNames").map { it.jsonPrimitive.content })
        assertTrue(post.str("id") in feedIds(elif))
        // Videonun süreli indirme linki çalışır.
        assertEquals(20, download(media[1].str("url")).size)

        assertEquals(200, send("DELETE", "/api/posts/${post.str("id")}", elif, "").status.value)
        assertFalse(post.str("id") in feedIds(elif))
        assertEquals(404, getRaw(media[1].str("url")), "Gönderi silinince dosyaları da silinir")
    }

    @Test
    fun `cok buyuk video, desteklenmeyen tur ve bos kitle reddedilir`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val papatya = groupsByName(elif).getValue("Papatyalar")
        val tooLarge = send("POST", "/api/posts", elif, postBody(listOf(papatya), false, item("VIDEO", "video/mp4", 100L * 1024 * 1024 + 1)))
        assertEquals(400, tooLarge.status.value)
        assertEquals("upload_too_large", json(tooLarge).str("code"))
        assertTrue(json(tooLarge).str("message").contains("100 MB"))
        assertEquals(200, send("POST", "/api/posts", elif, postBody(listOf(papatya), false, item("VIDEO", "video/webm", 100L * 1024 * 1024))).status.value)
        assertEquals(400, send("POST", "/api/posts", elif, postBody(listOf(papatya), false, item("VIDEO", "video/avi", 10))).status.value)
        assertEquals(400, send("POST", "/api/posts", elif, postBody(emptyList(), false, item("PHOTO", "image/jpeg", 10))).status.value)
        assertEquals(400, send("POST", "/api/posts", elif, postBody(listOf(papatya), false)).status.value)
    }

    @Test
    fun `kitle kisinin sinif kapsaminda olmali, tum okul kurum geneli izni ister`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val all = groupsByName(admin).values.toSet()
        val photo = item("PHOTO", "image/jpeg", 10)
        // Servis görevlisi yalnızca rotasındaki çocukların sınıflarında çalışır ve kurum geneli izni yoktur.
        // Rotada hiç çocuğu olmayan yeni bir sınıf onun kapsamı dışındadır.
        val driver = login("servis@papatya.test")
        val outside = UUID.randomUUID()
        dbQuery {
            val org = Groups.selectAll().where { Groups.id eq UUID.fromString(all.first()) }.single()[Groups.orgId]
            Groups.insert { it[id] = outside; it[orgId] = org; it[name] = "Kapsam dışı"; it[createdAt] = Clock.System.now() }
        }
        try {
            assertEquals(403, send("POST", "/api/posts", driver, postBody(listOf(outside.toString()), false, photo)).status.value)
            assertEquals(403, send("POST", "/api/posts", driver, postBody(emptyList(), true, photo)).status.value)
        } finally {
            dbQuery { Groups.deleteWhere { id eq outside } }
        }
        // Var olmayan sınıf.
        assertEquals(404, send("POST", "/api/posts", admin, postBody(listOf(UUID.randomUUID().toString()), false, photo)).status.value)
        // Müdür ve öğretmen (kurum geneli izni olan) birden çok sınıfa ve tüm okula paylaşır.
        assertEquals(200, send("POST", "/api/posts", admin, postBody(all.toList(), false, photo)).status.value)
        assertEquals(200, send("POST", "/api/posts", admin, postBody(emptyList(), true, photo)).status.value)
        assertEquals(200, send("POST", "/api/posts", login("elif@papatya.test"), postBody(emptyList(), true, photo)).status.value)
        // Veli paylaşamaz.
        assertEquals(403, send("POST", "/api/posts", login("veli@papatya.test"), postBody(all.toList(), false, photo)).status.value)
    }

    @Test
    fun `veli cocugunun sinifina ve tum okula giden gonderileri gorur, bildirim alir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val veli = login("veli@papatya.test")
        val groups = groupsByName(admin)
        val own = json(get("/api/me", veli)).jsonObject.getValue("groups").arr.map { it.str("id") }.toSet()
        val ownGroup = own.first()
        val otherGroup = groups.values.first { it !in own }

        val toOwn = publish(admin, postBody(listOf(ownGroup), false, item("PHOTO", "image/jpeg", 10), item("PHOTO", "image/jpeg", 11), caption = "Sinif gonderisi"), listOf(10, 11))
        val toOther = publish(admin, postBody(listOf(otherGroup), false, item("PHOTO", "image/jpeg", 10)), listOf(10))
        val toAll = publish(admin, postBody(emptyList(), true, item("VIDEO", "video/mp4", 12)), listOf(12))
        val toBoth = publish(admin, postBody(listOf(ownGroup, otherGroup), false, item("PHOTO", "image/jpeg", 10)), listOf(10))

        val seen = feedIds(veli)
        assertTrue(toOwn.str("id") in seen)
        assertTrue(toAll.str("id") in seen)
        assertTrue(toBoth.str("id") in seen)
        assertFalse(toOther.str("id") in seen, "Başka sınıfın gönderisi veliye görünmez")
        // Veli başka sınıfların adlarını görmez.
        val both = json(get("/api/posts?limit=50", veli)).list("items").first { it.str("id") == toBoth.str("id") }
        assertEquals(listOf(ownGroup), both.list("groupIds").map { it.jsonPrimitive.content })
        assertEquals(2, json(get("/api/posts?limit=50", veli)).list("items").first { it.str("id") == toOwn.str("id") }.list("media").size)

        // Sınıf süzgeci: o sınıfa ve tüm okula gidenler.
        val filtered = feedIds(admin, "&groupId=$otherGroup")
        assertTrue(toOther.str("id") in filtered && toAll.str("id") in filtered && toBoth.str("id") in filtered)
        assertFalse(toOwn.str("id") in filtered)

        // Bildirim gönderi kimliğiyle gelir.
        val notes = json(get("/api/notifications", veli)).arr
        assertTrue(notes.any { n -> n.jsonObject["data"]?.jsonObject?.get("postId")?.jsonPrimitive?.content == toOwn.str("id") })
    }

    /** Göçün ürettiği biçimde eski bir paylaşım: tek medyalı, [group] sınıfında, yalnızca etiketliye açık. */
    private suspend fun legacyPost(group: UUID, tagged: UUID): UUID {
        val postId = UUID.randomUUID()
        dbQuery {
            val org = Groups.selectAll().where { Groups.id eq group }.single()[Groups.orgId]
            val adminId = Users.selectAll().where { Users.email eq "mudur@papatya.test" }.single()[Users.id]
            val now = Clock.System.now()
            Posts.insert {
                it[id] = postId; it[orgId] = org; it[caption] = "Eski"; it[wholeSchool] = false; it[taggedOnly] = true
                it[status] = "READY"; it[uploadedBy] = adminId; it[createdAt] = now
            }
            PostGroups.insert { it[PostGroups.postId] = postId; it[groupId] = group }
            Media.insert {
                it[id] = postId; it[orgId] = org; it[Media.postId] = postId; it[position] = 0; it[groupId] = group
                it[kind] = "PHOTO"; it[storageKey] = "org/$org/media/test/$postId.jpg"; it[contentType] = "image/jpeg"
                it[sizeBytes] = 10; it[status] = "READY"; it[uploadedBy] = adminId; it[createdAt] = now
            }
            MediaTags.insert { it[mediaId] = postId; it[participantId] = tagged }
        }
        return postId
    }

    @Test
    fun `eski etiketli paylasim yalnizca etiketli cocugun velisine gorunur, kitle genislemez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val veli = login("veli@papatya.test")
        val me = json(get("/api/me", veli)).jsonObject
        val child = me.getValue("children").arr.first()
        val childId = UUID.fromString(child.str("id"))
        val childGroup = UUID.fromString(child.str("groupId"))
        val own = me.getValue("groups").arr.map { it.str("id") }.toSet()
        val otherGroup = UUID.fromString(groupsByName(admin).values.first { it !in own })
        val mine = me.getValue("children").arr.map { it.str("id") }.toSet()
        // Velinin çocuğunun sınıfındaki başka bir çocuk.
        val classmate = UUID.fromString(json(get("/api/groups/$childGroup/participants", admin)).arr.map { it.str("id") }.first { it !in mine })

        val taggedMine = legacyPost(otherGroup, childId)
        val taggedClassmate = legacyPost(childGroup, classmate)
        try {
            assertTrue(taggedMine.toString() in feedIds(veli), "Etiketli çocuğun velisi eski paylaşımı görür")
            assertFalse(taggedClassmate.toString() in feedIds(veli), "Eski paylaşım sınıfın bütün velilerine açılmaz")
            val item = json(get("/api/posts?limit=50", veli)).list("items").first { it.str("id") == taggedMine.toString() }
            assertTrue(item.list("groupIds").isEmpty(), "Başka sınıfın adı veliye sızmaz")
            assertTrue(json(get("/api/media?participantId=$childId", veli)).list("items").any { it.str("id") == taggedMine.toString() })
            assertFalse(json(get("/api/media", veli)).list("items").any { it.str("id") == taggedClassmate.toString() })
            // Personel eski sınıfına göre görür.
            assertTrue(taggedClassmate.toString() in feedIds(admin, "&groupId=$childGroup"))
        } finally {
            dbQuery { Posts.deleteWhere { id inList listOf(taggedMine, taggedClassmate) } }
        }
    }

    @Test
    fun `gonderide etiketlenen cocugun velisinin fotograf izni olmali`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val (group, noConsent, withConsent) = json(get("/api/groups", admin)).arr.firstNotNullOf { g ->
            val kids = json(get("/api/groups/${g.str("id")}/participants", admin)).arr
            val no = kids.firstOrNull { it.jsonObject["mediaConsent"]?.jsonPrimitive?.boolean != true }
            val yes = kids.firstOrNull { it.jsonObject["mediaConsent"]?.jsonPrimitive?.boolean == true }
            if (no != null && yes != null) Triple(g.str("id"), no.str("id"), yes.str("id")) else null
        }
        val photo = item("PHOTO", "image/jpeg", 10)
        fun body(child: String, groups: List<String> = listOf(group)) =
            """{"groupIds":[${groups.joinToString { "\"$it\"" }}],"items":[$photo],"participantIds":["$child"]}"""
        val blocked = send("POST", "/api/posts", admin, body(noConsent))
        assertEquals(409, blocked.status.value)
        assertEquals("media_consent_missing", json(blocked).str("code"))
        assertEquals(200, send("POST", "/api/posts", admin, body(withConsent)).status.value)
        // Kitle dışındaki sınıftan çocuk etiketlenemez.
        val other = json(get("/api/groups", admin)).arr.map { it.str("id") }.first { it != group }
        assertEquals(400, send("POST", "/api/posts", admin, body(withConsent, listOf(other))).status.value)
    }
}
