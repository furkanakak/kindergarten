package app.kres.shared.model

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/*
 * Platform Yönetimi: bizim ekibin kurumları, paketleri, kullanımı, destek işlemlerini ve
 * kurumlardan gelen ödemeleri takip ettiği panel.
 *
 * Platform kullanıcıları kurum kullanıcılarından ayrı bir tabloda tutulur ve ayrı bir oturumla girer.
 * Kurum uç noktaları platform oturumunu hiç tanımaz: bu yüzden platform ekibi çocukların fotoğrafını,
 * günlük raporunu, sağlık verisini ve mesajlarını sözleşme gereği göremez. Kullanım ekranı yalnızca
 * sayılar gösterir (çocuk sayısı, aktif veli sayısı, depolama), kişi listesi göstermez.
 */

@Serializable
enum class PlatformRole(val title: String) {
    /** Her şey: kurum, paket, ödeme takibi, destek. */
    ADMIN("Platform yöneticisi"),
    /** Kurum durumu, notlar, destek işlemleri, duyurular. Paket fiyatı ve ödeme durumu değiştiremez. */
    SUPPORT("Destek"),
    /** Ödeme takibi, ücretlendirme dönemi ve abonelik tarihleri. Destek işlemi yapamaz. */
    FINANCE("Finans"),
}

/**
 * Kurumun yaşam döngüsü:
 *
 * ```
 * TRIAL ──(deneme biter, otomatik)──▶ SUSPENDED ◀──(elle)──▶ ACTIVE
 *   │                                     │                    │
 *   └──────────────(kapat)────────────────┴──────▶ CANCELLED ◀─┘
 *                                                     │  30 gün: yönetici verileri dışa aktarabilir,
 *                                                     │  platform yöneticisi geri açabilir
 *                                                     ▼
 *                                         kalıcı silinir (medya dahil)
 * ```
 */
@Serializable
enum class OrganizationStatus(val title: String) {
    TRIAL("Deneme"),
    ACTIVE("Aktif"),
    /** Pasif: kurum kullanıcıları giriş yapamaz; veri saklanır. Deneme bitince kurum buraya düşer. */
    SUSPENDED("Pasif"),
    /** Kapatıldı: silinmeyi bekliyor. Yalnızca kurum yöneticisi girip verileri dışa aktarabilir. */
    CANCELLED("Kapatıldı"),
}

/** Yaşam döngüsü süreleri. Sunucu ve arayüz aynı sayıları kullanır. */
object LifecycleRules {
    /** Kapatılan kurumun verileri bu kadar gün sonra kalıcı silinir. */
    const val GRACE_DAYS = 30
    /** Deneme bitişinden bu kadar gün önce kuruma ve platforma uyarı gider. */
    const val TRIAL_WARNING_DAYS = 3
    /** Kalıcı silmeden bu kadar gün önce platform yöneticilerine uyarı gider. */
    const val DELETION_WARNING_DAYS = 3
}

/**
 * Kurumun platforma ödeme dönemi. Fatura kesilmez, ödeme entegrasyonu yoktur: kurum tutarı havale / EFT ile
 * gönderir, platform ekibi Ödemeler ekranında dönemi "Ödendi" diye işaretler.
 */
@Serializable
enum class BillingPeriod(val title: String) {
    MONTHLY("Aylık"),
    YEARLY("Yıllık"),
}

@Serializable
data class PlatformUserDto(val id: String, val displayName: String, val email: String, val role: PlatformRole)

@Serializable
data class PlatformAuthResponse(val token: String, val expiresAt: Instant, val user: PlatformUserDto)

// ---------- Paketler ----------

@Serializable
data class PlanDto(
    val id: String,
    val code: String,
    val name: String,
    /** Aylık liste fiyatı, kuruş. */
    val monthlyPriceKurus: Long,
    /** Pakete dahil (yeni kurumda varsayılan açık) modüller. */
    val features: List<Feature>,
    /** null: sınırsız. */
    val maxParticipants: Int? = null,
    val active: Boolean,
    val organizationCount: Int = 0,
)

@Serializable
data class SavePlanRequest(
    val code: String,
    val name: String,
    val monthlyPriceKurus: Long,
    val features: List<Feature>,
    val maxParticipants: Int? = null,
    val active: Boolean = true,
)

// ---------- Kurumlar ----------

