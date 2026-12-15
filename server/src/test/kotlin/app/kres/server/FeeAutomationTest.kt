package app.kres.server

import app.kres.server.config.AppEnv
import app.kres.server.core.Services
import app.kres.server.db.*
import app.kres.server.features.FeeLedger
import app.kres.server.features.FeeMonth
import app.kres.server.features.FeeReminders
import app.kres.server.features.FeeScheduler
import app.kres.server.seed.DemoFees
import app.kres.shared.model.ChildFeeDto
import app.kres.shared.model.Feature
import app.kres.shared.model.FeeChargeDto
import app.kres.shared.model.FeeStatus
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.*
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertIgnore
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.util.UUID
import kotlin.test.*

/**
 * Aidatın yeni düzeni: aylık borçları sunucunun yazması (farklı ödeme günleri, tekrar çalışma, saat dilimi, ay
 * içinde kayıt, arşiv), aidat değişikliği kuralı, gecikme günü, "hepsine hatırlat", borç özeti, yetkiler ve
 * geçmiş ayların işlem kaydıyla değiştirilebilmesi. Zamanlayıcı testleri kendi kurumunu açar, zamanı `runOnce(now)` ile verir.
 */
class FeeAutomationTest {
    private val s get() = TestServer.services
    private fun JsonElement.str(key: String) = jsonObject.getValue(key).jsonPrimitive.content
    private fun JsonElement.optStr(key: String) = jsonObject[key]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private fun JsonElement.int(key: String) = jsonObject.getValue(key).jsonPrimitive.int
    private fun JsonElement.long(key: String) = jsonObject.getValue(key).jsonPrimitive.long
    private val JsonElement.arr get() = jsonArray

    private val today get() = Clock.System.now().toLocalDateTime(TimeZone.of("Europe/Istanbul")).date
    private fun month(date: LocalDate) = FeeMonth.format(FeeMonth.of(date))

    /** Platformdan yeni kurum açar; saat dilimini ve aidat modülünü veritabanında ayarlar, bir sınıf ekler. */
    private suspend fun ApiClient.newOrganization(timezone: String): Pair<UUID, UUID> {
        val platform = platformLogin("platform@kres.test")
        val tag = UUID.randomUUID().toString().take(8)
        val created = json(
            send("POST", "/api/platform/organizations", platform, """{"name":"Aidat $tag","trialDays":14,"adminName":"Müdür $tag","adminEmail":"aidat-$tag@ornek.test"}"""),
        )
        val orgId = UUID.fromString(created.jsonObject.getValue("organization").str("id"))
        val groupId = UUID.randomUUID()
        dbQuery {
            Organizations.update({ Organizations.id eq orgId }) { it[Organizations.timezone] = timezone }
            OrganizationFeatures.insertIgnore { it[OrganizationFeatures.orgId] = orgId; it[feature] = Feature.FEES.name }
            Groups.insert { it[id] = groupId; it[Groups.orgId] = orgId; it[name] = "Sınıf"; it[createdAt] = Clock.System.now() }
        }
        return orgId to groupId
    }

    private fun child(
        orgId: UUID, groupId: UUID, name: String, amount: Long?, dueDay: Int?, enrolled: Instant = Instant.parse("2026-09-01T07:00:00Z"),
        active: Boolean = true, deleted: Boolean = false, startMonth: LocalDate = LocalDate(2026, 9, 1),
    ): UUID = runBlocking {
        val id = UUID.randomUUID()
        dbQuery {
            Participants.insert {
                it[Participants.id] = id; it[Participants.orgId] = orgId; it[Participants.groupId] = groupId
                it[firstName] = name; it[lastName] = "Test"; it[Participants.active] = active; it[createdAt] = enrolled
                if (deleted) it[deletedAt] = Clock.System.now()
            }
            if (amount != null && dueDay != null) {
                FeePlans.insert {
                    it[participantId] = id; it[amountKurus] = amount; it[FeePlans.dueDay] = dueDay
                    it[FeePlans.startMonth] = startMonth; it[updatedAt] = Clock.System.now()
                }
            }
        }
        id
    }

