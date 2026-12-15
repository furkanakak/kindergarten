package app.kres.shared.model

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/*
 * Veri modeli kreşe kilitlenmez: Kurum (organization) → Grup (group) → Katılımcı (participant).
 * Kreşte grup = sınıf, katılımcı = çocuk; etüt merkezinde grup = kurs, katılımcı = öğrenci.
 * Tüm kimlikler UUID metnidir.
 */

/**
 * Tek uygulama, iki giriş (veli, personel), beş temel rol. Ekranlar rol + paket + açık modüllere göre gösterilir
 * (bkz. [effectivePermissions], [effectiveRoles], [AccessRules]).
 * - ADMIN: müdür; öğretmenin her şeyi + yalnız müdüre ait işler (kayıt arşivleme, sınıfa atama, personel, ayarlar).
 * - TEACHER: öğretmen; temel rol, bütün sınıflar ve modüller (aidat ve servis paketleri hariç).
 * - STAFF: paket personeli (ör. muhasebe); yalnızca verilen paketin ekranları.
 * - DRIVER: servis görevlisi; servis paketi rolüne dahildir, yalnızca kendi rotası.
 * - GUARDIAN: veli; yalnızca kendi çocukları.
 */
@Serializable
enum class Role(val title: String) {
    ADMIN("Yönetici"),
    TEACHER("Öğretmen"),
    STAFF("Personel"),
    DRIVER("Servis görevlisi"),
    GUARDIAN("Veli"),
}

@Serializable
data class UserDto(
    val id: String,
    val displayName: String,
    val role: Role,
    val email: String? = null,
    val phone: String? = null,
    /** Kullanıcının etkin izinleri (yönetici için hepsi). Ekranlar bunlara göre açılır. */
    val permissions: List<Permission> = emptyList(),
    /** Birleşik roller: temel rol + paketten gelen (servis paketli öğretmen: TEACHER, DRIVER). */
    val roles: List<Role> = listOf(role),
    /** Profil fotoğrafının süreli adresi. */
    val photoUrl: String? = null,
    /** Personelin açık modülleri (bkz. [staffModules]); ekranlar menüyü buna göre gösterir. Veli için boş. */
    val modules: List<StaffModule> = emptyList(),
)

@Serializable
data class OrganizationDto(
    val id: String,
    val name: String,
    val kind: String,
    val timezone: String,
    val city: String? = null,
    val branding: BrandingDto,
)

@Serializable
data class GroupDto(
    val id: String,
    val name: String,
    val ageRange: String? = null,
    val color: String? = null,
    val participantCount: Int = 0,
    val teacherNames: List<String> = emptyList(),
)

@Serializable
data class GuardianLinkDto(
    val userId: String,
    val displayName: String,
    val relation: String,
    val phone: String? = null,
    /** Veli hesabı açık mı? Pasif veli giriş yapamaz, bildirim almaz. */
    val active: Boolean = true,
)

/**
 * Personelin veli listesindeki bir veli: adı, telefonu ve personelin kapsamındaki çocukları. Yalnızca personelin
 * görebildiği çocukların velileri listelenir (servis yalnız rotasındakileri); veliye kapalıdır (KVKK ölçülülük).
 */
@Serializable
data class GuardianSummaryDto(
    val userId: String,
    val displayName: String,
    val phone: String? = null,
    val photoUrl: String? = null,
    /** Veli hesabı açık mı? Pasif veli giriş yapamaz, bildirim almaz. */
    val active: Boolean = true,
    val children: List<GuardianChildDto> = emptyList(),
)

/** Velinin bağlı olduğu çocuk (personelin kapsamındakiler). */
@Serializable
data class GuardianChildDto(
    val participantId: String,
    val firstName: String,
    val lastName: String,
    val groupName: String,
    val relation: String,
    val photoUrl: String? = null,
    val active: Boolean = true,
    /** Aidat özeti: yalnızca veli ayrıntısında, aidat izni olan personele dolu. */
    val fee: ChildFeeDto? = null,
)

@Serializable
data class ParticipantDto(
    val id: String,
    val groupId: String,
    val firstName: String,
    val lastName: String,
    val birthDate: LocalDate? = null,
    val allergies: String? = null,
    val notes: String? = null,
    val photoUrl: String? = null,
    val active: Boolean = true,
    /** Velilerden fotoğraf/video açık rızası alındı mı? Alınmadıysa çocuk medyaya etiketlenemez. */
    val mediaConsent: Boolean = false,
)

@Serializable
data class ParticipantDetailDto(
    val participant: ParticipantDto,
    val groupName: String,
    val guardians: List<GuardianLinkDto>,
    /**
     * Sağlık kartındaki acil durum kişileri: personel (servis dahil) kapsamındaki çocuk için görür; sağlık ayrıntısı
     * (alerji, kronik durum) bu alanda yoktur. Veliye ve telefonu göremeyene boş.
     */
    val emergencyContacts: List<EmergencyContactDto> = emptyList(),
    /** Çocuktan ayrılmış veliler (yalnızca müdüre); yeniden bağlanabilir. */
    val endedGuardians: List<EndedGuardianLinkDto> = emptyList(),
    /** Aidat özeti: yalnızca aidat izni olan personele (ve aidat modülü açıksa) dolu. */
    val fee: ChildFeeDto? = null,
)

