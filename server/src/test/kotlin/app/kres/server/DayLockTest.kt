package app.kres.server

import app.kres.server.core.FixedClock
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import kotlinx.datetime.*
import kotlinx.serialization.json.*
import java.util.UUID
import kotlin.test.*

/**
 * Geçmiş gün kilidi: yoklama, yemek, ilaç dozu ve teslim kayıtları yalnızca kendi günlerinde (kurumun saat dilimi,
 * Europe/Istanbul) yazılır, değişir ya da silinir. Sunucu saati sabitlenir: gün, gerçek bugünden birkaç gün önceye
 * kurulur (giriş tokenı gerçek saatle doğrulanır). İstanbul UTC+3 olduğu için 21:00Z'de UTC tarihi hâlâ dündür ama
 * kurumun günü değişmiştir; kilit kurumun gününe göre işlemelidir.
 */
class DayLockTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private val JsonElement.arr get() = jsonArray
    private val istanbul = TimeZone.of("Europe/Istanbul")

    /** [day] günü, İstanbul saatiyle [hour]:[minute]. */
    private fun at(day: LocalDate, hour: Int, minute: Int) = LocalDateTime(day.year, day.month, day.dayOfMonth, hour, minute).toInstant(istanbul)

    /** Gerçek bugünden [daysAgo] gün önce (İstanbul). */
    private fun pastDay(daysAgo: Int) = Clock.System.now().toLocalDateTime(istanbul).date.minus(DatePeriod(days = daysAgo))

    private suspend fun ApiClient.assertLocked(response: HttpResponse) {
        assertEquals(409, response.status.value, response.bodyAsText())
        val body = json(response)
        assertEquals("past_day_locked", body.str("code"))
        assertEquals("Geçmiş günler değiştirilemez", body.str("message"))
    }

    private suspend fun ApiClient.assertFuture(response: HttpResponse) {
        assertEquals(400, response.status.value, response.bodyAsText())
        assertEquals("future_day", json(response).str("code"))
    }

    private suspend fun ApiClient.firstChild(veli: String): Pair<String, String> {
        val child = json(get("/api/me", veli)).jsonObject.getValue("children").arr.first()
        return child.str("id") to child.str("groupId")
    }

    private fun mark(child: String, status: String) = """{"participantId":"$child","status":"$status"}"""

    @Test
    fun `yoklama gece yarisinda kilitlenir, utc tarihine degil kurumun gunune bakilir`() {
        val day = pastDay(5)
        val clock = FixedClock(at(day, 23, 59))
        TestServer.runAt(clock) {
            val elif = login("elif@papatya.test")
            val (child, group) = firstChild(login("veli@papatya.test"))
            val next = day.plus(DatePeriod(days = 1))

            // 23:59: bugün yazılır ve düzeltilir; dün ve yarın olmaz.
            assertEquals(200, send("PUT", "/api/groups/$group/attendance", elif, """{"date":"$day","marks":[${mark(child, "ABSENT")}]}""").status.value)
            assertEquals(200, send("PUT", "/api/groups/$group/attendance", elif, """{"date":"$day","marks":[${mark(child, "PRESENT")}]}""").status.value)
            assertLocked(send("PUT", "/api/groups/$group/attendance", elif, """{"date":"${day.minus(DatePeriod(days = 1))}","marks":[${mark(child, "ABSENT")}]}"""))
            assertFuture(send("PUT", "/api/groups/$group/attendance", elif, """{"date":"$next","marks":[${mark(child, "PRESENT")}]}"""))

            // 00:00 İstanbul = 21:00Z: UTC tarihi hâlâ [day], ama kurumun günü değişti.
            clock.instant = at(next, 0, 0)
            assertEquals(day, clock.instant.toLocalDateTime(TimeZone.UTC).date)
            assertLocked(send("PUT", "/api/groups/$group/attendance", elif, """{"date":"$day","marks":[${mark(child, "ABSENT")}]}"""))
            // Müdür için de istisna yok.
            assertLocked(send("PUT", "/api/groups/$group/attendance", login("mudur@papatya.test"), """{"date":"$day","marks":[${mark(child, "ABSENT")}]}"""))
            assertEquals("PRESENT", json(get("/api/groups/$group/attendance?date=$day", elif)).arr.first { it.str("participantId") == child }.str("status"))
            assertEquals(200, send("PUT", "/api/groups/$group/attendance", elif, """{"date":"$next","marks":[${mark(child, "PRESENT")}]}""").status.value)

            // Veli geçmiş gün için "gelmeyecek" bildiremez; ileri gün için önceden bildirebilir.
            val veli = login("veli@papatya.test")
            assertLocked(send("POST", "/api/participants/$child/absence", veli, """{"date":"$day","reason":"x"}"""))
            assertEquals(200, send("POST", "/api/participants/$child/absence", veli, """{"date":"${next.plus(DatePeriod(days = 1))}"}""").status.value)
        }
    }

    @Test
    fun `cevrimdisi kuyruk gece yarisini gecince reddedilir ve yeniden uygulanmaz`() {
        val day = pastDay(4)
        val clock = FixedClock(at(day, 23, 50))
        TestServer.runAt(clock) {
            val elif = login("elif@papatya.test")
            val (child, group) = firstChild(login("veli@papatya.test"))
            send("PUT", "/api/groups/$group/attendance", elif, """{"date":"$day","marks":[${mark(child, "PRESENT")}]}""")
            val recordedAt = clock.instant
            val opId = "lock-" + UUID.randomUUID()
            val ops = """{"ops":[{"opId":"$opId","groupId":"$group","date":"$day","recordedAt":"$recordedAt","marks":[${mark(child, "ABSENT")}]}]}"""

            // Cihaz 23:50'de kuyruğa aldı, 00:10'da eşitliyor.
            clock.instant = at(day.plus(DatePeriod(days = 1)), 0, 10)
            val result = json(send("POST", "/api/sync/attendance", elif, ops)).arr.single()
            assertEquals("REJECTED", result.str("status"))
            assertEquals("past_day_locked", result.str("errorCode"))
            assertEquals("Geçmiş günler değiştirilemez", result.str("error"))
            assertEquals("PRESENT", json(get("/api/groups/$group/attendance?date=$day", elif)).arr.first { it.str("participantId") == child }.str("status"))

            // Cihaz yeniden gönderse de uygulanmaz.
            assertNotEquals("APPLIED", json(send("POST", "/api/sync/attendance", elif, ops)).arr.single().str("status"))
            assertEquals("PRESENT", json(get("/api/groups/$group/attendance?date=$day", elif)).arr.first { it.str("participantId") == child }.str("status"))
        }
    }

    @Test
    fun `yemek yalnizca kendi gununde degisir, uyku ve not acik kalir`() {
        val day = pastDay(6)
        val clock = FixedClock(at(day, 12, 0))
        TestServer.runAt(clock) {
            val elif = login("elif@papatya.test")
            val (child, group) = firstChild(login("veli@papatya.test"))
            fun override(fields: String) = """{"date":"$day","overrides":[{"participantId":"$child","fields":{$fields}}]}"""
            fun lunchOf(list: JsonElement) = list.arr.first { it.str("participantId") == child }.jsonObject.getValue("fields").jsonObject["lunch"]?.jsonPrimitive?.content

            val first = send("PUT", "/api/groups/$group/daily-reports", elif, override(""""lunch":"ALL""""))
            assertEquals(200, first.status.value, first.bodyAsText())
            assertEquals(200, send("PUT", "/api/groups/$group/daily-reports", elif, override(""""lunch":"HALF"""")).status.value)
            assertFuture(send("PUT", "/api/groups/$group/daily-reports", elif,
                """{"date":"${day.plus(DatePeriod(days = 1))}","overrides":[{"participantId":"$child","fields":{"lunch":"ALL"}}]}"""))

            clock.instant = at(day.plus(DatePeriod(days = 1)), 0, 0)
            assertLocked(send("PUT", "/api/groups/$group/daily-reports", elif, override(""""lunch":"NONE"""")))
            assertLocked(send("PUT", "/api/groups/$group/daily-reports", elif, """{"date":"$day","defaults":{"breakfast":"LITTLE"},"onlyPresent":false}"""))
            assertEquals("HALF", lunchOf(json(get("/api/groups/$group/daily-reports?date=$day", elif))))

            // Form değişmeyen yemekle birlikte gönderilir: yemek aynıysa uyku ve not düzeltilebilir.
            val saved = send("PUT", "/api/groups/$group/daily-reports", elif, override(""""lunch":"HALF","napMinutes":45,"note":"Geç uyudu""""))
            assertEquals(200, saved.status.value, saved.bodyAsText())
            assertEquals("HALF", lunchOf(json(saved)))
        }
    }

    @Test
    fun `ilac dozu yalnizca bugun icin isaretlenir`() {
        val day = pastDay(3)
        val clock = FixedClock(at(day, 9, 0))
        TestServer.runAt(clock) {
            val veli = login("veli@papatya.test")
            val elif = login("elif@papatya.test")
            val (child, _) = firstChild(veli)
            val from = day.minus(DatePeriod(days = 1))
            val to = day.plus(DatePeriod(days = 1))
            val created = send("POST", "/api/participants/$child/medications", veli,
                """{"name":"Kilit şurubu","dosage":"5 ml","timeOfDay":"12:00","startDate":"$from","endDate":"$to"}""")
            assertEquals(200, created.status.value, created.bodyAsText())
            val med = json(created).str("id")

            assertLocked(send("POST", "/api/medications/$med/doses", elif, """{"date":"$from"}"""))
            assertFuture(send("POST", "/api/medications/$med/doses", elif, """{"date":"$to"}"""))
            assertEquals(200, send("POST", "/api/medications/$med/doses", elif, """{"date":"$day"}""").status.value)
            assertEquals(200, send("POST", "/api/medications/$med/doses", elif, """{"date":"$day","note":"Düzeltme"}""").status.value)

            clock.instant = at(to, 0, 0)
            assertLocked(send("POST", "/api/medications/$med/doses", elif, """{"date":"$day","note":"Sonradan"}"""))
            assertLocked(send("POST", "/api/medications/$med/doses", login("mudur@papatya.test"), """{"date":"$day"}"""))
            assertEquals(200, send("POST", "/api/medications/$med/doses", elif, """{"date":"$to"}""").status.value)
            send("POST", "/api/medications/$med/cancel", veli, """{"reason":"Test bitti"}""")
        }
    }

    @Test
    fun `teslim kaydi ertesi gun geri alinamaz`() {
        val day = pastDay(2)
        val clock = FixedClock(at(day, 16, 0))
        TestServer.runAt(clock) {
            val elif = login("elif@papatya.test")
            val (child, _) = firstChild(login("veli@papatya.test"))
            val today = json(send("POST", "/api/participants/$child/handovers", elif, """{"type":"PICKED_UP","relation":"Anne"}"""))
            val yesterday = json(send("POST", "/api/participants/$child/handovers", elif, """{"type":"PICKED_UP","relation":"Baba"}"""))
            assertEquals(200, send("DELETE", "/api/handovers/${today.str("id")}", elif, "").status.value)

            clock.instant = at(day.plus(DatePeriod(days = 1)), 0, 0)
            assertLocked(send("DELETE", "/api/handovers/${yesterday.str("id")}", elif, ""))
            assertLocked(send("DELETE", "/api/handovers/${yesterday.str("id")}", login("mudur@papatya.test"), ""))
            assertTrue(json(get("/api/participants/$child/handovers?date=$day", elif)).arr.any { it.str("id") == yesterday.str("id") })
            // Yeni kayıt her zaman sunucunun bugününe yazılır.
            val fresh = json(send("POST", "/api/participants/$child/handovers", elif, """{"type":"ARRIVED"}"""))
            assertTrue(json(get("/api/participants/$child/handovers?date=${day.plus(DatePeriod(days = 1))}", elif)).arr.any { it.str("id") == fresh.str("id") })
        }
    }

    @Test
    fun `aidat kilide girmez, gecmis tarihli odeme girilir ve iptal edilir`() {
        val day = pastDay(2)
        TestServer.runAt(FixedClock(at(day, 10, 0))) {
            val muhasebe = login("muhasebe@papatya.test")
            val charge = json(get("/api/fees/charges", muhasebe)).arr.first { it.jsonObject.getValue("remainingKurus").jsonPrimitive.long > 1 }
            val paidOn = day.minus(DatePeriod(days = 10))
            val paid = send("POST", "/api/fees/charges/${charge.str("id")}/payments", muhasebe, """{"amountKurus":1,"paidOn":"$paidOn","method":"CASH"}""")
            assertEquals(200, paid.status.value, paid.bodyAsText())
            val payment = json(paid).jsonObject.getValue("payments").arr.first {
                it.str("paidOn") == "$paidOn" && it.jsonObject.getValue("amountKurus").jsonPrimitive.long == 1L &&
                    it.jsonObject["cancelledAt"].let { c -> c == null || c is JsonNull }
            }
            assertEquals(200, send("POST", "/api/fees/payments/${payment.str("id")}/cancel", muhasebe, """{"reason":"Test"}""").status.value)
        }
    }
}