    private fun chargesOf(orgId: UUID, month: LocalDate): Map<UUID, Pair<Long, LocalDate>> = runBlocking {
        dbQuery {
            FeeCharges.join(FeePeriods, JoinType.INNER, FeeCharges.periodId, FeePeriods.id).selectAll()
                .where { (FeePeriods.orgId eq orgId) and (FeePeriods.month eq month) }
                .associate { it[FeeCharges.participantId] to (it[FeeCharges.amountKurus] to it[FeeCharges.dueDate]) }
        }
    }

    @Test
    fun `zamanlayici her cocuga kendi odeme gunuyle bir kez borc yazar, arsiv ve silinenleri atlar`() = TestServer.run {
        val (org, group) = newOrganization("Europe/Istanbul")
        val a = child(org, group, "Beş", 1_000_000, 5)
        val b = child(org, group, "Otuzbir", 1_200_000, 31)
        val c = child(org, group, "Onbeş", 900_000, 15)
        val archived = child(org, group, "Arşiv", 1_000_000, 5, active = false)
        val deleted = child(org, group, "Silinen", 1_000_000, 5, deleted = true)
        val later = child(org, group, "Sonra", 1_000_000, 5, startMonth = LocalDate(2027, 4, 1))
        val noFee = child(org, group, "Aidatsız", null, null)
        val scheduler = FeeScheduler(s)
        val feb = LocalDate(2027, 2, 1)

        val first = scheduler.runOnce(Instant.parse("2027-02-10T09:00:00Z"), only = listOf(org))
        assertEquals(3, first.created)
        val charges = chargesOf(org, feb)
        assertEquals(setOf(a, b, c), charges.keys)
        assertEquals(1_000_000L to LocalDate(2027, 2, 5), charges[a])
        assertEquals(1_200_000L to LocalDate(2027, 2, 28), charges[b], "31'i olmayan ayda ayın son günü")
        assertEquals(900_000L to LocalDate(2027, 2, 15), charges[c])
        assertTrue(listOf(archived, deleted, later, noFee).none { it in charges })

        // Tekrar çalışmak (açılışta, saatte bir) yeni borç yazmaz.
        assertEquals(0, scheduler.runOnce(Instant.parse("2027-02-10T10:00:00Z"), only = listOf(org)).created)
        assertEquals(0, scheduler.runOnce(Instant.parse("2027-02-27T10:00:00Z"), only = listOf(org)).created)
        assertEquals(3, chargesOf(org, feb).size)

        // Yalnızca bu ay: önceki ay (Ocak) geriye dönük yazılmaz.
        assertTrue(chargesOf(org, LocalDate(2027, 1, 1)).isEmpty())
    }

    @Test
    fun `ay sinirini kurumun saat dilimi belirler`() = TestServer.run {
        val (istanbul, g1) = newOrganization("Europe/Istanbul")
        val (newYork, g2) = newOrganization("America/New_York")
        val i = child(istanbul, g1, "İstanbul", 1_000_000, 1)
        val n = child(newYork, g2, "Newyork", 1_000_000, 1)
        val scheduler = FeeScheduler(s)
        val march = LocalDate(2027, 3, 1)

        // 28 Şubat 22:30 UTC: İstanbul'da 1 Mart 01:30, New York'ta hâlâ 28 Şubat 17:30.
        scheduler.runOnce(Instant.parse("2027-02-28T22:30:00Z"), only = listOf(istanbul, newYork))
        assertEquals(LocalDate(2027, 3, 1), chargesOf(istanbul, march)[i]?.second)
        assertNull(chargesOf(newYork, march)[n])
        assertNotNull(chargesOf(newYork, LocalDate(2027, 2, 1))[n])

        // 1 Mart 05:30 UTC: New York'ta da Mart başladı.
        scheduler.runOnce(Instant.parse("2027-03-01T05:30:00Z"), only = listOf(istanbul, newYork))
        assertNotNull(chargesOf(newYork, march)[n])
        assertEquals(1, chargesOf(istanbul, march).size)
    }