/** Çocuktan ayrılmış veli bağlantısı: kim, ne zaman, neden ayırdı. */
@Serializable
data class EndedGuardianLinkDto(
    val userId: String,
    val displayName: String,
    val relation: String,
    val endedAt: Instant,
    val endedByName: String? = null,
    val reason: String? = null,
)

/** Veli bağlantısı ya da veli hesabı işlemi; gerekçe isteğe bağlı, kayda geçer. */
@Serializable
data class GuardianActionRequest(val reason: String? = null) {
    companion object {
        const val MAX_REASON = 300
    }
}

@Serializable
data class MeResponse(
    val user: UserDto,
    val organization: OrganizationDto,
    /**
     * Hesabın bütün bağlamları (bu dahil). Uygulama üstteki çocuk seçicisini bundan kurar; başka kurumdaki
     * bağlama geçmek için [app.kres.shared.api.Api.switchContext] çağrılır.
     */
    val contexts: List<ContextDto> = emptyList(),
    /** Öğretmen ve yönetici için erişilebilen gruplar; veli için çocuklarının grupları. */
    val groups: List<GroupDto>,
    /** Müdürün öğretmene atadığı sınıflar (öğretmen bütün sınıfları görür; ekranlar bunu varsayılan seçim için kullanır). */
    val assignedGroupIds: List<String> = emptyList(),
    /** Veli için kendi çocukları; diğer roller için boş. */
    val children: List<ParticipantDto>,
    val unreadNotifications: Int,
    /** Kurumda açık modüller. İstemci kapalı modüllerin ekranlarını göstermez. */
    val enabledFeatures: List<Feature>,
    /** Kullanıcının henüz onaylamadığı zorunlu KVKK metni varsa true; istemci önce onay ekranını açar. */
    val consentRequired: Boolean,
    /**
     * Kurum kapatıldıysa dolu: yalnızca kurum yöneticisi girebilir ve yalnızca verileri dışa aktarabilir.
     * İstemci normal ekranlar yerine kapanış ekranını gösterir.
     */
    val closure: OrganizationClosureDto? = null,
)

/** Kapatılan kurumun bekleme süresi: [deletionDueAt] anında veriler kalıcı silinir. */
@Serializable
data class OrganizationClosureDto(val closedAt: Instant, val deletionDueAt: Instant)

/** Kurum verisi dışa aktarımı: süreli indirme linki. */
@Serializable
data class OrganizationExportDto(
    val url: String,
    val expiresAt: Instant,
    val sizeBytes: Long,
    /** ZIP içindeki kayıt tablosu sayısı. */
    val tables: Int,
    /** ZIP içindeki medya dosyası sayısı. */
    val mediaFiles: Int,
)

// ---------- Kimlik doğrulama ----------

@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
    /** Açılacak bağlam (üyelik); verilmezse bu hesapta en son kullanılan. Kurum sorulmaz. */
    val membershipId: String? = null,
    /**
     * Girişin yapıldığı sekme (veli / personel). Verilirse yalnız bu kitleye uyan üyelik açılır; hesapta uyan üyelik
     * yoksa şifre doğrulandıktan sonra 403 `wrong_login_tab` döner. Verilmezse eski davranış (her üyelik).
     */
    val audience: LoginAudience? = null,
)

/** Giriş sekmesi: veli girişi ya da personel girişi (veli dışındaki bütün kurum rolleri, [AccessRules.ALL_STAFF]). */
@Serializable
enum class LoginAudience(val title: String) {
    GUARDIAN("Veli girişi"),
    STAFF("Personel girişi");

    fun matches(role: Role): Boolean = when (this) {
        GUARDIAN -> role == Role.GUARDIAN
        STAFF -> role in AccessRules.ALL_STAFF
    }
}

/** Bağlam değiştirme: hesabın açık üyeliklerinden biri. */
@Serializable
data class SwitchContextRequest(val membershipId: String)

/** Girişli hesabın davet kodunu kabul etmesi. */
@Serializable
data class AcceptInviteRequest(
    val code: String,
    /** Davetteki numaraya gönderilen doğrulama kodu (SMS açıksa gerekir; bkz. [InvitePreviewResponse.phoneVerification]). */
    val phoneCode: String? = null,
)

/** Bağlam listesindeki kurum: kimliği, adı ve logosu. Kurumun içeriği ve rengi burada yoktur (renk her kurumda aynı). */
@Serializable
data class ContextOrganizationDto(
    val id: String,
    val name: String,
    val logoUrl: String? = null,
    val brandVersion: Int = 1,
)

/** Bağlamın çocuğu (veli bağlamında): seçicide fotoğrafı görünür. */
@Serializable
data class ContextChildDto(
    val id: String,
    val firstName: String,
    val lastName: String,
    val photoUrl: String? = null,
)

/**
 * Bir bağlam: hesabın bir kurumdaki üyeliği (veli ya da personel). Uygulama üstteki seçicide veli bağlamlarının
 * çocuklarını, personel bağlamlarını kurum logosuyla gösterir. Aynı kurumdaki kardeşler aynı bağlamdadır:
 * aralarında geçişte token değişmez. Renk her kurumda aynıdır.
 */
