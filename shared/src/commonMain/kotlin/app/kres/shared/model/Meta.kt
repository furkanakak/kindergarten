package app.kres.shared.model

import kotlinx.serialization.Serializable

/*
 * İstemcilerin kendi kopyasını tutmaması gereken sabitler: enum etiketleri, yükleme kuralları,
 * bildirim türleri. Sunucu bunları `GET /api/meta` ile verir; OpenAPI şeması da etiketleri
 * `x-enum-labels` olarak taşır. Web tipleri şemadan üretildiği için etiketler de oradan gelir.
 */

/**
 * Uygulama içi ve anlık bildirimlerin türleri. `NotificationDto.type` alanı [wire] değerini taşır;
 * istemci bilmediği bir türü genel bildirim olarak gösterir (eski sürümler yeni türlerde bozulmaz).
 * [dataKeys]: `NotificationDto.data` içinde gelen anahtarlar; istemci ilgili ekrana bunlarla gider.
 */
/**
 * Bildirim merkezinin kategorileri. Kullanıcı anlık bildirimi kategori kategori kapatabilir; uygulama içi
 * bildirim kutusuna her zaman yazılır.
 */
@Serializable
enum class NotificationCategory(val title: String) {
    DAILY("Günlük akış"),
    HEALTH("Sağlık"),
    MEDIA("Fotoğraf ve video"),
    COMMUNITY("Duyuru, etkinlik ve onaylar"),
    MESSAGES("Mesajlar"),
    FEES("Aidat"),
    INSTITUTION("Kurum"),
}

/**
 * [toStaff]: personel üyeliğine de anlık bildirim olarak gider. Kurum tarafının bildirim alanı (kutusu) yoktur; bu türler
 * yalnızca anlık bildirimdir. Şimdilik tek tür: Platform Yönetimi'nin kurum yöneticisine mesajı.
 */
