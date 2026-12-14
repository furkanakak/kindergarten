package app.kres.server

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
            groups.forEach { g ->
                json(get("/api/groups/$g/participants", token)).jsonArray.forEach { child ->
                    assertNull(child.optStr("allergies"), "$email alerji gördü")
                    assertNull(child.optStr("notes"), "$email çocuk notu gördü")
                }
            }
        }
    }

    @Test
    fun `velinin telefonu servis ve izinsiz personele gitmez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val group = json(get("/api/groups", admin)).jsonArray.first().str("id")
        val child = json(get("/api/groups/$group/participants", admin)).jsonArray.first().str("id")

        val adminView = json(get("/api/participants/$child", admin))
        assertTrue(adminView.jsonObject.getValue("guardians").jsonArray.any { it.optStr("phone") != null })

        // Servis, teslim alacak kişiyi bilmek için velinin adını görür; telefonunu ve sağlık bilgisini görmez.
        val driverView = json(get("/api/participants/$child", login("servis@papatya.test")))
        val guardians = driverView.jsonObject.getValue("guardians").jsonArray
        assertTrue(guardians.isNotEmpty())
        guardians.forEach { assertNull(it.optStr("phone")) }
        assertNull(driverView.jsonObject.getValue("participant").optStr("allergies"))

        // Kayıt izni olmayan personel çocuk ayrıntısını hiç açamaz.
        assertEquals(403, get("/api/participants/$child", login("muhasebe@papatya.test")).status.value)
    }

    @Test
    fun `veli baska velinin telefonunu gormez`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = json(get("/api/me", veli)).jsonObject.getValue("children").jsonArray.first().str("id")
        val detail = json(get("/api/participants/$child", veli))
        detail.jsonObject.getValue("guardians").jsonArray.forEach { assertNull(it.optStr("phone")) }
    }
}
