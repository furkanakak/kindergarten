package app.kres.server.seed

import app.kres.server.config.AppEnv
import app.kres.server.db.AnnouncementReads
import app.kres.server.db.Announcements
import app.kres.server.db.dbQuery
import app.kres.server.features.AnnouncementAudience
import kotlinx.datetime.Instant
import org.jetbrains.exposed.sql.batchInsert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import java.util.UUID
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes

/**
 * Demo duyurularına "gördü" kayıtları (yalnızca yerel geliştirme: APP_ENV=local ve SEED_DEMO_DATA=true).
 *
 * Demo veritabanları duyuru okundu özelliğinden önce kurulmuş olabilir ve [DemoSeeder] yalnızca boş veritabanında
 * çalışır; bu yüzden ayrı bir tamamlama adımıdır: başlığı demo duyurusu olan ve hiç "gördü" kaydı olmayan her
 * duyuruya, kitlesinin %60–80'i için yayından sonraki birkaç dakika ile bir buçuk gün arasında görme anı yazar.
 * Kaydı olan duyuruya dokunmaz; tekrar çalıştırmak bir şey eklemez. Canlıda hiçbir şey yapmaz.
 */
class DemoAnnouncementReads(private val env: AppEnv, private val seedDemoData: Boolean, private val now: () -> Instant) {

    /** Eklenen kayıt sayısı; yerel demo değilse veritabanına hiç dokunmadan 0. */
    suspend fun topUp(): Int {
        if (env != AppEnv.LOCAL || !seedDemoData) return 0
        val titles = DemoData.announcements.map { it.title }
        return dbQuery {
            val demo = Announcements.selectAll().where { Announcements.title inList titles }.toList()
            if (demo.isEmpty()) return@dbQuery 0
            val withReads = AnnouncementReads.select(AnnouncementReads.announcementId)
                .where { AnnouncementReads.announcementId inList demo.map { it[Announcements.id] } }
                .map { it[AnnouncementReads.announcementId] }.toSet()
            val audiences = HashMap<UUID, AnnouncementAudience>()
            var added = 0
            demo.filter { it[Announcements.id] !in withReads }.forEach { a ->
                val id = a[Announcements.id]
                val audience = audiences.getOrPut(a[Announcements.orgId]) { AnnouncementAudience.load(a[Announcements.orgId], null) }
                val guardians = audience.of(a[Announcements.groupId]).keys.sorted()
                if (guardians.isEmpty()) return@forEach
                val random = Random(id.hashCode())
                val share = 0.6 + random.nextDouble() * 0.2
                val readers = guardians.shuffled(random).take((guardians.size * share).toInt().coerceAtLeast(1))
                val published = a[Announcements.createdAt]
                val latest = now()
                AnnouncementReads.batchInsert(readers, ignore = true) { guardian ->
                    // Çoğu ilk saatlerde görür, birkaçı ertesi gün.
                    val delay = if (random.nextInt(4) == 0) 6 * 60 + random.nextInt(30 * 60) else 3 + random.nextInt(5 * 60)
                    val at = published + delay.minutes
                    this[AnnouncementReads.announcementId] = id
                    this[AnnouncementReads.userId] = guardian
                    this[AnnouncementReads.seenAt] = if (at < latest) at else latest
                }
                added += readers.size
            }
            added
        }
    }
}
