package app.kres.server

import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * KVKK "gerektiği kadar veri" kuralları (bkz. shared/model/AccessRules.kt). Servis görevlisi ve
 * izinsiz personel çocuğun sağlık verisini, günlük raporunu, fotoğraflarını ve velinin telefonunu görmez.
 */
class KvkkAccessTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.jsonPrimitive?.contentOrNull

    /** Sınıfla çalışmayan rollerin hiç açamaması gereken çocuk verisi uçları. */
    private fun childCareEndpoints(childId: String) = listOf(
        "/api/media",
        "/api/media?participantId=$childId",
        "/api/participants/$childId/today",
        "/api/participants/$childId/daily-reports",
        "/api/participants/$childId/medications",
        "/api/participants/$childId/vaccinations",
    )

    @Test
    fun `servis ve muhasebe cocugun bakim ve saglik verisini acamaz`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val group = json(get("/api/groups", admin)).jsonArray.first().str("id")
        val child = json(get("/api/groups/$group/participants", admin)).jsonArray.first().str("id")

        for (email in listOf("servis@papatya.test", "muhasebe@papatya.test")) {
            val token = login(email)
            childCareEndpoints(child).forEach { path ->
                assertEquals(403, get(path, token).status.value, "$email → $path açılmamalı")
            }
        }
        // Sınıf personeli ve yönetici açabilir.
        childCareEndpoints(child).forEach { path -> assertEquals(200, get(path, admin).status.value, "yönetici → $path") }
    }

    @Test
    fun `sinif listesinde alerji ve not yalnizca sinif personeline gider`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val groups = json(get("/api/groups", admin)).jsonArray.map { it.str("id") }
        val withHealth = groups.flatMap { g -> json(get("/api/groups/$g/participants", admin)).jsonArray }
            .filter { it.optStr("allergies") != null || it.optStr("notes") != null }
        assertTrue(withHealth.isNotEmpty(), "Demo verisinde alerjisi ya da notu olan çocuk olmalı")

        for (email in listOf("servis@papatya.test")) {
            val token = login(email)
            // Servis yalnızca rotasındaki çocukların sınıflarını açar; hangileri olduğu başka testlerin değiştirdiği
            // demo verisine bağlıdır. Açtığı her sınıfın listesi sağlık verisi taşımaz, açamadığı sınıf 403'tür.
            val own = json(get("/api/groups", token)).jsonArray.map { it.str("id") }.toSet()
            assertTrue(own.isNotEmpty(), "$email hiçbir sınıf görmüyor; denetim boş kalır")
            groups.forEach { g ->
                val response = get("/api/groups/$g/participants", token)
                if (g !in own) {
                    assertEquals(403, response.status.value, "$email rotası dışındaki sınıfı açtı")
                    return@forEach
                }
                assertEquals(200, response.status.value, "$email → $g: ${response.bodyAsText()}")
                json(response).jsonArray.forEach { child ->
                    assertNull(child.optStr("allergies"), "$email alerji gördü")
                    assertNull(child.optStr("notes"), "$email çocuk notu gördü")
                }
            }
        }
    }

    @Test
    fun `velinin telefonu personele, saglik bilgisi yalniz saglik modulu acik olana gider`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val driver = login("servis@papatya.test")
        // Servis rotasındaki bir çocuk.
        val child = json(get("/api/transport/routes", driver)).jsonArray.first().jsonObject.getValue("stops").jsonArray.first().str("participantId")

        val adminView = json(get("/api/participants/$child", admin))
        assertTrue(adminView.jsonObject.getValue("guardians").jsonArray.any { it.optStr("phone") != null })

        // Servis, teslim için velinin adını ve telefonunu, acil durum telefonunu görür; sağlık bilgisini görmez.
        val driverView = json(get("/api/participants/$child", driver))
        val guardians = driverView.jsonObject.getValue("guardians").jsonArray
        assertTrue(guardians.any { it.optStr("phone") != null })
        assertNull(driverView.jsonObject.getValue("participant").optStr("allergies"))
        assertEquals(403, get("/api/participants/$child/health-card", driver).status.value)

        // Muhasebe kayıt bilgisini (velinin telefonu dahil) görür; sağlık bilgisini görmez.
        val accountantView = json(get("/api/participants/$child", login("muhasebe@papatya.test")))
        assertTrue(accountantView.jsonObject.getValue("guardians").jsonArray.any { it.optStr("phone") != null })
        assertNull(accountantView.jsonObject.getValue("participant").optStr("allergies"))
        assertNull(accountantView.jsonObject.getValue("participant").optStr("notes"))
    }

    @Test
    fun `veli baska velinin telefonunu gormez`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = json(get("/api/me", veli)).jsonObject.getValue("children").jsonArray.first().str("id")
        val detail = json(get("/api/participants/$child", veli))
        detail.jsonObject.getValue("guardians").jsonArray.forEach { assertNull(it.optStr("phone")) }
    }
}