enum class NotificationType(
    val wire: String,
    val title: String,
    val dataKeys: List<String>,
    val category: NotificationCategory,
    val toStaff: Boolean = false,
) {
    ANNOUNCEMENT("announcement", "Yeni duyuru", listOf("announcementId"), NotificationCategory.COMMUNITY),
    EVENT("event", "Yeni etkinlik", listOf("eventId"), NotificationCategory.COMMUNITY),
    POLL("poll", "Yeni anket", listOf("pollId"), NotificationCategory.COMMUNITY),
    MEDICATION_GIVEN("medication_given", "İlaç verildi", listOf("participantId", "date"), NotificationCategory.HEALTH),
    HANDOVER("handover", "Teslim zinciri", listOf("participantId"), NotificationCategory.DAILY),
    MEDIA("media", "Yeni gönderi", listOf("postId"), NotificationCategory.MEDIA),
    MESSAGE("message", "Yeni mesaj", listOf("threadId"), NotificationCategory.MESSAGES),
    FEE_REMINDER("fee_reminder", "Aidat hatırlatması", listOf("participantId", "chargeId"), NotificationCategory.FEES),
    HEALTH_CARD("health_card", "Sağlık kartı güncellendi", listOf("participantId"), NotificationCategory.HEALTH),
    BULLETIN("bulletin", "Yeni bülten", listOf("bulletinId"), NotificationCategory.COMMUNITY),
    DOCUMENT("document", "Yeni belge", listOf("documentId"), NotificationCategory.COMMUNITY),
    APPROVAL("approval", "Onayınız bekleniyor", listOf("approvalId"), NotificationCategory.COMMUNITY),
    /** Kurum, kurumda bağlı veliye bir çocuk daha ekledi; veli uygulamadan onaylar. */
    CHILD_INVITE("child_invite", "Çocuk ekleme onayı", listOf("inviteCode"), NotificationCategory.INSTITUTION),
    /** Öğretmenin mesaj oluşturucuyla gönderdiği kişiye özel bildirim. */
    CLASS_MESSAGE("class_message", "Öğretmeninizden mesaj", listOf("participantId"), NotificationCategory.COMMUNITY),
    /** Öğretmen veliye (yalnızca hedeflenen çocukların velilerine) yeni ödev verdi. */
    HOMEWORK("homework", "Yeni ödev", listOf("homeworkId"), NotificationCategory.DAILY),
    /** Görüşme defteri: onay, saat önerisi, ret / iptal, paylaşılan özet (yalnız veliye). */
    MEETING("meeting", "Görüşme", listOf("participantId", "meetingId"), NotificationCategory.COMMUNITY),
    /** Sınıfın haftalık ders programı yayınlandı ya da değişti. */
    LESSON_PLAN("lesson_plan", "Ders programı", listOf("groupId", "weekStart"), NotificationCategory.COMMUNITY),
    /** Platform Yönetimi kurum yöneticisine (müdür) uygulama içi mesaj yazdı; dokununca konuşma açılır. */
    PLATFORM_MESSAGE("platform_message", "Platform · Sistem mesajı", listOf("threadId"), NotificationCategory.MESSAGES, toStaff = true),
    ;

    companion object {
        fun fromWire(value: String): NotificationType? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * Medya yükleme kuralları. Sunucu bunlarla doğrular; istemci dosya seçerken aynı listeyi kullanır.
 * Boyut sınırı ortama göre değişebildiği için `MetaDto.upload.maxBytes` sunucudan okunur.
 */
object UploadRules {
    val photoContentTypes: List<String> = listOf("image/jpeg", "image/png", "image/webp", "image/heic")
    val videoContentTypes: List<String> = listOf("video/mp4", "video/quicktime", "video/webm")
    const val CAPTION_MAX_LENGTH = 500
    /** Bir videonun en büyük boyutu (ortamın genel sınırı daha küçükse o geçerlidir). */
    const val VIDEO_MAX_BYTES: Long = 100L * 1024 * 1024
    /** Bir gönderideki en çok fotoğraf / video sayısı. */
    const val MAX_ITEMS = 20

    fun allowedFor(kind: MediaKind): List<String> = when (kind) {
        MediaKind.PHOTO -> photoContentTypes
        MediaKind.VIDEO -> videoContentTypes
    }

    fun kindOf(contentType: String): MediaKind? = MediaKind.entries.firstOrNull { contentType in allowedFor(it) }
}

@Serializable
data class UploadRulesDto(
    val photoContentTypes: List<String>,
    val videoContentTypes: List<String>,
    val maxBytes: Long,
    val captionMaxLength: Int,
    val videoMaxBytes: Long = UploadRules.VIDEO_MAX_BYTES,
    val maxItems: Int = UploadRules.MAX_ITEMS,
)

@Serializable
data class NotificationTypeDto(val type: String, val title: String, val dataKeys: List<String>)

@Serializable
data class MetaDto(
    /** Enum adı → (değer → Türkçe etiket). ör. labels["MealAmount"]["ALL"] = "Hepsini yedi". */
    val labels: Map<String, Map<String, String>>,
    val upload: UploadRulesDto,
    val notificationTypes: List<NotificationTypeDto>,
    /** Uygulama yüzlerinin adları: PARENT → "Veli Uygulaması" ... */
    val surfaces: Map<String, String>,
    val passwordMinLength: Int,
)

/** Şifre kuralı: istemci formda, sunucu kayıtta aynı sınırı kullanır. */
const val PASSWORD_MIN_LENGTH = 8

/**
 * Sözleşmedeki bütün enum'ların Türkçe etiketleri. Yeni bir enum eklenince buraya da eklenir;
 * OpenAPI üretimi etiketi olmayan enum görürse hata verir (test: AuthorizationTest › OpenAPI).
 */
object EnumLabels {
    val all: Map<String, Map<String, String>> = listOf(
        "Role" to Role.entries.associate { it.name to it.title },
        "LoginAudience" to LoginAudience.entries.associate { it.name to it.title },
        "Permission" to Permission.entries.associate { it.name to it.title },
        "Feature" to Feature.entries.associate { it.name to it.title },
        "AllergySeverity" to AllergySeverity.entries.associate { it.name to it.title },
        "PickupPersonKind" to PickupPersonKind.entries.associate { it.name to it.title },
        "PreRegistrationStatus" to PreRegistrationStatus.entries.associate { it.name to it.title },
        "InviteStatus" to InviteStatus.entries.associate { it.name to it.title },
        "PaymentMethod" to PaymentMethod.entries.associate { it.name to it.title },
        "PollKind" to PollKind.entries.associate { it.name to it.title },
        "NotificationCategory" to NotificationCategory.entries.associate { it.name to it.title },
        "BulletinStatus" to BulletinStatus.entries.associate { it.name to it.title },
        "ApprovalKind" to ApprovalKind.entries.associate { it.name to it.title },
        "ComposeChannel" to ComposeChannel.entries.associate { it.name to it.title },
        "TemplateCategory" to TemplateCategory.entries.associate { it.name to it.title },
        "ImageUploadPurpose" to ImageUploadPurpose.entries.associate { it.name to it.title },
        "EventCoverPreset" to EventCoverPreset.entries.associate { it.name to it.title },
        "SyncOpStatus" to SyncOpStatus.entries.associate { it.name to it.title },
        "StaffModule" to StaffModule.entries.associate { it.name to it.title },
        "LessonArea" to LessonArea.entries.associate { it.name to it.title },
        "LessonPlanStatus" to LessonPlanStatus.entries.associate { it.name to it.title },
        "AuditEntity" to AuditEntity.entries.associate { it.name to it.title },
        "AuditAction" to AuditAction.entries.associate { it.name to it.title },
        "MessagePlaceholder" to MessagePlaceholder.entries.associate { it.name to it.title },
        "DevelopmentDomain" to DevelopmentDomain.entries.associate { it.name to it.title },
        "DevelopmentLevel" to DevelopmentLevel.entries.associate { it.name to it.title },
        "AttendanceStatus" to AttendanceStatus.entries.associate { it.name to it.title },
        "MealAmount" to MealAmount.entries.associate { it.name to it.title },
        "Mood" to Mood.entries.associate { it.name to it.title },
        "MediaKind" to MediaKind.entries.associate { it.name to it.title },
        "ConsentDecision" to ConsentDecision.entries.associate { it.name to it.title },
        "HandoverType" to HandoverType.entries.associate { it.name to it.title },
        "PickupPlanWho" to PickupPlanWho.entries.associate { it.name to it.title },
        "FeeStatus" to FeeStatus.entries.associate { it.name to it.title },
        "LegalDocumentKind" to LegalDocumentKind.entries.associate { it.name to it.title },
        "ConsentPurpose" to ConsentPurpose.entries.associate { it.name to it.title },
        "VaccinationStatus" to VaccinationStatus.entries.associate { it.name to it.title },
        "PasswordTokenPurpose" to PasswordTokenPurpose.entries.associate { it.name to it.title },
        "PlatformRole" to PlatformRole.entries.associate { it.name to it.title },
        "OrganizationStatus" to OrganizationStatus.entries.associate { it.name to it.title },
        "DeletionMode" to DeletionMode.entries.associate { it.name to it.title },
        "PlatformPaymentStatus" to PlatformPaymentStatus.entries.associate { it.name to it.title },
        "BillingPeriod" to BillingPeriod.entries.associate { it.name to it.title },
        "StaffAccessAction" to StaffAccessAction.entries.associate { it.name to it.title },
        "ContactRequestStatus" to ContactRequestStatus.entries.associate { it.name to it.title },
        "MeetingStatus" to MeetingStatus.entries.associate { it.name to it.title },
    ).toMap()
}