@Serializable
data class ContextDto(
    val membershipId: String,
    val role: Role,
    val organization: ContextOrganizationDto,
    val children: List<ContextChildDto> = emptyList(),
    val unreadNotifications: Int = 0,
    /** Bu isteği yapan token'ın bağlamı. */
    val current: Boolean = false,
)

@Serializable
data class RedeemInviteRequest(
    val code: String,
    val displayName: String,
    val email: String,
    val password: String,
    /** Davetteki numaraya gönderilen doğrulama kodu (SMS açıksa gerekir). */
    val phoneCode: String? = null,
)

/** Davetin kapsadığı bir çocuk: adı ve velinin yakınlığı (Anne, Baba ...). */
@Serializable
data class InvitedChild(val firstName: String, val relation: String)

@Serializable
data class InvitePreviewResponse(
    val organizationName: String,
    /** Davet velinin bu kurumdaki tüm çocuklarını kapsar; kabul edince hepsi aynı hesaba bağlanır. */
    val children: List<InvitedChild>,
    val expiresAt: Instant,
    /** true: kabulden önce davetteki numaraya gelen kod istenir. */
    val phoneVerification: Boolean = false,
    /** Kodun gideceği numara, gizlenmiş ("+90 5•• ••• •• 33"). */
    val maskedPhone: String? = null,
)

/** Doğrulama kodu gönderildi: hangi numaraya, ne zamana kadar geçerli. */
@Serializable
data class PhoneCodeSentResponse(val maskedPhone: String, val expiresAt: Instant)

/** Hesabın telefon numarasını değiştirme, 1. adım: yeni numaraya kod gönderilir. */
@Serializable
data class StartPhoneChangeRequest(val phone: String)

/** 2. adım: yeni numaraya gelen kod; doğruysa numara değişir (hesap ve çocuklar aynı kalır). */
@Serializable
data class ConfirmPhoneChangeRequest(val code: String)

/**
 * Kişinin kendi giriş e-postasını değiştirmesi, 1. adım: mevcut şifre ve yeni adres. Yeni adrese 6 haneli kod gider;
 * giriş adresi ancak kod doğrulanınca değişir. Yeniden istemek bekleyen değişikliğin yerine geçer.
 */
@Serializable
data class StartEmailChangeRequest(val newEmail: String, val currentPassword: String)

/** Kodun gönderildiği adres (maskeli) ve son geçerlilik zamanı. */
@Serializable
data class EmailCodeSentResponse(val maskedEmail: String, val expiresAt: Instant)

/** 2. adım: yeni adrese gelen kod; doğruysa giriş adresi değişir, eski adrese bilgi gider. */
@Serializable
data class ConfirmEmailChangeRequest(val code: String)

@Serializable
data class AuthResponse(val token: String, val expiresAt: Instant, val user: UserDto)

/**
 * Çocuğa veli ekle. Davet kurumdaki veli numarası başınadır: aynı numaranın açık daveti varsa çocuk o davete eklenir
 * (tek link, tüm kardeşler). Veli bu kurumda zaten bağlıysa link gitmez; veli uygulamadan onaylar.
 */
@Serializable
data class CreateInviteRequest(
    val participantId: String,
    /** Yakınlık: Anne, Baba, Babaanne ... */
    val relation: String,
    /** Velinin cep numarası. Her velinin daveti kendi numarasına bağlıdır; kabulde bu numaraya kod gider. */
    val phone: String? = null,
    /** Velinin adı (panelde listede görünür; hesabı açarken veli kendisi yazar). */
    val guardianName: String? = null,
    /** true (varsayılan): davet linki SMS ile gönderilir (SMS kanalı açıksa). Link panelden de paylaşılabilir. */
    val sendSms: Boolean = true,
)

/** Kayıt sırasında girilen veli; kayıt kaydedilince davet açılır ve link SMS ile gider. */
@Serializable
data class NewGuardianRequest(val relation: String, val phone: String, val name: String? = null)

/** Daveti yeniden gönder: eski link geçersiz olur, aynı veliye yeni link üretilir. */
@Serializable
data class ResendInviteRequest(
    val sendSms: Boolean = false,
    /** Numarasız eski davet yenilenirken velinin numarası; numaralı davette boş bırakılır (aynı numara kalır). */
    val phone: String? = null,
)

@Serializable
enum class InviteStatus(val title: String) {
    OPEN("Bekliyor"),
    USED("Kabul edildi"),
    EXPIRED("Süresi doldu"),
    CANCELED("İptal edildi"),
}

/** Velinin uygulamada onayını bekleyen çocuk ekleme isteği (kurum, bağlı veliye kardeşi sonradan ekledi). */
@Serializable
data class PendingInviteDto(val code: String, val children: List<InvitedChild>, val createdAt: Instant)

/** Davetin kapsadığı çocuk (panel görünümü). */
@Serializable
data class InviteChildDto(val participantId: String, val firstName: String, val relation: String)