/** Kurumun kullanım özeti. Yalnızca sayılardır; kişi verisi içermez. */
@Serializable
data class OrganizationUsageDto(
    val participants: Int,
    /** Son 30 günde en az bir kez giriş yapan veli sayısı. */
    val activeGuardians30d: Int,
    val guardians: Int,
    val staff: Int,
    val storageBytes: Long,
    /** Kurumdaki herhangi bir kullanıcının son girişi. */
    val lastLoginAt: Instant? = null,
)

@Serializable
data class PlatformOrganizationDto(
    val id: String,
    val name: String,
    val city: String? = null,
    val status: OrganizationStatus,
    val planId: String? = null,
    val planName: String? = null,
    val trialEndsAt: LocalDate? = null,
    /** Ödenmiş abonelik bitişi. */
    val paidUntil: LocalDate? = null,
    val createdAt: Instant,
    val usage: OrganizationUsageDto,
    val billingPeriod: BillingPeriod = BillingPeriod.MONTHLY,
    /** İlk ödeme döneminin başladığı gün: deneme bitişinin ertesi günü (deneme yoksa açılış günü). */
    val billingStartsOn: LocalDate? = null,
    /** Başlamış ama ödendi işaretlenmemiş dönem sayısı. */
    val unpaidPeriods: Int = 0,
    /** Kapatıldıysa: ne zaman, neden ve verilerin kalıcı silineceği an. */
    val closedAt: Instant? = null,
    val closedReason: String? = null,
    val deletionDueAt: Instant? = null,
)

/** Kuruma özel modül ayarı: [enabled] null ise paket varsayılanı geçerlidir. */
@Serializable
data class FeatureOverrideDto(val feature: Feature, val enabled: Boolean? = null)

@Serializable
data class OrganizationNoteDto(val id: String, val body: String, val authorName: String, val createdAt: Instant)

/** Kurum yöneticisi hesabı. Platform yalnızca yöneticileri görür; veli ve çocuk listesi göstermez. */
@Serializable
data class InstitutionAdminDto(
    val id: String,
    val displayName: String,
    val email: String? = null,
    val active: Boolean,
    val passwordSet: Boolean,
    val lastLoginAt: Instant? = null,
)

@Serializable
data class PlatformOrganizationDetailDto(
    val organization: PlatformOrganizationDto,
    /** Paket + kuruma özel ayar sonucu kurumun kullanabileceği modüller. */
    val entitledFeatures: List<Feature>,
    /** Kurumun kendi açtığı modüller (her zaman [entitledFeatures] içindedir). */
    val enabledFeatures: List<Feature>,
    val overrides: List<FeatureOverrideDto>,
    val notes: List<OrganizationNoteDto>,
    val admins: List<InstitutionAdminDto>,
)

@Serializable
data class CreateOrganizationRequest(
    val name: String,
    val city: String? = null,
    val timezone: String = "Europe/Istanbul",
    val planId: String? = null,
    /** 0 ise deneme yok, kurum doğrudan aktif açılır. */
    val trialDays: Int = 14,
    val billingPeriod: BillingPeriod = BillingPeriod.MONTHLY,
    val adminName: String,
    val adminEmail: String,
)

@Serializable
data class CreateOrganizationResponse(
    val organization: PlatformOrganizationDto,
    /**
     * Kurum yöneticisinin şifre belirleme linki yalnızca onun e-postasına gider; platform ekibi linki görmez
     * (KVKK: platform kurum yöneticisinin hesabını devralıp çocuk verisine erişemez).
     */
    val adminPasswordMail: PasswordMailDto,
)

@Serializable
data class UpdateOrganizationRequest(
    val name: String,
    val city: String? = null,
    val status: OrganizationStatus,
    val planId: String? = null,
    val trialEndsAt: LocalDate? = null,
    val paidUntil: LocalDate? = null,
    /** null: değişmez. Değişince ödenmemiş gelecek dönemler bir sonraki dönem sınırından yeniden kurulur. */
    val billingPeriod: BillingPeriod? = null,
)

/** Kurumu kapatır: giriş kapanır, 30 günlük bekleme başlar. */
@Serializable
data class CloseOrganizationRequest(val reason: String)

/** Beklemeden kalıcı silme. Geri alınamaz; onay için kurumun adı aynen yazılır. */
@Serializable
data class DeleteOrganizationRequest(val confirmName: String)

@Serializable
enum class DeletionMode(val title: String) {
    /** Bekleme süresi bitti, sistem sildi. */
    SCHEDULED("Bekleme süresi sonunda"),
    /** Platform yöneticisi beklemeden sildi. */
    IMMEDIATE("Platform yöneticisi hemen sildi"),
}

