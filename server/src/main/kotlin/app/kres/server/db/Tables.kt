package app.kres.server.db

import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.kotlin.datetime.date
import org.jetbrains.exposed.sql.kotlin.datetime.timestamp

// Exposed tanımları db/migration altındaki SQL dosyalarıyla birebir aynıdır. Şema Flyway ile yönetilir; Exposed şema OLUŞTURMAZ.
// Zaman damgaları UTC saklanır (JVM varsayılan saat dilimi açılışta UTC yapılır).

object Organizations : Table("organizations") {
    val id = uuid("id")
    val name = text("name")
    val kind = text("kind")
    val timezone = text("timezone")
    val city = text("city").nullable()
    val logoKey = text("logo_key").nullable()
    val slug = text("slug").nullable()
    val brandVersion = integer("brand_version").default(1)
    // Eski renk sütunları (brand_color, palette_id, brand_palette, palette_auto, logo_color) tabloda kalır ama
    // kullanılmaz: renk kuruma göre değişmez (sabit Şeker Bulut paleti). Hepsinin varsayılanı ya da null'ı vardır.
    val createdAt = timestamp("created_at")
    val status = text("status")
    val planId = uuid("plan_id").nullable()
    val trialEndsAt = date("trial_ends_at").nullable()
    val paidUntil = date("paid_until").nullable()
    /** BillingPeriod: MONTHLY / YEARLY. */
    val billingPeriod = text("billing_period").default("MONTHLY")
    /** Ödeme dönemlerinin hesaplandığı başlangıç (deneme bitişinin ertesi günü; dönem değişince yeni sınır). */
    val billingStartsOn = date("billing_starts_on")
    val closedAt = timestamp("closed_at").nullable()
    val closedReason = text("closed_reason").nullable()
    /** Kapatılan kurumun verilerinin kalıcı silineceği an. */
    val deletionDueAt = timestamp("deletion_due_at").nullable()
    val teacherHealthOwnClass = bool("teacher_health_own_class")
    override val primaryKey = PrimaryKey(id)
}

/** Gönderilmiş yaşam döngüsü uyarıları (tekrar gönderilmesin diye). */
object OrganizationNotices : Table("organization_notices") {
    val orgId = uuid("org_id")
    val kind = text("kind")
    val ref = text("ref")
    val sentAt = timestamp("sent_at")
    override val primaryKey = PrimaryKey(orgId, kind, ref)
}

/** KVKK silme kaydı; kurum satırından bağımsız, silmeden sonra da kalır. */
object OrganizationDeletions : Table("organization_deletions") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val orgName = text("org_name")
    val mode = text("mode")
    val closedAt = timestamp("closed_at").nullable()
    val closedReason = text("closed_reason").nullable()
    val deletedBy = uuid("deleted_by").nullable()
    val deletedByName = text("deleted_by_name")
    val deletedAt = timestamp("deleted_at")
    val summary = text("summary")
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