@Serializable
data class InviteDto(
    val code: String,
    /** Davetin kapsadığı çocuklar: aynı kurumda aynı velinin tüm kardeşleri tek davettedir. */
    val children: List<InviteChildDto>,
    val expiresAt: Instant,
    val usedAt: Instant? = null,
    /** Veliye gönderilecek link; uygulama ve web bu linki açınca kod hazır gelir. */
    val link: String,
    val phone: String? = null,
    val guardianName: String? = null,
    val canceledAt: Instant? = null,
    val status: InviteStatus = InviteStatus.OPEN,
    /** Bu işlemde link SMS ile gönderildi mi (SMS kanalı kapalıysa false; link paylaşılır). */
    val smsSent: Boolean = false,
    /**
     * Kabulde numaraya gelen kod istenecek mi. false ise (SMS kanalı kapalı ya da numarasız eski davet) link tek
     * başına çocuğu bağlar: yalnızca velinin kendisine gönderilmelidir.
     */
    val requiresPhoneCode: Boolean = false,
    /** true: veli bu kurumda zaten bağlı; link gönderilmez, veli uygulamadan onaylar. */
    val inApp: Boolean = false,
)

@Serializable
data class CreateParticipantRequest(
    val groupId: String,
    val firstName: String,
    val lastName: String,
    val birthDate: LocalDate? = null,
    val allergies: String? = null,
    val notes: String? = null,
    /** Kayıtla birlikte eklenen veliler: her birine davet açılır, link SMS ile kendiliğinden gider. */
    val guardians: List<NewGuardianRequest> = emptyList(),
    /** Aylık aidat (kuruş) ve ödeme günü (1-31); ikisi birlikte verilir, aidat izni gerekir. */
    val monthlyFeeKurus: Long? = null,
    val feeDueDay: Int? = null,
)

// ---------- Yoklama ----------

@Serializable
enum class AttendanceStatus(val title: String) {
    PRESENT("Geldi"),
    ABSENT("Gelmedi"),
    REPORTED_ABSENT("Veli bildirdi: gelmeyecek"),
    UNKNOWN("İşaretlenmedi"),
}

@Serializable
data class AttendanceEntryDto(
    val participantId: String,
    val participantName: String,
    val date: LocalDate,
    val status: AttendanceStatus,
    val checkInAt: Instant? = null,
    val note: String? = null,
    /** Veli "bugün gelmiyor" bildirdiyse onun notu. */
    val guardianNote: String? = null,
    /** Çocuğun sınıfı ("Tüm öğrenciler" listesinde bölümler ve kayıt için). */
    val groupId: String? = null,
)

@Serializable
data class AttendanceMark(val participantId: String, val status: AttendanceStatus, val note: String? = null)

@Serializable
data class BulkAttendanceRequest(val date: LocalDate, val marks: List<AttendanceMark>)

@Serializable
data class ReportAbsenceRequest(val date: LocalDate, val reason: String? = null)

// ---------- Günlük rapor ----------

@Serializable
enum class MealAmount(val title: String) {
    ALL("Hepsini yedi"),
    MOST("Çoğunu yedi"),
    HALF("Yarısını yedi"),
    LITTLE("Az yedi"),
    NONE("Yemedi"),
}

@Serializable
enum class Mood(val title: String) {
    HAPPY("Neşeli"),
    CALM("Sakin"),
    TIRED("Yorgun"),
    UPSET("Huzursuz"),
    SICK("Hasta"),
}

/** Tüm alanlar isteğe bağlı: toplu girişte yalnızca dolu olanlar uygulanır. */
@Serializable
data class DailyReportFields(
    val breakfast: MealAmount? = null,
    val lunch: MealAmount? = null,
    val snack: MealAmount? = null,
    val napMinutes: Int? = null,
    val mood: Mood? = null,
    val note: String? = null,
)

@Serializable
data class DailyReportDto(
    val participantId: String,
    val participantName: String,
    val date: LocalDate,
    val fields: DailyReportFields,
    val updatedAt: Instant? = null,
    val updatedBy: String? = null,
)

@Serializable
data class ParticipantFieldsOverride(val participantId: String, val fields: DailyReportFields)

/**
 * Toplu giriş: önce [defaults] gruptaki tüm (bugün gelen) çocuklara uygulanır,
 * sonra [overrides] yalnızca farklı olan çocukları düzeltir.
 */
@Serializable
data class BulkDailyReportRequest(
    val date: LocalDate,
    val defaults: DailyReportFields = DailyReportFields(),
    val overrides: List<ParticipantFieldsOverride> = emptyList(),
    /** true ise varsayılanlar yalnızca o gün "geldi" işaretli çocuklara uygulanır. */
    val onlyPresent: Boolean = true,
)

// ---------- İlaç ----------

@Serializable
data class CreateMedicationRequest(
    val name: String,
    val dosage: String,
    val instructions: String? = null,
    /** "12:30" gibi saat; birden çok doz için birden çok kayıt açılır. */
    val timeOfDay: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
)

@Serializable
data class MedicationDto(
    val id: String,
    val participantId: String,
    val participantName: String,
    val name: String,
    val dosage: String,
    val instructions: String? = null,
    val timeOfDay: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val createdByName: String,
    /** İptal edilen talimat silinmez; dozu verilmez, geçmişte kalır. */
    val cancelledAt: Instant? = null,
    val cancelledByName: String? = null,
    val cancelReason: String? = null,
)

@Serializable
data class MedicationDoseDto(
    val medication: MedicationDto,
    val date: LocalDate,
    val givenAt: Instant? = null,
    val givenByName: String? = null,
    val note: String? = null,
)

