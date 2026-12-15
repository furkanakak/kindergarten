package app.kres.server.features

import app.kres.server.core.*
import app.kres.server.db.*
import app.kres.shared.api.Api
import app.kres.shared.model.*
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import java.util.UUID
import kotlin.time.Duration.Companion.minutes

/*
 * Ders programı (bkz. shared LessonPlan.kt). Kurallar:
 * - Okuma: personel kapsamındaki sınıflar (öğretmen öntanımlı olarak bütün sınıflar); veli yalnız çocuğunun sınıfı ve
 *   yalnız yayındaki hafta. Taslak hafta veliye "hafta yok" gibi döner (varlığı sızdırılmaz).
 * - Yazma: LESSON_PLAN izni + müdür bütün sınıflarda, diğerleri yalnız müdürün atadığı kendi sınıflarında.
 * - Yayındaki haftada değişiklik hemen görünür, hafta "bildirilmemiş değişiklik" diye işaretlenir.
 * - Bildirim: ilk yayında ve değişiklikler bildirilince, yalnız o sınıfın velilerine; bitmiş haftada gönderilmez,
 *   aynı hafta için en çok saatte bir.
 */
fun ApiRegistry.lessonPlanFeature(s: Services) {

    /** Kurumun bugünü; bir `dbQuery` içinden çağrılır. */
    fun ApiCall<*>.orgToday(): LocalDate = s.clock.today(orgTimezone(user))

    handle(Api.lessonPlan) {
        val groupId = pathId("groupId")
        val requested = queryDate("week")
        dbQuery {
            val week = LessonPlanRules.weekStart(requested ?: orgToday())
            LessonPlans.requireReadable(context, groupId)
            LessonPlans.weekDto(context, groupId, week)
        }
    }

    handle(Api.addLessonEntry) {
        val groupId = pathId("groupId")
        val entry = LessonPlans.validate(body)
        dbQuery {
            LessonPlans.requireEditable(context, groupId)
            val weekStart = LessonPlanRules.weekStart(entry.day)
            val now = s.clock.now()
            val week = LessonPlans.ensureWeek(user.orgId, groupId, weekStart, user.userId, now)
            LessonPlans.requireRoom(week[LessonPlanWeeks.id], entry.day)
            LessonPlans.insertEntry(week[LessonPlanWeeks.id], entry, user.userId, now)
            LessonPlans.markChanged(week, now)
            LessonPlans.weekDto(context, groupId, weekStart)
        }
    }

    handle(Api.updateLessonEntry) {
        val entryId = pathId("entryId")
        val entry = LessonPlans.validate(body)
        dbQuery {
            val (row, week) = LessonPlans.requireEntry(user.orgId, entryId)
            val groupId = week[LessonPlanWeeks.groupId]
            LessonPlans.requireEditable(context, groupId)
            val weekStart = week[LessonPlanWeeks.weekStart]
            ensure(LessonPlanRules.weekStart(entry.day) == weekStart) { "Ders yalnızca aynı hafta içinde başka güne alınabilir" }
            if (entry.day != row[LessonPlanEntries.day]) LessonPlans.requireRoom(week[LessonPlanWeeks.id], entry.day)
            val now = s.clock.now()
            LessonPlanEntries.update({ LessonPlanEntries.id eq entryId }) {
                it[day] = entry.day
                it[startTime] = entry.startTime
                it[endTime] = entry.endTime
                it[area] = entry.area.name
                it[title] = entry.title
                it[description] = entry.description
                it[updatedAt] = now
            }
            LessonPlans.markChanged(week, now)
            LessonPlans.weekDto(context, groupId, weekStart)
        }
    }

    handle(Api.deleteLessonEntry) {
        val entryId = pathId("entryId")
        dbQuery {
            val (_, week) = LessonPlans.requireEntry(user.orgId, entryId)
            LessonPlans.requireEditable(context, week[LessonPlanWeeks.groupId])
            LessonPlanEntries.deleteWhere { LessonPlanEntries.id eq entryId }
            LessonPlans.markChanged(week, s.clock.now())
        }
        OkResponse()
    }

    handle(Api.copyLessonWeek) {
        val groupId = pathId("groupId")
        val target = LessonPlanRules.weekStart(body.weekStart)
        val source = target.minus(DatePeriod(days = 7))
        dbQuery {
            LessonPlans.requireEditable(context, groupId)
            val from = LessonPlans.weekRow(groupId, source)?.let { LessonPlans.entryRows(it[LessonPlanWeeks.id]) }.orEmpty()
            if (from.isEmpty()) conflict("Önceki haftada kopyalanacak ders yok", "lesson_plan_previous_empty")
            val existing = LessonPlans.weekRow(groupId, target)
            if (existing != null && LessonPlans.entryRows(existing[LessonPlanWeeks.id]).isNotEmpty()) {
                conflict("Bu haftada zaten ders var; kopyalama yalnızca boş haftaya yapılır", "lesson_plan_week_not_empty")
            }
            val now = s.clock.now()
            val week = existing ?: LessonPlans.ensureWeek(user.orgId, groupId, target, user.userId, now)
            val weekId = week[LessonPlanWeeks.id]
            LessonPlanEntries.batchInsert(from) { r ->
                this[LessonPlanEntries.id] = UUID.randomUUID()
                this[LessonPlanEntries.weekId] = weekId
                this[LessonPlanEntries.day] = r[LessonPlanEntries.day].plus(DatePeriod(days = 7))
                this[LessonPlanEntries.startTime] = r[LessonPlanEntries.startTime]
                this[LessonPlanEntries.endTime] = r[LessonPlanEntries.endTime]
                this[LessonPlanEntries.area] = r[LessonPlanEntries.area]
                this[LessonPlanEntries.title] = r[LessonPlanEntries.title]
                this[LessonPlanEntries.description] = r[LessonPlanEntries.description]
                this[LessonPlanEntries.createdBy] = user.userId
                this[LessonPlanEntries.createdAt] = now
                this[LessonPlanEntries.updatedAt] = now
            }
            LessonPlans.markChanged(week, now)
            LessonPlans.weekDto(context, groupId, target)
        }
    }

    handle(Api.publishLessonWeek) {
        val groupId = pathId("groupId")
        val weekStart = LessonPlanRules.weekStart(body.weekStart)
        val (dto, notice) = dbQuery {
            val today = orgToday()
            val group = LessonPlans.requireEditable(context, groupId)
            val week = LessonPlans.weekRow(groupId, weekStart)
            if (week == null || LessonPlans.entryRows(week[LessonPlanWeeks.id]).isEmpty()) {
                conflict("Yayınlamak için en az bir ders ekleyin", "lesson_plan_empty")
            }
            val first = week[LessonPlanWeeks.status] == LessonPlanStatus.DRAFT.name
            if (!first && !week[LessonPlanWeeks.hasChanges]) conflict("Bu hafta zaten yayında", "lesson_plan_published")
            val now = s.clock.now()
            val notify = LessonPlans.shouldNotify(first, weekStart, today, week[LessonPlanWeeks.lastNotifiedAt], now)
            LessonPlanWeeks.update({ LessonPlanWeeks.id eq week[LessonPlanWeeks.id] }) {
                it[status] = LessonPlanStatus.PUBLISHED.name
                if (first) it[publishedAt] = now
                it[hasChanges] = false
                if (notify) it[lastNotifiedAt] = now
                it[updatedAt] = now
            }
            val notice = if (notify) {
                LessonPlans.Notice(guardiansOfAudience(user, groupId), group[Groups.name], first)
            } else {
                null
            }
            LessonPlans.weekDto(context, groupId, weekStart) to notice
        }
        if (notice != null) {
            val range = LessonPlans.rangeText(weekStart)
            val text = if (notice.first) "$range haftasının ders programı yayınlandı." else "$range haftasının ders programında değişiklik var."
            s.notifier.notify(
                notice.recipients, NotificationType.LESSON_PLAN, "Ders programı · ${notice.groupName}", text,
                mapOf("groupId" to groupId.toString(), "weekStart" to weekStart.toString()),
            )
        }
        dto
    }
}