    @Test
    fun `ay icinde kaydolan cocugun borcu kayit gunu vadelidir`() = TestServer.run {
        val (org, group) = newOrganization("Europe/Istanbul")
        val early = child(org, group, "Erken", 1_000_000, 20, enrolled = Instant.parse("2027-05-03T08:00:00Z"))
        val late = child(org, group, "Geç", 1_000_000, 5, enrolled = Instant.parse("2027-05-12T08:00:00Z"))
        FeeScheduler(s).runOnce(Instant.parse("2027-05-12T12:00:00Z"), only = listOf(org))
        val may = chargesOf(org, LocalDate(2027, 5, 1))
        assertEquals(LocalDate(2027, 5, 20), may[early]?.second, "Ödeme günü kayıttan sonraysa değişmez")
        assertEquals(LocalDate(2027, 5, 12), may[late]?.second, "Ödeme günü geçmişse kayıt günü")
        // Sonraki ay olağan ödeme günü.
        FeeScheduler(s).runOnce(Instant.parse("2027-06-01T08:00:00Z"), only = listOf(org))
        assertEquals(LocalDate(2027, 6, 5), chargesOf(org, LocalDate(2027, 6, 1))[late]?.second)
    }

    @Test
    fun `aidat modulu kapali kurum atlanir`() = TestServer.run {
        val (org, group) = newOrganization("Europe/Istanbul")
        dbQuery { OrganizationFeatures.deleteWhere { (OrganizationFeatures.orgId eq org) and (feature eq Feature.FEES.name) } }
        child(org, group, "Modülsüz", 1_000_000, 5)
        assertEquals(0, FeeScheduler(s).runOnce(Instant.parse("2027-07-02T09:00:00Z"), only = listOf(org)).created)
    }

    @Test
    fun `gecikme gunu ve son odeme gunu hesabi`() {
        val due = LocalDate(2026, 12, 5)
        assertEquals(5, FeeLedger.overdueDays(FeeStatus.OVERDUE, due, LocalDate(2026, 12, 10)))
        assertEquals(0, FeeLedger.overdueDays(FeeStatus.UNPAID, due, LocalDate(2026, 12, 5)))
        assertEquals(0, FeeLedger.overdueDays(FeeStatus.PAID, due, LocalDate(2026, 12, 30)))
        assertEquals(31, FeeLedger.overdueDays(FeeStatus.OVERDUE, due, LocalDate(2027, 1, 5)))
        assertEquals(LocalDate(2028, 2, 29), FeeLedger.dueDateFor(LocalDate(2028, 2, 1), 31))
        assertEquals(LocalDate(2027, 4, 30), FeeLedger.dueDateFor(LocalDate(2027, 4, 1), 31))
        assertEquals(LocalDate(2027, 4, 10), FeeLedger.dueDateFor(LocalDate(2027, 4, 1), 10, enrolledOn = LocalDate(2027, 3, 25)))
    }

    @Test
    fun `listede gecikme gunu ve ay suzgeci`() = TestServer.run {
        val muhasebe = login("muhasebe@papatya.test")
        val last = today.minus(DatePeriod(months = 1))
        val charges = json(get("/api/fees/charges?month=${month(last)}", muhasebe)).arr
        assertTrue(charges.isNotEmpty())
        assertTrue(charges.all { it.optStr("month") == month(last) || LocalDate.parse(it.str("dueDate")).let { d -> FeeMonth.of(d) == FeeMonth.of(last) } })
        val overdue = charges.filter { it.str("status") == "OVERDUE" }
        assertTrue(overdue.isNotEmpty(), "Demo verisinde geçen ayın ödenmemiş aidatı var")
        overdue.forEach { assertEquals(LocalDate.parse(it.str("dueDate")).daysUntil(today), it.int("overdueDays")) }
        assertTrue(charges.filter { it.str("status") == "PAID" }.all { it.int("overdueDays") == 0 })
        assertEquals(400, get("/api/fees/charges?month=2026-13", muhasebe).status.value)
    }