@Serializable
data class RecordDoseRequest(val date: LocalDate, val note: String? = null)

// ---------- Medya ----------

@Serializable
enum class MediaKind(val title: String) {
    PHOTO("Fotoğraf"),
    VIDEO("Video"),
}

/** Gönderideki bir dosya (sırası listedeki sırasıdır). */
@Serializable
data class PostItemRequest(
    val kind: MediaKind,
    val contentType: String,
    val sizeBytes: Long,
)

/**
 * Yeni gönderi: bir ya da birden fazla fotoğraf / video ve kitle. Kitle sınıflardır ([groupIds]) ya da tüm okul
 * ([wholeSchool]; ORG_BROADCAST izni ister). Veli, çocuğunun sınıfına giden ve tüm okula giden gönderileri görür.
 */
@Serializable
data class CreatePostRequest(
    val groupIds: List<String> = emptyList(),
    val wholeSchool: Boolean = false,
    val caption: String? = null,
    val items: List<PostItemRequest>,
    /**
     * İsteğe bağlı: gönderide görünen çocuklar (kitleyi daraltmaz). Kitledeki sınıflarda kaydı süren çocuklar olmalı ve
     * velisi fotoğraf / video açık rızası vermiş olmalı; rızası olmayan çocuk varsa 409 `media_consent_missing`.
     */
    val participantIds: List<String> = emptyList(),
)

@Serializable
data class UploadTicket(
    val mediaId: String,
    val uploadUrl: String,
    val method: String,
    val headers: Map<String, String>,
    val expiresAt: Instant,
)

/** Gönderinin her dosyası için süreli yükleme linki ([CreatePostRequest.items] ile aynı sırada). */
@Serializable
data class PostUploadTicket(val postId: String, val uploads: List<UploadTicket>)

@Serializable
data class MediaDto(
    val id: String,
    /** Eski (tek sınıflı) medyada sınıf; gönderinin kitlesi [PostDto.groupIds]'tedir. */
    val groupId: String? = null,
    val kind: MediaKind,
    val caption: String? = null,
    val url: String,
    val contentType: String,
    val createdAt: Instant,
    val uploadedByName: String,
    /** Eski paylaşımlarda etiketlenen çocuklar (veliye yalnızca kendi çocukları). Yeni gönderilerde boş. */
    val taggedParticipantIds: List<String> = emptyList(),
    val taggedNames: List<String> = emptyList(),
    /** Videonun küçük resmi (istemcinin yüklediği kare); yoksa boş. */
    val thumbnailUrl: String? = null,
    val postId: String? = null,
)

@Serializable
data class MediaPage(val items: List<MediaDto>, val nextCursor: String? = null)

@Serializable
data class PostDto(
    val id: String,
    val caption: String? = null,
    val createdAt: Instant,
    val uploadedByName: String,
    /** Tüm okula gönderildi. */
    val wholeSchool: Boolean = false,
    /** Gönderildiği sınıflar (veliye yalnızca kendi çocuklarının sınıfları). */
    val groupIds: List<String> = emptyList(),
    val groupNames: List<String> = emptyList(),
    /** Fotoğraflar ve videolar, yüklendiği sırayla. */
    val media: List<MediaDto>,
)

@Serializable
data class PostPage(val items: List<PostDto>, val nextCursor: String? = null)

// ---------- Duyuru ve etkinlik ----------

@Serializable
data class AnnouncementDto(
    val id: String,
    val groupId: String? = null,
    val groupName: String? = null,
    val title: String,
    val body: String,
    val createdAt: Instant,
    val createdByName: String,
    /**
     * Okundu bilgisi, yalnızca personele: kitledeki velilerden kaçı gördü / kitle kaç veli (bkz. [AnnouncementReadReportDto]).
     * Velide null.
     */
    val seenCount: Int? = null,
    val audienceCount: Int? = null,
    /** Yalnızca veliye: bu duyuruyu daha önce gördü mü (görüldü bildirimi tekrar gönderilmesin). Personelde null. */
    val seenByMe: Boolean? = null,
)

/**
 * Duyurunun okundu raporu (personel). Kitle: duyurunun hedefindeki (kurum geneli ya da sınıf) **şu an** aktif
 * çocukların, hesabı açık velileri; birden çok çocuğu olan veli bir kez sayılır. Kitleden çıkmış velinin eski
 * "gördü" kaydı sayılmaz. Personelin çocuk kapsamı dışındaki veliler listede yer almaz.
 */
@Serializable
data class AnnouncementReadReportDto(
    val announcementId: String,
    val audienceCount: Int,
    val seenCount: Int,
    /** İlk görenden son görene. */
    val seen: List<AnnouncementReaderDto>,
    /** Ada göre. */
    val notSeen: List<AnnouncementReaderDto>,
)

@Serializable
data class AnnouncementReaderDto(
    val guardianId: String,
    val guardianName: String,
    /** Kitledeki çocukları ("Defne Çelik"). */
    val childNames: List<String>,
    val groupNames: List<String>,
    /** İlk gördüğü an; görmediyse null. */
    val seenAt: Instant? = null,
)

@Serializable
data class CreateAnnouncementRequest(val title: String, val body: String, val groupId: String? = null)

