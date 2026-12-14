package app.kres.server

import app.kres.server.db.ApprovalRequests
import app.kres.server.db.dbQuery
import kotlinx.datetime.*
import org.jetbrains.exposed.sql.update
import kotlinx.serialization.json.*
import kotlin.test.*

/** Anket türleri, bülten, belge paylaşımı, veli onayları, bildirim merkezi ve mesaj oluşturucu. */
class CommunityModulesTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.int(key: String) = jsonObject.getValue(key).jsonPrimitive.int
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private val JsonElement.arr get() = jsonArray
    private val today get() = Clock.System.now().toLocalDateTime(TimeZone.of("Europe/Istanbul")).date

    private suspend fun ApiClient.child(veli: String): JsonElement =
        json(get("/api/me", veli)).jsonObject.getValue("children").arr.first { it.str("firstName") == "Defne" }

    // ---------- Anket ----------

    @Test
    fun `yazili ve yorumlu anket, veli yalnizca kendi yorumunu gorur`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val group = child(veli).str("groupId")

        assertEquals(400, send("POST", "/api/polls", elif, """{"question":"Ne düşünüyorsunuz?","kind":"TEXT","options":["a","b"],"groupId":"$group"}""").status.value)
        val text = json(send("POST", "/api/polls", elif, """{"question":"Gezide ne görmek istersiniz?","kind":"TEXT","groupId":"$group"}"""))
        assertEquals("TEXT", text.str("kind"))
        assertEquals(400, send("POST", "/api/polls/${text.str("id")}/votes", veli, """{"optionIds":[]}""").status.value)
        val answered = json(send("POST", "/api/polls/${text.str("id")}/votes", veli, """{"comment":"Dinozor iskeletleri"}"""))
        assertEquals("Dinozor iskeletleri", answered.optStr("myComment"))
        assertEquals(1, answered.int("totalVoters"))
        assertTrue(answered.jsonObject.getValue("comments").arr.isEmpty(), "Veli başkalarının yanıtını görmez")

        val choice = json(send("POST", "/api/polls", elif,
            """{"question":"Gezi günü?","kind":"SINGLE","allowComment":true,"options":["Salı","Perşembe"],"groupId":"$group"}"""))
        val option = choice.jsonObject.getValue("options").arr.first().str("id")
        val voted = json(send("POST", "/api/polls/${choice.str("id")}/votes", veli, """{"optionIds":["$option"],"comment":"Öğleden sonra olursa"}"""))
        assertEquals(listOf(option), voted.jsonObject.getValue("myOptionIds").arr.map { it.jsonPrimitive.content })

        val staffView = json(get("/api/polls", elif)).arr.first { it.str("id") == choice.str("id") }
        val comment = staffView.jsonObject.getValue("comments").arr.single()
        assertEquals("Öğleden sonra olursa", comment.str("text"))
        assertTrue(comment.str("userName").isNotBlank())

        // Yorum alanı kapalı ankete yorum gönderilemez; eski istemci (multipleChoice) hâlâ çalışır.
        val legacy = json(send("POST", "/api/polls", elif, """{"question":"Eski usul","options":["A","B","C"],"multipleChoice":true,"groupId":"$group"}"""))
        assertEquals("MULTIPLE", legacy.str("kind"))
        val opts = legacy.jsonObject.getValue("options").arr.map { it.str("id") }
        assertEquals(400, send("POST", "/api/polls/${legacy.str("id")}/votes", veli, """{"optionIds":["${opts[0]}"],"comment":"x"}""").status.value)
        assertEquals(200, send("POST", "/api/polls/${legacy.str("id")}/votes", veli, """{"optionIds":["${opts[0]}","${opts[1]}"]}""").status.value)
    }

    // ---------- Bülten ----------

    @Test
    fun `bulten taslak kalir, yayinlaninca veli gorur ve bildirim alir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val veli = login("veli@papatya.test")
        val draft = json(send("POST", "/api/bulletins", admin, """{"title":"Ocak bülteni","periodLabel":"Ocak 2027","body":"Kış etkinlikleri.","summary":"Kısa özet"}"""))
        assertEquals("DRAFT", draft.str("status"))
        assertTrue(json(get("/api/bulletins", veli)).arr.none { it.str("id") == draft.str("id") })
        assertEquals(404, get("/api/bulletins/${draft.str("id")}", veli).status.value)

        val edited = json(send("PUT", "/api/bulletins/${draft.str("id")}", admin, """{"title":"Ocak 2027 bülteni","body":"Kış etkinlikleri ve kar."}"""))
        assertEquals("Ocak 2027 bülteni", edited.str("title"))
        val published = json(send("POST", "/api/bulletins/${draft.str("id")}/publish", admin, "{}"))
        assertEquals("PUBLISHED", published.str("status"))
        assertEquals(409, send("POST", "/api/bulletins/${draft.str("id")}/publish", admin, "{}").status.value)

        assertEquals("Kış etkinlikleri ve kar.", json(get("/api/bulletins/${draft.str("id")}", veli)).str("body"))
        assertTrue(json(get("/api/notifications?category=COMMUNITY", veli)).arr.any { it.str("type") == "bulletin" && it.jsonObject.getValue("data").jsonObject["bulletinId"]?.jsonPrimitive?.content == draft.str("id") })
        assertEquals(403, send("POST", "/api/bulletins", veli, """{"title":"x","body":"y"}""").status.value)
        // Bülten muhasebeye açık, servise kapalı.
        assertEquals(403, send("POST", "/api/bulletins", login("servis@papatya.test"), """{"title":"x","body":"y"}""").status.value)
    }

    // ---------- Belge ----------

    @Test
    fun `belge yuklenir, kitlesi gorur, baskasi goremez`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val veli2 = login("veli2@papatya.test")
        val defne = child(veli)
        val bytes = "%PDF-1.4 test".toByteArray()

        assertEquals(400, send("POST", "/api/documents", elif, """{"title":"Virüs","fileName":"a.exe","contentType":"application/x-msdownload","sizeBytes":10}""").status.value)
        assertEquals(400, send("POST", "/api/documents", elif,
            """{"title":"x","fileName":"a.pdf","contentType":"application/pdf","sizeBytes":10,"groupId":"${defne.str("groupId")}","participantId":"${defne.str("id")}"}""").status.value)

        // Tek çocuğa giden karne: o çocuğun velisi görür, başka veli görmez.
        val ticket = json(send("POST", "/api/documents", elif,
            """{"title":"Gelişim karnesi","fileName":"../../karne.pdf","contentType":"application/pdf","sizeBytes":${bytes.size},"participantId":"${defne.str("id")}"}"""))
        val id = ticket.str("documentId")
        assertEquals(400, send("POST", "/api/documents/$id/complete", elif, "{}").status.value, "Dosya yüklenmeden tamamlanamaz")
        val headers = ticket.jsonObject.getValue("headers").jsonObject.mapValues { it.value.jsonPrimitive.content }
        assertTrue(upload(ticket.str("uploadUrl"), headers, bytes).status.value in 200..299)
        val doc = json(send("POST", "/api/documents/$id/complete", elif, "{}"))
        assertEquals("karne.pdf", doc.str("fileName"))

        assertTrue(json(get("/api/documents", veli)).arr.any { it.str("id") == id })
        assertTrue(json(get("/api/documents", veli2)).arr.none { it.str("id") == id })
        assertEquals(404, get("/api/documents/$id/download", veli2).status.value)
        assertTrue(json(get("/api/documents", login("servis@papatya.test"))).arr.none { it.str("id") == id })
        val link = json(get("/api/documents/$id/download", veli)).str("url")
        assertContentEquals(bytes, download(link))
        assertTrue(json(get("/api/notifications", veli)).arr.any { it.str("type") == "document" })

        // Demo verisindeki kurum geneli belge herkese açık.
        assertTrue(json(get("/api/documents", veli2)).arr.any { it.optStr("groupId") == null && it.optStr("participantId") == null })

        assertEquals(403, send("DELETE", "/api/documents/$id", veli, "").status.value)
        assertEquals(200, send("DELETE", "/api/documents/$id", elif, "").status.value)
        assertTrue(json(get("/api/documents", veli)).arr.none { it.str("id") == id })
    }

    // ---------- Veli onayı ----------

    @Test
    fun `veli onay formunu yanitlar, son gun gecince degistiremez`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val defne = child(veli)
        val group = defne.str("groupId")

        assertEquals(400, send("POST", "/api/approvals", elif,
            """{"kind":"PHOTO","title":"x","description":"y","groupId":"$group","dueDate":"${today.minus(DatePeriod(days = 1))}"}""").status.value)
        val approval = json(send("POST", "/api/approvals", elif,
            """{"kind":"PHOTO","title":"Yerel gazete","description":"Sınıf fotoğrafımız gazetede yayımlanacak.","groupId":"$group","dueDate":"$today"}"""))
        assertEquals("PHOTO", approval.str("kind"))
        assertTrue(approval.int("pendingCount") > 0)

        val mine = json(get("/api/approvals", veli)).arr.first { it.str("id") == approval.str("id") }
        assertTrue(mine.jsonObject.getValue("myResponses").arr.any { it.str("participantId") == defne.str("id") })
        val response = json(send("POST", "/api/approvals/${approval.str("id")}/responses", veli,
            """{"participantId":"${defne.str("id")}","decision":"DECLINED","note":"Yüzü görünmesin lütfen"}"""))
        assertEquals("DECLINED", response.str("decision"))

        val responses = json(get("/api/approvals/${approval.str("id")}/responses", elif)).arr
        assertEquals("Yüzü görünmesin lütfen", responses.first { it.str("participantId") == defne.str("id") }.optStr("note"))
        assertEquals(403, get("/api/approvals/${approval.str("id")}/responses", veli).status.value)
        assertEquals(404, send("POST", "/api/approvals/${approval.str("id")}/responses", login("veli2@papatya.test"),
            """{"participantId":"${defne.str("id")}","decision":"APPROVED"}""").status.value)

        // Son günü geçmiş form (veritabanında geriye alınır).
        dbQuery {
            ApprovalRequests.update({ ApprovalRequests.id eq java.util.UUID.fromString(approval.str("id")) }) {
                it[dueDate] = today.minus(DatePeriod(days = 1))
            }
        }
        val closed = send("POST", "/api/approvals/${approval.str("id")}/responses", veli, """{"participantId":"${defne.str("id")}","decision":"APPROVED"}""")
        assertEquals(409, closed.status.value)
    }

    // ---------- Bildirim merkezi ----------

    @Test
    fun `bildirimler sayfalanir, kategoriyle suzulur, silinir ve anlik bildirim kategoriyle kapatilir`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val all = json(get("/api/notifications?limit=100", veli)).arr
        assertTrue(all.size >= 3)
        val first = json(get("/api/notifications?limit=2", veli)).arr
        val next = json(get("/api/notifications?limit=2&before=${first.last().str("id")}", veli)).arr
        assertEquals(all.drop(2).take(2).map { it.str("id") }, next.map { it.str("id") })
        assertEquals(400, get("/api/notifications?limit=500", veli).status.value)
        assertEquals(400, get("/api/notifications?category=YOK", veli).status.value)
        assertTrue(json(get("/api/notifications?category=HEALTH", veli)).arr.all { it.str("category") == "HEALTH" })

        val summary = json(get("/api/notifications/summary", veli)).jsonObject
        assertEquals(summary.getValue("unread").jsonPrimitive.int, summary.getValue("byCategory").arr.sumOf { it.int("unread") })

        val victim = all.first().str("id")
        assertEquals(200, send("DELETE", "/api/notifications/$victim", veli, "").status.value)
        assertEquals(404, send("DELETE", "/api/notifications/$victim", veli, "").status.value)
        assertEquals(404, send("DELETE", "/api/notifications/${all[1].str("id")}", login("veli2@papatya.test"), "").status.value)

        send("POST", "/api/notifications/read", veli, """{"all":true}""")
        assertEquals(200, send("POST", "/api/notifications/clear", veli, "{}").status.value)
        assertTrue(json(get("/api/notifications", veli)).arr.isEmpty())

        val prefs = json(send("PUT", "/api/me/notification-preferences", veli, """{"preferences":[{"category":"MEDIA","push":false}]}""")).arr
        assertEquals("false", prefs.first { it.str("category") == "MEDIA" }.str("push"))
        assertEquals("true", prefs.first { it.str("category") == "FEES" }.str("push"))
        send("PUT", "/api/me/notification-preferences", veli, """{"preferences":[{"category":"MEDIA","push":true}]}""")
        assertTrue(json(get("/api/me/notification-preferences", veli)).arr.all { it.str("push") == "true" })
    }

    // ---------- Mesaj oluşturucu ----------

    @Test
    fun `mesaj olusturucu kisiye ozel doldurur, onizler ve SMS adaptorunden gonderir`() = TestServer.run {
        val elif = login("elif@papatya.test")
        val veli = login("veli@papatya.test")
        val defne = child(veli)

        val options = json(get("/api/compose/options", elif)).jsonObject
        assertTrue(options.getValue("channels").arr.map { it.jsonPrimitive.content }.containsAll(listOf("IN_APP", "SMS")))
        assertTrue(json(get("/api/message-templates?category=GENERAL", elif)).arr.isNotEmpty())

        val body = """{"title":"{cocuk} için not","body":"Sayın {veli}, {cocuk} ({sinif}) bugün harikaydı. {ogretmen} {yanlis}",
            "channels":["IN_APP","SMS"],"participantIds":["${defne.str("id")}"]}"""
        val preview = json(send("POST", "/api/compose/preview", elif, body)).jsonObject
        assertEquals(listOf("{yanlis}"), preview.getValue("unknownPlaceholders").arr.map { it.jsonPrimitive.content })
        val first = preview.getValue("recipients").arr.first()
        assertTrue(first.str("text").startsWith("Sayın "))
        assertTrue(first.str("text").contains("Defne"))
        assertFalse(first.str("text").contains("{veli}"))
        assertEquals(400, send("POST", "/api/compose/send", elif, body).status.value, "Tanınmayan yer tutucuyla gönderilmez")

        val before = TestServer.sms.all().size
        val ok = body.replace(" {yanlis}", "")
        val result = json(send("POST", "/api/compose/send", elif, ok)).jsonObject
        assertTrue(result.getValue("notified").jsonPrimitive.int >= 1)
        val smsSent = result.getValue("smsSent").jsonPrimitive.int
        assertEquals(smsSent, TestServer.sms.all().size - before)
        TestServer.sms.all().drop(before).forEach { assertTrue(it.to.startsWith("+905"), it.to) }
        val note = json(get("/api/notifications", veli)).arr.first { it.str("type") == "class_message" }
        assertEquals("Defne için not", note.str("title"))

        // Başka sınıf / veli / paket personeli gönderemez.
        assertEquals(403, send("POST", "/api/compose/preview", veli, ok).status.value)
        // Mesajlar her personele açık; alıcılar kişinin gördüğü çocuklarla sınırlı (servis: rotası).
        assertEquals(200, send("POST", "/api/compose/preview", login("servis@papatya.test"), ok).status.value)
        assertEquals(400, send("POST", "/api/compose/preview", elif, """{"title":"x","body":"y"}""").status.value)

        // Şablon ekle, düzelt, sil.
        val template = json(send("POST", "/api/message-templates", elif, """{"title":"Doğum günü","body":"{cocuk} bugün doğum günü!","category":"GENERAL"}"""))
        assertEquals(200, send("PUT", "/api/message-templates/${template.str("id")}", elif, """{"title":"Doğum günü kutlaması","body":"{cocuk} bugün doğum günü!"}""").status.value)
        assertEquals(200, send("DELETE", "/api/message-templates/${template.str("id")}", elif, "").status.value)
        // Aidat şablonları ayrı listelenir.
        assertTrue(json(get("/api/fees/templates", login("muhasebe@papatya.test"))).arr.all { it.str("category") == "FEE" })
    }
}