    @Test
    fun `hepsine hatirlat veliye tek kisisel mesaj gonderir ve 24 saat tekrar gondermez`() = TestServer.run {
        val muhasebe = login("muhasebe@papatya.test")
        val veli = login("veli@papatya.test")
        val own = json(get("/api/me", veli)).jsonObject.getValue("children").arr.map { it.str("id") }
        assertTrue(own.size >= 2)
        val target = today.minus(DatePeriod(months = 1))
        val list = json(get("/api/fees/charges?month=${month(target)}", muhasebe)).arr
        // Velinin iki çocuğunun da bu ayki aidatı ödenmemiş olsun; hatırlatma sınırı sıfırlansın.
        val ownCharges = list.filter { it.str("participantId") in own && it.optStr("month") == month(target) }
        assertEquals(own.size, ownCharges.size)
        ownCharges.forEach { assertEquals(200, send("POST", "/api/fees/charges/${it.str("id")}/payment", muhasebe, """{"paid":false}""").status.value) }
        dbQuery {
            FeeCharges.update({ FeeCharges.id inList list.map { UUID.fromString(it.str("id")) } }) { it[lastReminderAt] = null }
        }
        val before = json(get("/api/notifications", veli)).arr.count { it.str("type") == "fee_reminder" }

        val result = json(send("POST", "/api/fees/months/${month(target)}/reminders", muhasebe, "{}"))
        assertTrue(result.int("messages") >= 1)
        assertTrue(result.int("charges") >= own.size)
        val notes = json(get("/api/notifications", veli)).arr.filter { it.str("type") == "fee_reminder" }
        assertEquals(before + 1, notes.size, "Veliye tek mesaj")
        val body = notes.first().str("body")
        val names = ownCharges.map { it.str("participantName") }
        names.forEach { assertTrue(body.contains(it), body) }
        assertTrue(body.contains(FeeMonth.title(FeeMonth.of(target))), body)
        assertTrue(body.contains("₺") && body.contains("son ödeme") && body.contains("gün gecikti"), body)
        assertTrue(body.startsWith("Sayın "), body)

        // Hemen ikinci kez: hiçbir borç yeniden hatırlatılmaz.
        val again = json(send("POST", "/api/fees/months/${month(target)}/reminders", muhasebe, "{}"))
        assertEquals(0, again.int("messages"))
        assertEquals(0, again.int("charges"))
        assertTrue(again.int("skippedRecent") >= result.int("charges"))
        assertEquals(before + 1, json(get("/api/notifications", veli)).arr.count { it.str("type") == "fee_reminder" })

        // 24 saat geçince yeniden gönderilebilir.
        dbQuery {
            FeeCharges.update({ FeeCharges.id inList ownCharges.map { UUID.fromString(it.str("id")) } }) {
                it[lastReminderAt] = Clock.System.now() - FeeReminders.THROTTLE - kotlin.time.Duration.parse("1m")
            }
        }
        assertTrue(json(send("POST", "/api/fees/months/${month(target)}/reminders", muhasebe, "{}")).int("messages") >= 1)
    }

    @Test
    fun `hatirlatma metni kisisel ve tek borcta tek cumle`() {
        val c = FeeChargeDto(
            id = "1", periodId = "p", periodName = "Aralık 2026 aidatı", participantId = "c", participantName = "Defne Çelik",
            groupName = "Papatyalar", amountKurus = 1_450_000, dueDate = LocalDate(2026, 12, 5), status = FeeStatus.OVERDUE,
            remainingKurus = 1_450_000,
        )
        val text = FeeReminders.message("Ayşe Çelik", listOf(c), LocalDate(2026, 12, 10))
        assertEquals(
            "Sayın Ayşe Çelik, ödenmemiş aidat: Defne Çelik · Aralık 2026 aidatı: ₺14.500,00, son ödeme 05.12.2026 (5 gün gecikti). " +
                "Ödemeyi yaptıysanız bu mesajı dikkate almayın.",
            text,
        )
        val two = FeeReminders.message("Ayşe Çelik", listOf(c, c.copy(participantName = "Can Çelik", status = FeeStatus.UNPAID, dueDate = LocalDate(2026, 12, 20))), LocalDate(2026, 12, 10))
        assertEquals(4, two.lines().size)
        assertTrue(two.lines()[1].startsWith("• Can Çelik") && two.lines()[1].endsWith("son ödeme 20.12.2026"), two)
    }

