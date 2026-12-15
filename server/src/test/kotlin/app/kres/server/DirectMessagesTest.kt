package app.kres.server

import app.kres.server.db.Users
import app.kres.server.db.dbQuery
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.update
import java.util.UUID
import kotlin.test.*

/**
 * Personel ↔ personel birebir konuşma (POST /api/threads/direct): bul ya da aç (aynı çift için tek konuşma), yalnızca
 * iki taraf görür (müdür dahil başkası görmez), kurum ayrımı, kendine / veliye / kapalı hesaba açılmaz, veli açamaz.
 */
class DirectMessagesTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.bool(key: String) = jsonObject.getValue(key).jsonPrimitive.boolean

    private suspend fun ApiClient.meId(token: String): String = json(get("/api/me", token)).jsonObject.getValue("user").str("id")

    private suspend fun ApiClient.openDirect(token: String, userId: String) =
        send("POST", "/api/threads/direct", token, """{"userId":"$userId"}""")

    @Test
    fun `iki personel ayni konusmayi bulur, yalnizca ikisi gorur`() = TestServer.run {
        val mudur = login("mudur@papatya.test")
        val elif = login("elif@papatya.test")
        val zeynep = login("zeynep@papatya.test")
        val mudurId = meId(mudur)
        val elifId = meId(elif)

        val first = openDirect(mudur, elifId)
        assertEquals(200, first.status.value, first.toString())
        val thread = json(first)
        assertTrue(thread.bool("direct"))
        assertEquals(elifId, thread.str("peerId"))
        assertEquals("", thread.str("participantId"))
        val threadId = thread.str("id")

        // Bul ya da aç: tekrar ve karşı taraftan açmak aynı konuşmayı getirir.
        assertEquals(threadId, json(openDirect(mudur, elifId)).str("id"))
        val fromElif = json(openDirect(elif, mudurId))
        assertEquals(threadId, fromElif.str("id"))
        assertEquals(mudurId, fromElif.str("peerId"), "Karşı taraf isteyene göre")

        // Elif yazar; müdürün listesinde okunmamış olarak görünür, mesaj okunabilir.
        assertEquals(200, send("POST", "/api/threads/$threadId/messages", elif, """{"body":"Yarın toplantı var mı?"}""").status.value)
        val inList = json(get("/api/threads", mudur)).jsonArray.single { it.str("id") == threadId }
        assertEquals("Yarın toplantı var mı?", inList.str("lastMessage"))
        assertTrue(inList.jsonObject.getValue("unreadCount").jsonPrimitive.int >= 1)
        assertEquals(elifId, inList.str("peerId"))
        assertEquals(200, get("/api/threads/$threadId/messages", mudur).status.value)

        // Üçüncü personel ne listede görür ne okuyabilir ne yazabilir.
        assertTrue(json(get("/api/threads", zeynep)).jsonArray.none { it.str("id") == threadId })
        assertEquals(404, get("/api/threads/$threadId/messages", zeynep).status.value)
        assertEquals(404, send("POST", "/api/threads/$threadId/messages", zeynep, """{"body":"Merhaba"}""").status.value)

        // Müdür, iki öğretmen arasındaki konuşmayı görmez.
        val between = json(openDirect(zeynep, elifId)).str("id")
        assertNotEquals(threadId, between)
        assertTrue(json(get("/api/threads", mudur)).jsonArray.none { it.str("id") == between })
        assertEquals(404, get("/api/threads/$between/messages", mudur).status.value)

        // Veli ve başka kurumun personeli de göremez.
        val veli = login("veli@papatya.test")
        assertTrue(json(get("/api/threads", veli)).jsonArray.none { it.str("id") == threadId })
        assertEquals(404, get("/api/threads/$threadId/messages", veli).status.value)
        // (Lale'de mesaj modülü kapalıysa 403, açıksa konuşma bulunamaz: 404.)
        val lale = login("mudur@lale.test")
        assertContains(setOf(403, 404), get("/api/threads/$threadId/messages", lale).status.value)
        val laleThreads = get("/api/threads", lale)
        if (laleThreads.status.value == 200) assertTrue(json(laleThreads).jsonArray.none { it.str("id") == threadId })
    }

    @Test
    fun `kendine, veliye, baska kuruma ve kapali hesaba acilmaz, veli acamaz`() = TestServer.run {
        val mudur = login("mudur@papatya.test")
        val veli = login("veli@papatya.test")
        val lale = login("mudur@lale.test")
        val mudurId = meId(mudur)
        val veliId = meId(veli)
        val laleId = meId(lale)

        assertEquals(400, openDirect(mudur, mudurId).status.value, "Kendine")
        assertEquals(404, openDirect(mudur, veliId).status.value, "Veliye birebir personel konuşması açılmaz")
        assertEquals(404, openDirect(mudur, laleId).status.value, "Başka kurumun personeli")
        assertContains(setOf(403, 404), openDirect(lale, mudurId).status.value, "Başka kurumdan")
        assertEquals(404, openDirect(mudur, UUID.randomUUID().toString()).status.value)
        assertEquals(404, openDirect(mudur, "gecersiz").status.value, "Geçersiz kimlik bulunamaz sayılır")
        assertEquals(403, openDirect(veli, mudurId).status.value, "Veli personel konuşması açamaz")

        // Sistemden çıkarılmış personel.
        val servis = login("servis@papatya.test")
        val servisId = UUID.fromString(meId(servis))
        dbQuery { Users.update({ Users.id eq servisId }) { it[active] = false } }
        try {
            assertEquals(404, openDirect(mudur, servisId.toString()).status.value)
        } finally {
            dbQuery { Users.update({ Users.id eq servisId }) { it[active] = true } }
        }
        // Geri açılınca yazılabilir; servis de müdürle aynı konuşmayı bulur.
        val thread = json(openDirect(mudur, servisId.toString())).str("id")
        assertEquals(thread, json(openDirect(login("servis@papatya.test"), mudurId)).str("id"))
    }
}