@Serializable
enum class ConsentDecision(val title: String) {
    APPROVED("İzin verildi"),
    DECLINED("İzin verilmedi"),
}

@Serializable
data class EventDto(
    val id: String,
    val groupId: String? = null,
    val groupName: String? = null,
    val title: String,
    val description: String,
    val startsAt: Instant,
    val endsAt: Instant? = null,
    val location: String? = null,
    val requiresConsent: Boolean,
    /** Yüklenen kapak görseli; varsa [coverPreset]'in önüne geçer. */
    val coverUrl: String? = null,
    /** Hazır kapak setinden seçilen. */
    val coverPreset: EventCoverPreset? = null,
    /** Veli için: kendi çocuklarının onay durumu. */
    val myConsents: List<ConsentDto> = emptyList(),
    /** Öğretmen ve yönetici için özet. */
    val approvedCount: Int = 0,
    val declinedCount: Int = 0,
    val pendingCount: Int = 0,
)

@Serializable
data class CreateEventRequest(
    val title: String,
    val description: String,
    val startsAt: Instant,
    val endsAt: Instant? = null,
    val location: String? = null,
    val groupId: String? = null,
    val requiresConsent: Boolean = false,
    val coverPreset: EventCoverPreset? = null,
)

@Serializable
data class ConsentDto(
    val participantId: String,
    val participantName: String,
    val decision: ConsentDecision? = null,
    val decidedByName: String? = null,
    val decidedAt: Instant? = null,
    /** Çocuğun sınıfı: personelin izin listesi kurum geneli etkinlikte sınıf sınıf gruplanır. */
    val groupId: String? = null,
    val groupName: String? = null,
)

@Serializable
data class ConsentRequest(val participantId: String, val decision: ConsentDecision)

// ---------- Yemek listesi ----------

@Serializable
data class MenuDayDto(
    val date: LocalDate,
    val breakfast: String,
    val lunch: String,
    val snack: String,
)

@Serializable
data class UpsertMenuRequest(val days: List<MenuDayDto>)

// ---------- Teslim zinciri ----------

@Serializable
enum class HandoverType(val title: String) {
    ARRIVED("Okula ulaştı"),
    PICKED_UP("Teslim edildi"),
}

@Serializable
data class HandoverDto(
    val id: String,
    val participantId: String,
    val participantName: String,
    val type: HandoverType,
    val at: Instant,
    /** Teslim alan kişinin adı ve yakınlığı (PICKED_UP için zorunlu). */
    val personName: String? = null,
    val relation: String? = null,
    val recordedByName: String,
    val note: String? = null,
    /**
     * Teslimde (PICKED_UP): teslim alan kişi velilerden ya da yetkili kişiler listesinden seçildiyse true;
     * listede olmayan biri teslim aldıysa false (velilere ayrıca bildirilir). Gelişte null.
     */
    val verified: Boolean? = null,
)

@Serializable
data class RecordHandoverRequest(
    val type: HandoverType,
    val personName: String? = null,
    val relation: String? = null,
    val note: String? = null,
    /**
     * Teslim alan kişi listeden seçildiyse kimliği ([PickupPersonDto.id]: veli ya da yetkili kişi). Seçilince ad ve
     * yakınlık listeden gelir; verilmezse [personName] zorunludur ve kayıt doğrulanmamış sayılır.
     */
    val pickupPersonId: String? = null,
)

/** Velinin "bugün çocuğu kim alacak?" seçimi. */
@Serializable
enum class PickupPlanWho(val title: String) {
    MOTHER("Anne"),
    FATHER("Baba"),
    OTHER("Başka biri"),
}

/**
 * Velinin bugünkü teslim planı (çocuk + gün başına tek kayıt; yeniden seçilince üzerine yazılır). Öğretmen teslim
 * ederken görür. [OTHER] için ad ve yakınlık isteğe bağlıdır.
 */
@Serializable
data class PickupPlanDto(
    val participantId: String,
    val date: LocalDate,
    val who: PickupPlanWho,
    val personName: String? = null,
    val relation: String? = null,
    val setByName: String,
    val setAt: Instant,
)

/** Gün her zaman kurumun bugünüdür (kurum saat dilimine göre). */
@Serializable
data class PickupPlanRequest(
    val who: PickupPlanWho,
    val personName: String? = null,
    val relation: String? = null,
) {
    companion object {
        const val MAX_TEXT = 100
    }
}

// ---------- Anket ----------

@Serializable
data class PollOptionDto(val id: String, val text: String, val votes: Int)

/**
 * Anket türü. [TEXT] seçeneksizdir: veli yazılı yanıt verir. Seçmeli anketlere ayrıca yorum alanı açılabilir
 * ([PollDto.allowComment]).
 */
@Serializable
enum class PollKind(val title: String) {
    SINGLE("Tek seçmeli"),
    MULTIPLE("Çok seçmeli"),
    TEXT("Yazılı yanıt"),
}

/**
 * Yazılı yanıt ya da seçmeli ankette bırakılan yorum. Personel hepsini, veli yalnızca kendisininkini görür.
 * Anonim ankette [userName] boş gelir: yanıtın kime ait olduğu kimseye gösterilmez.
 */
@Serializable
data class PollCommentDto(val userName: String?, val text: String, val createdAt: Instant)

