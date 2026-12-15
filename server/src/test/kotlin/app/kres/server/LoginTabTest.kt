package app.kres.server

import app.kres.server.seed.DemoData
import io.ktor.client.statement.HttpResponse
import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * Giriş ekranının veli / personel sekmesi sunucuya `audience` olarak gider: veli sekmesinden personel hesabı, personel
 * sekmesinden veli hesabı girmez. Şifre hatalıysa hata yine geneldir (hesabın varlığı ya da türü belli olmaz); iki
 * rolü olan hesap iki sekmeden de girer ve sekmeye uyan bağlamda açılır.
 */
class LoginTabTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.obj(key: String) = jsonObject.getValue(key)

    private suspend fun ApiClient.tryLogin(email: String, password: String, audience: String?): HttpResponse {
        val tab = audience?.let { ""","audience":"$it"""" } ?: ""
        return send("POST", "/api/auth/login", "", """{"email":"$email","password":"$password"$tab}""")
    }

    private suspend fun ApiClient.roleAfter(response: HttpResponse): String {
        assertEquals(200, response.status.value, response.toString())
        return json(get("/api/me", json(response).str("token"))).obj("user").str("role")
    }

    @Test
    fun `veli sekmesinden personel, personel sekmesinden veli giremez`() = TestServer.run {
        val staff = tryLogin("elif@papatya.test", DemoData.PASSWORD, "GUARDIAN")
        assertEquals(403, staff.status.value)
        assertEquals("wrong_login_tab", json(staff).str("code"))
        assertEquals("Bu hesap personel hesabı. Lütfen Personel girişini kullanın.", json(staff).str("message"))

        val admin = tryLogin("mudur@papatya.test", DemoData.PASSWORD, "GUARDIAN")
        assertEquals("wrong_login_tab", json(admin).str("code"))

        val guardian = tryLogin("veli2@papatya.test", DemoData.PASSWORD, "STAFF")
        assertEquals(403, guardian.status.value)
        assertEquals("wrong_login_tab", json(guardian).str("code"))
        assertEquals("Bu hesap veli hesabı. Lütfen Veli girişini kullanın.", json(guardian).str("message"))

        // Doğru sekmede ve sekmesiz (eski istemciler) giriş açılır.
        assertEquals("TEACHER", roleAfter(tryLogin("elif@papatya.test", DemoData.PASSWORD, "STAFF")))
        assertEquals("GUARDIAN", roleAfter(tryLogin("veli2@papatya.test", DemoData.PASSWORD, "GUARDIAN")))
        assertEquals("TEACHER", roleAfter(tryLogin("elif@papatya.test", DemoData.PASSWORD, null)))
        assertEquals("GUARDIAN", roleAfter(tryLogin("veli2@papatya.test", DemoData.PASSWORD, null)))
    }

    @Test
    fun `sifre hataliysa sekme ipucu verilmez`() = TestServer.run {
        val generic = tryLogin("kimse.${System.nanoTime()}@ornek.test", "Yanlis1234", "GUARDIAN")
        assertEquals(401, generic.status.value)
        for ((email, tab) in listOf("elif@papatya.test" to "GUARDIAN", "veli2@papatya.test" to "STAFF", "veli2@papatya.test" to "GUARDIAN")) {
            val r = tryLogin(email, "Yanlis1234", tab)
            assertEquals(401, r.status.value, "$email $tab")
            assertEquals(json(generic).str("code"), json(r).str("code"))
            assertEquals(json(generic).str("message"), json(r).str("message"))
        }
    }

    @Test
    fun `iki rolu olan hesap iki sekmeden de girer, sekmeye uyan baglam acilir`() = TestServer.run {
        val papatyaAdmin = login("mudur@papatya.test")
        val laleAdmin = login("mudur@lale.test")
        val tag = System.nanoTime()
        val email = "ogretmen.veli.$tag@ornek.test"
        val created = json(send("POST", "/api/staff", papatyaAdmin, """{"displayName":"Öğretmen $tag","email":"$email","role":"TEACHER"}"""))
        val setupToken = created.obj("passwordLink").str("link").substringAfterLast('/')
        assertEquals(200, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$setupToken","password":"GizliSifre1"}""").status.value)
        // Öğretmenin kendi çocuğu Lale'de: aynı hesap veli olarak da açılır.
        val lGroup = json(get("/api/groups", laleAdmin)).jsonArray.first().str("id")
        val lChild = json(send("POST", "/api/participants", laleAdmin, """{"groupId":"$lGroup","firstName":"Ö","lastName":"V$tag"}""")).str("id")
        val lCode = invite(laleAdmin, lChild, "Anne")
        assertEquals(200, send("POST", "/api/auth/invites/redeem", "", """{"code":"$lCode","phoneCode":"${phoneCode(lCode)}","displayName":"X","email":"$email","password":"GizliSifre1"}""").status.value)

        // Son kullanılan veli bağlamıyken personel sekmesi öğretmen bağlamını açar; tersi de.
        val staffLogin = tryLogin(email, "GizliSifre1", "STAFF")
        assertEquals("TEACHER", roleAfter(staffLogin))
        val guardianLogin = tryLogin(email, "GizliSifre1", "GUARDIAN")
        assertEquals("GUARDIAN", roleAfter(guardianLogin))
        assertEquals("TEACHER", roleAfter(tryLogin(email, "GizliSifre1", "STAFF")))

        // Girişten sonra bağlam geçişi bozulmaz: veli girişinden öğretmen bağlamına geçilir.
        val guardianToken = json(guardianLogin).str("token")
        val teacherMembership = json(get("/api/me/contexts", guardianToken)).jsonArray.single { it.str("role") == "TEACHER" }.str("membershipId")
        val switched = send("POST", "/api/auth/context", guardianToken, """{"membershipId":"$teacherMembership"}""")
        assertEquals("TEACHER", roleAfter(switched))

        // İstenen bağlam sekmeye uymuyorsa yanlış sekme denir.
        val mismatch = send("POST", "/api/auth/login", "", """{"email":"$email","password":"GizliSifre1","membershipId":"$teacherMembership","audience":"GUARDIAN"}""")
        assertEquals("wrong_login_tab", json(mismatch).str("code"))
    }
}