/**
 * KVKK silme kaydı: kurum silindikten sonra da saklanır. Kişisel veri içermez; yalnızca kurumun adı,
 * kimin ne zaman sildiği ve silinen kayıtların sayısı.
 */
@Serializable
data class OrganizationDeletionDto(
    val id: String,
    val organizationId: String,
    val organizationName: String,
    val mode: DeletionMode,
    val closedAt: Instant? = null,
    val closedReason: String? = null,
    /** Kapatan / silen platform kullanıcısı; otomatik silmede "Sistem". */
    val deletedBy: String,
    val deletedAt: Instant,
    /** Silinen kayıt sayıları, ör. "çocuk: 24, kullanıcı: 51, medya: 310". */
    val summary: String,
)

@Serializable
data class UpdateFeatureOverridesRequest(val overrides: List<FeatureOverrideDto>)

@Serializable
data class AddNoteRequest(val body: String)

@Serializable
data class CreateInstitutionAdminRequest(val displayName: String, val email: String)

@Serializable
data class InstitutionAdminResponse(val admin: InstitutionAdminDto, val passwordMail: PasswordMailDto)

/**
 * Kurum personelinden birinin şifre sıfırlamasını başlatır. Veli hesapları için kullanılamaz.
 * Link yalnızca hesap sahibinin e-postasına gider; yanıtta link ya da token yoktur ([PasswordMailDto]).
 */
@Serializable
data class StartPasswordResetRequest(val email: String)

/**
 * Platformun başlattığı şifre belirleme / sıfırlama: link hesap sahibinin kendi e-postasına gönderildi.
 * Platform ekibi linki hiçbir zaman görmez; yanıtta yalnızca maskeli adres ve linkin son geçerlilik anı bulunur.
 */
@Serializable
data class PasswordMailDto(
    /** Maskeli alıcı, ör. "m***@papatya.test". */
    val sentTo: String,
    val expiresAt: Instant,
)

// ---------- Mesajlar (kurum yöneticileriyle) ----------

/**
 * Mesaj yazılabilecek kurum yöneticisi: kurumun hesabı açık müdürü. Yalnızca ad ve e-posta; çocuk ya da veli verisi yok.
 */
@Serializable
data class PlatformMessageRecipientDto(val id: String, val displayName: String, val email: String? = null)

/**
 * Platform ↔ kurum yöneticisi konuşması. Konuşma yönetici başınadır: birden çok yöneticiye yazılınca her birine ayrı
 * konuşma açılır (ya da var olanına eklenir), cevaplar karışmaz. Platform tarafında ekip ortak bir kutu kullanır.
 */
@Serializable
data class PlatformThreadDto(
    val id: String,
    val organizationId: String,
    val organizationName: String,
    val recipientId: String,
    val recipientName: String,
    val recipientEmail: String? = null,
    /** Alıcı hâlâ kurumun hesabı açık yöneticisi mi? Değilse cevap yazılamaz. */
    val recipientActive: Boolean,
    val lastMessage: String? = null,
    val lastMessageAt: Instant? = null,
    /** Son mesajı platform mu yazdı? */
    val lastFromPlatform: Boolean = false,
    /** Kurum yöneticisinin platformun henüz okumadığı mesajları. */
    val unreadCount: Int = 0,
)

/**
 * Konuşmadaki mesaj. [fromPlatform] ise [senderName] yazan platform çalışanıdır; değilse kurum yöneticisi.
 * [seenAt]: karşı tarafın mesajı ilk gördüğü an (platform mesajı için yönetici, yöneticinin mesajı için platform).
 */
@Serializable
data class PlatformMessageDto(
    val id: String,
    val threadId: String,
    val fromPlatform: Boolean,
    val senderName: String,
    val body: String,
    val createdAt: Instant,
    val seenAt: Instant? = null,
)

/** Konuşma ve geçmişi (eskiden yeniye). Açmak, yöneticinin mesajlarını platform tarafında görüldü işaretler. */
@Serializable
data class PlatformThreadDetailDto(val thread: PlatformThreadDto, val messages: List<PlatformMessageDto>)

/** Bir kurumun seçilen yöneticilerine mesaj: her alıcıya ayrı konuşma, aynı metin. */
@Serializable
data class SendPlatformMessageRequest(val organizationId: String, val recipientIds: List<String>, val body: String) {
    companion object {
        const val MAX_LENGTH = 4000
    }
}

