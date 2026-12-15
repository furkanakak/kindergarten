package app.kres.server.core

import app.kres.server.db.*
import app.kres.server.storage.StorageKeys
import app.kres.shared.model.OrganizationExportDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inSubQuery
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.time.Duration.Companion.seconds

/**
 * Kurumun bütün verisini tek ZIP olarak dışa aktarır (KVKK: veri taşınabilirliği; kurum ayrılırken).
 *
 * ```
 * kurum-verisi.zip
 * ├── BENIOKU.txt
 * ├── kayitlar/<tablo>.json   her tablo bir JSON dizisi, sütun adları veritabanındaki gibi
 * └── dosyalar/<depolama anahtarı>   fotoğraf, video, çocuk fotoğrafları, logo
 * ```
 *
 * Şifre özetleri, oturumlar, cihaz token'ları ve davet kodları gibi güvenlik bilgileri dışarıda kalır.
 * ZIP önce geçici dosyaya yazılır, sonra depolamaya yüklenir (bellek kurumun büyüklüğüyle şişmez);
 * kullanıcıya süreli indirme linki döner.
 */
object OrganizationExport {

    /**
     * Bir tablonun hangi satırlarının bu kuruma ait olduğu. [anonymousPoll] verilirse anonim anketlere ait satırlarda
     * kişi sütunu ([voter]) boş yazılır: anonim ankette kimin neye oy verdiği dışa aktarımda da görünmez.
     */
    private class Part(
        val table: Table,
        val anonymousPoll: Column<UUID>? = null,
        val voter: Column<UUID>? = null,
        val rows: (UUID) -> Op<Boolean>,
    )

    private fun users(orgId: UUID) = Users.select(Users.id).where { Users.orgId eq orgId }
    private fun participants(orgId: UUID) = Participants.select(Participants.id).where { Participants.orgId eq orgId }

