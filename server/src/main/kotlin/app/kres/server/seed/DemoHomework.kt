package app.kres.server.seed

import app.kres.server.config.AppEnv
import app.kres.server.core.Services
import app.kres.server.db.*
import app.kres.server.features.HomeworkData
import app.kres.shared.model.Role
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.batchInsert
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.slf4j.LoggerFactory
import java.util.UUID
import kotlin.random.Random

/**
 * Demo kurumun ödevleri: her sınıfa birkaç ödev, bir kısmı velilerce "Yaptık" işaretli (birkaçında velinin fotoğrafı).
 * Yalnızca yerelde ve SEED_DEMO_DATA=true iken çalışır; canlıda hiçbir şey yapmaz.
 *
 * [topUp] hem yeni kurulan demo veritabanında hem de ödev modülünden önce kurulmuş yerel veritabanlarında çağrılır
 * (DemoSeeder.seedIfEmpty). Demo ödevlerinden biri zaten varsa yeniden eklemez: tekrar çalıştırılabilir.
 */
class DemoHomework(private val s: Services) {
    private val log = LoggerFactory.getLogger(DemoHomework::class.java)
    private val tz = TimeZone.of("Europe/Istanbul")

    private data class Plan(
        val groupIndex: Int,
        val title: String,
        val description: String,
        val dueInDays: Int?,
        val ageDays: Int,
        /** null: bütün sınıf; dolu: sınıftan bu kadar çocuk seçilir. */
        val selected: Int?,
        /** "Yaptık" işaretlenenlerin oranı (yüzde). */
        val donePercent: Int,
        val photo: Boolean,
    )

    private val plans = listOf(
        Plan(0, "Sonbahar yaprakları", "Bahçeden ya da parktan üç farklı renkte yaprak toplayın. Yarın sınıfta yaprak kolajı yapacağız.", 2, 1, null, 55, true),
        Plan(0, "Renk avı", "Evde kırmızı, sarı ve mavi birer eşya bulup adlarını birlikte söyleyin.", null, 4, 5, 60, false),
        Plan(1, "Ailecek masal okuyun", "Bu hafta bir masal okuyun; çocuğunuz en sevdiği bölümü sınıfta anlatsın.", 3, 2, null, 40, false),
        Plan(2, "Rakam kartları", "Ekteki kartlarla 1'den 10'a kadar sayma çalışın. Kartları kesip saklayabilirsiniz.", 1, 0, null, 70, true),
    )

