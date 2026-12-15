package app.kres.server

import kotlinx.serialization.json.*
import kotlin.test.*

/** "Tüm öğrenciler" yoklaması: yalnızca kişinin yetkili olduğu sınıflar, sınıfa göre sıralı, sınıf kimliğiyle. */
class AllAttendanceTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private val JsonElement.arr get() = jsonArray

    @Test
    fun `mudur tum siniflari, ogretmen yalniz kendi sinifini gorur`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val elif = login("elif@papatya.test")
        val allGroups = json(get("/api/groups", admin)).arr.map { it.str("id") }
        assertTrue(allGroups.size > 1, "Demo kurumda birden çok sınıf olmalı")

        val forAdmin = json(get("/api/attendance", admin)).arr
        assertEquals(allGroups.toSet(), forAdmin.map { it.str("groupId") }.toSet())
        val adminCount = allGroups.sumOf { json(get("/api/groups/$it/attendance", admin)).arr.size }
        assertEquals(adminCount, forAdmin.size, "Her sınıfın her çocuğu bir kez")
        // Sınıflar ardışık bloklar hâlinde (bölüm başlıkları için).
        val order = forAdmin.map { it.str("groupId") }
        assertEquals(order.distinct().size, order.zipWithNext().count { (a, b) -> a != b } + 1)

        val own = json(get("/api/me", elif)).jsonObject.getValue("assignedGroupIds").arr.map { it.jsonPrimitive.content }.toSet()
        assertTrue(own.isNotEmpty() && own.size < allGroups.size)
        val forTeacher = json(get("/api/attendance", elif)).arr
        assertTrue(forTeacher.isNotEmpty())
        assertEquals(own, forTeacher.map { it.str("groupId") }.toSet(), "Öğretmen başka sınıfın çocuğunu görmez")

        assertEquals(403, get("/api/attendance", login("veli@papatya.test")).status.value)
        assertEquals(401, get("/api/attendance", "").status.value)
    }

    @Test
    fun `tek sinif yoklamasi da sinif kimligini tasir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val group = json(get("/api/groups", admin)).arr.first().str("id")
        assertTrue(json(get("/api/groups/$group/attendance", admin)).arr.all { it.str("groupId") == group })
    }
}