    @Test
    fun `cocuk ve veli ayrintisinda borc ozeti, gecmis listesi`() = TestServer.run {
        val muhasebe = login("muhasebe@papatya.test")
        val veli = login("veli@papatya.test")
        val me = json(get("/api/me", veli)).jsonObject
        val childId = me.getValue("children").arr.first().str("id")
        val history = json(get("/api/fees/charges?participantId=$childId", muhasebe)).arr
        assertTrue(history.size >= 2)
        assertTrue(history.all { it.str("participantId") == childId })
        assertEquals(history.map { it.str("dueDate") }.sortedDescending(), history.map { it.str("dueDate") })

        val detail = json(get("/api/participants/$childId", muhasebe)).jsonObject
        val fee = ApiJsonDecode.childFee(detail.getValue("fee"))
        assertEquals(history.sumOf { it.long("remainingKurus") }, fee.outstandingKurus)
        assertEquals(history.count { it.optStr("month") != null && it.str("status") != "PAID" }, fee.unpaidMonths)
        assertNotNull(fee.monthlyFeeKurus)
        assertNotNull(fee.dueDay)

        val guardianId = me.getValue("user").str("id")
        val guardian = json(get("/api/guardians/$guardianId", muhasebe)).jsonObject
        val linked = guardian.getValue("children").arr.first { it.str("participantId") == childId }
        assertEquals(fee, ApiJsonDecode.childFee(linked.jsonObject.getValue("fee")))
        // Veli listesinde ve aidat izni olmayana (servis) özet gelmez.
        val servis = get("/api/participants/$childId", login("servis@papatya.test"))
        if (servis.status.value == 200) assertNull(json(servis).jsonObject["fee"]?.takeIf { it !is JsonNull })
        assertTrue(json(get("/api/guardians", muhasebe)).arr.flatMap { it.jsonObject.getValue("children").arr }.all { it.jsonObject["fee"] == null || it.jsonObject["fee"] is JsonNull })
    }

    @Test
    fun `yetkiler ve kurum yalitimi`() = TestServer.run {
        val veli = login("veli@papatya.test")
        val children = json(get("/api/me", veli)).jsonObject.getValue("children").arr.map { it.str("id") }
        val own = children.first()
        val m = month(today)
        // Aidat izni: müdür, muhasebe paketi ve (ürün kararıyla) öğretmen; servis ve veli yönetemez.
        assertEquals(200, get("/api/fees/charges?month=$m", login("elif@papatya.test")).status.value)
        for (who in listOf("servis@papatya.test", "veli@papatya.test")) {
            val token = login(who)
            assertEquals(403, get("/api/fees/charges?month=$m", token).status.value, who)
            assertEquals(403, get("/api/fees/charges?participantId=$own", token).status.value, who)
            assertEquals(403, send("POST", "/api/fees/months/$m/reminders", token, "{}").status.value, who)
        }
        // Veli kendi çocuğunun aidatını görür (geçmiş dahil, gecikme günüyle), başkasınınkini göremez.
        val ownFees = json(get("/api/participants/$own/fees", veli)).arr
        assertTrue(ownFees.isNotEmpty() && ownFees.all { it.str("participantId") == own })
        assertTrue(ownFees.all { it.jsonObject.containsKey("overdueDays") })
        val muhasebe = login("muhasebe@papatya.test")
        val other = json(get("/api/fees/charges?month=$m", muhasebe)).arr.first { it.str("participantId") !in children }.str("participantId")
        assertEquals(404, get("/api/participants/$other/fees", veli).status.value)

        // Aidat izni olmayan aidat giremez (çocuk kaydıyla da).
        val servis = login("servis@papatya.test")
        assertEquals(403, send("PUT", "/api/participants/$own/fee-plan", servis, """{"amountKurus":100,"dueDay":5}""").status.value)
        val detail = json(get("/api/participants/$own", muhasebe)).jsonObject.getValue("participant")
        val update = """{"groupId":"${detail.str("groupId")}","firstName":"${detail.str("firstName")}","lastName":"${detail.str("lastName")}","monthlyFeeKurus":100,"feeDueDay":5}"""
        assertEquals(403, send("PUT", "/api/participants/$own", servis, update).status.value)
        // Aidat izni olan çocuk kaydıyla aidat girer: ikisi birlikte, gün 1-31.
        assertEquals(400, send("PUT", "/api/participants/$own", muhasebe, update.replace(""","feeDueDay":5""", "")).status.value)
        assertEquals(400, send("PUT", "/api/participants/$own", muhasebe, update.replace(""""feeDueDay":5""", """"feeDueDay":32""")).status.value)

        // Başka kurumun borcu: listede görünmez, değiştirilemez.
        val papatya = dbQuery { Users.selectAll().where { Users.email eq "muhasebe@papatya.test" }.first()[Users.orgId] }
        val foreign = dbQuery {
            FeeCharges.join(FeePeriods, JoinType.INNER, FeeCharges.periodId, FeePeriods.id).selectAll()
                .where { FeePeriods.orgId neq papatya }.first().let { it[FeeCharges.id] to it[FeeCharges.participantId] }
        }
        assertTrue(json(get("/api/fees/charges?participantId=${foreign.second}", muhasebe)).arr.isEmpty())
        assertEquals(404, send("POST", "/api/fees/charges/${foreign.first}/payment", muhasebe, """{"paid":true}""").status.value)
        assertEquals(404, send("PUT", "/api/participants/${foreign.second}/fee-plan", muhasebe, """{"amountKurus":100,"dueDay":5}""").status.value)
    }

