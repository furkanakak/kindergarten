package app.kres.server

import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * Personelin veli listesi (GET /api/guardians), kişinin yalnızca kendi profil fotoğrafını değiştirmesi, yakınlıkla
 * teslim kaydı ve uluslararası telefon numarası.
 */
class PeopleDirectoryTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private val JsonElement.arr get() = jsonArray
    private val png = ByteArray(1024) { (it % 251).toByte() }

    private suspend fun ApiClient.uploadMyPhoto(token: String): JsonElement {
        val ticket = json(send("POST", "/api/me/photo", token, """{"contentType":"image/png","sizeBytes":${png.size}}"""))
        val headers = ticket.jsonObject.getValue("headers").jsonObject.mapValues { it.value.jsonPrimitive.content }
        assertTrue(upload(ticket.str("uploadUrl"), headers, png).status.value in 200..299)
        return json(send("POST", "/api/uploads/${ticket.str("uploadId")}/complete", token, "{}"))
    }

    private suspend fun ApiClient.visibleChildIds(token: String): Set<String> =
        json(get("/api/groups", token)).arr.flatMap { g -> json(get("/api/groups/${g.str("id")}/participants", token)).arr }
            .map { it.str("id") }.toSet()

    @Test
    fun `mudur velileri cocuklariyla ve telefonlariyla gorur`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val list = json(get("/api/guardians", admin)).arr
        val ayse = list.first { it.str("displayName") == "Ayşe Çelik" }
        assertNotNull(ayse.optStr("phone"), "Personel velinin telefonunu görür")
        val children = ayse.jsonObject.getValue("children").arr
        assertTrue(children.size >= 2, "Ayşe'nin Papatya'daki iki çocuğu listelenir")
        assertTrue(children.all { it.str("groupName").isNotBlank() && it.str("relation").isNotBlank() })

        val detail = json(get("/api/guardians/${ayse.str("userId")}", admin))
        assertEquals(ayse.str("userId"), detail.str("userId"))
        assertEquals(children.size, detail.jsonObject.getValue("children").arr.size)
    }

    @Test
    fun `veli listesi personelin kapsamiyla sinirlidir, veliye kapali`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val servis = login("servis@papatya.test")
        val route = visibleChildIds(servis)
        val driverList = json(get("/api/guardians", servis)).arr
        assertTrue(driverList.isNotEmpty())
        driverList.forEach { g ->
            g.jsonObject.getValue("children").arr.forEach { c -> assertTrue(c.str("participantId") in route, "Servis yalnız rotasındaki çocukları görür") }
        }
        assertTrue(driverList.size < json(get("/api/guardians", admin)).arr.size)

        // Rotasında çocuğu olmayan velinin ayrıntısı servise "bulunamadı" döner.
        val outside = json(get("/api/guardians", admin)).arr.first { g ->
            g.jsonObject.getValue("children").arr.none { it.str("participantId") in route }
        }
        assertEquals(404, get("/api/guardians/${outside.str("userId")}", servis).status.value)

        // Veli listeyi açamaz; personelin kimliği veli olarak bulunmaz; başka kurumun velisi görünmez.
        val veli = login("veli@papatya.test")
        assertEquals(403, get("/api/guardians", veli).status.value)
        val elifId = json(get("/api/me", login("elif@papatya.test"))).jsonObject.getValue("user").str("id")
        assertEquals(404, get("/api/guardians/$elifId", admin).status.value)
        assertTrue(json(get("/api/guardians", login("mudur@lale.test"))).arr.none { it.str("displayName") == "Tolga Çelik" })
    }

    @Test
    fun `herkes yalnizca kendi profil fotografini degistirir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val veli = login("veli@papatya.test")
        val elif = login("elif@papatya.test")
        val me = { token: String -> suspend { json(get("/api/me", token)).jsonObject.getValue("user") } }

        // Veli kendi fotoğrafını koyar; personelin veli listesinde görünür.
        val image = uploadMyPhoto(veli)
        assertEquals("USER_PHOTO", image.str("purpose"))
        val veliId = me(veli)().str("id")
        val inList = json(get("/api/guardians/$veliId", admin))
        assertEquals(image.str("url").substringBefore('?'), inList.optStr("photoUrl")?.substringBefore('?'))

        // Öğretmen kendi fotoğrafını koyar; başkalarının fotoğrafı değişmez.
        val adminBefore = me(admin)().optStr("photoUrl")
        uploadMyPhoto(elif)
        assertNotNull(me(elif)().optStr("photoUrl"))
        assertEquals(adminBefore, me(admin)().optStr("photoUrl"))
        assertEquals(image.str("url").substringBefore('?'), me(veli)().optStr("photoUrl")?.substringBefore('?'))

        // Başkasının fotoğrafını değiştirecek uç nokta yok; başkasının yükleme biletini de kimse tamamlayamaz.
        assertEquals(404, send("POST", "/api/users/$veliId/photo", admin, """{"contentType":"image/png","sizeBytes":10}""").status.value)
        val ticket = json(send("POST", "/api/me/photo", elif, """{"contentType":"image/png","sizeBytes":${png.size}}"""))
        assertEquals(404, send("POST", "/api/uploads/${ticket.str("uploadId")}/complete", admin, "{}").status.value)
        assertEquals(404, send("POST", "/api/uploads/${ticket.str("uploadId")}/complete", veli, "{}").status.value)
    }

    @Test
    fun `teslimde yakinlik secmek yeter, ad istege bagli`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val id = visibleChildIds(elif).first()
        assertEquals(400, send("POST", "/api/participants/$id/handovers", elif, """{"type":"PICKED_UP","personName":" ","relation":" "}""").status.value)
        val record = json(send("POST", "/api/participants/$id/handovers", elif, """{"type":"PICKED_UP","relation":"Anne"}"""))
        assertEquals("Anne", record.str("relation"))
        assertNull(record.optStr("personName"))
    }

    @Test
    fun `veli numarasi ulke koduyla girilebilir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val child = json(get("/api/groups/${json(get("/api/groups", admin)).arr.first().str("id")}/participants", admin)).arr.first().str("id")
        val ok = send("POST", "/api/invites", admin, """{"participantId":"$child","relation":"Teyze","phone":"+49 151 2345 6789"}""")
        assertEquals(200, ok.status.value, ok.toString())
        assertEquals("+4915123456789", json(ok).optStr("phone"))
        val turkish = send("POST", "/api/invites", admin, """{"participantId":"$child","relation":"Dayı","phone":"+90 555 012 34 99"}""")
        assertEquals("+905550123499", json(turkish).optStr("phone"))
        assertEquals(400, send("POST", "/api/invites", admin, """{"participantId":"$child","relation":"Amca","phone":"+49 12"}""").status.value)
        assertEquals(400, send("POST", "/api/invites", admin, """{"participantId":"$child","relation":"Amca","phone":"+90 212 111 22 33"}""").status.value)
    }
}