    private val parts: List<Part> = listOf(
        Part(Organizations) { Organizations.id eq it },
        Part(OrganizationFeatures) { OrganizationFeatures.orgId eq it },
        Part(Groups) { Groups.orgId eq it },
        Part(Users) { Users.orgId eq it },
        Part(UserPermissions) { UserPermissions.userId inSubQuery users(it) },
        Part(UserModules) { UserModules.userId inSubQuery users(it) },
        Part(StaffGroups) { StaffGroups.userId inSubQuery users(it) },
        Part(Participants) { Participants.orgId eq it },
        Part(Guardianships) { Guardianships.participantId inSubQuery participants(it) },
        Part(EndedGuardianships) { EndedGuardianships.participantId inSubQuery participants(it) },
        Part(Invites) { Invites.orgId eq it },
        Part(InviteChildren) { InviteChildren.participantId inSubQuery participants(it) },
        Part(Attendance) { Attendance.participantId inSubQuery participants(it) },
        Part(DailyReports) { DailyReports.participantId inSubQuery participants(it) },
        Part(Medications) { Medications.participantId inSubQuery participants(it) },
        Part(MedicationDoses) { org ->
            MedicationDoses.medicationId inSubQuery Medications.select(Medications.id).where { Medications.participantId inSubQuery participants(org) }
        },
        Part(Vaccinations) { Vaccinations.participantId inSubQuery participants(it) },
        Part(Handovers) { Handovers.participantId inSubQuery participants(it) },
        Part(TransportRoutes) { TransportRoutes.orgId eq it },
        Part(RouteDrivers) { RouteDrivers.userId inSubQuery users(it) },
        Part(RouteStops) { RouteStops.participantId inSubQuery participants(it) },
        Part(HealthCards) { HealthCards.participantId inSubQuery participants(it) },
        Part(HealthAllergies) { HealthAllergies.participantId inSubQuery participants(it) },
        Part(HealthConditions) { HealthConditions.participantId inSubQuery participants(it) },
        Part(EmergencyContacts) { EmergencyContacts.participantId inSubQuery participants(it) },
        Part(PickupPeople) { PickupPeople.participantId inSubQuery participants(it) },
        Part(PickupPlans) { PickupPlans.participantId inSubQuery participants(it) },
        Part(SleepRecords) { SleepRecords.participantId inSubQuery participants(it) },
        Part(PreRegistrations) { PreRegistrations.orgId eq it },
        Part(Posts) { Posts.orgId eq it },
        Part(PostGroups) { org -> PostGroups.postId inSubQuery Posts.select(Posts.id).where { Posts.orgId eq org } },
        Part(Media) { Media.orgId eq it },
        Part(MediaTags) { MediaTags.participantId inSubQuery participants(it) },
        Part(Announcements) { Announcements.orgId eq it },
        Part(AnnouncementReads) { AnnouncementReads.userId inSubQuery users(it) },
        Part(Events) { Events.orgId eq it },
        Part(EventConsents) { EventConsents.participantId inSubQuery participants(it) },
        Part(MenuDays) { MenuDays.orgId eq it },
        Part(LessonPlanWeeks) { LessonPlanWeeks.orgId eq it },
        Part(LessonPlanEntries) { org -> LessonPlanEntries.weekId inSubQuery LessonPlanWeeks.select(LessonPlanWeeks.id).where { LessonPlanWeeks.orgId eq org } },
        Part(Polls) { Polls.orgId eq it },
        Part(PollOptions) { org -> PollOptions.pollId inSubQuery Polls.select(Polls.id).where { Polls.orgId eq org } },
        Part(PollVotes, PollVotes.pollId, PollVotes.userId) { PollVotes.userId inSubQuery users(it) },
        Part(PollComments, PollComments.pollId, PollComments.userId) { PollComments.userId inSubQuery users(it) },
        Part(Bulletins) { Bulletins.orgId eq it },
        Part(Documents) { Documents.orgId eq it },
        Part(ApprovalRequests) { ApprovalRequests.orgId eq it },
        Part(ApprovalResponses) { ApprovalResponses.participantId inSubQuery participants(it) },
        Part(NotificationPreferences) { NotificationPreferences.userId inSubQuery users(it) },
        Part(SyncOps) { SyncOps.userId inSubQuery users(it) },
        Part(ComposeLog) { ComposeLog.orgId eq it },
        Part(Threads) { Threads.orgId eq it },
        Part(Messages) { org -> Messages.threadId inSubQuery Threads.select(Threads.id).where { Threads.orgId eq org } },
        Part(ThreadReads) { ThreadReads.userId inSubQuery users(it) },
        Part(FeePeriods) { FeePeriods.orgId eq it },
        Part(FeeCharges) { FeeCharges.participantId inSubQuery participants(it) },
        Part(FeePayments) { FeePayments.chargeId inSubQuery FeeCharges.select(FeeCharges.id).where { FeeCharges.participantId inSubQuery participants(it) } },
        Part(FeePlans) { FeePlans.participantId inSubQuery participants(it) },
        Part(DevelopmentAssessments) { DevelopmentAssessments.participantId inSubQuery participants(it) },
        Part(DevelopmentItems) { DevelopmentItems.assessmentId inSubQuery DevelopmentAssessments.select(DevelopmentAssessments.id).where { DevelopmentAssessments.participantId inSubQuery participants(it) } },
        Part(MessageTemplates) { MessageTemplates.orgId eq it },
        Part(Meetings) { Meetings.orgId eq it },
        Part(MeetingSlots) { org -> MeetingSlots.meetingId inSubQuery Meetings.select(Meetings.id).where { Meetings.orgId eq org } },
        Part(MeetingFollowUps) { MeetingFollowUps.participantId inSubQuery participants(it) },
        Part(Notifications) { Notifications.userId inSubQuery users(it) },
        Part(LegalDocuments) { LegalDocuments.orgId eq it },
        Part(ConsentDecisions) { ConsentDecisions.userId inSubQuery users(it) },
        Part(StaffAccessLog) { StaffAccessLog.orgId eq it },
        Part(RecordAudit) { RecordAudit.orgId eq it },
        Part(Homework) { Homework.orgId eq it },
        Part(HomeworkTargets) { HomeworkTargets.participantId inSubQuery participants(it) },
        Part(HomeworkPhotos) { org -> HomeworkPhotos.homeworkId inSubQuery Homework.select(Homework.id).where { Homework.orgId eq org } },
        Part(HomeworkCompletions) { HomeworkCompletions.participantId inSubQuery participants(it) },
    )

    /** ZIP'e giren tablolar. */
    val exportedTables: Set<String> get() = parts.map { it.table.tableName }.toSet()

    /**
     * Kuruma ya da kişiye bağlı olup bilerek dışarıda bırakılan tablolar ve nedeni. Yeni bir tablo eklenince
     * ya [parts]'a ya buraya yazılır; ikisinde de yoksa test (KvkkAccessTest) düşer: hiçbir tablo unutulmaz.
     */
    val excludedTables: Map<String, String> = mapOf(
        "auth_sessions" to "güvenlik: oturumlar",
        "password_tokens" to "güvenlik: şifre linkleri",
        "device_tokens" to "güvenlik: cihaz token'ları",
        "organization_notices" to "iç kayıt: gönderilmiş uyarıların tekrarını önler",
        "organization_deletions" to "platform kaydı: silme belgesi",
        "organization_notes" to "platform ekibinin iç notları",
        "organization_feature_overrides" to "platform ayarı: paket dışı modüller",
        "platform_payments" to "platformun kendi ödeme takibi (kurum adıyla platformda kalır)",
        "platform_audit_log" to "platform değişiklik kaydı",
        "platform_announcements" to "platform duyurusu",
        "image_uploads" to "geçici kayıt: tamamlanmamış görsel yüklemesi, 24 saatte silinir",
    )

    /** Dışa aktarılmayan sütunlar: güvenlik bilgisi. */
    private val SECRET_COLUMNS = setOf("password_hash", "token_hash", "code")