    @Test
    fun `gecmis aylar kilitlenmez, her degisiklik islem kaydina yazilir`() = TestServer.run {
        val muhasebe = login("muhasebe@papatya.test")
        val old = today.minus(DatePeriod(months = 3))
        val charge = json(get("/api/fees/charges?month=${month(old)}", muhasebe)).arr.first { it.optStr("month") == month(old) }
        val id = charge.str("id")
        val unpaid = json(send("POST", "/api/fees/charges/$id/payment", muhasebe, """{"paid":false}"""))
        assertEquals(0, unpaid.long("paidKurus"))
        assertEquals("OVERDUE", unpaid.str("status"))
        val paid = json(send("POST", "/api/fees/charges/$id/payment", muhasebe, """{"paid":true}"""))
        assertEquals("PAID", paid.str("status"))
        assertEquals(0, paid.int("overdueDays"))
        assertEquals("OVERDUE", json(send("POST", "/api/fees/charges/$id/payment", muhasebe, """{"paid":false}""")).str("status"))

        val admin = login("mudur@papatya.test")
        val audit = json(get("/api/audit?entity=FEE_PAYMENT&participantId=${charge.str("participantId")}", admin)).arr
        val ids = paid.jsonObject.getValue("payments").arr.map { it.str("id") }.toSet()
        assertTrue(audit.any { it.str("entityId") in ids && it.str("action") == "CREATED" })
        assertTrue(audit.any { it.str("entityId") in ids && it.str("action") == "CANCELLED" })
    }

    @Test
    fun `demo aidat tamamlamasi tekrar calisinca bir sey yazmaz, canlida hic calismaz`() = TestServer.run {
        assertNotNull(DemoFees(s).topUp())
        val again = DemoFees(s).topUp()
        assertNotNull(again)
        assertEquals(DemoFees.Report(0, 0), again)

        val production = Services(s.config.copy(env = AppEnv.PRODUCTION, seedDemoData = false), s.clock, s.storage, s.notifier, s.jwt)
        assertNull(DemoFees(production).topUp())
        val prodSeedFlag = Services(s.config.copy(env = AppEnv.PRODUCTION, seedDemoData = true), s.clock, s.storage, s.notifier, s.jwt)
        assertNull(DemoFees(prodSeedFlag).topUp())

        // Demo çocuklarının hepsinin aidatı var, ödeme günleri farklı.
        val muhasebe = login("muhasebe@papatya.test")
        val plans = json(get("/api/fees/plans", muhasebe)).arr
        assertTrue(plans.all { it.optStr("amountKurus") != null })
        assertTrue(plans.mapNotNull { it.optStr("dueDay") }.toSet().size >= 3)
    }
}

/** Yanıttaki özet nesnesini paylaşılan modele çevirir (alanların tamamı karşılaştırılsın). */
private object ApiJsonDecode {
    fun childFee(element: JsonElement): ChildFeeDto = app.kres.server.core.ApiJson.decodeFromJsonElement(ChildFeeDto.serializer(), element)
}