/** Ders programının sorguları ve kuralları. Bir `dbQuery` içinden çağrılır (demo verisi de kullanır). */
object LessonPlans {
    /** Doğrulanmış satır. */
    data class Entry(val day: LocalDate, val startTime: String, val endTime: String?, val area: LessonArea, val title: String, val description: String?)

    class Notice(val recipients: Set<UUID>, val groupName: String, val first: Boolean)

    private val monthNames = listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")

    fun validate(req: SaveLessonEntryRequest): Entry {
        val title = req.title.trim()
        val description = req.description?.trim()?.ifBlank { null }
        val end = req.endTime?.trim()?.ifBlank { null }
        ensure(LessonPlanRules.isSchoolDay(req.day)) { "Ders programı pazartesi–cuma günleri içindir" }
        ensure(LessonPlanRules.isTime(req.startTime)) { "Başlangıç saati SS:DD biçiminde olmalı" }
        ensure(end == null || LessonPlanRules.isTime(end)) { "Bitiş saati SS:DD biçiminde olmalı" }
        ensure(end == null || end > req.startTime) { "Bitiş, başlangıçtan sonra olmalı" }
        ensure(title.isNotEmpty() && title.length <= LessonPlanRules.MAX_TITLE) { "Başlık 1-${LessonPlanRules.MAX_TITLE} karakter olmalı" }
        ensure((description?.length ?: 0) <= LessonPlanRules.MAX_DESCRIPTION) { "Açıklama en fazla ${LessonPlanRules.MAX_DESCRIPTION} karakter olabilir" }
        return Entry(req.day, req.startTime, end, req.area, title, description)
    }