    suspend fun build(s: Services, orgId: UUID): OrganizationExportDto {
        val tables = dbQuery { parts.associate { part -> part.table.tableName to rowsOf(part, orgId) } }
        val keys = dbQuery { fileKeys(orgId) }
        val now = s.clock.now()
        val temp = Files.createTempFile("kurum-verisi-", ".zip")
        try {
            val mediaFiles = writeZip(s, temp, tables, keys, now)
            val key = StorageKeys.export(orgId.toString(), now.epochSeconds.toString())
            s.storage.putFile(key, temp, "application/zip")
            return OrganizationExportDto(
                url = s.storage.presignDownload(key),
                expiresAt = now + s.config.storage.urlTtlSeconds.seconds,
                sizeBytes = withContext(Dispatchers.IO) { Files.size(temp) },
                tables = tables.size,
                mediaFiles = mediaFiles,
            )
        } finally {
            withContext(Dispatchers.IO) { Files.deleteIfExists(temp) }
        }
    }

    /** Tek bir tablonun dışa aktarılacak satırları (ZIP'e yazılanla aynı); testler için. */
    internal fun tableRows(tableName: String, orgId: UUID): JsonArray = rowsOf(parts.single { it.table.tableName == tableName }, orgId)

    private fun rowsOf(part: Part, orgId: UUID): JsonArray {
        val columns = part.table.columns.filter { it.name !in SECRET_COLUMNS }
        val anonymous = if (part.anonymousPoll == null) emptySet()
        else Polls.select(Polls.id).where { (Polls.orgId eq orgId) and (Polls.anonymous eq true) }.map { it[Polls.id] }.toSet()
        return JsonArray(
            part.table.selectAll().where { part.rows(orgId) }.map { row ->
                val hideVoter = part.anonymousPoll != null && row[part.anonymousPoll] in anonymous
                JsonObject(columns.associate { column -> column.name to if (hideVoter && column == part.voter) JsonNull else json(row[column]) })
            },
        )
    }

    private fun json(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is Boolean -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        else -> JsonPrimitive(value.toString())
    }

    /** Kuruma ait bütün dosyalar: medya, belgeler, çocuk fotoğrafları, logo. */
    private fun fileKeys(orgId: UUID): List<String> =
        Media.select(Media.storageKey).where { Media.orgId eq orgId }.map { it[Media.storageKey] } +
            Documents.select(Documents.storageKey).where { (Documents.orgId eq orgId) and (Documents.status eq "READY") }.map { it[Documents.storageKey] } +
            Media.select(Media.thumbnailKey).where { Media.orgId eq orgId }.mapNotNull { it[Media.thumbnailKey] } +
            Events.select(Events.coverKey).where { Events.orgId eq orgId }.mapNotNull { it[Events.coverKey] } +
            Users.select(Users.photoKey).where { Users.orgId eq orgId }.mapNotNull { it[Users.photoKey] } +
            Participants.select(Participants.photoKey).where { Participants.orgId eq orgId }.mapNotNull { it[Participants.photoKey] } +
            Organizations.select(Organizations.logoKey).where { Organizations.id eq orgId }.mapNotNull { it[Organizations.logoKey] } +
            app.kres.server.features.HomeworkData.exportKeys(orgId)

    private suspend fun writeZip(s: Services, target: Path, tables: Map<String, JsonArray>, keys: List<String>, now: Instant): Int {
        var files = 0
        withContext(Dispatchers.IO) {
            ZipOutputStream(Files.newOutputStream(target)).use { zip ->
                fun entry(name: String, bytes: ByteArray) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(bytes)
                    zip.closeEntry()
                }
                entry("BENIOKU.txt", readme(now, tables).toByteArray())
                tables.forEach { (name, rows) -> entry("kayitlar/$name.json", ApiJson.encodeToString(JsonArray.serializer(), rows).toByteArray()) }
                for (key in keys.distinct()) {
                    // Dosya tek tek okunur; ZIP'e yazılınca bellekten çıkar.
                    val bytes = s.storage.get(key) ?: continue
                    entry("dosyalar/${key.removePrefix("org/").substringAfter('/')}", bytes)
                    files++
                }
            }
        }
        return files
    }

    private fun readme(now: Instant, tables: Map<String, JsonArray>) = buildString {
        appendLine("Kurum verisi dışa aktarımı")
        appendLine("Hazırlandı: $now (UTC)")
        appendLine()
        appendLine("kayitlar/ klasöründe her tablo bir JSON dizisidir; sütun adları veritabanındaki gibidir.")
        appendLine("Kayıtlar birbirine kimliklerle (id, participant_id, user_id ...) bağlıdır.")
        appendLine("dosyalar/ klasöründe fotoğraf, video, çocuk fotoğrafları ve logo vardır; media.json içindeki")
        appendLine("storage_key sütunu dosyanın adını verir.")
        appendLine("Şifreler, oturumlar ve davet kodları güvenlik nedeniyle dışarıda bırakılmıştır.")
        appendLine()
        tables.forEach { (name, rows) -> appendLine("$name: ${rows.size} kayıt") }
    }
}