@Serializable
data class PollDto(
    val id: String,
    val groupId: String? = null,
    val question: String,
    /** Eski istemciler için: [kind] == MULTIPLE. */
    val multipleChoice: Boolean,
    val closesAt: Instant? = null,
    val options: List<PollOptionDto>,
    val myOptionIds: List<String>,
    /** Yanıt veren kişi sayısı (yalnızca yazılı yanıt verenler dahil). */
    val totalVoters: Int,
    val createdByName: String,
    val createdAt: Instant,
    val kind: PollKind = if (multipleChoice) PollKind.MULTIPLE else PollKind.SINGLE,
    val allowComment: Boolean = false,
    val myComment: String? = null,
    val comments: List<PollCommentDto> = emptyList(),
    val anonymous: Boolean = false,
)

@Serializable
data class CreatePollRequest(
    val question: String,
    /** [PollKind.TEXT] için boş; seçmeli ankette 2-10 seçenek. */
    val options: List<String> = emptyList(),
    /** Eski istemciler için; [kind] verilirse yok sayılır. */
    val multipleChoice: Boolean = false,
    val groupId: String? = null,
    val closesAt: Instant? = null,
    val kind: PollKind? = null,
    val allowComment: Boolean = false,
    /** Anonim anket: yanıt verenlerin adı kimseye (öğretmen ve müdür dahil) gösterilmez. Sonradan değiştirilemez. */
    val anonymous: Boolean = false,
) {
    companion object {
        const val MAX_OPTIONS = 10
        const val MAX_COMMENT = 1000
    }
}

/** Oy veren velinin, anketin kitlesindeki çocuğu ([relation]: "Anne", "Baba" ...). */
@Serializable
data class PollVoterChildDto(val participantId: String, val name: String, val groupName: String? = null, val relation: String? = null)

@Serializable
data class PollVoterDto(val userId: String, val name: String, val children: List<PollVoterChildDto>, val votedAt: Instant)

/**
 * Bir seçeneğe oy veren veliler. [votes] sonuçtaki sayıdır; personelin çocuk kapsamı dışında kalan veliler listede
 * yer almaz, yalnızca [hiddenVoters] olarak sayılır ([voters].size + [hiddenVoters] == [votes]).
 * Çok seçmeli ankette bir veli seçtiği her seçeneğin altında görünür.
 */
@Serializable
data class PollOptionVotersDto(
    val optionId: String,
    val text: String,
    val votes: Int,
    val voters: List<PollVoterDto>,
    val hiddenVoters: Int = 0,
)

/** Anket sonuçlarında kim neye oy verdi (yalnızca personel; anonim ankette hiç verilmez). Yazılı ankette [options] boştur. */
@Serializable
data class PollVotersDto(val pollId: String, val question: String, val options: List<PollOptionVotersDto>)

/** Seçmeli ankette [optionIds]; yazılı ankette [comment] yanıtın kendisidir. Yeniden gönderilirse önceki yanıt değişir. */
@Serializable
data class VoteRequest(val optionIds: List<String> = emptyList(), val comment: String? = null)

// ---------- Mesajlaşma (öğretmen ↔ veli, çocuk bazında) ----------

/**
 * Konuşma. Çocuk konuşmasında çocuk ve veli doludur. Personel ↔ personel birebir konuşmada ([direct]) çocuk ve veli
 * alanları boş metindir (eski istemciler çözebilsin diye null değil); karşıdaki kişi [peerId] / [peerName].
 */
@Serializable
data class ThreadDto(
    val id: String,
    val participantId: String,
    val participantName: String,
    val guardianId: String,
    val guardianName: String,
    val lastMessage: String? = null,
    val lastMessageAt: Instant? = null,
    val unreadCount: Int,
    /** Birebir konuşmada veliyle yazışan personel (muhasebe, servis); sınıf konuşmasında boş. */
    val staffId: String? = null,
    val staffName: String? = null,
    /** Personel ↔ personel birebir konuşma mı? */
    val direct: Boolean = false,
    /** Birebir personel konuşmasında karşıdaki kişi (isteyene göre). */
    val peerId: String? = null,
    val peerName: String? = null,
    /**
     * Platform Yönetimi ↔ kurum yöneticisi konuşması mı ("Platform · Sistem mesajı")? Yalnızca alıcı yönetici görür;
     * çocuk, veli ve karşı personel alanları boştur.
     */
    val platform: Boolean = false,
)

/** Personelin başka bir personelle birebir konuşması: [userId] karşıdaki kişi. Varsa var olan konuşma döner. */
@Serializable
data class OpenDirectThreadRequest(val userId: String)

/**
 * Konuşma açma. Müdür ve öğretmen çocuğun sınıf konuşmasını açar; diğer personel (muhasebe, servis) veliyle kendi
 * birebir konuşmasını açar. Veli [staffId] verirse o personelle birebir, vermezse sınıfla yazışır.
 */
@Serializable
data class OpenThreadRequest(val participantId: String, val guardianId: String? = null, val staffId: String? = null)

