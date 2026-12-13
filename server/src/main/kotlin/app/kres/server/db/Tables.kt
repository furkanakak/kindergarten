package app.kres.server.db

import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.kotlin.datetime.date
import org.jetbrains.exposed.sql.kotlin.datetime.timestamp

// Exposed tanımları V1__init.sql ile birebir aynıdır. Şema Flyway ile yönetilir; Exposed şema OLUŞTURMAZ.
// Zaman damgaları UTC saklanır (JVM varsayılan saat dilimi açılışta UTC yapılır).

object Organizations : Table("organizations") {
    val id = uuid("id")
    val name = text("name")
    val kind = text("kind")
    val timezone = text("timezone")
    val city = text("city").nullable()
    val brandColor = text("brand_color")
    val logoKey = text("logo_key").nullable()
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object OrganizationFeatures : Table("organization_features") {
    val orgId = uuid("org_id")
    val feature = text("feature")
    override val primaryKey = PrimaryKey(orgId, feature)
}

object Groups : Table("groups") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val name = text("name")
    val ageRange = text("age_range").nullable()
    val color = text("color").nullable()
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object Users : Table("users") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val role = text("role")
    val displayName = text("display_name")
    val email = text("email").nullable()
    val phone = text("phone").nullable()
    val passwordHash = text("password_hash").nullable()
    val active = bool("active")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object UserPermissions : Table("user_permissions") {
    val userId = uuid("user_id")
    val permission = text("permission")
    override val primaryKey = PrimaryKey(userId, permission)
}

object StaffGroups : Table("staff_groups") {
    val userId = uuid("user_id")
    val groupId = uuid("group_id")
    override val primaryKey = PrimaryKey(userId, groupId)
}

object Participants : Table("participants") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val groupId = uuid("group_id")
    val firstName = text("first_name")
    val lastName = text("last_name")
    val birthDate = date("birth_date").nullable()
    val allergies = text("allergies").nullable()
    val notes = text("notes").nullable()
    val photoKey = text("photo_key").nullable()
    val active = bool("active")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object Guardianships : Table("guardianships") {
    val userId = uuid("user_id")
    val participantId = uuid("participant_id")
    val relation = text("relation")
    override val primaryKey = PrimaryKey(userId, participantId)
}

object Invites : Table("invites") {
    val code = text("code")
    val orgId = uuid("org_id")
    val participantId = uuid("participant_id")
    val relation = text("relation")
    val createdBy = uuid("created_by")
    val createdAt = timestamp("created_at")
    val expiresAt = timestamp("expires_at")
    val usedAt = timestamp("used_at").nullable()
    val usedBy = uuid("used_by").nullable()
    override val primaryKey = PrimaryKey(code)
}

object Attendance : Table("attendance") {
    val participantId = uuid("participant_id")
    val day = date("day")
    val status = text("status")
    val checkInAt = timestamp("check_in_at").nullable()
    val note = text("note").nullable()
    val guardianNote = text("guardian_note").nullable()
    val recordedBy = uuid("recorded_by").nullable()
    val updatedAt = timestamp("updated_at")
    override val primaryKey = PrimaryKey(participantId, day)
}

object DailyReports : Table("daily_reports") {
    val participantId = uuid("participant_id")
    val day = date("day")
    val breakfast = text("breakfast").nullable()
    val lunch = text("lunch").nullable()
    val snack = text("snack").nullable()
    val napMinutes = integer("nap_minutes").nullable()
    val mood = text("mood").nullable()
    val note = text("note").nullable()
    val updatedBy = uuid("updated_by").nullable()
    val updatedAt = timestamp("updated_at")
    override val primaryKey = PrimaryKey(participantId, day)
}

object Medications : Table("medications") {
    val id = uuid("id")
    val participantId = uuid("participant_id")
    val name = text("name")
    val dosage = text("dosage")
    val instructions = text("instructions").nullable()
    val timeOfDay = text("time_of_day")
    val startDate = date("start_date")
    val endDate = date("end_date")
    val createdBy = uuid("created_by")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object MedicationDoses : Table("medication_doses") {
    val medicationId = uuid("medication_id")
    val day = date("day")
    val givenAt = timestamp("given_at")
    val givenBy = uuid("given_by")
    val note = text("note").nullable()
    override val primaryKey = PrimaryKey(medicationId, day)
}

object Media : Table("media") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val groupId = uuid("group_id")
    val kind = text("kind")
    val storageKey = text("storage_key")
    val contentType = text("content_type")
    val sizeBytes = long("size_bytes")
    val caption = text("caption").nullable()
    val status = text("status")
    val uploadedBy = uuid("uploaded_by")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object MediaTags : Table("media_tags") {
    val mediaId = uuid("media_id")
    val participantId = uuid("participant_id")
    override val primaryKey = PrimaryKey(mediaId, participantId)
}

object Announcements : Table("announcements") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val groupId = uuid("group_id").nullable()
    val title = text("title")
    val body = text("body")
    val createdBy = uuid("created_by")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object Events : Table("events") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val groupId = uuid("group_id").nullable()
    val title = text("title")
    val description = text("description")
    val startsAt = timestamp("starts_at")
    val endsAt = timestamp("ends_at").nullable()
    val location = text("location").nullable()
    val requiresConsent = bool("requires_consent")
    val createdBy = uuid("created_by")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object EventConsents : Table("event_consents") {
    val eventId = uuid("event_id")
    val participantId = uuid("participant_id")
    val decision = text("decision")
    val decidedBy = uuid("decided_by")
    val decidedAt = timestamp("decided_at")
    override val primaryKey = PrimaryKey(eventId, participantId)
}

object MenuDays : Table("menu_days") {
    val orgId = uuid("org_id")
    val day = date("day")
    val breakfast = text("breakfast")
    val lunch = text("lunch")
    val snack = text("snack")
    override val primaryKey = PrimaryKey(orgId, day)
}

object Handovers : Table("handovers") {
    val id = uuid("id")
    val participantId = uuid("participant_id")
    val day = date("day")
    val type = text("type")
    val at = timestamp("at")
    val personName = text("person_name").nullable()
    val relation = text("relation").nullable()
    val note = text("note").nullable()
    val recordedBy = uuid("recorded_by")
    override val primaryKey = PrimaryKey(id)
}

object Polls : Table("polls") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val groupId = uuid("group_id").nullable()
    val question = text("question")
    val multipleChoice = bool("multiple_choice")
    val closesAt = timestamp("closes_at").nullable()
    val createdBy = uuid("created_by")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object PollOptions : Table("poll_options") {
    val id = uuid("id")
    val pollId = uuid("poll_id")
    val text = text("text")
    val position = integer("position")
    override val primaryKey = PrimaryKey(id)
}

object PollVotes : Table("poll_votes") {
    val pollId = uuid("poll_id")
    val optionId = uuid("option_id")
    val userId = uuid("user_id")
    val votedAt = timestamp("voted_at")
    override val primaryKey = PrimaryKey(optionId, userId)
}

object Threads : Table("threads") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val participantId = uuid("participant_id")
    val guardianId = uuid("guardian_id")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object Messages : Table("messages") {
    val id = uuid("id")
    val threadId = uuid("thread_id")
    val senderId = uuid("sender_id")
    val body = text("body")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object ThreadReads : Table("thread_reads") {
    val threadId = uuid("thread_id")
    val userId = uuid("user_id")
    val lastReadAt = timestamp("last_read_at")
    override val primaryKey = PrimaryKey(threadId, userId)
}

object FeePeriods : Table("fee_periods") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val name = text("name")
    val amountKurus = long("amount_kurus")
    val dueDate = date("due_date")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object FeeCharges : Table("fee_charges") {
    val id = uuid("id")
    val periodId = uuid("period_id")
    val participantId = uuid("participant_id")
    val amountKurus = long("amount_kurus")
    val paidAt = timestamp("paid_at").nullable()
    val paymentNote = text("payment_note").nullable()
    val recordedBy = uuid("recorded_by").nullable()
    val lastReminderAt = timestamp("last_reminder_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

object MessageTemplates : Table("message_templates") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val title = text("title")
    val body = text("body")
    override val primaryKey = PrimaryKey(id)
}

object Notifications : Table("notifications") {
    val id = uuid("id")
    val userId = uuid("user_id")
    val type = text("type")
    val title = text("title")
    val body = text("body")
    val data = text("data")
    val createdAt = timestamp("created_at")
    val readAt = timestamp("read_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

object DeviceTokens : Table("device_tokens") {
    val token = text("token")
    val userId = uuid("user_id")
    val platform = text("platform")
    val updatedAt = timestamp("updated_at")
    override val primaryKey = PrimaryKey(token)
}

object LegalDocuments : Table("legal_documents") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val kind = text("kind")
    val purpose = text("purpose")
    val version = integer("version")
    val title = text("title")
    val body = text("body")
    val publishedBy = uuid("published_by").nullable()
    val publishedAt = timestamp("published_at")
    override val primaryKey = PrimaryKey(id)
}

object ConsentDecisions : Table("consent_decisions") {
    val id = uuid("id")
    val documentId = uuid("document_id")
    val userId = uuid("user_id")
    val accepted = bool("accepted")
    val decidedAt = timestamp("decided_at")
    val userAgent = text("user_agent").nullable()
    override val primaryKey = PrimaryKey(id)
}
