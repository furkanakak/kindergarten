package app.kres.server

import kotlinx.serialization.json.*
import kotlin.test.*

/** Oturum iptali, personel hesabı açma, şifre linkleri ve sözleşme sabitleri. */
class AccountsTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content

    @Test
    fun `cikis yapilan token sunucuda gecersiz olur`() = TestServer.run {
        val token = login("elif@papatya.test")
        assertEquals(200, get("/api/me", token).status.value)
        assertEquals(200, send("POST", "/api/auth/logout", token, "{}").status.value)
        assertEquals(401, get("/api/me", token).status.value)
        // Diğer oturumlar etkilenmez.
        assertEquals(200, get("/api/me", login("elif@papatya.test")).status.value)
    }

    @Test
    fun `yonetici personel acar, personel linkle sifresini belirler ve girer`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val group = json(get("/api/groups", admin)).jsonArray.first().str("id")
        val email = "yeni.ogretmen.${System.nanoTime()}@papatya.test"
        val created = send(
            "POST", "/api/staff", admin,
            """{"displayName":"Yeni Öğretmen","email":"$email","role":"TEACHER","groupIds":["$group"]}""",
        )
        assertEquals(200, created.status.value, created.toString())
        val body = json(created)
        val link = body.jsonObject.getValue("passwordLink").str("link")
        val token = link.substringAfterLast("/sifre/")
        assertFalse(body.jsonObject.getValue("member").jsonObject.getValue("passwordSet").jsonPrimitive.boolean)

        val preview = json(get("/api/auth/password-tokens/$token", "")) // oturumsuz uç
        assertEquals("Yeni Öğretmen", preview.str("displayName"))
        assertEquals("SETUP", preview.str("purpose"))

        val done = send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$token","password":"GizliSifre1"}""")
        assertEquals(200, done.status.value)
        // Link ikinci kez kullanılamaz.
        assertEquals(409, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$token","password":"BaskaSifre2"}""").status.value)

        val teacher = loginWith(email, "GizliSifre1")
        assertEquals(listOf(group), json(get("/api/me", teacher)).jsonObject.getValue("groups").jsonArray.map { it.str("id") })
    }

    @Test
    fun `personel yonetimi yalnizca yoneticide, son yonetici kaldirilamaz`() = TestServer.run {
        assertEquals(403, get("/api/staff", login("elif@papatya.test")).status.value)
        assertEquals(403, get("/api/staff", login("muhasebe@papatya.test")).status.value)

        val admin = login("mudur@papatya.test")
        val me = json(get("/api/staff", admin)).jsonArray.first { it.str("role") == "ADMIN" }
        val demote = send("PUT", "/api/staff/${me.str("id")}", admin, """{"displayName":"Selin Aydın","role":"TEACHER"}""")
        assertEquals(409, demote.status.value)
    }

    @Test
    fun `kapatilan personelin acik oturumu hemen duser`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val email = "gecici.${System.nanoTime()}@papatya.test"
        val created = json(send("POST", "/api/staff", admin, """{"displayName":"Geçici","email":"$email","role":"STAFF"}"""))
        val id = created.jsonObject.getValue("member").str("id")
        val token = created.jsonObject.getValue("passwordLink").str("link").substringAfterLast("/sifre/")
        send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$token","password":"GizliSifre1"}""")
        val staffSession = loginWith(email, "GizliSifre1")
        assertEquals(200, get("/api/me", staffSession).status.value)

        assertEquals(200, send("PUT", "/api/staff/$id", admin, """{"displayName":"Geçici","role":"STAFF","active":false}""").status.value)
        assertEquals(401, get("/api/me", staffSession).status.value)
    }

    @Test
    fun `meta enum etiketlerini ve yukleme kurallarini verir`() = TestServer.run {
        val meta = json(get("/api/meta", ""))
        assertEquals("Hepsini yedi", meta.jsonObject.getValue("labels").jsonObject.getValue("MealAmount").str("ALL"))
        assertTrue("video/mp4" in meta.jsonObject.getValue("upload").jsonObject.getValue("videoContentTypes").jsonArray.map { it.jsonPrimitive.content })
        assertTrue(meta.jsonObject.getValue("notificationTypes").jsonArray.any { it.str("type") == "media" })
        assertEquals("Platform Yönetimi", meta.jsonObject.getValue("surfaces").str("PLATFORM"))
    }
}