/** Kişinin giriş kimliği; hiçbir kuruma ait değildir (bkz. V15). */
object Accounts : Table("accounts") {
    val id = uuid("id")
    val displayName = text("display_name")
    val email = text("email").nullable()
    val phone = text("phone").nullable()
    /** [phone] bu hesabın sahibine gelen SMS koduyla doğrulandı mı (davet kabulü ya da numara değiştirme). */
    val phoneVerifiedAt = timestamp("phone_verified_at").nullable()
    val passwordHash = text("password_hash").nullable()
    val createdAt = timestamp("created_at")
    val lastLoginAt = timestamp("last_login_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

/** Bir hesabın bir kurumdaki üyeliği (bağlam): veli ya da personel. Kurum içi bütün yetkiler buna bağlıdır. */
object Users : Table("users") {
    val id = uuid("id")
    val accountId = uuid("account_id")
    val orgId = uuid("org_id")
    val role = text("role")
    val displayName = text("display_name")
    val email = text("email").nullable()
    val phone = text("phone").nullable()
    val photoKey = text("photo_key").nullable()
    val active = bool("active")
    val createdAt = timestamp("created_at")
    val lastLoginAt = timestamp("last_login_at").nullable()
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
    val notes = text("notes").nullable()
    val photoKey = text("photo_key").nullable()
    val active = bool("active")
    val createdAt = timestamp("created_at")
    val deletedAt = timestamp("deleted_at").nullable()
    val deletedBy = uuid("deleted_by").nullable()
    val activeBeforeDelete = bool("active_before_delete").nullable()
    override val primaryKey = PrimaryKey(id)
}

object Guardianships : Table("guardianships") {
    val userId = uuid("user_id")
    val participantId = uuid("participant_id")
    val relation = text("relation")
    override val primaryKey = PrimaryKey(userId, participantId)
}

/** Çocuktan ayrılmış veli bağlantıları (geçmiş; yeniden bağlanabilir). */
object EndedGuardianships : Table("guardianships_ended") {
    val userId = uuid("user_id")
    val participantId = uuid("participant_id")
    val relation = text("relation")
    val endedAt = timestamp("ended_at")
    val endedBy = uuid("ended_by").nullable()
    val reason = text("reason").nullable()
    override val primaryKey = PrimaryKey(userId, participantId)
}

/**
 * Veli daveti: bir kurumda bir veli numarası için tek açık davet olur ve o velinin kurumdaki tüm çocuklarını kapsar
 * ([InviteChildren]). [targetUserId] doluysa veli kurumda zaten bağlıdır: davet uygulama içinden onaylanır.
 */
object Invites : Table("invites") {
    val code = text("code")
    val orgId = uuid("org_id")
    val createdBy = uuid("created_by")
    val createdAt = timestamp("created_at")
    val expiresAt = timestamp("expires_at")
    val usedAt = timestamp("used_at").nullable()
    val usedBy = uuid("used_by").nullable()
    /** Velinin numarası (+90...); kabulde bu numaraya kod gider. Eski davetlerde boş. */
    val phone = text("phone").nullable()
    val guardianName = text("guardian_name").nullable()
    val canceledAt = timestamp("canceled_at").nullable()
    val targetUserId = uuid("target_user_id").nullable()
    /** Veli profilinden yeniden davet: hesabı kapatılmış veli üyeliği (aynı hesapla kabulde üyelik yeniden açılır). */
    val guardianUserId = uuid("guardian_user_id").nullable()
    override val primaryKey = PrimaryKey(code)
}

/** Davetin kapsadığı çocuklar ve velinin her birine yakınlığı. */
object InviteChildren : Table("invite_children") {
    val code = text("code")
    val participantId = uuid("participant_id")
    val relation = text("relation")
    override val primaryKey = PrimaryKey(code, participantId)
}

/** Hesap düzeyindeki güvenlik kaydı: e-posta değişikliği isteği ve onayı (V24; adresler maskeli). */
object AccountAuditLog : Table("account_audit_log") {
    val id = uuid("id")
    val accountId = uuid("account_id")
    val action = text("action")
    val detail = text("detail").nullable()
    val actorUserId = uuid("actor_user_id").nullable()
    val at = timestamp("at")
    override val primaryKey = PrimaryKey(id)
}

/** SMS ve e-posta doğrulama kodları (bkz. PhoneCodes). */
object PhoneCodesTable : Table("phone_codes") {
    val id = uuid("id")
    val purpose = text("purpose")
    val subject = text("subject")
    val phone = text("phone")
    val codeHash = text("code_hash")
    val createdAt = timestamp("created_at")
    val expiresAt = timestamp("expires_at")
    val attempts = integer("attempts")
    val consumedAt = timestamp("consumed_at").nullable()
    override val primaryKey = PrimaryKey(id)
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
    val cancelledAt = timestamp("cancelled_at").nullable()
    val cancelledBy = uuid("cancelled_by").nullable()
    val cancelReason = text("cancel_reason").nullable()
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

/** Gönderi: bir ya da birden fazla medya, açıklama ve kitle ([PostGroups] ya da [wholeSchool]). */
object Posts : Table("posts") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val caption = text("caption").nullable()
    val wholeSchool = bool("whole_school")
    /** Eski (V39 öncesi) paylaşım: veliye yalnızca etiketli çocuğunun velisi olarak görünür. */
    val taggedOnly = bool("tagged_only").default(false)
    val status = text("status")
    val uploadedBy = uuid("uploaded_by")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object PostGroups : Table("post_groups") {
    val postId = uuid("post_id")
    val groupId = uuid("group_id")
    override val primaryKey = PrimaryKey(postId, groupId)
}

object Media : Table("media") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val postId = uuid("post_id")
    val position = integer("position")
    /** Eski (V39 öncesi) tek sınıflı medyada dolu; gönderinin kitlesi [PostGroups]'tadır. */
    val groupId = uuid("group_id").nullable()
    val kind = text("kind")
    val storageKey = text("storage_key")
    val thumbnailKey = text("thumbnail_key").nullable()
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

/** Velinin duyuruyu ilk gördüğü an (V21). Veli + duyuru başına tek kayıt. */
object AnnouncementReads : Table("announcement_reads") {
    val announcementId = uuid("announcement_id")
    val userId = uuid("user_id")
    val seenAt = timestamp("seen_at")
    override val primaryKey = PrimaryKey(announcementId, userId)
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
    val coverKey = text("cover_key").nullable()
    val coverPreset = text("cover_preset").nullable()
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
    /** Teslim alan veli (PICKED_UP). */
    val guardianUserId = uuid("guardian_user_id").nullable()
    /** Teslim alan yetkili kişi (PICKED_UP). */
    val pickupPersonId = uuid("pickup_person_id").nullable()
    val verified = bool("verified").nullable()
    override val primaryKey = PrimaryKey(id)
}

/** Velinin bugünkü teslim planı (çocuk + gün başına tek kayıt). */
object PickupPlans : Table("pickup_plans") {
    val participantId = uuid("participant_id")
    val day = date("day")
    val who = text("who")
    val personName = text("person_name").nullable()
    val relation = text("relation").nullable()
    val setBy = uuid("set_by")
    val setAt = timestamp("set_at")
    override val primaryKey = PrimaryKey(participantId, day)
}

object Polls : Table("polls") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val groupId = uuid("group_id").nullable()
    val question = text("question")
    val kind = text("kind")
    val allowComment = bool("allow_comment")
    val closesAt = timestamp("closes_at").nullable()
    val createdBy = uuid("created_by")
    val createdAt = timestamp("created_at")
    val anonymous = bool("anonymous")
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
    /** Personel ↔ personel birebir konuşmada boş. */
    val participantId = uuid("participant_id").nullable()
    /** Personel ↔ personel birebir konuşmada boş. */
    val guardianId = uuid("guardian_id").nullable()
    val createdAt = timestamp("created_at")
    /**
     * Çocuk konuşmasında: boşsa sınıf konuşması; doluysa o personelle veli arasında birebir (muhasebe, servis).
     * Personel ↔ personel konuşmasında çiftin küçük kimlikli tarafı.
     */
    val staffUserId = uuid("staff_user_id").nullable()
    /** Personel ↔ personel birebir konuşmada çiftin büyük kimlikli tarafı; çocuk konuşmasında boş. */
    val peerUserId = uuid("peer_user_id").nullable()
    /** Platform ↔ kurum yöneticisi konuşmasında mesajın alıcısı olan yönetici; diğer konuşmalarda boş. */
    val platformRecipientId = uuid("platform_recipient_id").nullable()
    /** Platform tarafının (ekip ortak kutusu) konuşmayı en son okuduğu an. */
    val platformReadAt = timestamp("platform_read_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

object Messages : Table("messages") {
    val id = uuid("id")
    val threadId = uuid("thread_id")
    /** Kurum kullanıcısı gönderdiyse dolu; platform mesajında boş ([platformSenderId] dolu). */
    val senderId = uuid("sender_id").nullable()
    /** Platform mesajını yazan platform çalışanı. */
    val platformSenderId = uuid("platform_sender_id").nullable()
    /** Karşı tarafın mesajı ilk gördüğü an (görüldü). */
    val seenAt = timestamp("seen_at").nullable()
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
    /** Aylık plandan üretilen dönemde ayın ilk günü; tek seferlik dönemde boş. */
    val month = date("month").nullable()
    override val primaryKey = PrimaryKey(id)
}

object FeeCharges : Table("fee_charges") {
    val id = uuid("id")
    val periodId = uuid("period_id")
    val participantId = uuid("participant_id")
    val amountKurus = long("amount_kurus")
    val dueDate = date("due_date")
    val lastReminderAt = timestamp("last_reminder_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

object MessageTemplates : Table("message_templates") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val title = text("title")
    val body = text("body")
    val category = text("category")
    val createdBy = uuid("created_by").nullable()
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
    /** Kaydedildiği andaki üyelik (bilgi amaçlı); bildirim hesaba gider (bkz. Notifier). */
    val userId = uuid("user_id").nullable()
    val accountId = uuid("account_id")
    val platform = text("platform")
    val updatedAt = timestamp("updated_at")
    /** Kaydı yapan oturum; oturum kapanınca token silinir, çıkış yapan cihaza bildirim gitmez. */
    val sessionId = uuid("session_id").nullable()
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

// ---------- V2: oturum, şifre linki, aşı ----------

object AuthSessions : Table("auth_sessions") {
    val id = uuid("id")
    val userId = uuid("user_id").nullable()
    val accountId = uuid("account_id").nullable()
    val platformUserId = uuid("platform_user_id").nullable()
    val createdAt = timestamp("created_at")
    val expiresAt = timestamp("expires_at")
    val revokedAt = timestamp("revoked_at").nullable()
    val userAgent = text("user_agent").nullable()
    override val primaryKey = PrimaryKey(id)
}

object PasswordTokens : Table("password_tokens") {
    val tokenHash = text("token_hash")
    val userId = uuid("user_id")
    val purpose = text("purpose")
    val createdAt = timestamp("created_at")
    val expiresAt = timestamp("expires_at")
    val usedAt = timestamp("used_at").nullable()
    val createdByUser = uuid("created_by_user").nullable()
    val createdByPlatform = uuid("created_by_platform").nullable()
    override val primaryKey = PrimaryKey(tokenHash)
}

object Vaccinations : Table("vaccinations") {
    val id = uuid("id")
    val participantId = uuid("participant_id")
    val vaccine = text("vaccine")
    val doseLabel = text("dose_label").nullable()
    val administeredOn = date("administered_on").nullable()
    val dueOn = date("due_on").nullable()
    val note = text("note").nullable()
    val createdBy = uuid("created_by")
    val createdAt = timestamp("created_at")
    val updatedAt = timestamp("updated_at")
    override val primaryKey = PrimaryKey(id)
}

// ---------- V2: Platform Yönetimi ----------

object PlatformUsers : Table("platform_users") {
    val id = uuid("id")
    val email = text("email")
    val displayName = text("display_name")
    val role = text("role")
    val passwordHash = text("password_hash")
    val active = bool("active")
    val createdAt = timestamp("created_at")
    val lastLoginAt = timestamp("last_login_at").nullable()
    override val primaryKey = PrimaryKey(id)
}

object Plans : Table("plans") {
    val id = uuid("id")
    val code = text("code")
    val name = text("name")
    val monthlyPriceKurus = long("monthly_price_kurus")
    val maxParticipants = integer("max_participants").nullable()
    val active = bool("active")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object PlanFeatures : Table("plan_features") {
    val planId = uuid("plan_id")
    val feature = text("feature")
    override val primaryKey = PrimaryKey(planId, feature)
}

object OrganizationFeatureOverrides : Table("organization_feature_overrides") {
    val orgId = uuid("org_id")
    val feature = text("feature")
    val enabled = bool("enabled")
    override val primaryKey = PrimaryKey(orgId, feature)
}

object OrganizationNotes : Table("organization_notes") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val body = text("body")
    val authorId = uuid("author_id")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

/** Kurumun platforma ödeme dönemleri (fatura değil; havale / EFT elle işaretlenir). */
object PlatformPayments : Table("platform_payments") {
    val id = uuid("id")
    /** Kurum silinince boşalır; kayıt kurum adıyla kalır. */
    val orgId = uuid("org_id").nullable()
    val orgName = text("org_name")
    val billingPeriod = text("billing_period")
    val periodStart = date("period_start")
    val periodEnd = date("period_end")
    val amountKurus = long("amount_kurus")
    val paidAt = timestamp("paid_at").nullable()
    val markedBy = uuid("marked_by").nullable()
    val note = text("note").nullable()
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

/** Tanıtım sitesinden gelen iletişim talepleri (Talepler / İletişim). Kurum bağı yoktur. */
object ContactRequests : Table("contact_requests") {
    val id = uuid("id")
    val name = text("name")
    val organizationName = text("organization_name").nullable()
    val phone = text("phone").nullable()
    val email = text("email").nullable()
    val message = text("message")
    val status = text("status")
    val createdAt = timestamp("created_at")
    val updatedAt = timestamp("updated_at").nullable()
    val updatedBy = uuid("updated_by").nullable()
    override val primaryKey = PrimaryKey(id)
}

object PlatformAuditLog : Table("platform_audit_log") {
    val id = uuid("id")
    /** Boşsa işlemi sistem yaptı (deneme bitişi, zamanlı silme). */
    val actorId = uuid("actor_id").nullable()
    val action = text("action")
    val orgId = uuid("org_id").nullable()
    /** Kurum silinse de kayıt okunabilsin diye adı. */
    val orgName = text("org_name").nullable()
    val summary = text("summary")
    val at = timestamp("at")
    override val primaryKey = PrimaryKey(id)
}

object StaffAccessLog : Table("staff_access_log") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val userId = uuid("user_id")
    val action = text("action")
    val detail = text("detail").nullable()
    val actorUserId = uuid("actor_user_id").nullable()
    val actorPlatformId = uuid("actor_platform_id").nullable()
    val actorName = text("actor_name")
    val reason = text("reason").nullable()
    val at = timestamp("at")
    override val primaryKey = PrimaryKey(id)
}

object Languages : Table("languages") {
    val code = text("code")
    val name = text("name")
    val rtl = bool("rtl").default(false)
    val enabled = bool("enabled").default(true)
    val version = integer("version").default(0)
    val updatedAt = timestamp("updated_at")
    override val primaryKey = PrimaryKey(code)
}

object TextOverrides : Table("text_overrides") {
    val locale = text("locale")
    val key = text("key")
    val value = text("value").nullable()
    val version = integer("version")
    val updatedAt = timestamp("updated_at")
    val updatedBy = uuid("updated_by").nullable()
    override val primaryKey = PrimaryKey(locale, key)
}

// ---------- V8: servis rotaları ----------

object TransportRoutes : Table("transport_routes") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val name = text("name")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object RouteDrivers : Table("route_drivers") {
    val routeId = uuid("route_id")
    val userId = uuid("user_id")
    override val primaryKey = PrimaryKey(routeId, userId)
}

object RouteStops : Table("route_stops") {
    val routeId = uuid("route_id")
    val participantId = uuid("participant_id")
    val position = integer("position")
    val stopName = text("stop_name").nullable()
    override val primaryKey = PrimaryKey(routeId, participantId)
}

// ---------- V9: sağlık kartı, teslim alacak kişiler, uyku, ön kayıt ----------

object HealthCards : Table("health_cards") {
    val participantId = uuid("participant_id")
    val bloodType = text("blood_type").nullable()
    val doctorName = text("doctor_name").nullable()
    val doctorPhone = text("doctor_phone").nullable()
    val updatedBy = uuid("updated_by").nullable()
    val updatedAt = timestamp("updated_at")
    override val primaryKey = PrimaryKey(participantId)
}

object HealthAllergies : Table("health_allergies") {
    val id = uuid("id")
    val participantId = uuid("participant_id")
    val position = integer("position")
    val name = text("name")
    val severity = text("severity")
    val reaction = text("reaction").nullable()
    override val primaryKey = PrimaryKey(id)
}

object HealthConditions : Table("health_conditions") {
    val id = uuid("id")
    val participantId = uuid("participant_id")
    val position = integer("position")
    val name = text("name")
    val note = text("note").nullable()
    override val primaryKey = PrimaryKey(id)
}

object EmergencyContacts : Table("emergency_contacts") {
    val id = uuid("id")
    val participantId = uuid("participant_id")
    val position = integer("position")
    val name = text("name")
    val relation = text("relation")
    val phone = text("phone")
    override val primaryKey = PrimaryKey(id)
}

object PickupPeople : Table("pickup_people") {
    val id = uuid("id")
    val participantId = uuid("participant_id")
    val name = text("name")
    val relation = text("relation")
    val phone = text("phone").nullable()
    val note = text("note").nullable()
    val active = bool("active")
    val createdBy = uuid("created_by")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object SleepRecords : Table("sleep_records") {
    val id = uuid("id")
    val participantId = uuid("participant_id")
    val day = date("day")
    val startedAt = timestamp("started_at")
    val endedAt = timestamp("ended_at").nullable()
    val note = text("note").nullable()
    val recordedBy = uuid("recorded_by")
    val updatedAt = timestamp("updated_at")
    override val primaryKey = PrimaryKey(id)
}

object PreRegistrations : Table("pre_registrations") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val status = text("status")
    val childFirstName = text("child_first_name")
    val childLastName = text("child_last_name")
    val childBirthDate = date("child_birth_date")
    val desiredGroupId = uuid("desired_group_id").nullable()
    val desiredStartDate = date("desired_start_date").nullable()
    val guardianName = text("guardian_name")
    val guardianRelation = text("guardian_relation")
    val guardianPhone = text("guardian_phone")
    val guardianEmail = text("guardian_email").nullable()
    val note = text("note").nullable()
    val privacyAcceptedAt = timestamp("privacy_accepted_at")
    val createdAt = timestamp("created_at")
    val decidedBy = uuid("decided_by").nullable()
    val decidedAt = timestamp("decided_at").nullable()
    val decisionNote = text("decision_note").nullable()
    val participantId = uuid("participant_id").nullable()
    val inviteCode = text("invite_code").nullable()
    override val primaryKey = PrimaryKey(id)
}

// ---------- V10: aylık aidat planı, ödemeler, gelişim ----------

object FeePlans : Table("fee_plans") {
    val participantId = uuid("participant_id")
    val amountKurus = long("amount_kurus")
    val dueDay = integer("due_day")
    val startMonth = date("start_month")
    val note = text("note").nullable()
    val updatedBy = uuid("updated_by").nullable()
    val updatedAt = timestamp("updated_at")
    override val primaryKey = PrimaryKey(participantId)
}

object FeePayments : Table("fee_payments") {
    val id = uuid("id")
    val chargeId = uuid("charge_id")
    val amountKurus = long("amount_kurus")
    val paidOn = date("paid_on")
    val method = text("method").nullable()
    val note = text("note").nullable()
    val recordedBy = uuid("recorded_by").nullable()
    val recordedAt = timestamp("recorded_at")
    val cancelledAt = timestamp("cancelled_at").nullable()
    val cancelledBy = uuid("cancelled_by").nullable()
    val cancelReason = text("cancel_reason").nullable()
    override val primaryKey = PrimaryKey(id)
}

object DevelopmentAssessments : Table("development_assessments") {
    val id = uuid("id")
    val participantId = uuid("participant_id")
    val assessedOn = date("assessed_on")
    val assessedBy = uuid("assessed_by").nullable()
    val updatedAt = timestamp("updated_at")
    override val primaryKey = PrimaryKey(id)
}

object DevelopmentItems : Table("development_items") {
    val assessmentId = uuid("assessment_id")
    val domain = text("domain")
    val level = text("level")
    val note = text("note").nullable()
    override val primaryKey = PrimaryKey(assessmentId, domain)
}

// ---------- V11: anket türleri, bülten, belge, veli onayı, bildirim tercihi, mesaj oluşturucu ----------

object PollComments : Table("poll_comments") {
    val pollId = uuid("poll_id")
    val userId = uuid("user_id")
    val body = text("body")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(pollId, userId)
}

object Bulletins : Table("bulletins") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val groupId = uuid("group_id").nullable()
    val title = text("title")
    val periodLabel = text("period_label").nullable()
    val summary = text("summary").nullable()
    val body = text("body")
    val status = text("status")
    val publishedAt = timestamp("published_at").nullable()
    val createdBy = uuid("created_by")
    val createdAt = timestamp("created_at")
    val updatedAt = timestamp("updated_at")
    override val primaryKey = PrimaryKey(id)
}

object Documents : Table("documents") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val groupId = uuid("group_id").nullable()
    val participantId = uuid("participant_id").nullable()
    val title = text("title")
    val description = text("description").nullable()
    val fileName = text("file_name")
    val contentType = text("content_type")
    val sizeBytes = long("size_bytes")
    val storageKey = text("storage_key")
    val status = text("status")
    val createdBy = uuid("created_by")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object ApprovalRequests : Table("approval_requests") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val groupId = uuid("group_id").nullable()
    val kind = text("kind")
    val title = text("title")
    val description = text("description")
    val dueDate = date("due_date").nullable()
    val createdBy = uuid("created_by")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object ApprovalResponses : Table("approval_responses") {
    val approvalId = uuid("approval_id")
    val participantId = uuid("participant_id")
    val decision = text("decision")
    val note = text("note").nullable()
    val decidedBy = uuid("decided_by").nullable()
    val decidedAt = timestamp("decided_at")
    override val primaryKey = PrimaryKey(approvalId, participantId)
}

object NotificationPreferences : Table("notification_preferences") {
    val userId = uuid("user_id")
    val category = text("category")
    val push = bool("push")
    override val primaryKey = PrimaryKey(userId, category)
}

object ComposeLog : Table("compose_log") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val sentBy = uuid("sent_by").nullable()
    val title = text("title")
    val channels = text("channels")
    val recipientCount = integer("recipient_count")
    val smsCount = integer("sms_count")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

// ---------- V12: görsel yüklemeleri, çevrimdışı eşitleme ----------

object ImageUploads : Table("image_uploads") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val purpose = text("purpose")
    val targetId = uuid("target_id")
    val storageKey = text("storage_key")
    val contentType = text("content_type")
    val sizeBytes = long("size_bytes")
    val createdBy = uuid("created_by")
    val createdAt = timestamp("created_at")
    override val primaryKey = PrimaryKey(id)
}

object SyncOps : Table("sync_ops") {
    val userId = uuid("user_id")
    val opId = text("op_id")
    val status = text("status")
    val conflicts = text("conflicts")
    val appliedAt = timestamp("applied_at")
    override val primaryKey = PrimaryKey(userId, opId)
}

// ---------- V13: modül erişimi, işlem kaydı ----------

object UserModules : Table("user_modules") {
    val userId = uuid("user_id")
    val module = text("module")
    val grantedBy = uuid("granted_by").nullable()
    val grantedAt = timestamp("granted_at")
    override val primaryKey = PrimaryKey(userId, module)
}

object RecordAudit : Table("record_audit") {
    val id = uuid("id")
    val orgId = uuid("org_id")
    val entity = text("entity")
    val entityId = uuid("entity_id")
    val action = text("action")
    val detail = text("detail").nullable()
    val participantId = uuid("participant_id").nullable()
    val actorId = uuid("actor_id").nullable()
    val actorName = text("actor_name")
    val at = timestamp("at")
    override val primaryKey = PrimaryKey(id)
}