    /** Programı düzenleyebilir mi: izin + müdür her sınıfta, diğerleri yalnız atandığı sınıfta. */
    fun canEdit(ctx: UserContext, groupId: UUID): Boolean {
        val user = ctx.principal
        if (user.role == Role.GUARDIAN || !ctx.has(Permission.LESSON_PLAN) || !ctx.has(StaffModule.LESSON_PLAN)) return false
        return user.role == Role.ADMIN || groupId in Access.assignedGroupIds(user.userId)
    }

    /** Okuma yetkisi: personelin kapsamındaki sınıf, velinin (kaydı süren) çocuğunun sınıfı. Yoksa 404 / 403. */
    fun requireReadable(ctx: UserContext, groupId: UUID): ResultRow {
        val user = ctx.principal
        if (user.role != Role.GUARDIAN) return Access.requireStaffGroup(ctx, groupId)
        val group = Groups.selectAll().where { (Groups.id eq groupId) and (Groups.orgId eq user.orgId) }.singleOrNull()
            ?: notFound("Sınıf bulunamadı")
        if (groupId !in Access.groupIds(ctx)) notFound("Sınıf bulunamadı")
        return group
    }

    fun requireEditable(ctx: UserContext, groupId: UUID): ResultRow {
        val group = Access.requireStaffGroup(ctx, groupId)
        if (!canEdit(ctx, groupId)) forbidden("Yalnızca kendi sınıfınızın ders programını düzenleyebilirsiniz")
        return group
    }

    /** Satır ve haftası; başka kurumunsa 404. */
    fun requireEntry(orgId: UUID, entryId: UUID): Pair<ResultRow, ResultRow> {
        val row = LessonPlanEntries.selectAll().where { LessonPlanEntries.id eq entryId }.singleOrNull() ?: notFound("Ders bulunamadı")
        val week = LessonPlanWeeks.selectAll()
            .where { (LessonPlanWeeks.id eq row[LessonPlanEntries.weekId]) and (LessonPlanWeeks.orgId eq orgId) }
            .singleOrNull() ?: notFound("Ders bulunamadı")
        return row to week
    }

    fun weekRow(groupId: UUID, weekStart: LocalDate): ResultRow? =
        LessonPlanWeeks.selectAll().where { (LessonPlanWeeks.groupId eq groupId) and (LessonPlanWeeks.weekStart eq weekStart) }.singleOrNull()

    fun entryRows(weekId: UUID): List<ResultRow> =
        LessonPlanEntries.selectAll().where { LessonPlanEntries.weekId eq weekId }
            .orderBy(LessonPlanEntries.day to SortOrder.ASC, LessonPlanEntries.startTime to SortOrder.ASC, LessonPlanEntries.title to SortOrder.ASC)
            .toList()

    /** Haftayı (yoksa taslak olarak) açar. */
    fun ensureWeek(orgId: UUID, groupId: UUID, weekStart: LocalDate, userId: UUID?, now: Instant, status: LessonPlanStatus = LessonPlanStatus.DRAFT): ResultRow {
        weekRow(groupId, weekStart)?.let { return it }
        LessonPlanWeeks.insert {
            it[id] = UUID.randomUUID()
            it[LessonPlanWeeks.orgId] = orgId
            it[LessonPlanWeeks.groupId] = groupId
            it[LessonPlanWeeks.weekStart] = weekStart
            it[LessonPlanWeeks.status] = status.name
            if (status == LessonPlanStatus.PUBLISHED) it[publishedAt] = now
            it[hasChanges] = false
            it[createdBy] = userId
            it[createdAt] = now
            it[updatedAt] = now
        }
        return weekRow(groupId, weekStart)!!
    }

