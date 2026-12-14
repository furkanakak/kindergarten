package app.kres.server

import kotlinx.serialization.json.*
import kotlin.test.*

/** Aşı kayıtları, sağlık rızası ve kayıt düzeltme / silme yetkileri. */
class RecordsTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content

    @Test
    fun `veli cocugunun asi kaydini girer, ogretmen gorur, baskasi degistiremez`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = json(get("/api/me", veli)).jsonObject.getValue("children").jsonArray.first { it.str("firstName") == "Defne" }.str("id")

        val created = send("POST", "/api/participants/$child/vaccinations", veli, """{"vaccine":"KKK","doseLabel":"2. doz","dueOn":"2020-01-01"}""")
        assertEquals(200, created.status.value, created.toString())
        val vaccination = json(created)
        assertEquals("OVERDUE", vaccination.str("status")) // Geçmiş tarihli plan, yapılmamış

        val elif = login("elif@papatya.test") // Defne, Elif'in sınıfında
        assertTrue(json(get("/api/participants/$child/vaccinations", elif)).jsonArray.any { it.str("id") == vaccination.str("id") })
        // Başka veli dokunamaz (kaydın varlığı da sızmaz); muhasebe sağlık verisine hiç erişemez.
        assertEquals(404, send("DELETE", "/api/vaccinations/${vaccination.str("id")}", login("veli2@papatya.test"), "").status.value)
        assertEquals(403, send("DELETE", "/api/vaccinations/${vaccination.str("id")}", login("muhasebe@papatya.test"), "").status.value)

        val done = send("PUT", "/api/vaccinations/${vaccination.str("id")}", veli, """{"vaccine":"KKK","doseLabel":"2. doz","administeredOn":"2026-01-10"}""")
        assertEquals("DONE", json(done).str("status"))
        assertEquals(200, send("DELETE", "/api/vaccinations/${vaccination.str("id")}", veli, "").status.value)
    }

    @Test
    fun `saglik rizasi geri cekilince ilac ve asi girilemez`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = json(get("/api/me", veli)).jsonObject.getValue("children").jsonArray.first().str("id")
        val healthDoc = json(get("/api/legal/documents", veli)).jsonArray.first { it.str("purpose") == "HEALTH" }.str("id")
        try {
            send("POST", "/api/legal/decisions", veli, """{"documentId":"$healthDoc","accepted":false}""")
            val vaccination = send("POST", "/api/participants/$child/vaccinations", veli, """{"vaccine":"Hepatit A","administeredOn":"2025-05-01"}""")
            assertEquals(409, vaccination.status.value)
            assertEquals("health_consent_missing", json(vaccination).str("code"))
            val medication = send(
                "POST", "/api/participants/$child/medications", veli,
                """{"name":"Şurup","dosage":"5 ml","timeOfDay":"12:00","startDate":"2026-01-01","endDate":"2026-01-02"}""",
            )
            assertEquals(409, medication.status.value)
        } finally {
            send("POST", "/api/legal/decisions", veli, """{"documentId":"$healthDoc","accepted":true}""")
        }
    }

    @Test
    fun `duyuruyu sinif personeli duzeltir, veli ve muhasebe dokunamaz`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val group = json(get("/api/me", elif)).jsonObject.getValue("assignedGroupIds").jsonArray.single().jsonPrimitive.content
        val id = json(send("POST", "/api/announcements", elif, """{"title":"Deneme","body":"Metin","groupId":"$group"}""")).str("id")

        val edited = send("PUT", "/api/announcements/$id", elif, """{"title":"Düzeltildi","body":"Yeni metin"}""")
        assertEquals("Düzeltildi", json(edited).str("title"))

        // Öğretmen temel roldür: başka sınıfın öğretmeni (Burak) da düzeltebilir; veli ve muhasebe dokunamaz.
        assertEquals(403, send("DELETE", "/api/announcements/$id", login("veli@papatya.test"), "").status.value)
        assertEquals(403, send("DELETE", "/api/announcements/$id", login("muhasebe@papatya.test"), "").status.value)
        val burak = send("PUT", "/api/announcements/$id", login("burak@papatya.test"), """{"title":"Burak düzeltti","body":"Metin"}""")
        assertEquals(200, burak.status.value, burak.toString())
        assertEquals(200, send("DELETE", "/api/announcements/$id", login("mudur@papatya.test"), "").status.value)
        assertTrue(json(get("/api/announcements", elif)).jsonArray.none { it.str("id") == id })
    }

    @Test
    fun `cocuk kaydi arsivlenir, veri silinmez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val group = json(get("/api/groups", admin)).jsonArray.first().str("id")
        val created = json(send("POST", "/api/participants", admin, """{"groupId":"$group","firstName":"Arşiv","lastName":"Deneme"}"""))
        val id = created.str("id")
        val archived = send("PUT", "/api/participants/$id", admin, """{"groupId":"$group","firstName":"Arşiv","lastName":"Deneme","active":false}""")
        assertFalse(json(archived).jsonObject.getValue("active").jsonPrimitive.boolean)
        assertTrue(json(get("/api/groups/$group/participants", admin)).jsonArray.none { it.str("id") == id })
        assertTrue(json(get("/api/groups/$group/participants?includeInactive=true", admin)).jsonArray.any { it.str("id") == id })
    }
}
