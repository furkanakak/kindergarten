package app.kres.server

import app.kres.server.core.PlatformBilling
import app.kres.server.db.dbQuery
import app.kres.shared.model.BillingPeriod
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.datetime.DateTimeUnit
import kotlinx.serialization.json.*
import java.util.UUID
import kotlin.test.*
import kotlin.time.Duration.Companion.days

/**
 * Platform ödeme takibi: fatura yok, kurum havale yapar, finans dönemi elle işaretler. Dönemler deneme bitişinden
 * başlar; aylık kurumda her ay, yıllık kurumda her yıl bir kayıt. Her test kendi kurumunu açar.
 */
class PlatformPaymentsTest {

    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.strOrNull(key: String) = jsonObject[key]?.takeUnless { it is JsonNull }?.jsonPrimitive?.content
    private fun JsonElement.bool(key: String) = jsonObject.getValue(key).jsonPrimitive.boolean

    private fun today() = PlatformBilling.today(Clock.System.now())

    private suspend fun ApiClient.newOrganization(platform: String, trialDays: Int, period: String = "MONTHLY"): String {
        val tag = UUID.randomUUID().toString().take(8)
        val response = send(
            "POST", "/api/platform/organizations", platform,
            """{"name":"Ödeme $tag","trialDays":$trialDays,"billingPeriod":"$period","adminName":"Müdür $tag","adminEmail":"odeme-$tag@ornek.test"}""",
        )
        assertEquals(200, response.status.value, response.toString())
        return json(response).jsonObject.getValue("organization").str("id")
    }

    private suspend fun ApiClient.payments(platform: String, orgId: String): List<JsonElement> =
        json(get("/api/platform/payments?organizationId=$orgId", platform)).jsonArray.sortedBy { it.str("periodStart") }

    private suspend fun ApiClient.organization(platform: String, orgId: String): JsonObject =
        json(get("/api/platform/organizations/$orgId", platform)).jsonObject.getValue("organization").jsonObject

    private suspend fun ApiClient.update(token: String, org: JsonObject, change: Map<String, String>): Int {
        val fields = mapOf(
            "name" to org.str("name"), "status" to org.str("status"),
            "planId" to org.strOrNull("planId"), "trialEndsAt" to org.strOrNull("trialEndsAt"), "paidUntil" to org.strOrNull("paidUntil"),
        ) + change
        val body = fields.entries.filter { it.value != null }.joinToString(",", "{", "}") { (k, v) -> "\"$k\":\"$v\"" }
        return send("PUT", "/api/platform/organizations/${org.str("id")}", token, body).status.value
    }

    @Test
    fun `yeni kurum hemen listede, ilk donem deneme bitince baslar`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val id = newOrganization(platform, trialDays = 14)
        val start = today().plus(15, DateTimeUnit.DAY)

        val org = organization(platform, id)
        assertEquals("MONTHLY", org.str("billingPeriod"))
        assertEquals(start.toString(), org.str("billingStartsOn"))
        assertEquals(0, org.getValue("unpaidPeriods").jsonPrimitive.int, "deneme sürerken borç sayılmaz")