@Serializable
data class MessageDto(
    val id: String,
    val threadId: String,
    val senderId: String,
    val senderName: String,
    /** Platform mesajında boş (gönderen kurum kullanıcısı değildir). */
    val senderRole: Role? = null,
    val body: String,
    val createdAt: Instant,
    /** Platform Yönetimi'nden gelen sistem mesajı: [senderId] "platform", [senderName] "Platform". */
    val platform: Boolean = false,
    /**
     * Karşı tarafın mesajı ilk gördüğü an (görüldü); henüz görmediyse boş. Karşı taraf: veli ↔ personel konuşmasında veli
     * ya da personel (sınıftaki öğretmenlerden biri), birebir konuşmada öbür kişi, platform konuşmasında platform / yönetici.
     */
    val seenAt: Instant? = null,
)

@Serializable
data class SendMessageRequest(val body: String)

// ---------- Aidat ----------

@Serializable
/**
 * Aylık aidat kaydının durumu; ödemelerden hesaplanır, ayrıca saklanmaz.
 * Ödenen toplam tutara ulaştıysa [PAID]; ulaşmadıysa son ödeme günü geçmişse [OVERDUE], geçmemişse [UNPAID] (bekliyor).
 * Kısmi ödeme durumu değiştirmez; [FeeChargeDto.paidKurus] ve [FeeChargeDto.remainingKurus] gösterir.
 */
enum class FeeStatus(val title: String) {
    PAID("Ödendi"),
    UNPAID("Bekliyor"),
    OVERDUE("Gecikti"),
}

@Serializable
data class FeePeriodDto(
    val id: String,
    val name: String,
    /** Kuruş cinsinden tutar (ör. 1250000 = ₺12.500,00). */
    val amountKurus: Long,
    val dueDate: LocalDate,
    val paidCount: Int,
    val unpaidCount: Int,
    val overdueCount: Int,
)

@Serializable
data class CreateFeePeriodRequest(val name: String, val amountKurus: Long, val dueDate: LocalDate)

@Serializable
data class FeeChargeDto(
    val id: String,
    val periodId: String,
    val periodName: String,
    val participantId: String,
    val participantName: String,
    val groupName: String,
    val amountKurus: Long,
    val dueDate: LocalDate,
    val status: FeeStatus,
    /** Tamamı ödendiyse son ödemenin zamanı. */
    val paidAt: Instant? = null,
    /** Son ödemenin notu. */
    val paymentNote: String? = null,
    val lastReminderAt: Instant? = null,
    /** Ödenen toplam (kısmi ödemeler dahil) ve kalan. */
    val paidKurus: Long = 0,
    val remainingKurus: Long = 0,
    val payments: List<FeePaymentDto> = emptyList(),
    /** Aylık plandan üretildiyse ay (YYYY-AA); tek seferlik dönemde boş. */
    val month: String? = null,
    /** Ödenmemişse son ödeme gününden bu yana geçen gün (kurumun saat dilimiyle); değilse 0. */
    val overdueDays: Int = 0,
)

/** Eski "ödendi / ödenmedi" işareti: ödendi kalan tutarı tek ödeme olarak yazar, ödenmedi ödemeleri siler. */
@Serializable
data class SetPaymentRequest(val paid: Boolean, val note: String? = null)

@Serializable
data class MessageTemplateDto(
    val id: String,
    val title: String,
    val body: String,
    val category: TemplateCategory = TemplateCategory.FEE,
    val createdByName: String? = null,
)

/**
 * [chargeIds] boşsa tüm gecikmiş borçlara gönderilir.
 * Metindeki {veli}, {cocuk}, {donem}, {tutar}, {kalan}, {sonOdeme} yer tutucuları doldurulur.
 */
@Serializable
data class SendFeeReminderRequest(
    val chargeIds: List<String> = emptyList(),
    val body: String,
    val title: String = "Aidat hatırlatması",
)

@Serializable
data class SendFeeReminderResponse(val notifiedGuardians: Int, val charges: Int)

// ---------- Bildirim ----------

@Serializable
data class NotificationDto(
    val id: String,
    val type: String,
    val title: String,
    val body: String,
    val createdAt: Instant,
    val readAt: Instant? = null,
    /** İstemcinin ilgili ekrana gitmesi için: ör. {"participantId": "...", "date": "2026-12-13"} */
    val data: Map<String, String> = emptyMap(),
    /** Bilinmeyen (eski) türde boş. */
    val category: NotificationCategory? = null,
)

@Serializable
data class MarkNotificationsReadRequest(val ids: List<String> = emptyList(), val all: Boolean = false)

@Serializable
data class RegisterDeviceRequest(val token: String, val platform: String)

// ---------- Genel ----------

@Serializable
data class OkResponse(val ok: Boolean = true)

@Serializable
data class ErrorResponse(val code: String, val message: String)

/** Veli ana ekranı: bir çocuğun o günkü tüm özeti tek istekte. */
@Serializable
data class ChildTodayDto(
    val participant: ParticipantDto,
    val date: LocalDate,
    val attendance: AttendanceEntryDto,
    val report: DailyReportDto? = null,
    val handovers: List<HandoverDto>,
    val medications: List<MedicationDoseDto>,
    val menu: MenuDayDto? = null,
    val latestMedia: List<MediaDto>,
    val sleep: List<SleepRecordDto> = emptyList(),
    /** Velinin bugün için bildirdiği teslim planı (yoksa ya da teslim modülü kapalıysa null). */
    val pickupPlan: PickupPlanDto? = null,
)
