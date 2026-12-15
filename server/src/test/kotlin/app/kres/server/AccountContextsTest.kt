package app.kres.server

import app.kres.server.core.LogoColors
import app.kres.shared.model.BrandPalettes
import app.kres.shared.model.contrastProblems
import kotlinx.serialization.json.*
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.test.*

/**
 * Hesap kişiye, üyelik kuruma aittir. Veli bir kez giriş yapar; aynı kurumdaki kardeşler tek bağlamdadır (geçişte
 * kurum ve tema değişmez), başka kurumdaki çocuk ayrı bağlamdır (geçişte kurum, tema ve veri değişir, karışmaz).
 * Demo: veli@papatya.test → Papatya'da iki çocuk, Lale Anaokulu'nda bir çocuk (Ece).
 */
class AccountContextsTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private val JsonElement.arr get() = jsonArray
    private fun JsonElement.obj(key: String) = jsonObject.getValue(key)

    /** Süreli depolama linklerinden imza ve bitiş parametrelerini atar (adres ve dosya anahtarı kalır). */
    private fun unsigned(text: String) = text.replace(Regex("""\?exp=\d+&sig=[0-9a-f]+"""), "")
    private suspend fun ApiClient.contexts(token: String) = json(get("/api/me/contexts", token)).arr
    private suspend fun ApiClient.switchTo(token: String, membershipId: String): String {
        val r = send("POST", "/api/auth/context", token, """{"membershipId":"$membershipId"}""")
        assertEquals(200, r.status.value, r.toString())
        return json(r).str("token")
    }
    private suspend fun ApiClient.acceptConsents(token: String) =
        json(get("/api/legal/documents", token)).arr.forEach { send("POST", "/api/legal/decisions", token, """{"documentId":"${it.str("id")}","accepted":true}""") }

    @Test
    fun `ayni kurumdaki kardesler tek baglamdir, baska kurumdaki cocuk ayri baglamdir`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val me = json(get("/api/me", veli))
        val papatyaOrg = me.obj("organization").str("id")
        val contexts = me.obj("contexts").arr
        assertEquals(2, contexts.size)
        val papatya = contexts.single { it.obj("organization").str("id") == papatyaOrg }
        val lale = contexts.single { it.obj("organization").str("id") != papatyaOrg }
        // Girişte kurum sorulmaz; en son kullanılan (ilk girişte ilk açılan) bağlam açılır.
        assertTrue(papatya.jsonObject.getValue("current").jsonPrimitive.boolean)
        // Kardeşler aynı bağlamda: aralarında geçiş token ya da kurum değiştirmez.
        assertEquals(me.obj("children").arr.map { it.str("id") }.toSet(), papatya.obj("children").arr.map { it.str("id") }.toSet())
        assertEquals(2, papatya.obj("children").arr.size)
        assertEquals(listOf("Ece"), lale.obj("children").arr.map { it.str("firstName") })
        // Her kurumun kendi markası gelir; tema bağlamla değişir.
        assertNotEquals(papatya.obj("organization").str("primaryColor"), lale.obj("organization").str("primaryColor"))
        // Aynı yanıt tekrar gelir; yalnız süreli linklerin imzası ve bitişi (saniye) çağrıdan çağrıya değişebilir.
        assertEquals(unsigned(contexts.toString()), unsigned(contexts(veli).toString()))
    }

    @Test
    fun `baska kuruma gecis kurumu ve veriyi degistirir, veri karismaz`() = TestServer.run {
        // Kendi ailesini kurar: Papatya'da bir çocuk, sonra Lale'de bir çocuk (aynı hesap, davet kabulüyle).
        val papatyaAdmin = login("mudur@papatya.test")
        val laleAdmin = login("mudur@lale.test")
        val tag = System.nanoTime()
        val email = "iki.kurum.$tag@ornek.test"
        val pGroup = json(get("/api/groups", papatyaAdmin)).arr.first().str("id")
        val pChild = json(send("POST", "/api/participants", papatyaAdmin, """{"groupId":"$pGroup","firstName":"Papatyalı","lastName":"K$tag"}""")).str("id")
        val pCode = invite(papatyaAdmin, "$pChild", "Anne")
        assertEquals(200, send("POST", "/api/auth/invites/redeem", "", """{"code":"$pCode","phoneCode":"${phoneCode(pCode)}","displayName":"İki Kurum","email":"$email","password":"GizliSifre1"}""").status.value)
        val pToken = loginWith(email, "GizliSifre1")
        acceptConsents(pToken)

        val lGroup = json(get("/api/groups", laleAdmin)).arr.first().str("id")
        val lChild = json(send("POST", "/api/participants", laleAdmin, """{"groupId":"$lGroup","firstName":"Laleli","lastName":"K$tag"}""")).str("id")
        val lCode = invite(laleAdmin, "$lChild", "Anne")
        // Girişli hesap kodu kabul eder: yeni bağlam açılır ve o bağlama geçilir.
        val accepted = send("POST", "/api/auth/invites/accept", pToken, """{"code":"$lCode","phoneCode":"${phoneCode(lCode)}"}""")
        assertEquals(200, accepted.status.value, accepted.toString())
        val lToken = json(accepted).str("token")
        acceptConsents(lToken)

        val lMe = json(get("/api/me", lToken))
        val pMe = json(get("/api/me", pToken))
        assertNotEquals(pMe.obj("organization").str("id"), lMe.obj("organization").str("id"))
        assertEquals(listOf(lChild), lMe.obj("children").arr.map { it.str("id") })
        assertEquals(listOf(pChild), pMe.obj("children").arr.map { it.str("id") })
        val ctx = contexts(lToken)
        assertEquals(2, ctx.size)
        val pMembership = ctx.single { it.obj("organization").str("id") == pMe.obj("organization").str("id") }.str("membershipId")

        // Bir bağlamın token'ıyla öbür kurumun çocuğuna hiçbir uç açılmaz.
        for ((token, foreign) in listOf(lToken to pChild, pToken to lChild)) {
            for (path in listOf("", "/medications", "/health-card", "/today", "/pickup-people", "/fees", "/vaccinations")) {
                val status = get("/api/participants/$foreign$path", token).status.value
                assertTrue(status == 404 || status == 403, "$path → $status")
                assertNotEquals(200, status, path)
            }
        }
        // Duyurular ve etkinlikler bağlamın kurumundan gelir.
        val pTitle = "Papatya duyurusu $tag"
        val lTitle = "Lale duyurusu $tag"
        assertEquals(200, send("POST", "/api/announcements", papatyaAdmin, """{"title":"$pTitle","body":"x"}""").status.value)
        assertEquals(200, send("POST", "/api/announcements", laleAdmin, """{"title":"$lTitle","body":"x"}""").status.value)
        val pFeed = json(get("/api/announcements", pToken)).arr.map { it.str("title") }
        val lFeed = json(get("/api/announcements", lToken)).arr.map { it.str("title") }
        assertTrue(pTitle in pFeed && lTitle !in pFeed)
        assertTrue(lTitle in lFeed && pTitle !in lFeed)
        // Bildirim kutusu da bağlama aittir; bağlam listesi her birinin okunmamış sayısını ayrı verir.
        assertTrue(json(get("/api/notifications", pToken)).arr.none { it.str("title").contains(lTitle) || it.str("body").contains(lTitle) })
        assertTrue(json(get("/api/notifications", lToken)).arr.none { it.str("title").contains(pTitle) || it.str("body").contains(pTitle) })
        // Lale'nin müdürü Papatya'daki çocuğu göremez, veli de Lale'de yalnız kendi verdiği bilgilerle görünür.
        assertEquals(404, get("/api/participants/$pChild", laleAdmin).status.value)

        // Geri geçiş: aynı oturum, yeni token, Papatya teması ve verisi.
        val back = switchTo(lToken, pMembership)
        assertEquals(pMe.obj("organization").str("id"), json(get("/api/me", back)).obj("organization").str("id"))
        // Bir sonraki girişte en son kullanılan bağlam açılır; istenirse giriş belirli bir bağlamla da yapılır.
        val lMembership = ctx.single { it.str("membershipId") != pMembership }.str("membershipId")
        val direct = send("POST", "/api/auth/login", "", """{"email":"$email","password":"GizliSifre1","membershipId":"$lMembership"}""")
        assertEquals(lMe.obj("organization").str("id"), json(get("/api/me", json(direct).str("token"))).obj("organization").str("id"))

        // Başka bir hesabın üyeliğine geçilemez (varlığı da belli olmaz).
        val stranger = json(get("/api/me", login("veli2@papatya.test"))).obj("user").str("id")
        assertEquals(404, send("POST", "/api/auth/context", pToken, """{"membershipId":"$stranger"}""").status.value)
    }

    @Test
    fun `davet kabulu mevcut hesapta ayni kurumda ayni baglama, sifre yanlissa reddedilir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val tag = System.nanoTime()
        val email = "davet.$tag@ornek.test"
        val group = json(get("/api/groups", admin)).arr.first().str("id")
        fun child(n: String) = """{"groupId":"$group","firstName":"$n","lastName":"D$tag"}"""
        val first = json(send("POST", "/api/participants", admin, child("Bir"))).str("id")
        val second = json(send("POST", "/api/participants", admin, child("Iki"))).str("id")
        val third = json(send("POST", "/api/participants", admin, child("Uc"))).str("id")
        suspend fun code(pid: String) = invite(admin, "$pid", "Baba")
        val c1 = code(first)
        assertEquals(200, send("POST", "/api/auth/invites/redeem", "", """{"code":"$c1","phoneCode":"${phoneCode(c1)}","displayName":"Davet Baba","email":"$email","password":"GizliSifre1"}""").status.value)
        val token = loginWith(email, "GizliSifre1")
        acceptConsents(token)
        val membership = json(get("/api/me", token)).obj("user").str("id")

        // Oturumsuz kabul: aynı e-posta, yanlış şifre → 401; doğru şifre → aynı bağlama eklenir.
        val c2 = code(second)
        val pc2 = phoneCode(c2) // yanlış şifrede kod harcanmaz; aynı kod yeniden kullanılır
        val wrong = send("POST", "/api/auth/invites/redeem", "", """{"code":"$c2","phoneCode":"$pc2","displayName":"X","email":"$email","password":"YanlisSifre9"}""")
        assertEquals(401, wrong.status.value)
        assertEquals(200, send("POST", "/api/auth/invites/redeem", "", """{"code":"$c2","phoneCode":"$pc2","displayName":"X","email":"$email","password":"GizliSifre1"}""").status.value)
        // Girişli kabul: aynı kurumda yeni bağlam açılmaz, çocuk aynı bağlama eklenir.
        val c3 = code(third)
        val accepted = json(send("POST", "/api/auth/invites/accept", token, """{"code":"$c3","phoneCode":"${phoneCode(c3)}"}"""))
        assertEquals(membership, accepted.obj("user").str("id"))
        val ctx = contexts(token)
        assertEquals(1, ctx.size)
        assertEquals(setOf(first, second, third), ctx.single().obj("children").arr.map { it.str("id") }.toSet())
        // Kod tek kullanımlıktır.
        assertEquals(409, send("POST", "/api/auth/invites/accept", token, """{"code":"$c2","phoneCode":"000000"}""").status.value)
    }

    @Test
    fun `bir kurumda ayrilma ya da pasife alinma obur kurumu etkilemez`() = TestServer.run {
        val papatyaAdmin = login("mudur@papatya.test")
        val laleAdmin = login("mudur@lale.test")
        val tag = System.nanoTime()
        val email = "ayrilan.$tag@ornek.test"
        val pGroup = json(get("/api/groups", papatyaAdmin)).arr.first().str("id")
        val pChild = json(send("POST", "/api/participants", papatyaAdmin, """{"groupId":"$pGroup","firstName":"P","lastName":"A$tag"}""")).str("id")
        val pCode = invite(papatyaAdmin, "$pChild", "Anne")
        send("POST", "/api/auth/invites/redeem", "", """{"code":"$pCode","phoneCode":"${phoneCode(pCode)}","displayName":"Ayrılan","email":"$email","password":"GizliSifre1"}""")
        val pToken = loginWith(email, "GizliSifre1")
        acceptConsents(pToken)
        val lGroup = json(get("/api/groups", laleAdmin)).arr.first().str("id")
        val lChild = json(send("POST", "/api/participants", laleAdmin, """{"groupId":"$lGroup","firstName":"L","lastName":"A$tag"}""")).str("id")
        val lCode = invite(laleAdmin, "$lChild", "Anne")
        val lToken = json(send("POST", "/api/auth/invites/accept", pToken, """{"code":"$lCode","phoneCode":"${phoneCode(lCode)}"}""")).str("token")
        val lMembership = json(get("/api/me", lToken)).obj("user").str("id")
        val pMembership = json(get("/api/me", pToken)).obj("user").str("id")

        // Lale müdürü veliyi çocuktan ayırır: Lale bağlamı seçiciden düşer, Papatya aynen sürer.
        assertEquals(200, send("POST", "/api/participants/$lChild/guardians/$lMembership/unlink", laleAdmin, "{}").status.value)
        assertEquals(listOf(pMembership), contexts(pToken).map { it.str("membershipId") })
        assertEquals(200, get("/api/participants/$pChild", pToken).status.value)
        assertEquals(404, get("/api/participants/$lChild", lToken).status.value)
        assertEquals(200, send("POST", "/api/participants/$lChild/guardians/$lMembership/relink", laleAdmin, "{}").status.value)
        assertEquals(2, contexts(pToken).size)

        // Lale müdürü veli hesabını pasife alır: Lale token'ı reddedilir ama kişi Papatya'ya geçebilir, girişi sürer.
        assertEquals(200, send("POST", "/api/guardians/$lMembership/deactivate", laleAdmin, "{}").status.value)
        val closed = get("/api/me", lToken)
        assertEquals(401, closed.status.value)
        // Oturum sürer: istemci bu kodu görünce çıkış yapmaz, hesabın açık bağlamına geçer.
        assertEquals("context_closed", json(closed).str("code"))
        assertEquals(200, get("/api/me", pToken).status.value)
        val switched = switchTo(lToken, pMembership)
        assertEquals(200, get("/api/participants/$pChild", switched).status.value)
        assertEquals(404, send("POST", "/api/auth/context", pToken, """{"membershipId":"$lMembership"}""").status.value)
        val relogin = loginWith(email, "GizliSifre1")
        assertEquals(listOf(pMembership), contexts(relogin).map { it.str("membershipId") })
        // Papatya'nın müdürü bu kişinin şifresini sıfırlayamaz değil (hesap yalnız onun kurumunda açık değil): bkz. aşağıdaki test.
        assertEquals(200, send("POST", "/api/guardians/$lMembership/reactivate", laleAdmin, "{}").status.value)
        assertEquals(2, contexts(relogin).size)
    }

    @Test
    fun `kurum baska kurumda da kullanilan hesabin sifresini sifirlayamaz`() = TestServer.run {
        val papatyaAdmin = login("mudur@papatya.test")
        val laleAdmin = login("mudur@lale.test")
        val tag = System.nanoTime()
        val email = "ogretmen.$tag@ornek.test"
        val created = json(send("POST", "/api/staff", papatyaAdmin, """{"displayName":"Öğretmen $tag","email":"$email","role":"TEACHER"}"""))
        val staffId = created.obj("member").str("id")
        val setupToken = created.obj("passwordLink").str("link").substringAfterLast('/')
        assertEquals(200, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$setupToken","password":"GizliSifre1"}""").status.value)
        // Henüz yalnız Papatya'da: müdür sıfırlama linki üretebilir.
        val early = send("POST", "/api/staff/$staffId/password-reset", papatyaAdmin, "{}")
        assertEquals(200, early.status.value)
        val earlyToken = json(early).str("link").substringAfterLast('/')
        // Öğretmenin kendi çocuğu Lale'de: aynı hesap iki kurumda.
        val lGroup = json(get("/api/groups", laleAdmin)).arr.first().str("id")
        val lChild = json(send("POST", "/api/participants", laleAdmin, """{"groupId":"$lGroup","firstName":"Ö","lastName":"Ç$tag"}""")).str("id")
        val lCode = invite(laleAdmin, "$lChild", "Baba")
        assertEquals(200, send("POST", "/api/auth/invites/redeem", "", """{"code":"$lCode","phoneCode":"${phoneCode(lCode)}","displayName":"X","email":"$email","password":"GizliSifre1"}""").status.value)
        // Artık Papatya müdürünün ürettiği link öbür kurumdaki çocuğun verisine kapı açardı: reddedilir.
        val reset = send("POST", "/api/staff/$staffId/password-reset", papatyaAdmin, "{}")
        assertEquals(409, reset.status.value)
        assertEquals("account_shared", json(reset).str("code"))
        // Hesap paylaşılmadan önce üretilmiş link de artık çalışmaz (kurum, öbür kurumdaki çocuklara erişen şifreyi belirleyemez).
        val late = send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$earlyToken","password":"Ele6Gecir99"}""")
        assertEquals(409, late.status.value)
        assertEquals(401, send("POST", "/api/auth/login", "", """{"email":"$email","password":"Ele6Gecir99"}""").status.value)
        // Kişi öğretmen ve veli bağlamlarını birlikte görür.
        val roles = contexts(loginWith(email, "GizliSifre1")).map { it.str("role") }.toSet()
        assertEquals(setOf("TEACHER", "GUARDIAN"), roles)
    }

    @Test
    fun `logo rengi cikarilir, en yakin palete oturur, mudur baska palet secebilir`() = TestServer.run {
        val admin = login("mudur@lale.test")
        fun png(color: Color): String {
            val img = BufferedImage(120, 60, BufferedImage.TYPE_INT_ARGB)
            val g = img.createGraphics()
            g.color = Color.WHITE; g.fillRect(0, 0, 120, 60)       // beyaz zemin: sayılmaz
            g.color = Color.BLACK; g.fillRect(0, 40, 120, 20)      // siyah yazı: sayılmaz
            g.color = color; g.fillRect(10, 5, 50, 30)             // marka rengi
            g.dispose()
            val out = ByteArrayOutputStream(); ImageIO.write(img, "png", out)
            return Base64.getEncoder().encodeToString(out.toByteArray())
        }
        assertEquals(403, send("PUT", "/api/organization/branding/logo", login("elif@papatya.test"), """{"dataBase64":"${png(Color.BLUE)}"}""").status.value)
        // Müdür seçebileceği hazır paletleri görür; öğretmen göremez.
        assertTrue(json(get("/api/organization/branding/palettes", admin)).arr.any { it.str("id") == "mercan" })
        assertEquals(403, get("/api/organization/branding/palettes", login("elif@papatya.test")).status.value)
        // Otomatiğe al, sonra mavi logo yükle: gök mavisi palete oturur.
        assertEquals(200, send("PUT", "/api/organization/branding/palette", admin, "{}").status.value)
        val blue = json(send("PUT", "/api/organization/branding/logo", admin, """{"dataBase64":"${png(Color(0x21, 0x5C, 0xC8))}"}"""))
        assertEquals("gok", blue.str("paletteId"))
        assertTrue(blue.jsonObject.getValue("paletteAuto").jsonPrimitive.boolean)
        assertEquals("#215CC8", blue.str("logoColor"))
        // Müdür başka bir palet seçer; yeni logo artık paleti değiştirmez.
        val chosen = json(send("PUT", "/api/organization/branding/palette", admin, """{"paletteId":"mercan"}"""))
        assertEquals("mercan", chosen.str("paletteId"))
        assertFalse(chosen.jsonObject.getValue("paletteAuto").jsonPrimitive.boolean)
        val green = json(send("PUT", "/api/organization/branding/logo", admin, """{"dataBase64":"${png(Color(0x2E, 0x9B, 0x4F))}"}"""))
        assertEquals("mercan", green.str("paletteId"))
        assertEquals(400, send("PUT", "/api/organization/branding/palette", admin, """{"paletteId":"yok"}""").status.value)
        // Otomatiğe dönünce son logonun rengine göre seçilir; bağlam listesi yeni rengi verir.
        val auto = json(send("PUT", "/api/organization/branding/palette", admin, "{}"))
        assertTrue(auto.str("paletteId") in setOf("orman", "zeytin"), auto.str("paletteId"))
        val lale = contexts(login("veli@papatya.test")).single { it.obj("organization").str("name") == "Lale Anaokulu" }
        assertEquals(auto.str("primaryColor"), lale.obj("organization").str("primaryColor"))
        // Demo rengine geri dön (diğer testler etkilenmesin).
        assertEquals(200, send("PUT", "/api/organization/branding/palette", admin, """{"paletteId":"gul"}""").status.value)
        assertEquals(200, send("PUT", "/api/organization/branding/logo", admin, """{}""").status.value)
    }

    @Test
    fun `logoda renk yoksa otomatik secim olmaz, yakin palet tonla secilir`() {
        val grey = BufferedImage(40, 40, BufferedImage.TYPE_INT_RGB).apply {
            val g = createGraphics(); g.color = Color.WHITE; g.fillRect(0, 0, 40, 40); g.color = Color.GRAY; g.fillRect(0, 0, 20, 40); g.dispose()
        }
        assertNull(LogoColors.dominant(grey))
        assertEquals("gok", BrandPalettes.nearest("#3D7BFF").id)
        assertTrue(BrandPalettes.nearest("#F2557F").id in setOf("seker", "gul"))
        assertEquals("kehribar", BrandPalettes.nearest("#E8A317").id)
        // Bütün hazır paletler okunurluk denetiminden geçer.
        BrandPalettes.templates.forEach { assertTrue(it.palette.contrastProblems().isEmpty(), it.id) }
    }
}