    fun requireRoom(weekId: UUID, day: LocalDate) {
        val count = LessonPlanEntries.selectAll().where { (LessonPlanEntries.weekId eq weekId) and (LessonPlanEntries.day eq day) }.count()
        ensure(count < LessonPlanRules.MAX_ENTRIES_PER_DAY) { "Bir güne en fazla ${LessonPlanRules.MAX_ENTRIES_PER_DAY} ders eklenebilir" }
    }

    fun insertEntry(weekId: UUID, entry: Entry, userId: UUID?, now: Instant): UUID {
        val id = UUID.randomUUID()
        LessonPlanEntries.insert {
            it[LessonPlanEntries.id] = id
            it[LessonPlanEntries.weekId] = weekId
            it[day] = entry.day
            it[startTime] = entry.startTime
            it[endTime] = entry.endTime
            it[area] = entry.area.name
            it[title] = entry.title
            it[description] = entry.description
            it[createdBy] = userId
            it[createdAt] = now
            it[updatedAt] = now
        }
        return id
    }

    /** Değişiklik yazıldı: yayındaki haftada "bildirilmemiş değişiklik" işareti konur. */
    fun markChanged(week: ResultRow, now: Instant) {
        val published = week[LessonPlanWeeks.status] == LessonPlanStatus.PUBLISHED.name
        LessonPlanWeeks.update({ LessonPlanWeeks.id eq week[LessonPlanWeeks.id] }) {
            if (published) it[hasChanges] = true
            it[updatedAt] = now
        }
    }

    /**
     * Velilere bildirim gider mi: hafta bitmişse hayır; ilk yayında evet; değişiklik bildiriminde son bildirimden bu
     * yana en az [LessonPlanRules.NOTIFY_INTERVAL_MINUTES] dakika geçtiyse evet.
     */
    fun shouldNotify(first: Boolean, weekStart: LocalDate, today: LocalDate, lastNotifiedAt: Instant?, now: Instant): Boolean {
        if (LessonPlanRules.weekEnd(weekStart) < today) return false
        if (first || lastNotifiedAt == null) return true
        return now - lastNotifiedAt >= LessonPlanRules.NOTIFY_INTERVAL_MINUTES.minutes
    }

    /** "21–25 Aralık", ay değişirse "29 Aralık – 2 Ocak". */
    fun rangeText(weekStart: LocalDate): String {
        val end = weekStart.plus(DatePeriod(days = LessonPlanRules.DAYS - 1))
        val endText = "${end.dayOfMonth} ${monthNames[end.monthNumber - 1]}"
        return if (end.month == weekStart.month) "${weekStart.dayOfMonth}–$endText"
        else "${weekStart.dayOfMonth} ${monthNames[weekStart.monthNumber - 1]} – $endText"
    }

    fun weekDto(ctx: UserContext, groupId: UUID, weekStart: LocalDate): LessonPlanWeekDto {
        val week = weekRow(groupId, weekStart)
        val guardian = ctx.principal.role == Role.GUARDIAN
        val status = week?.get(LessonPlanWeeks.status)?.let { LessonPlanStatus.valueOf(it) }
        // Veli taslağı görmez: hafta hiç açılmamış gibi döner.
        if (week == null || (guardian && status != LessonPlanStatus.PUBLISHED)) {
            return LessonPlanWeekDto(groupId.toString(), weekStart, canEdit = canEdit(ctx, groupId))
        }
        return LessonPlanWeekDto(
            groupId = groupId.toString(),
            weekStart = weekStart,
            status = status,
            publishedAt = week[LessonPlanWeeks.publishedAt],
            lastNotifiedAt = if (guardian) null else week[LessonPlanWeeks.lastNotifiedAt],
            hasUnpublishedChanges = !guardian && week[LessonPlanWeeks.hasChanges],
            canEdit = canEdit(ctx, groupId),
            entries = entryRows(week[LessonPlanWeeks.id]).map { it.toLessonEntryDto() },
        )
    }

    private fun ResultRow.toLessonEntryDto() = LessonEntryDto(
        id = this[LessonPlanEntries.id].toString(),
        day = this[LessonPlanEntries.day],
        startTime = this[LessonPlanEntries.startTime],
        endTime = this[LessonPlanEntries.endTime],
        area = LessonArea.valueOf(this[LessonPlanEntries.area]),
        title = this[LessonPlanEntries.title],
        description = this[LessonPlanEntries.description],
    )
}
