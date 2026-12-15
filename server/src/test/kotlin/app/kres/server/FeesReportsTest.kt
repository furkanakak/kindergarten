package app.kres.server

import app.kres.server.features.FeeMonth
import kotlinx.datetime.*
import kotlinx.serialization.json.*
import kotlin.test.*

/** Aidat takibi (plan, ay, kısmi ödeme, hatırlatma, özet), gelişim takibi ve raporlar. */
class FeesReportsTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.long(key: String) = jsonObject.getValue(key).jsonPrimitive.long
    private fun JsonElement.int(key: String) = jsonObject.getValue(key).jsonPrimitive.int
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private val JsonElement.arr get() = jsonArray

    private val today get() = Clock.System.now().toLocalDateTime(TimeZone.of("Europe/Istanbul")).date
    private fun month(date: LocalDate) = "${date.year}-${date.monthNumber.toString().padStart(2, '0')}"

    @Test
    fun `aidat degisikligi bu ayin odenmemis borcuna uygulanir, kismi odeme ve aylik ozet`() = TestServer.run {
        val muhasebe = login("muhasebe@papatya.test")
        val thisMonth = month(today)
        // Bu ayın hiç ödeme almamış bir borcu olan çocuk (borçları sunucu kendisi yazdı; "ayı oluştur" yok).
        val current = json(get("/api/fees/charges?month=$thisMonth", muhasebe)).arr
            .first { it.optStr("month") == thisMonth && it.long("paidKurus") == 0L && it.jsonObject.getValue("payments").arr.isEmpty() }
        val child = current.str("participantId")
        assertEquals(404, send("POST", "/api/fees/months/$thisMonth/generate", muhasebe, "{}").status.value)

        assertEquals(400, send("PUT", "/api/participants/$child/fee-plan", muhasebe, """{"amountKurus":1000000,"dueDay":32}""").status.value)
        assertEquals(400, send("PUT", "/api/participants/$child/fee-plan", muhasebe, """{"amountKurus":0,"dueDay":5}""").status.value)
        // 31: ayda o gün yoksa ayın son günü.
        val plan = json(send("PUT", "/api/participants/$child/fee-plan", muhasebe, """{"amountKurus":1000000,"dueDay":31,"note":"Kardeş indirimi"}"""))
        assertEquals("31", plan.str("dueDay"))
        val lastDay = FeeMonth.of(today).plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))

        // Ödeme almamış bu ayın borcu yeni tutar ve güne çekilir (değişiklik ileriki aylara ve bu aya uygulanır).
        val charge = json(get("/api/fees/charges?month=$thisMonth&participantId=$child", muhasebe)).arr.single { it.optStr("month") == thisMonth }
        assertEquals(current.str("id"), charge.str("id"))
        assertEquals(1_000_000, charge.long("amountKurus"))
        assertEquals(lastDay.toString(), charge.str("dueDate"))
        assertEquals("UNPAID", charge.str("status"))
        assertEquals(0, charge.int("overdueDays"))
        assertEquals(400, get("/api/fees/months/2027-13", muhasebe).status.value)

        // Kısmi ödeme: durum değişmez, kalan düşer; fazlası reddedilir; kalan ödenince "ödendi".
        val partial = json(send("POST", "/api/fees/charges/${charge.str("id")}/payments", muhasebe,
            """{"amountKurus":400000,"paidOn":"$today","method":"CASH","note":"Elden"}"""))
        assertEquals("UNPAID", partial.str("status"))
        assertEquals(600_000, partial.long("remainingKurus"))
        val over = send("POST", "/api/fees/charges/${charge.str("id")}/payments", muhasebe, """{"amountKurus":700000,"paidOn":"$today","method":"CARD"}""")
        assertEquals(409, over.status.value)
        assertEquals(400, send("POST", "/api/fees/charges/${charge.str("id")}/payments", muhasebe,
            """{"amountKurus":100,"paidOn":"${today.plus(DatePeriod(days = 2))}","method":"CARD"}""").status.value)
        val paid = json(send("POST", "/api/fees/charges/${charge.str("id")}/payments", muhasebe, """{"amountKurus":600000,"paidOn":"$today","method":"TRANSFER"}"""))
        assertEquals("PAID", paid.str("status"))
        assertEquals(2, paid.jsonObject.getValue("payments").arr.size)
        assertNotNull(paid.optStr("paidAt"))

        // Bu ayın özeti, bu ay alınan ödemeleri yönteme göre toplar (ait olduğu ay ne olursa olsun).
        val summary = json(get("/api/fees/months/${month(today)}", muhasebe)).jsonObject
        val byMethod = summary.getValue("collectedByMethod").jsonObject
        assertTrue(byMethod.getValue("CASH").jsonPrimitive.long >= 400_000)
        assertTrue(byMethod.getValue("TRANSFER").jsonPrimitive.long >= 600_000)

        // Yanlış girilen ödeme silinmez, gerekçeyle iptal edilir; durum geri döner, kayıt geçmişte kalır.
        val cash = paid.jsonObject.getValue("payments").arr.first { it.optStr("method") == "CASH" }.str("id")
        assertEquals(400, send("POST", "/api/fees/payments/$cash/cancel", muhasebe, """{"reason":" "}""").status.value)
        val cancelled = send("POST", "/api/fees/payments/$cash/cancel", muhasebe, """{"reason":"Yanlış tutar girildi"}""")
        assertEquals(200, cancelled.status.value)
        val cancelledPayment = json(cancelled).jsonObject.getValue("payments").arr.first { it.str("id") == cash }
        assertEquals("Yanlış tutar girildi", cancelledPayment.str("cancelReason"))
        assertNotNull(cancelledPayment.optStr("cancelledAt"))
        assertEquals(409, send("POST", "/api/fees/payments/$cash/cancel", muhasebe, """{"reason":"tekrar"}""").status.value)
        val admin = login("mudur@papatya.test")
        val audit = json(get("/api/audit?entity=FEE_PAYMENT", admin)).arr
        assertTrue(audit.any { it.str("entityId") == cash && it.str("action") == "CANCELLED" && it.str("detail").endsWith(": Yanlış tutar girildi") })
        assertEquals(403, get("/api/audit", muhasebe).status.value)
        val after = json(get("/api/fees/charges?participantId=$child", muhasebe)).arr.first { it.str("id") == charge.str("id") }
        assertEquals(400_000, after.long("remainingKurus"))

        // Eski uç nokta: "ödendi" kalanı tek ödeme yazar, "ödenmedi" ödemeleri iptal eder.
        assertEquals("PAID", json(send("POST", "/api/fees/charges/${charge.str("id")}/payment", muhasebe, """{"paid":true}""")).str("status"))
        val unpaid = json(send("POST", "/api/fees/charges/${charge.str("id")}/payment", muhasebe, """{"paid":false}"""))
        assertEquals(0, unpaid.long("paidKurus"))

        // Ödeme almış borç, aidat değişince eski tutarında kalır (değişiklik geriye işlemez).
        assertEquals("PAID", json(send("POST", "/api/fees/charges/${charge.str("id")}/payment", muhasebe, """{"paid":true}""")).str("status"))
        json(send("PUT", "/api/participants/$child/fee-plan", muhasebe, """{"amountKurus":1100000,"dueDay":3}"""))
        val kept = json(get("/api/fees/charges?participantId=$child", muhasebe)).arr.single { it.str("id") == charge.str("id") }
        assertEquals(1_000_000, kept.long("amountKurus"))
        assertEquals(lastDay.toString(), kept.str("dueDate"))
        val admin2 = login("mudur@papatya.test")
        assertTrue(json(get("/api/audit?entity=FEE_PLAN&participantId=$child", admin2)).arr.any { it.str("action") == "UPDATED" })

        // Plan kaldırılır; yazılmış borç kalır.
        assertEquals(200, send("DELETE", "/api/participants/$child/fee-plan", muhasebe, "").status.value)
        assertNull(json(get("/api/fees/plans", muhasebe)).arr.first { it.str("participantId") == child }.optStr("amountKurus"))
        assertTrue(json(get("/api/fees/charges?participantId=$child", muhasebe)).arr.any { it.str("id") == charge.str("id") })
    }

    @Test
    fun `hatirlatma kalan tutari yazar, veli yalnizca kendi cocugunun aidatini gorur`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val children = json(get("/api/me", veli)).jsonObject.getValue("children").arr
        val own = children.first().str("id")
        val charges = json(get("/api/participants/$own/fees", veli)).arr
        assertTrue(charges.isNotEmpty())
        assertTrue(charges.all { it.str("participantId") == own })

        val admin = login("mudur@papatya.test")
        val other = json(get("/api/fees/charges", admin)).arr.first { it.str("participantId") !in children.map { c -> c.str("id") } }.str("participantId")
        assertEquals(404, get("/api/participants/$other/fees", veli).status.value)
        assertEquals(403, get("/api/fees/charges", veli).status.value)

        val overdue = json(get("/api/fees/charges?status=OVERDUE", admin)).arr
        assertTrue(overdue.isNotEmpty(), "Demo verisinde gecikmiş aidat var")
        val target = overdue.first { it.str("participantId") == own }
        val sent = json(send("POST", "/api/fees/reminders", admin,
            """{"chargeIds":["${target.str("id")}"],"body":"{veli}, {cocuk} için {donem} kalan {kalan}."}"""))
        assertTrue(sent.int("notifiedGuardians") >= 1)
        val note = json(get("/api/notifications", veli)).arr.first { it.str("type") == "fee_reminder" }
        assertTrue(note.str("body").contains("₺"), note.str("body"))
        assertFalse(note.str("body").contains("{kalan}"))
    }

    @Test
    fun `gelisim degerlendirmesi ayni gun yenilenir, veli gorur, muhasebe goremez`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val child = json(get("/api/me", veli)).jsonObject.getValue("children").arr.first().str("id")
        val elif = login("elif@papatya.test")
        val body = """{"assessedOn":"$today","items":[{"domain":"MOTOR","level":"ACHIEVED"},{"domain":"LANGUAGE","level":"DEVELOPING","note":"Cümle kurmaya başladı"}]}"""
        val first = json(send("PUT", "/api/participants/$child/development", elif, body))
        assertEquals(2, first.jsonObject.getValue("items").arr.size)
        val again = json(send("PUT", "/api/participants/$child/development", elif,
            """{"assessedOn":"$today","items":[{"domain":"MOTOR","level":"ADVANCED"}]}"""))
        assertEquals(first.str("id"), again.str("id"))
        assertEquals(1, again.jsonObject.getValue("items").arr.size)

        assertEquals(400, send("PUT", "/api/participants/$child/development", elif,
            """{"assessedOn":"$today","items":[{"domain":"MOTOR","level":"ADVANCED"},{"domain":"MOTOR","level":"EMERGING"}]}""").status.value)
        assertEquals(400, send("PUT", "/api/participants/$child/development", elif,
            """{"assessedOn":"${today.plus(DatePeriod(days = 1))}","items":[{"domain":"MOTOR","level":"ADVANCED"}]}""").status.value)

        val history = json(get("/api/participants/$child/development", veli)).arr
        assertEquals("ADVANCED", history.first().jsonObject.getValue("items").arr.first().str("level"))
        assertEquals(403, send("PUT", "/api/participants/$child/development", veli, body).status.value)
        assertEquals(403, get("/api/participants/$child/development", login("muhasebe@papatya.test")).status.value)

        assertEquals(200, send("DELETE", "/api/development/${again.str("id")}", elif, "").status.value)
        assertTrue(json(get("/api/participants/$child/development", veli)).arr.none { it.str("id") == again.str("id") })
    }

    @Test
    fun `raporlar dogru toplar ve role gore acilir`() = TestServer.run {
        val admin = login("mudur@papatya.test")
        val from = today.minus(DatePeriod(days = 20))
        val attendance = json(get("/api/reports/attendance?from=$from&to=$today", admin)).jsonObject
        val rows = attendance.getValue("rows").arr
        assertTrue(rows.isNotEmpty())
        rows.forEach { r ->
            assertEquals(r.int("schoolDays"), r.int("present") + r.int("absent") + r.int("reportedAbsent"))
            assertTrue(r.int("attendanceRate") in 0..100)
        }
        assertTrue(attendance.getValue("averageRate").jsonPrimitive.int in 1..100)

        val group = rows.first().str("groupId")
        val one = json(get("/api/reports/attendance?groupId=$group", admin)).jsonObject.getValue("rows").arr
        assertTrue(one.all { it.str("groupId") == group })
        assertEquals(400, get("/api/reports/attendance?from=$today&to=$from", admin).status.value)
        assertEquals(400, get("/api/reports/attendance?from=${today.minus(DatePeriod(years = 2))}", admin).status.value)

        val fees = json(get("/api/reports/fees", admin)).jsonObject
        val months = fees.getValue("months").arr
        assertEquals(6, months.size)
        assertEquals(fees.getValue("expectedKurus").jsonPrimitive.long, months.sumOf { it.long("expectedKurus") })
        months.forEach { assertEquals(it.long("expectedKurus"), it.long("collectedKurus") + it.long("outstandingKurus")) }

        val development = json(get("/api/reports/development?from=${today.minus(DatePeriod(months = 2))}", admin)).jsonObject
        assertTrue(development.getValue("assessedCount").jsonPrimitive.int > 0)
        assertTrue(development.getValue("domainAverages").jsonObject.values.all { it.jsonPrimitive.double in 1.0..4.0 })

        // Öğretmen bütün raporları görür; muhasebe aidat ve devamı görür, gelişimi göremez;
        // servis hiçbirini göremez.
        val elif = login("elif@papatya.test")
        assertEquals(200, get("/api/reports/attendance", elif).status.value)
        assertEquals(200, get("/api/reports/development", elif).status.value)
        assertEquals(200, get("/api/reports/fees", elif).status.value)
        val muhasebe = login("muhasebe@papatya.test")
        assertEquals(200, get("/api/reports/fees", muhasebe).status.value)
        assertEquals(200, get("/api/reports/attendance", muhasebe).status.value)
        assertEquals(403, get("/api/reports/development", muhasebe).status.value)
        val servis = login("servis@papatya.test")
        for (path in listOf("/api/reports/attendance", "/api/reports/fees", "/api/reports/development")) {
            assertEquals(403, get(path, servis).status.value, path)
        }
    }
}