        val first = payments(platform, id).single()
        assertEquals(start.toString(), first.str("periodStart"))
        assertEquals(PlatformBilling.periodEnd(start, BillingPeriod.MONTHLY, 0).toString(), first.str("periodEnd"))
        assertEquals("UNPAID", first.str("status"))
        assertTrue(first.bool("upcoming"))
        assertEquals("TRIAL", first.str("organizationStatus"))
    }

    @Test
    fun `aylik kurumda her ay, yillik kurumda her yil bir donem, uretim tekrar etmez`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val monthly = newOrganization(platform, trialDays = 14)
        val yearly = newOrganization(platform, trialDays = 0, period = "YEARLY")
        val ids = listOf(UUID.fromString(monthly), UUID.fromString(yearly))

        // 14 gün deneme + ~100 gün: deneme bitişinden bu yana 4 aylık dönem başlamış olur.
        val later = Clock.System.now() + 115.days
        dbQuery { PlatformBilling.ensurePeriods(later, ids) }
        assertEquals(0, dbQuery { PlatformBilling.ensurePeriods(later, ids) }, "ikinci çalıştırma bir şey eklemez")

        val start = today().plus(15, DateTimeUnit.DAY)
        val laterDay = PlatformBilling.today(later)
        val expected = (0 until 20).map { PlatformBilling.periodStart(start, BillingPeriod.MONTHLY, it) }.filter { it <= laterDay }
        val months = payments(platform, monthly)
        assertEquals(expected.map { it.toString() }, months.map { it.str("periodStart") })
        months.zipWithNext().forEach { (a, b) ->
            assertEquals(LocalDate.parse(a.str("periodEnd")).plus(1, DateTimeUnit.DAY).toString(), b.str("periodStart"), "dönemler arasında boşluk yok")
        }

        // Yıllık kurum: açılış günü başlar, 400 gün sonra ikinci yıl.
        dbQuery { PlatformBilling.ensurePeriods(Clock.System.now() + 400.days, ids) }
        val years = payments(platform, yearly)
        assertEquals(2, years.size)
        assertEquals(today().toString(), years[0].str("periodStart"))
        assertEquals(PlatformBilling.periodEnd(today(), BillingPeriod.YEARLY, 0).toString(), years[0].str("periodEnd"))
        assertTrue(years.all { it.str("billingPeriod") == "YEARLY" })
    }

    @Test
    fun `odendi ve odenmedi isaretlenir, kayda ve kurum listesine yansir`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val finance = platformLogin("finans@kres.test")
        val id = newOrganization(platform, trialDays = 0)
        assertEquals(1, organization(platform, id).getValue("unpaidPeriods").jsonPrimitive.int)
        val payment = payments(finance, id).single().str("id")

        val paid = json(send("POST", "/api/platform/payments/$payment/status", finance, """{"paid":true,"note":"EFT 12.12"}"""))
        assertEquals("PAID", paid.str("status"))
        assertNotNull(paid.strOrNull("paidAt"))
        assertEquals("Okan Er", paid.str("markedByName"))
        assertEquals("EFT 12.12", paid.str("note"))
        assertEquals(0, organization(platform, id).getValue("unpaidPeriods").jsonPrimitive.int)
        assertEquals(1, json(get("/api/platform/payments?status=PAID&organizationId=$id", finance)).jsonArray.size)
        val (year, month) = today().let { it.year to it.monthNumber }
        assertEquals(1, json(get("/api/platform/payments?organizationId=$id&year=$year&month=$month", finance)).jsonArray.size)
        assertEquals(0, json(get("/api/platform/payments?organizationId=$id&year=${year - 1}", finance)).jsonArray.size)

        val unpaid = json(send("POST", "/api/platform/payments/$payment/status", finance, """{"paid":false}"""))
        assertEquals("UNPAID", unpaid.str("status"))
        assertNull(unpaid.strOrNull("paidAt"))
        assertEquals("EFT 12.12", unpaid.str("note"), "not verilmezse korunur")

        val audit = json(get("/api/platform/audit?organizationId=$id", platform)).jsonArray.map { it.str("action") }
        assertTrue("payment.paid" in audit && "payment.unpaid" in audit, audit.toString())
    }

    @Test
    fun `donem degisince odenmemis gelecek donemler sonraki sinirdan yeniden kurulur, odenen kalir`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val finance = platformLogin("finans@kres.test")
        val id = newOrganization(platform, trialDays = 0)
        val current = payments(finance, id).single()
        send("POST", "/api/platform/payments/${current.str("id")}/status", finance, """{"paid":true}""")

        assertEquals(200, update(finance, organization(platform, id), mapOf("billingPeriod" to "YEARLY")))
        val boundary = PlatformBilling.periodStart(today(), BillingPeriod.MONTHLY, 1)
        val afterYearly = payments(finance, id)
        assertEquals(2, afterYearly.size)
        assertEquals(listOf("MONTHLY" to "PAID", "YEARLY" to "UNPAID"), afterYearly.map { it.str("billingPeriod") to it.str("status") })
        assertEquals(boundary.toString(), afterYearly[1].str("periodStart"))
        assertTrue(afterYearly[1].bool("upcoming"))
        val org = organization(platform, id)
        assertEquals("YEARLY", org.str("billingPeriod"))
        assertEquals(boundary.toString(), org.str("billingStartsOn"))

        // Geri aylığa: yıllık dönem ödenmemişti, silinir; aynı sınırdan aylık başlar.
        assertEquals(200, update(finance, org, mapOf("billingPeriod" to "MONTHLY")))
        val back = payments(finance, id)
        assertEquals(listOf("MONTHLY", "MONTHLY"), back.map { it.str("billingPeriod") })
        assertEquals(boundary.toString(), back[1].str("periodStart"))
        assertEquals(current.str("id"), back[0].str("id"), "ödenen dönem kaldı")
    }

    @Test
    fun `deneme bitisi degisince ilk donem de kayar`() = TestServer.run {
        val platform = platformLogin("platform@kres.test")
        val id = newOrganization(platform, trialDays = 14)
        val newEnd = today().plus(30, DateTimeUnit.DAY)
        assertEquals(200, update(platform, organization(platform, id), mapOf("trialEndsAt" to newEnd.toString())))
        assertEquals(newEnd.plus(1, DateTimeUnit.DAY).toString(), payments(platform, id).single().str("periodStart"))
    }

    @Test
    fun `odeme takibi yalnizca yonetici ve finansta, kurum oturumu giremez`() = TestServer.run {
        val support = platformLogin("destek@kres.test")
        val finance = platformLogin("finans@kres.test")
        val id = newOrganization(support, trialDays = 0, period = "YEARLY")
        val payment = payments(finance, id).single()
        assertEquals("YEARLY", payment.str("billingPeriod"))

        assertEquals(403, get("/api/platform/payments", support).status.value)
        assertEquals(403, send("POST", "/api/platform/payments/${payment.str("id")}/status", support, """{"paid":true}""").status.value)
        // Ücretlendirme dönemi ticari ayardır: destek kurum açarken seçer, sonradan finans değiştirir.
        assertEquals(403, update(support, organization(support, id), mapOf("billingPeriod" to "MONTHLY")))

        val admin = login("mudur@papatya.test")
        assertEquals(401, get("/api/platform/payments", admin).status.value)
        assertEquals(401, send("POST", "/api/platform/payments/${payment.str("id")}/status", admin, """{"paid":true}""").status.value)
        assertEquals(400, get("/api/platform/payments?month=5", finance).status.value)
    }
}