// ---------- Ödemeler ----------

@Serializable
enum class PlatformPaymentStatus(val title: String) {
    PAID("Ödendi"),
    UNPAID("Ödenmedi"),
}

/**
 * Bir kurumun bir ödeme dönemi (aylık kurumda her ay, yıllık kurumda her yıl bir kayıt). Dönemleri sunucu
 * kendisi üretir: deneme bitişinden başlayıp bugünü içeren döneme kadar; deneme sürerken ilk dönem de
 * listede görünür ([upcoming]).
 */
@Serializable
data class PlatformPaymentDto(
    val id: String,
    /** Kurum silindiyse boş; ödeme kaydı kalır, adı [organizationName]'de durur. */
    val organizationId: String? = null,
    val organizationName: String,
    val organizationStatus: OrganizationStatus? = null,
    val billingPeriod: BillingPeriod,
    val periodStart: LocalDate,
    /** Dönemin son günü (dahil). */
    val periodEnd: LocalDate,
    /** Dönem başındaki paket fiyatı (yıllıkta 12 ay), kuruş. Paket yoksa 0. */
    val amountKurus: Long,
    val status: PlatformPaymentStatus,
    val paidAt: Instant? = null,
    val markedByName: String? = null,
    val note: String? = null,
    /** Dönem henüz başlamadı (ör. deneme sürüyor). */
    val upcoming: Boolean = false,
)

@Serializable
data class SetPlatformPaymentStatusRequest(val paid: Boolean, val note: String? = null)

// ---------- Değişiklik kaydı ----------

@Serializable
data class AuditEntryDto(
    val id: String,
    val at: Instant,
    val actorName: String,
    /** Makine okunur eylem, ör. "organization.suspend". */
    val action: String,
    val organizationId: String? = null,
    val organizationName: String? = null,
    /** İnsan okunur özet. Kişisel veri içermez. */
    val summary: String,
)

// ---------- Kurum personeli (destek) ----------

/**
 * Platform Yönetimi'nde kurumun personel listesi satırı. Yalnızca hesap ve yetki bilgisi taşır: ad, rol,
 * izinler, son giriş, durum. E-posta, telefon, sınıf ya da çocuklarla ilgili hiçbir veri içermez.
 */
@Serializable
data class PlatformStaffMemberDto(
    val id: String,
    val displayName: String,
    val role: Role,
    /** Yalnızca verilen izinler (yönetici için boş; yönetici hepsine sahiptir). */
    val grantedPermissions: List<Permission>,
    val active: Boolean,
    val passwordSet: Boolean,
    val lastLoginAt: Instant? = null,
    val lastStatusChange: StaffStatusChangeDto? = null,
)

// ---------- Talepler / İletişim ----------

/**
 * Tanıtım sitesindeki "İletişime geçin" formundan gelen talebin durumu. Platform ekibi talebi karşılarken
 * Yeni → Arandı → Tamamlandı diye ilerletir.
 */
@Serializable
enum class ContactRequestStatus(val title: String) {
    NEW("Yeni"),
    CALLED("Arandı"),
    DONE("Tamamlandı"),
}

/**
 * Tanıtım sitesinden gönderilen iletişim talebi (oturumsuz). Ad ve mesaj zorunlu; telefon ya da e-postadan
 * en az biri yazılmalı. Kurum verisi değildir; yalnızca Platform Yönetimi görür.
 */
@Serializable
data class SubmitContactRequest(
    val name: String,
    val organizationName: String? = null,
    val phone: String? = null,
    val email: String? = null,
    val message: String,
) {
    companion object {
        const val MAX_NAME = 100
        const val MAX_ORGANIZATION = 150
        const val MAX_PHONE = 30
        const val MAX_EMAIL = 254
        const val MAX_MESSAGE = 2000
    }
}

@Serializable
data class ContactRequestReceiptDto(val id: String, val createdAt: Instant)

@Serializable
data class ContactRequestDto(
    val id: String,
    val name: String,
    val organizationName: String? = null,
    val phone: String? = null,
    val email: String? = null,
    val message: String,
    val status: ContactRequestStatus,
    val createdAt: Instant,
    /** Durumu en son değiştiren platform kullanıcısı ve zamanı. */
    val updatedAt: Instant? = null,
    val updatedByName: String? = null,
)

@Serializable
data class UpdateContactRequestStatusRequest(val status: ContactRequestStatus)
