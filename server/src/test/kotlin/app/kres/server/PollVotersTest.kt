package app.kres.server

import kotlinx.serialization.json.*
import app.kres.server.core.OrganizationExport
import app.kres.server.db.dbQuery
import kotlin.test.*

/**
 * Anket sonuçlarında "kim neye oy verdi": personel seçenek başına oy veren velileri ve çocuklarını görür.
 * Sayılar sonuçla aynıdır; anonim ankette, veliye ve başka kuruma hiçbir ad verilmez.
 */
class PollVotersTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.int(key: String) = jsonObject.getValue(key).jsonPrimitive.int
    private fun JsonElement.list(key: String) = jsonObject.getValue(key).jsonArray

    @Test
    fun `oy verenler secenek basina doner ve sayilar sonuclarla ayni`() = TestServer.run {
        for (viewer in listOf(login("mudur@papatya.test"), login("elif@papatya.test"))) {
            val polls = json(get("/api/polls", viewer)).jsonArray
            val seeded = polls.filter { it.list("options").isNotEmpty() }
            assertTrue(seeded.any { it.str("question") == "Yılbaşı kutlamasına katılabilecek misiniz?" })
            seeded.forEach { poll ->
                val response = get("/api/polls/${poll.str("id")}/voters", viewer)
                if (poll.jsonObject.getValue("anonymous").jsonPrimitive.boolean) {
                    // Testler aynı veritabanını paylaşır: başka testin açtığı anonim anket adsız kalır.
                    assertEquals(403, response.status.value)
                    return@forEach
                }
                assertEquals(200, response.status.value, json(response).toString())
                val voters = json(response)
                assertEquals(poll.list("options").map { it.str("id") to it.int("votes") }, voters.list("options").map { it.str("optionId") to it.int("votes") })
                voters.list("options").forEach { option ->
                    val list = option.list("voters")
                    assertEquals(option.int("votes"), list.size, "Kapsamı tam olan personel her oyu adıyla görür")
                    assertEquals(0, option.int("hiddenVoters"))
                    assertEquals(list.size, list.map { it.str("userId") }.toSet().size, "Bir veli aynı seçenekte bir kez görünür")
                    list.forEach { voter ->
                        assertTrue(voter.str("name").isNotBlank())
                        assertTrue(voter.list("children").isNotEmpty(), "Veliyi kitleye bağlayan çocuk gösterilir")
                        voter.list("children").forEach { assertTrue(it.str("name").isNotBlank()) }
                    }
                }
            }
        }
    }

    @Test
    fun `cok secmeli ankette veli sectigi her secenekte, yalnizca anketin sinifindaki cocuguyla gorunur`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val me = json(get("/api/me", veli))
        val veliId = me.jsonObject.getValue("user").str("id")
        val children = me.list("children")
        val defne = children.first { it.str("firstName") == "Defne" }
        val group = defne.str("groupId")
        assertTrue(children.any { it.str("groupId") != group }, "Demo velisinin başka sınıfta da çocuğu var")

        val poll = json(send("POST", "/api/polls", elif,
            """{"question":"Hangi günler gelebilirsiniz?","kind":"MULTIPLE","options":["Pazartesi","Salı","Çarşamba"],"groupId":"$group"}"""))
        val options = poll.list("options").map { it.str("id") }
        assertEquals(200, send("POST", "/api/polls/${poll.str("id")}/votes", veli, """{"optionIds":["${options[0]}","${options[2]}"]}""").status.value)

        val voters = json(get("/api/polls/${poll.str("id")}/voters", elif)).list("options")
        assertEquals(listOf(1, 0, 1), voters.map { it.int("votes") })
        for (i in listOf(0, 2)) {
            val voter = voters[i].list("voters").single()
            assertEquals(veliId, voter.str("userId"))
            val child = voter.list("children").single()
            assertEquals(defne.str("id"), child.str("participantId"))
            assertTrue(child.str("name").startsWith("Defne"))
            assertNotNull(voter.jsonObject["votedAt"])
        }
        assertTrue(voters[1].list("voters").isEmpty())

        // Oy değişince liste de değişir.
        send("POST", "/api/polls/${poll.str("id")}/votes", veli, """{"optionIds":["${options[1]}"]}""")
        val changed = json(get("/api/polls/${poll.str("id")}/voters", elif)).list("options")
        assertEquals(listOf(0, 1, 0), changed.map { it.list("voters").size })
    }

    @Test
    fun `anonim ankette oy verenler hic donmez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val veli = login("veli@papatya.test")
        val poll = json(send("POST", "/api/polls", admin,
            """{"question":"Servisten memnun musunuz?","kind":"SINGLE","anonymous":true,"options":["Evet","Hayır"]}"""))
        send("POST", "/api/polls/${poll.str("id")}/votes", veli, """{"optionIds":["${poll.list("options").first().str("id")}"]}""")
        for (viewer in listOf(admin, login("elif@papatya.test"))) {
            val response = get("/api/polls/${poll.str("id")}/voters", viewer)
            assertEquals(403, response.status.value)
            val body = json(response)
            assertEquals("poll_anonymous", body.str("code"))
            assertFalse("voters" in body.toString())
        }
    }

    @Test
    fun `veli ve baska kurum oy verenleri goremez`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val pollId = json(get("/api/polls", admin)).jsonArray.first { it.str("question") == "Yılbaşı kutlamasına katılabilecek misiniz?" }.str("id")
        assertEquals(403, get("/api/polls/$pollId/voters", login("veli@papatya.test")).status.value)
        val other = get("/api/polls/$pollId/voters", login("mudur@lale.test"))
        assertTrue(other.status.value in setOf(403, 404), "Başka kurum: ${other.status}")
        assertFalse("userId" in json(other).toString())
        assertEquals(404, get("/api/polls/00000000-0000-0000-0000-000000000000/voters", admin).status.value)
    }

    @Test
    fun `anonim bayragi saklanir, listede doner, kurum disa aktariminda oy verenin kimligi bos yazilir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val veli = login("veli@papatya.test")
        val veliId = json(get("/api/me", veli)).jsonObject.getValue("user").str("id")
        val anonymous = json(send("POST", "/api/polls", admin,
            """{"question":"Gizli soru?","kind":"SINGLE","anonymous":true,"allowComment":true,"options":["A","B"]}"""))
        val open = json(send("POST", "/api/polls", admin, """{"question":"Açık soru?","kind":"SINGLE","options":["A","B"]}"""))
        for (poll in listOf(anonymous, open)) {
            send("POST", "/api/polls/${poll.str("id")}/votes", veli, """{"optionIds":["${poll.list("options").first().str("id")}"]${if (poll === anonymous) ""","comment":"gizli"""" else ""}}""")
        }
        // Bayrak saklanır ve hem personel hem veli listesinde görünür.
        for (viewer in listOf(admin, veli)) {
            val listed = json(get("/api/polls", viewer)).jsonArray
            assertTrue(listed.first { it.str("id") == anonymous.str("id") }.jsonObject.getValue("anonymous").jsonPrimitive.boolean)
            assertFalse(listed.first { it.str("id") == open.str("id") }.jsonObject.getValue("anonymous").jsonPrimitive.boolean)
        }
        // Anonim olmayan anket aynı kurumda çalışmaya devam eder.
        assertEquals(veliId, json(get("/api/polls/${open.str("id")}/voters", admin)).list("options").first().list("voters").single().str("userId"))

        // Kurum dışa aktarımı (KVKK taşınabilirlik): ZIP'e yazılan satırlar, demo kurumun bütün medyasını indirmeden.
        val orgId = java.util.UUID.fromString(json(get("/api/me", admin)).jsonObject.getValue("organization").str("id"))
        suspend fun rows(table: String) = dbQuery { OrganizationExport.tableRows(table, orgId) }
        val votes = rows("poll_votes")
        val anonymousVotes = votes.filter { it.str("poll_id") == anonymous.str("id") }
        assertEquals(1, anonymousVotes.size, "Oy sayısı korunur")
        assertTrue(anonymousVotes.all { it.jsonObject["user_id"] is JsonNull }, "Anonim oyda kişi yazılmaz")
        assertEquals(veliId, votes.single { it.str("poll_id") == open.str("id") }.str("user_id"))
        val comment = rows("poll_comments").single { it.str("poll_id") == anonymous.str("id") }
        assertTrue(comment.jsonObject["user_id"] is JsonNull)
    }
}
