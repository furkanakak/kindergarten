package app.kres.server.seed

import app.kres.server.core.Services
import app.kres.server.db.Groups
import app.kres.server.db.LessonPlanWeeks
import app.kres.server.db.Organizations
import app.kres.server.db.dbQuery
import app.kres.server.features.LessonPlans
import app.kres.shared.model.LessonArea
import app.kres.shared.model.LessonPlanRules
import app.kres.shared.model.LessonPlanStatus
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.selectAll
import org.slf4j.LoggerFactory
import java.util.UUID

/**
 * Demo ders programı (yalnızca yerel geliştirme): demo kurumlarının her sınıfına bu haftanın yayında, gelecek haftanın
 * taslak programı. Açılışta çalışır; hafta zaten açılmışsa (elle düzenlenmiş olsa da) dokunmaz, böylece eski demo
 * veritabanları da tamamlanır ve tekrar çalışınca bir şey eklemez. Canlıda ve demo verisi kapalıyken hiçbir şey yapmaz
 * ([DemoGuardians.allowed]). Bildirim gönderilmez.
 */
object DemoLessonPlans {
    private val log = LoggerFactory.getLogger(DemoLessonPlans::class.java)

    private data class Row(val start: String, val end: String?, val area: LessonArea, val title: String, val description: String?)

    /** Haftanın beş günü; sınıflar arasında gün sırası kaydırılır ki programlar birbirinin aynısı olmasın. */
    private val days: List<List<Row>> = listOf(
        listOf(
            Row("09:30", "10:00", LessonArea.LANGUAGE, "Sabah çemberi ve sohbet", "Hafta sonu neler yaptık? Sırayla anlatıyoruz."),
            Row("10:15", "11:00", LessonArea.ART, "Parmak boyasıyla kış ağacı", null),
            Row("14:00", "14:30", LessonArea.MUSIC, "Ritim çalışması", "Tef ve marakasla ritim tutuyoruz."),
        ),
        listOf(
            Row("09:30", "10:15", LessonArea.SCIENCE, "Mıknatıs deneyi", "Hangi nesneler mıknatısa yapışır?"),
            Row("10:30", "11:15", LessonArea.MOVEMENT, "Bahçede top oyunları", null),
            Row("14:00", null, LessonArea.VALUES, "Paylaşmak üzerine hikâye", null),
        ),
        listOf(
            Row("09:30", "10:00", LessonArea.MATH, "Renkli bloklarla sayma", "1'den 10'a kadar sayıp gruplama."),
            Row("10:15", "11:00", LessonArea.DRAMA, "Ormandaki hayvanlar", null),
            Row("14:00", "15:00", LessonArea.PLAY, "Serbest oyun köşeleri", null),
        ),
        listOf(
            Row("09:30", "10:00", LessonArea.LANGUAGE, "Hikâye saati: Uykucu Ayıcık", null),
            Row("10:15", "11:00", LessonArea.ART, "Kâğıttan kuş", "Katlama ve yapıştırma çalışması."),
            Row("14:00", "14:30", LessonArea.MOVEMENT, "Dans ve esneme", null),
        ),
        listOf(
            Row("09:30", "10:00", LessonArea.MUSIC, "Şarkı saati", null),
            Row("10:15", "11:00", LessonArea.SCIENCE, "Tohum ekme", "Saksılara fasulye ekiyoruz, her gün sulayacağız."),
            Row("14:00", null, LessonArea.OTHER, "Haftanın değerlendirmesi", null),
        ),
    )

    /** Eklenen hafta sayısını döner (0: yerel demo modu değil ya da hepsi zaten var). */
    suspend fun topUp(s: Services): Int {
        if (!DemoGuardians.allowed(s.config)) {
            log.debug("Demo ders programı atlandı: yalnızca yerel ortamda SEED_DEMO_DATA=true iken çalışır")
            return 0
        }
        val now = s.clock.now()
        val added = dbQuery {
            DemoGuardians.demoOrgIds().sumOf { orgId ->
                val tz = Organizations.select(Organizations.timezone).where { Organizations.id eq orgId }.single()[Organizations.timezone]
                val thisWeek = LessonPlanRules.weekStart(s.clock.today(tz))
                val groups = Groups.selectAll().where { Groups.orgId eq orgId }.orderBy(Groups.createdAt).map { it[Groups.id] }
                groups.withIndex().sumOf { (index, groupId) ->
                    seedWeek(orgId, groupId, thisWeek, index, LessonPlanStatus.PUBLISHED, now) +
                        seedWeek(orgId, groupId, thisWeek.plus(DatePeriod(days = 7)), index + 2, LessonPlanStatus.DRAFT, now)
                }
            }
        }
        if (added > 0) log.info("Demo ders programı tamamlandı: {} hafta eklendi", added)
        return added
    }

    private fun seedWeek(orgId: UUID, groupId: UUID, weekStart: LocalDate, shift: Int, status: LessonPlanStatus, now: Instant): Int {
        if (LessonPlans.weekRow(groupId, weekStart) != null) return 0
        val week = LessonPlans.ensureWeek(orgId, groupId, weekStart, userId = null, now = now, status = status)
        LessonPlanRules.days(weekStart).forEachIndexed { i, day ->
            days[(i + shift) % days.size].forEach { r ->
                LessonPlans.insertEntry(week[LessonPlanWeeks.id], LessonPlans.Entry(day, r.start, r.end, r.area, r.title, r.description), null, now)
            }
        }
        return 1
    }
}
