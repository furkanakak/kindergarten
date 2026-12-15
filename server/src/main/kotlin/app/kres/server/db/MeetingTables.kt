package app.kres.server.db

import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.kotlin.datetime.timestamp

// Görüşme defteri tabloları (V29__meetings.sql ile birebir).

object Meetings : Table("meetings") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val participantId = uuid("participant_id")
    val status = text("status")
    val topic = text("topic")
    val requestNote = text("request_note").nullable()
    val requestedBy = uuid("requested_by").nullable()
    val createdBy = uuid("created_by").nullable()
    val handledBy = uuid("handled_by").nullable()
    val startsAt = timestamp("starts_at").nullable()
    val endsAt = timestamp("ends_at").nullable()
    val location = text("location").nullable()
    val closedReason = text("closed_reason").nullable()
    val closedBy = uuid("closed_by").nullable()
    val heldAt = timestamp("held_at").nullable()
    val attendees = text("attendees").nullable()
    val notes = text("notes").nullable()
    val decisions = text("decisions").nullable()
    val recordedBy = uuid("recorded_by").nullable()
    val recordedAt = timestamp("recorded_at").nullable()
    val summary = text("summary").nullable()
    val summarySharedAt = timestamp("summary_shared_at").nullable()
    val createdAt = timestamp("created_at")
    val updatedAt = timestamp("updated_at")
    override val primaryKey = PrimaryKey(id)
}

object MeetingSlots : Table("meeting_slots") {
    val id = uuid("id")
    val meetingId = uuid("meeting_id")
    val position = integer("position")
    val startsAt = timestamp("starts_at")
    val endsAt = timestamp("ends_at")
    override val primaryKey = PrimaryKey(id)
}

object MeetingFollowUps : Table("meeting_follow_ups") {
    val id = uuid("id")
    val meetingId = uuid("meeting_id")
    val participantId = uuid("participant_id")
    val position = integer("position")
    val text = text("text")
    val doneAt = timestamp("done_at").nullable()
    val doneBy = uuid("done_by").nullable()
    val doneInMeetingId = uuid("done_in_meeting_id").nullable()
    val createdBy = uuid("created_by").nullable()
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}
