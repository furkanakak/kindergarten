package app.kres.server.db

import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.kotlin.datetime.date
import org.jetbrains.exposed.sql.kotlin.datetime.timestamp

// ---------- V27: ödev takibi (bkz. db/migration/V27__homework.sql) ----------

object Homework : Table("homework") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val groupId = uuid("group_id")
    val title = text("title")
    val description = text("description")
    val dueDate = date("due_date").nullable()
    val wholeClass = bool("whole_class")
    val createdBy = uuid("created_by").nullable()
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object HomeworkTargets : Table("homework_targets") {
    val homeworkId = uuid("homework_id")
    val participantId = uuid("participant_id")
    override val primaryKey = PrimaryKey(homeworkId, participantId)
}

object HomeworkPhotos : Table("homework_photos") {
    val id = uuid("id")
    val homeworkId = uuid("homework_id")
    val storageKey = text("storage_key")
    val contentType = text("content_type")
    val sizeBytes = long("size_bytes")
    val ready = bool("ready")
    val createdBy = uuid("created_by").nullable()
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object HomeworkCompletions : Table("homework_completions") {
    val id = uuid("id")
    val homeworkId = uuid("homework_id")
    val participantId = uuid("participant_id")
    val doneBy = uuid("done_by").nullable()
    val doneAt = timestamp("done_at")
    val photoKey = text("photo_key").nullable()
    val pendingPhotoKey = text("pending_photo_key").nullable()
    val pendingPhotoSize = long("pending_photo_size").nullable()
    override val primaryKey = PrimaryKey(id)
}