    /** Eklenen ödev sayısı (0: kapalı, demo kurum yok ya da zaten eklenmiş). */
    suspend fun topUp(): Int {
        if (!s.config.seedDemoData || s.config.env != AppEnv.LOCAL) return 0
        val now = s.clock.now()
        val today = now.toLocalDateTime(tz).date
        val r = Random(2027)

        data class Setup(val orgId: UUID, val groups: List<UUID>, val teachers: Map<UUID, UUID>, val children: Map<UUID, List<UUID>>, val guardians: Map<UUID, UUID>)
        val setup = dbQuery {
            val orgId = Organizations.selectAll().where { Organizations.name eq DemoData.ORG_NAME }.singleOrNull()?.get(Organizations.id)
                ?: return@dbQuery null
            val already = !Homework.selectAll().where { (Homework.orgId eq orgId) and (Homework.title inList plans.map { it.title }) }.empty()
            if (already) return@dbQuery null
            val groups = DemoData.groups.mapNotNull { g ->
                Groups.selectAll().where { (Groups.orgId eq orgId) and (Groups.name eq g.name) }.singleOrNull()?.get(Groups.id)
            }
            if (groups.size != DemoData.groups.size) return@dbQuery null
            val teachers = StaffGroups.join(Users, JoinType.INNER, StaffGroups.userId, Users.id)
                .select(StaffGroups.groupId, Users.id)
                .where { (StaffGroups.groupId inList groups) and (Users.role eq Role.TEACHER.name) }
                .associate { it[StaffGroups.groupId] to it[Users.id] }
            val children = groups.associateWith { group ->
                Participants.select(Participants.id)
                    .where { (Participants.groupId eq group) and (Participants.active eq true) and Participants.deletedAt.isNull() }
                    .orderBy(Participants.firstName to SortOrder.ASC, Participants.lastName to SortOrder.ASC)
                    .map { it[Participants.id] }
            }
            val guardians = Guardianships.selectAll().where { Guardianships.participantId inList children.values.flatten() }
                .associate { it[Guardianships.participantId] to it[Guardianships.userId] }
            Setup(orgId, groups, teachers, children, guardians)
        } ?: return 0

        // Velinin (veli@papatya.test) Papatyalar'daki çocuğu işaretlenmemiş kalsın: "Yaptık" düğmesi denenebilsin.
        val ayse = dbQuery { Users.selectAll().where { (Users.orgId eq setup.orgId) and (Users.email eq "veli@papatya.test") }.singleOrNull()?.get(Users.id) }
        val ayseChildren = dbQuery {
            if (ayse == null) emptySet() else Guardianships.selectAll().where { Guardianships.userId eq ayse }.map { it[Guardianships.participantId] }.toSet()
        }

        var inserted = 0
        plans.forEachIndexed { index, plan ->
            val group = setup.groups[plan.groupIndex]
            val pool = setup.children[group].orEmpty()
            val targets = if (plan.selected == null) pool else pool.shuffled(r).take(plan.selected)
            if (targets.isEmpty()) return@forEachIndexed
            val homeworkId = UUID.randomUUID()
            val createdAt = now.minus(plan.ageDays * 24L + 3, DateTimeUnit.HOUR)
            val photo = if (plan.photo) {
                val key = HomeworkData.key(setup.orgId, homeworkId, UUID.randomUUID(), "image/jpeg")
                val bytes = DemoImages.activityPhoto(plan.title, seed = 300 + index)
                s.storage.put(key, bytes, "image/jpeg")
                key to bytes.size.toLong()
            } else null
            val done = targets.filter { child ->
                !(plan.groupIndex == 0 && child in ayseChildren) && r.nextInt(100) < plan.donePercent
            }
            // Yapanların birkaçı fotoğraf da ekledi.
            val proofs = done.filterIndexed { i, _ -> i % 3 == 0 }.associateWith { child ->
                val key = HomeworkData.key(setup.orgId, homeworkId, UUID.randomUUID(), "image/jpeg")
                s.storage.put(key, DemoImages.activityPhoto("${plan.title} ✓", seed = 400 + index * 31 + child.hashCode().mod(17)), "image/jpeg")
                key
            }
            dbQuery {
                Homework.insert {
                    it[id] = homeworkId; it[orgId] = setup.orgId; it[groupId] = group
                    it[title] = plan.title; it[description] = plan.description
                    it[dueDate] = plan.dueInDays?.let { d -> today.plus(DatePeriod(days = d)) }
                    it[wholeClass] = plan.selected == null
                    it[createdBy] = setup.teachers[group]; it[Homework.createdAt] = createdAt
                }
                HomeworkTargets.batchInsert(targets) { child ->
                    this[HomeworkTargets.homeworkId] = homeworkId; this[HomeworkTargets.participantId] = child
                }
                if (photo != null) {
                    HomeworkPhotos.insert {
                        it[id] = UUID.randomUUID(); it[HomeworkPhotos.homeworkId] = homeworkId; it[storageKey] = photo.first
                        it[contentType] = "image/jpeg"; it[sizeBytes] = photo.second; it[ready] = true
                        it[createdBy] = setup.teachers[group]; it[HomeworkPhotos.createdAt] = createdAt
                    }
                }
                HomeworkCompletions.batchInsert(done.withIndex()) { (i, child) ->
                    this[HomeworkCompletions.id] = UUID.randomUUID()
                    this[HomeworkCompletions.homeworkId] = homeworkId
                    this[HomeworkCompletions.participantId] = child
                    this[HomeworkCompletions.doneBy] = setup.guardians[child]
                    this[HomeworkCompletions.doneAt] = minOf(now, createdAt.plus((1 + i).toLong(), DateTimeUnit.HOUR))
                    this[HomeworkCompletions.photoKey] = proofs[child]
                }
            }
            inserted++
        }
        if (inserted > 0) log.info("Demo ödevleri eklendi: {}", inserted)
        return inserted
    }
}
