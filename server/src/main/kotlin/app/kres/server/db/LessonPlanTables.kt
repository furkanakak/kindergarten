package app.kres.server.db

import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.kotlin.datetime.date
import org.jetbrains.exposed.sql.kotlin.datetime.timestamp

// Ders programı tabloları (V31__lesson_plans.sql ile birebir).

object LessonPlanWeeks : Table("lesson_plan_weeks") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val groupId = uuid("group_id")
    val weekStart = date("week_start")
    val status = text("status")
    val publishedAt = timestamp("published_at").nullable()
    val hasChanges = bool("has_changes")
    val lastNotifiedAt = timestamp("last_notified_at").nullable()
    val createdBy = uuid("created_by").nullable()
    val createdAt = timestamp("created_at")
    val updatedAt = timestamp("updated_at")
    override val primaryKey = PrimaryKey(id)
}

object LessonPlanEntries : Table("lesson_plan_entries") {
    val id = uuid("id")
    val weekId = uuid("week_id")
    val day = date("day")
    val startTime = text("start_time")
    val endTime = text("end_time").nullable()
    val area = text("area")
    val title = text("title")
    val description = text("description").nullable()
    val createdBy = uuid("created_by").nullable()
    val createdAt = timestamp("created_at")
    val updatedAt = timestamp("updated_at")
    override val primaryKey = PrimaryKey(id)
}
