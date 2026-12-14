package app.kres.server

import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * Onaylanan rol modeli, doğrudan API üzerinden (arayüzde gizlemek yetmez):
 *  - Öğretmen temel rol: bütün sınıflar ve modüller; müdüre ait işler kapalı.
 *  - Müdür = öğretmen + çocuk kaydı açma / sınıfa atama / arşivleme, personel, kurum ayarları, rotalar.
 *  - Yalnız muhasebe: aidat ve kayıt bilgisi açık; sağlık, ilaç, aşı, günlük bakım, fotoğraf ve mesaj kapalı.
 *  - Yalnız servis: ayrıca aidat kapalı; yalnızca kendi rotası ve teslim bilgisi.
 *  - Paketler birleşir: muhasebe paketli servis aidatı görür ama bakım kapsamı yine yalnızca rotasıdır.
 *  - Veli yalnızca kendi çocuğunu görür.
 */
class RoleModelTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content

    private suspend fun ApiClient.groups(token: String) = json(get("/api/groups", token)).jsonArray.map { it.str("id") }

    private suspend fun ApiClient.childrenOf(token: String, group: String) =
        json(get("/api/groups/$group/participants", token)).jsonArray

    /** Demo servisinin rotasındaki çocuklar ve rota dışındaki bir çocuk. */
    private suspend fun ApiClient.routeSplit(): Pair<Set<String>, String> {
        val driver = login("servis@papatya.test")
        val onRoute = json(get("/api/transport/routes", driver)).jsonArray.single().jsonObject.getValue("stops").jsonArray
            .map { it.str("participantId") }.toSet()
        val admin = login("mudur@papatya.test")
        val offRoute = groups(admin).flatMap { childrenOf(admin, it).map { c -> c.str("id") } }.first { it !in onRoute }
        return onRoute to offRoute
    }

    private suspend fun ApiClient.newStaff(role: String, permissions: String): String {
        val admin = login("mudur@papatya.test")
        val email = "rol.${System.nanoTime()}@papatya.test"
        val created = send("POST", "/api/staff", admin, """{"displayName":"Rol $role","email":"$email","role":"$role","permissions":$permissions}""")
        assertEquals(200, created.status.value, created.toString())
        val token = json(created).jsonObject.getValue("passwordLink").str("link").substringAfterLast("/sifre/")
        assertEquals(200, send("POST", "/api/auth/password-tokens/complete", "", """{"token":"$token","password":"GizliSifre1"}""").status.value)
        val session = loginWith(email, "GizliSifre1")
        json(get("/api/legal/documents", session)).jsonArray.forEach {
            send("POST", "/api/legal/decisions", session, """{"documentId":"${it.str("id")}","accepted":true}""")
        }
        return session
    }

    @Test
    fun `ogretmen butun siniflarda calisir, mudure ait isler kapali`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val elif = login("elif@papatya.test")
        val own = json(get("/api/me", elif)).jsonObject.getValue("assignedGroupIds").jsonArray.single().jsonPrimitive.content
        val other = groups(admin).first { it != own }
        val child = childrenOf(elif, other).first()
        val childId = child.str("id")

        // Başka sınıfın çocuğu: ayrıntı, sağlık alanları, günlük rapor, fotoğraflar, mesaj açılır.
        assertEquals(setOf(own, other).size, 2)
        assertEquals(200, get("/api/participants/$childId", elif).status.value)
        assertEquals(200, get("/api/groups/$other/daily-reports", elif).status.value)
        assertEquals(200, get("/api/media?groupId=$other", elif).status.value)
        assertEquals(200, get("/api/participants/$childId/today", elif).status.value)
        assertEquals(200, get("/api/participants/$childId/vaccinations", elif).status.value)

        // Bilgileri düzeltir, ama sınıfını değiştiremez, arşivleyemez, yeni kayıt açamaz.
        fun body(group: String, active: Boolean = true) =
            """{"groupId":"$group","firstName":"${child.str("firstName")}","lastName":"${child.str("lastName")}","active":$active}"""
        assertEquals(200, send("PUT", "/api/participants/$childId", elif, body(other)).status.value)
        assertEquals(403, send("PUT", "/api/participants/$childId", elif, body(own)).status.value)
        assertEquals(403, send("PUT", "/api/participants/$childId", elif, body(other, active = false)).status.value)
        assertEquals(403, send("POST", "/api/participants", elif, """{"groupId":"$own","firstName":"Yeni","lastName":"Kayıt"}""").status.value)

        // Personel ve kurum ayarları müdürde; rotaları görür ama kuramaz.
        assertEquals(403, get("/api/staff", elif).status.value)
        assertEquals(403, get("/api/organization/settings", elif).status.value)
        assertEquals(403, send("DELETE", "/api/participants/$childId", elif, "").status.value)
        assertEquals(200, get("/api/transport/routes", elif).status.value)
        assertEquals(403, send("POST", "/api/transport/routes", elif, """{"name":"X","driverIds":[],"stops":[]}""").status.value)
    }

    @Test
    fun `mudur kaydi sinifa atar ve arsivler`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val (first, second) = groups(admin).take(2)
        val created = send("POST", "/api/participants", admin, """{"groupId":"$first","firstName":"Atama","lastName":"Deneme"}""")
        assertEquals(200, created.status.value)
        val id = json(created).str("id")
        val moved = send("PUT", "/api/participants/$id", admin, """{"groupId":"$second","firstName":"Atama","lastName":"Deneme"}""")
        assertEquals(second, json(moved).str("groupId"))
        val archived = send("PUT", "/api/participants/$id", admin, """{"groupId":"$second","firstName":"Atama","lastName":"Deneme","active":false}""")
        assertEquals(200, archived.status.value)
    }

    @Test
    fun `yalniz muhasebe aidat ve kayit bilgisini gorur, bakim ve saglik kapali`() = TestServer.run {
        val muhasebe = login("muhasebe@papatya.test")
        val admin = login("mudur@papatya.test")
        val group = groups(admin).first()
        val child = childrenOf(admin, group).first().str("id")

        assertEquals(200, get("/api/fees/charges", muhasebe).status.value)
        val roster = childrenOf(muhasebe, group)
        assertTrue(roster.isNotEmpty())
        roster.forEach { assertNull(it.optStr("allergies")); assertNull(it.optStr("notes")) }
        assertEquals(200, get("/api/participants/$child", muhasebe).status.value)

        // Açık: yoklama, mesajlar, bülten, menü, raporlar, ön kayıt.
        for (path in listOf(
            "/api/groups/$group/attendance", "/api/threads", "/api/bulletins", "/api/reports/attendance", "/api/pre-registrations",
        )) assertEquals(200, get(path, muhasebe).status.value, path)
        // Kapalı: sağlık, ilaç, aşı, günlük bakım, fotoğraf, anket, veli onayı, teslim, rotalar, personel.
        for (path in listOf(
            "/api/participants/$child/today", "/api/participants/$child/medications", "/api/participants/$child/vaccinations",
            "/api/participants/$child/health-card", "/api/participants/$child/daily-reports", "/api/groups/$group/daily-reports",
            "/api/media", "/api/polls", "/api/approvals", "/api/participants/$child/pickup-people", "/api/participants/$child/handovers",
            "/api/transport/routes", "/api/staff",
        )) assertEquals(403, get(path, muhasebe).status.value, path)
    }

    @Test
    fun `yalniz servis yalnizca kendi rotasini gorur, aidat ve bakim kapali`() = TestServer.run {
        val (onRoute, offRoute) = routeSplit()
        val driver = login("servis@papatya.test")
        val routeChild = onRoute.first()

        // Rota günü: duraklar, yoklama durumu, teslim zinciri.
        val route = json(get("/api/transport/routes", driver)).jsonArray.single()
        val day = json(get("/api/transport/routes/${route.str("id")}/day", driver)).jsonObject
        assertEquals(onRoute.size, day.getValue("stops").jsonArray.size)

        // Sınıf listesi ve yoklama yalnızca rotadaki çocuklarla gelir.
        val groups = groups(driver)
        assertTrue(groups.isNotEmpty())
        groups.forEach { g ->
            assertTrue(childrenOf(driver, g).all { it.str("id") in onRoute })
            assertTrue(json(get("/api/groups/$g/attendance", driver)).jsonArray.all { it.str("participantId") in onRoute })
        }
        assertEquals(200, get("/api/participants/$routeChild", driver).status.value)
        assertEquals(404, get("/api/participants/$offRoute", driver).status.value)
        assertEquals(404, send("POST", "/api/participants/$offRoute/handovers", driver, """{"type":"ARRIVED"}""").status.value)

        // Açık: teslim, teslim alacak kişiler, mesajlar, duyurular, belgeler.
        for (path in listOf(
            "/api/participants/$routeChild/handovers", "/api/participants/$routeChild/pickup-people", "/api/threads",
            "/api/announcements", "/api/documents",
        )) assertEquals(200, get(path, driver).status.value, path)
        // Kapalı: aidat, sağlık, ilaç, aşı, günlük bakım, fotoğraf, bülten, anket, onay, raporlar, ön kayıt, personel.
        for (path in listOf(
            "/api/fees/charges", "/api/participants/$routeChild/today", "/api/participants/$routeChild/medications",
            "/api/participants/$routeChild/vaccinations", "/api/participants/$routeChild/health-card", "/api/media",
            "/api/bulletins", "/api/polls", "/api/approvals", "/api/reports/attendance", "/api/pre-registrations", "/api/staff",
        )) assertEquals(403, get(path, driver).status.value, path)
    }

    @Test
    fun `paketler birlesir, bakim kapsami yine rotayla sinirli`() = TestServer.run {
        val (onRoute, offRoute) = routeSplit()
        val admin = login("mudur@papatya.test")
        val driverAndAccountant = newStaff("DRIVER", """["FEES"]""")

        // Muhasebe paketi aidatı ve kayıt bilgisini açar (rota dışındaki çocuk dahil)...
        assertEquals(200, get("/api/fees/charges", driverAndAccountant).status.value)
        assertEquals(200, get("/api/participants/$offRoute", driverAndAccountant).status.value)
        // ...ve yoklamayı (muhasebe bütün çocukların yoklamasını görür); teslim yine yalnızca rotasındaki çocuklar için
        // (yeni hesabın rotası yok).
        groups(admin).forEach { g -> assertEquals(200, get("/api/groups/$g/attendance", driverAndAccountant).status.value) }
        assertEquals(404, send("POST", "/api/participants/$offRoute/handovers", driverAndAccountant, """{"type":"ARRIVED"}""").status.value)

        // Servis paketli öğretmen: öğretmen kapsamı + bütün rotalar (öğretmen her modülü görür).
        val teacherDriver = newStaff("TEACHER", """["TRANSPORT"]""")
        val roles = json(get("/api/me", teacherDriver)).jsonObject.getValue("user").jsonObject.getValue("roles").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(setOf("TEACHER", "DRIVER"), roles.toSet())
        assertEquals(200, get("/api/participants/$offRoute", teacherDriver).status.value)
        assertEquals(json(get("/api/transport/routes", admin)).jsonArray.size, json(get("/api/transport/routes", teacherDriver)).jsonArray.size)
        assertTrue(onRoute.isNotEmpty())
    }

    @Test
    fun `rotayi mudur kurar, gorevli servis paketli olmali`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val (onRoute, offRoute) = routeSplit()
        val staff = json(get("/api/staff", admin)).jsonArray
        val elifId = staff.first { it.str("displayName").startsWith("Elif") }.str("id")
        val driverId = staff.first { it.str("role") == "DRIVER" }.str("id")

        val notDriver = send("POST", "/api/transport/routes", admin, """{"name":"Akşam","driverIds":["$elifId"],"stops":[]}""")
        assertEquals(400, notDriver.status.value)

        val created = send(
            "POST", "/api/transport/routes", admin,
            """{"name":"Akşam servisi","driverIds":["$driverId"],"stops":[{"participantId":"$offRoute","stopName":"Okul kapısı"}]}""",
        )
        assertEquals(200, created.status.value, created.toString())
        val routeId = json(created).str("id")
        val driver = login("servis@papatya.test")
        assertEquals(200, get("/api/participants/$offRoute", driver).status.value)

        assertEquals(200, send("DELETE", "/api/transport/routes/$routeId", admin, "").status.value)
        assertEquals(404, get("/api/participants/$offRoute", driver).status.value)
        assertTrue(onRoute.isNotEmpty())
    }

    @Test
    fun `veli yalnizca kendi cocugunu gorur`() = TestServer.run {
        val (_, offRoute) = routeSplit()
        val veli = login("veli@papatya.test")
        val mine = json(get("/api/me", veli)).jsonObject.getValue("children").jsonArray.map { it.str("id") }
        val admin = login("mudur@papatya.test")
        val other = groups(admin).flatMap { childrenOf(admin, it).map { c -> c.str("id") } }.first { it !in mine }
        assertEquals(200, get("/api/participants/${mine.first()}", veli).status.value)
        assertEquals(404, get("/api/participants/$other", veli).status.value)
        assertEquals(403, get("/api/transport/routes", veli).status.value)
        assertNotNull(offRoute)
    }
}
