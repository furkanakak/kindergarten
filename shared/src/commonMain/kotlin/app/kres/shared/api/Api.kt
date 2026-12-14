package app.kres.shared.api

import app.kres.shared.i18n.LanguageDto
import app.kres.shared.i18n.TextPackDto
import app.kres.shared.model.*
import app.kres.shared.model.AccessRules.ADMIN_ONLY
import app.kres.shared.model.AccessRules.ALL_STAFF
import app.kres.shared.model.AccessRules.CHILD_CARE_READERS
import app.kres.shared.model.AccessRules.CLASSROOM
import app.kres.shared.model.AccessRules.CLASSROOM_AND_DRIVER
import app.kres.shared.model.AccessRules.HANDOVER_READERS
import app.kres.shared.model.AccessRules.MESSAGING
import app.kres.shared.model.Feature.*
import app.kres.shared.model.Role.*
import kotlinx.serialization.serializer

/*
 * Uygulamanın bütün HTTP API'si tek dosyada.
 *
 * Yeni bir uç nokta eklemek için:
 *   1. Burada tanımla ve [Api.all] listesine ekle.
 *   2. Sunucuda `handle(Api.yeniUcNokta) { ... }` ile işleyicisini yaz.
 * Sunucu, işleyicisi olmayan bir uç nokta görürse açılmaz; web tipleri ve OpenAPI şeması
 * buradan otomatik üretilir.
 *
 * Rol kümeleri (CLASSROOM, CHILD_CARE_READERS ...) ve gerekçeleri AccessRules.kt dosyasındadır.
 * Platform Yönetimi uç noktaları [PlatformApi] nesnesindedir.
 */

private inline fun <reified Res : Any> get(
    path: String, tag: String, summary: String,
    roles: Set<Role>? = null, permission: Permission? = null, feature: Feature? = null,
    query: List<QueryParam> = emptyList(), authenticated: Boolean = true, allowWithoutConsent: Boolean = false,
    allowWhenClosed: Boolean = false, rateLimit: RateLimit? = null, deprecated: Boolean = false,
) = Endpoint<Nothing, Res>(
    HttpVerb.GET, path, null, serializer<Res>(), tag, summary,
    authenticated, roles, permission, feature, allowWithoutConsent, query, allowWhenClosed = allowWhenClosed,
    rateLimit = rateLimit, deprecated = deprecated,
)

/** Gövdesiz silme. */
private fun delete(
    path: String, tag: String, summary: String,
    roles: Set<Role>? = null, permission: Permission? = null, feature: Feature? = null, allowWithoutConsent: Boolean = false,
) = Endpoint<Nothing, OkResponse>(
    HttpVerb.DELETE, path, null, serializer<OkResponse>(), tag, summary,
    true, roles, permission, feature, allowWithoutConsent,
)

private inline fun <reified Req : Any, reified Res : Any> send(
    method: HttpVerb, path: String, tag: String, summary: String,
    roles: Set<Role>? = null, permission: Permission? = null, feature: Feature? = null,
    authenticated: Boolean = true, allowWithoutConsent: Boolean = false, allowWhenClosed: Boolean = false,
    rateLimit: RateLimit? = null, deprecated: Boolean = false,
) = Endpoint<Req, Res>(
    method, path, serializer<Req>(), serializer<Res>(), tag, summary,
    authenticated, roles, permission, feature, allowWithoutConsent, allowWhenClosed = allowWhenClosed,
    rateLimit = rateLimit, deprecated = deprecated,
)

private fun date() = QueryParam("date", ParamType.DATE, description = "YYYY-AA-GG; verilmezse kurumun bugünü")

object Api {
    // ---- Oturum (KVKK onayından önce de çağrılabilir) ----
    val login = send<LoginRequest, AuthResponse>(HttpVerb.POST, "/api/auth/login", "Oturum", "E-posta ve şifreyle giriş", authenticated = false, rateLimit = RateLimit.SENSITIVE)
    val invitePreview = get<InvitePreviewResponse>("/api/auth/invites/{code}", "Oturum", "Davet kodunun hangi çocuğa ait olduğunu gösterir", authenticated = false, rateLimit = RateLimit.SENSITIVE)
    val redeemInvite = send<RedeemInviteRequest, AuthResponse>(HttpVerb.POST, "/api/auth/invites/redeem", "Oturum", "Veli davet koduyla hesabını açar", authenticated = false, rateLimit = RateLimit.SENSITIVE)
    val branding = get<BrandingDto>("/api/organizations/{organizationId}/branding", "Oturum", "Giriş ekranı için kurum markası (kuruma özel uygulama derlemesi kullanır)", authenticated = false)
    val brandingBySlug = get<BrandingDto>("/api/brand/{slug}", "Oturum", "Giriş ekranı için kurum markası, kısa adla (web: /giris?kurum=papatya)", authenticated = false)

    // ---- Metinler (dil paketleri) ----
    val languages = get<List<LanguageDto>>("/api/texts/languages", "Metinler", "Etkin diller ve dil paketi sürümleri", authenticated = false, allowWithoutConsent = true)
    val textPack = get<TextPackDto>(
        "/api/texts/{locale}", "Metinler", "Dil paketi: sunucuda değiştirilen metinler. since verilirse yalnızca o sürümden sonra değişenler",
        query = listOf(QueryParam("since", ParamType.INT, description = "Cihazdaki paket sürümü; 0 ya da yoksa tamamı")),
        authenticated = false, allowWithoutConsent = true,
    )
    val me = get<MeResponse>("/api/me", "Oturum", "Kullanıcı, kurum, izinler, açık modüller, gruplar ve çocuklar", allowWithoutConsent = true, allowWhenClosed = true)
    val registerDevice = send<RegisterDeviceRequest, OkResponse>(HttpVerb.POST, "/api/me/devices", "Oturum", "Anlık bildirim için cihaz kaydı", allowWithoutConsent = true)
    val logout = send<OkResponse, OkResponse>(HttpVerb.POST, "/api/auth/logout", "Oturum", "Bu oturumu kapatır; token sunucuda iptal edilir", allowWithoutConsent = true, allowWhenClosed = true)
    val passwordTokenPreview = get<PasswordTokenPreview>("/api/auth/password-tokens/{token}", "Oturum", "Şifre belirleme linkinin kime ait olduğunu gösterir", authenticated = false, rateLimit = RateLimit.SENSITIVE)
    val completePassword = send<CompletePasswordRequest, AuthResponse>(HttpVerb.POST, "/api/auth/password-tokens/complete", "Oturum", "Linkle yeni şifre belirler; eski oturumlar kapanır", authenticated = false, rateLimit = RateLimit.SENSITIVE)
    val exportOrganization = send<OkResponse, OrganizationExportDto>(
        HttpVerb.POST, "/api/organization/export", "Oturum",
        "Kurumun bütün verisini (kayıtlar JSON, medya dosyaları) tek ZIP olarak hazırlar; süreli indirme linki döner. Kurum kapatıldıktan sonraki 30 günde de çalışır",
        roles = setOf(Role.ADMIN), allowWithoutConsent = true, allowWhenClosed = true, rateLimit = RateLimit.BULK,
    )
    val meta = get<MetaDto>("/api/meta", "Oturum", "Enum etiketleri, yükleme kuralları, bildirim türleri", authenticated = false)

    // ---- KVKK ----
    val legalDocuments = get<List<LegalDocumentDto>>("/api/legal/documents", "KVKK", "Yürürlükteki aydınlatma metni ve açık rıza metinleri, kullanıcının kararıyla", allowWithoutConsent = true)
    val decideConsent = send<DecideConsentRequest, LegalDocumentDto>(HttpVerb.POST, "/api/legal/decisions", "KVKK", "Metni onayla ya da açık rızayı reddet", allowWithoutConsent = true)
    val publishLegalDocument = send<PublishLegalDocumentRequest, LegalDocumentDto>(HttpVerb.POST, "/api/legal/documents", "KVKK", "Metnin yeni sürümünü yayınla; herkesten yeniden onay istenir", permission = Permission.SETTINGS)

    // ---- Kurum ayarları ----
    val settings = get<OrganizationSettingsDto>("/api/organization/settings", "Kurum", "Kurum bilgisi ve modüller", permission = Permission.SETTINGS)
    val updateFeatures = send<UpdateFeaturesRequest, OrganizationSettingsDto>(HttpVerb.PUT, "/api/organization/features", "Kurum", "Paketteki modülleri aç / kapat", permission = Permission.SETTINGS)
    val institutionNotices = get<List<InstitutionNoticeDto>>("/api/organization/notices", "Kurum", "Platform ekibinin kuruma duyuruları", ADMIN_ONLY)

    // ---- Personel ve paket yönetimi (yalnızca müdür: STAFF yetkisi rolden gelir, devredilemez) ----
    val staff = get<List<StaffMemberDto>>("/api/staff", "Personel", "Personel hesapları, izinleri ve sınıfları", ADMIN_ONLY, Permission.STAFF)
    val createStaff = send<CreateStaffRequest, StaffAccountResponse>(HttpVerb.POST, "/api/staff", "Personel", "Personel hesabı açar; şifre belirleme linki döner", ADMIN_ONLY, Permission.STAFF)
    val updateStaff = send<UpdateStaffRequest, StaffMemberDto>(HttpVerb.PUT, "/api/staff/{userId}", "Personel", "Rol, izin ve sınıf (sistemden çıkarma ayrı uç noktadadır)", ADMIN_ONLY, Permission.STAFF)
    val staffPasswordReset = send<OkResponse, PasswordLinkDto>(HttpVerb.POST, "/api/staff/{userId}/password-reset", "Personel", "Personel için şifre sıfırlama linki üretir", ADMIN_ONLY, Permission.STAFF)
    val deactivateStaff = send<StaffStatusRequest, StaffMemberDto>(HttpVerb.POST, "/api/staff/{userId}/deactivate", "Personel", "Kişiyi sistemden çıkarır: hesap pasife alınır, oturumları hemen düşer; kayıt silinmez", ADMIN_ONLY, Permission.STAFF)
    val reactivateStaff = send<StaffStatusRequest, StaffMemberDto>(HttpVerb.POST, "/api/staff/{userId}/reactivate", "Personel", "Sistemden çıkarılan kişinin hesabını geri açar", ADMIN_ONLY, Permission.STAFF)
    val staffAccessLog = get<List<StaffAccessEventDto>>("/api/staff/access-log", "Personel", "Yetki değişiklik kaydı: hesap açma, rol, izin, çıkarma ve geri açma; kim, kime, ne zaman (yeniden eskiye)", ADMIN_ONLY, Permission.STAFF)

    // ---- Kurum, grup, çocuk ----
    val groups = get<List<GroupDto>>("/api/groups", "Kurum", "Erişilebilen gruplar (sınıflar)")
    val groupParticipants = get<List<ParticipantDto>>(
        "/api/groups/{groupId}/participants", "Kurum", "Gruptaki çocuklar (alerji ve not yalnızca sınıf personeline)", ALL_STAFF,
        query = listOf(QueryParam("includeInactive", ParamType.BOOLEAN, description = "Arşivlenmiş kayıtlar da gelsin (yalnızca ENROLLMENT)")),
    )
    val participant = get<ParticipantDetailDto>("/api/participants/{participantId}", "Kurum", "Çocuk ayrıntısı ve velileri (telefon yalnızca sınıf ve kayıt personeline)")
    val createParticipant = send<CreateParticipantRequest, ParticipantDto>(HttpVerb.POST, "/api/participants", "Kurum", "Yeni çocuk kaydı ve sınıfa atama (yalnızca müdür)", ADMIN_ONLY)
    val updateParticipant = send<UpdateParticipantRequest, ParticipantDto>(HttpVerb.PUT, "/api/participants/{participantId}", "Kurum", "Çocuk kaydını güncelle; sınıf değiştirme ve arşivleme (kayıt silme) yalnızca müdür", permission = Permission.ENROLLMENT)
    val createInvite = send<CreateInviteRequest, InviteDto>(HttpVerb.POST, "/api/invites", "Kurum", "Veli için davet kodu üretir", permission = Permission.ENROLLMENT)
    val invites = get<List<InviteDto>>("/api/participants/{participantId}/invites", "Kurum", "Çocuğun davet kodları", permission = Permission.ENROLLMENT)

    // ---- Veli ana ekranı ----
    val childToday = get<ChildTodayDto>("/api/participants/{participantId}/today", "Veli", "Çocuğun günü tek ekranda (kapalı modüllerin alanları boş gelir)", CHILD_CARE_READERS, query = listOf(date()))

    // ---- Yoklama ----
    val groupAttendance = get<List<AttendanceEntryDto>>("/api/groups/{groupId}/attendance", "Yoklama", "Grubun günlük yoklaması", CLASSROOM_AND_DRIVER, feature = ATTENDANCE, query = listOf(date()))
    val saveAttendance = send<BulkAttendanceRequest, List<AttendanceEntryDto>>(HttpVerb.PUT, "/api/groups/{groupId}/attendance", "Yoklama", "Toplu yoklama kaydı", CLASSROOM, feature = ATTENDANCE)
    val syncAttendance = send<AttendanceSyncRequest, List<AttendanceSyncResultDto>>(
        HttpVerb.POST, "/api/sync/attendance", "Yoklama", "Çevrimdışı alınan yoklamaları eşitle (opId ile tekrar güvenli)", CLASSROOM, feature = ATTENDANCE,
    )
    val reportAbsence = send<ReportAbsenceRequest, AttendanceEntryDto>(HttpVerb.POST, "/api/participants/{participantId}/absence", "Yoklama", "Veli: bugün gelmiyor bildirimi", setOf(GUARDIAN), feature = ATTENDANCE)

    // ---- Günlük rapor ----
    val groupReports = get<List<DailyReportDto>>("/api/groups/{groupId}/daily-reports", "Günlük rapor", "Grubun günlük raporları", CLASSROOM, feature = DAILY_REPORT, query = listOf(date()))
    val saveGroupReports = send<BulkDailyReportRequest, List<DailyReportDto>>(HttpVerb.PUT, "/api/groups/{groupId}/daily-reports", "Günlük rapor", "Toplu giriş: varsayılan + istisnalar", CLASSROOM, feature = DAILY_REPORT)
    val participantReports = get<List<DailyReportDto>>(
        "/api/participants/{participantId}/daily-reports", "Günlük rapor", "Çocuğun rapor geçmişi", CHILD_CARE_READERS, feature = DAILY_REPORT,
        query = listOf(QueryParam("from", ParamType.DATE), QueryParam("to", ParamType.DATE)),
    )

    // ---- İlaç ----
    val participantMedications = get<List<MedicationDto>>("/api/participants/{participantId}/medications", "İlaç", "Çocuğun ilaç talimatları", CHILD_CARE_READERS, feature = MEDICATION)
    val createMedication = send<CreateMedicationRequest, MedicationDto>(HttpVerb.POST, "/api/participants/{participantId}/medications", "İlaç", "Veli ilaç talimatı girer (sağlık rızası gerekir)", CHILD_CARE_READERS, feature = MEDICATION)
    val updateMedication = send<UpdateMedicationRequest, MedicationDto>(HttpVerb.PUT, "/api/medications/{medicationId}", "İlaç", "Talimatı düzelt ya da erken bitir (giren veli veya yönetici)", CHILD_CARE_READERS, feature = MEDICATION)
    val deleteMedication = delete("/api/medications/{medicationId}", "İlaç", "Henüz doz verilmemiş talimatı sil (giren veli veya yönetici)", CHILD_CARE_READERS, feature = MEDICATION)
    val groupDoses = get<List<MedicationDoseDto>>("/api/groups/{groupId}/medication-doses", "İlaç", "Grubun o günkü verilecek ilaçları", CLASSROOM, feature = MEDICATION, query = listOf(date()))
    val recordDose = send<RecordDoseRequest, MedicationDoseDto>(HttpVerb.POST, "/api/medications/{medicationId}/doses", "İlaç", "Öğretmen 'verildi' işaretler, veliye bildirim gider", CLASSROOM, feature = MEDICATION)

    // ---- Aşı ----
    val participantVaccinations = get<List<VaccinationDto>>("/api/participants/{participantId}/vaccinations", "Aşı", "Çocuğun aşı kayıtları ve planı", CHILD_CARE_READERS, feature = VACCINATION)
    val createVaccination = send<SaveVaccinationRequest, VaccinationDto>(HttpVerb.POST, "/api/participants/{participantId}/vaccinations", "Aşı", "Aşı kaydı ekle (sağlık rızası gerekir)", CHILD_CARE_READERS, feature = VACCINATION)
    val updateVaccination = send<SaveVaccinationRequest, VaccinationDto>(HttpVerb.PUT, "/api/vaccinations/{vaccinationId}", "Aşı", "Aşı kaydını düzelt", CHILD_CARE_READERS, feature = VACCINATION)
    val deleteVaccination = delete("/api/vaccinations/{vaccinationId}", "Aşı", "Aşı kaydını sil", CHILD_CARE_READERS, feature = VACCINATION)

    // ---- Medya ----
    val createUpload = send<CreateUploadRequest, UploadTicket>(HttpVerb.POST, "/api/media/uploads", "Medya", "Yükleme için süreli link alır", CLASSROOM, feature = MEDIA)
    val completeUpload = send<OkResponse, MediaDto>(HttpVerb.POST, "/api/media/{mediaId}/complete", "Medya", "Yükleme bitti; etiketli çocukların velilerine bildirim", CLASSROOM, feature = MEDIA)
    val deleteMedia = delete("/api/media/{mediaId}", "Medya", "Fotoğraf / videoyu kaldır (yükleyen ya da yönetici); dosya da silinir", CLASSROOM, feature = MEDIA)
    val media = get<MediaPage>(
        "/api/media", "Medya", "Medya akışı (veli yalnızca kendi çocuğunun etiketli olduğu medyayı görür)", CHILD_CARE_READERS, feature = MEDIA,
        query = listOf(
            QueryParam("groupId"), QueryParam("participantId"),
            QueryParam("cursor", description = "Önceki sayfanın nextCursor değeri"),
            QueryParam("limit", ParamType.INT),
        ),
    )

    // ---- Duyuru ve etkinlik ----
    val announcements = get<List<AnnouncementDto>>("/api/announcements", "Duyuru", "Duyurular, yeniden eskiye", feature = ANNOUNCEMENTS)
    val createAnnouncement = send<CreateAnnouncementRequest, AnnouncementDto>(HttpVerb.POST, "/api/announcements", "Duyuru", "Duyuru yayınla (kurum geneli için ORG_BROADCAST izni)", CLASSROOM, feature = ANNOUNCEMENTS)
    val updateAnnouncement = send<UpdateAnnouncementRequest, AnnouncementDto>(HttpVerb.PUT, "/api/announcements/{announcementId}", "Duyuru", "Duyuruyu düzelt (yazan ya da yönetici)", CLASSROOM, feature = ANNOUNCEMENTS)
    val deleteAnnouncement = delete("/api/announcements/{announcementId}", "Duyuru", "Duyuruyu sil (yazan ya da yönetici)", CLASSROOM, feature = ANNOUNCEMENTS)
    val events = get<List<EventDto>>("/api/events", "Etkinlik", "Etkinlik takvimi", feature = EVENTS, query = listOf(QueryParam("from", ParamType.DATE), QueryParam("to", ParamType.DATE)))
    val createEvent = send<CreateEventRequest, EventDto>(HttpVerb.POST, "/api/events", "Etkinlik", "Etkinlik oluştur (kurum geneli için ORG_BROADCAST izni)", CLASSROOM, feature = EVENTS)
    val updateEvent = send<UpdateEventRequest, EventDto>(HttpVerb.PUT, "/api/events/{eventId}", "Etkinlik", "Etkinliği düzelt (oluşturan ya da yönetici)", CLASSROOM, feature = EVENTS)
    val deleteEvent = delete("/api/events/{eventId}", "Etkinlik", "Etkinliği sil; izin formları da silinir", CLASSROOM, feature = EVENTS)
    val eventConsents = get<List<ConsentDto>>("/api/events/{eventId}/consents", "Etkinlik", "İzin formu durumu", CLASSROOM, feature = EVENTS)
    val giveConsent = send<ConsentRequest, ConsentDto>(HttpVerb.POST, "/api/events/{eventId}/consents", "Etkinlik", "Veli izin verir ya da vermez", setOf(GUARDIAN), feature = EVENTS)

    // ---- Yemek listesi ----
    val menus = get<List<MenuDayDto>>("/api/menus", "Yemek", "Aylık yemek listesi", feature = MENU, query = listOf(QueryParam("month", required = true, description = "YYYY-AA")))
    val upsertMenus = send<UpsertMenuRequest, List<MenuDayDto>>(HttpVerb.PUT, "/api/menus", "Yemek", "Yemek listesini kaydet", permission = Permission.MENU, feature = MENU)

    // ---- Teslim zinciri ----
    val groupHandovers = get<List<HandoverDto>>("/api/groups/{groupId}/handovers", "Teslim", "Grubun teslim kayıtları", CLASSROOM_AND_DRIVER, feature = HANDOVER, query = listOf(date()))
    val participantHandovers = get<List<HandoverDto>>("/api/participants/{participantId}/handovers", "Teslim", "Çocuğun teslim zinciri", HANDOVER_READERS, feature = HANDOVER, query = listOf(date()))
    val recordHandover = send<RecordHandoverRequest, HandoverDto>(HttpVerb.POST, "/api/participants/{participantId}/handovers", "Teslim", "Okula ulaştı / veliye teslim edildi", CLASSROOM_AND_DRIVER, feature = HANDOVER)
    val deleteHandover = delete("/api/handovers/{handoverId}", "Teslim", "Bugünkü yanlış teslim kaydını geri al (kaydeden ya da yönetici)", CLASSROOM_AND_DRIVER, feature = HANDOVER)

    // ---- Teslim alacak kişiler ----
    val pickupPeople = get<List<PickupPersonDto>>("/api/participants/{participantId}/pickup-people", "Teslim zinciri", "Çocuğu teslim alabilecek kişiler: veliler ve yetkili kişiler", HANDOVER_READERS, feature = HANDOVER)
    val addPickupPerson = send<SavePickupPersonRequest, PickupPersonDto>(HttpVerb.POST, "/api/participants/{participantId}/pickup-people", "Teslim zinciri", "Yetkili kişi ekle (veli ya da sınıf personeli)", CHILD_CARE_READERS, feature = HANDOVER)
    val updatePickupPerson = send<SavePickupPersonRequest, PickupPersonDto>(HttpVerb.PUT, "/api/pickup-people/{pickupPersonId}", "Teslim zinciri", "Yetkili kişiyi düzelt", CHILD_CARE_READERS, feature = HANDOVER)
    val removePickupPerson = delete("/api/pickup-people/{pickupPersonId}", "Teslim zinciri", "Yetkili kişiyi listeden çıkar (geçmiş teslim kayıtları kalır)", CHILD_CARE_READERS, feature = HANDOVER)

    // ---- Sağlık kartı ----
    val healthCard = get<HealthCardDto>("/api/participants/{participantId}/health-card", "Sağlık kartı", "Alerjiler, kronik durumlar, acil durum kişileri", CHILD_CARE_READERS, feature = HEALTH_CARD)
    val saveHealthCard = send<SaveHealthCardRequest, HealthCardDto>(HttpVerb.PUT, "/api/participants/{participantId}/health-card", "Sağlık kartı", "Kartı kaydet (sağlık rızası gerekir)", CHILD_CARE_READERS, feature = HEALTH_CARD)

    // ---- Uyku ----
    val groupSleep = get<List<SleepRecordDto>>("/api/groups/{groupId}/sleep", "Uyku", "Sınıfın o günkü uyku kayıtları", CLASSROOM, feature = SLEEP, query = listOf(date()))
    val startSleep = send<SleepBulkRequest, List<SleepRecordDto>>(HttpVerb.POST, "/api/groups/{groupId}/sleep/start", "Uyku", "Seçilen çocuklar uyudu (zaten uyuyanlar atlanır)", CLASSROOM, feature = SLEEP)
    val endSleep = send<SleepBulkRequest, List<SleepRecordDto>>(HttpVerb.POST, "/api/groups/{groupId}/sleep/end", "Uyku", "Seçilen çocuklar uyandı", CLASSROOM, feature = SLEEP)
    val updateSleep = send<UpdateSleepRequest, SleepRecordDto>(HttpVerb.PUT, "/api/sleep/{sleepId}", "Uyku", "Uyku kaydını düzelt", CLASSROOM, feature = SLEEP)
    val deleteSleep = delete("/api/sleep/{sleepId}", "Uyku", "Uyku kaydını sil", CLASSROOM, feature = SLEEP)
    val participantSleep = get<List<SleepRecordDto>>(
        "/api/participants/{participantId}/sleep", "Uyku", "Çocuğun uyku geçmişi", CHILD_CARE_READERS, feature = SLEEP,
        query = listOf(QueryParam("from", ParamType.DATE), QueryParam("to", ParamType.DATE)),
    )

    // ---- Ön kayıt ----
    val preRegistrationForm = get<PreRegistrationFormDto>("/api/public/{slug}/pre-registration", "Ön kayıt", "Başvuru formu için kurum bilgisi ve aydınlatma metni (oturumsuz)", authenticated = false)
    val submitPreRegistration = send<SubmitPreRegistrationRequest, PreRegistrationReceiptDto>(
        HttpVerb.POST, "/api/public/{slug}/pre-registration", "Ön kayıt", "Ön kayıt başvurusu (oturumsuz)", authenticated = false, rateLimit = RateLimit.SENSITIVE,
    )
    val preRegistrations = get<List<PreRegistrationDto>>(
        "/api/pre-registrations", "Ön kayıt", "Başvurular, yeniden eskiye", permission = Permission.ENROLLMENT, feature = PRE_REGISTRATION,
        query = listOf(QueryParam("status", description = "PENDING, APPROVED veya REJECTED")),
    )
    val approvePreRegistration = send<ApprovePreRegistrationRequest, PreRegistrationDto>(HttpVerb.POST, "/api/pre-registrations/{preRegistrationId}/approve", "Ön kayıt", "Onayla: çocuk kaydı açılır, veliye davet gider (yalnızca müdür)", ADMIN_ONLY, feature = PRE_REGISTRATION)
    val rejectPreRegistration = send<RejectPreRegistrationRequest, PreRegistrationDto>(HttpVerb.POST, "/api/pre-registrations/{preRegistrationId}/reject", "Ön kayıt", "Reddet (yalnızca müdür)", ADMIN_ONLY, feature = PRE_REGISTRATION)

    // ---- Görseller ----
    val uploadMyPhoto = send<ImageUploadRequest, ImageUploadTicket>(HttpVerb.POST, "/api/me/photo", "Görsel", "Profil fotoğrafı için yükleme linki", allowWithoutConsent = true)
    val deleteMyPhoto = delete("/api/me/photo", "Görsel", "Profil fotoğrafını kaldır", allowWithoutConsent = true)
    val uploadParticipantPhoto = send<ImageUploadRequest, ImageUploadTicket>(HttpVerb.POST, "/api/participants/{participantId}/photo", "Görsel", "Çocuk fotoğrafı için yükleme linki (veli ya da sınıf personeli)", CHILD_CARE_READERS)
    val deleteParticipantPhoto = delete("/api/participants/{participantId}/photo", "Görsel", "Çocuk fotoğrafını kaldır", CHILD_CARE_READERS)
    val uploadEventCover = send<ImageUploadRequest, ImageUploadTicket>(HttpVerb.POST, "/api/events/{eventId}/cover", "Görsel", "Etkinlik kapağı için yükleme linki", CLASSROOM, feature = EVENTS)
    val setEventCoverPreset = send<SetEventCoverRequest, EventDto>(HttpVerb.PUT, "/api/events/{eventId}/cover", "Görsel", "Hazır kapak setinden seç (yüklenen kapak kaldırılır)", CLASSROOM, feature = EVENTS)
    val deleteEventCover = delete("/api/events/{eventId}/cover", "Görsel", "Kapağı kaldır", CLASSROOM, feature = EVENTS)
    val uploadVideoThumbnail = send<ImageUploadRequest, ImageUploadTicket>(HttpVerb.POST, "/api/media/{mediaId}/thumbnail", "Görsel", "Video küçük resmi için yükleme linki", CLASSROOM, feature = MEDIA)
    val completeImageUpload = send<OkResponse, ImageDto>(HttpVerb.POST, "/api/uploads/{uploadId}/complete", "Görsel", "Yükleme bitti: görseli yerine koy", allowWithoutConsent = true)

    // ---- Bülten ----
    val bulletins = get<List<BulletinDto>>("/api/bulletins", "Bülten", "Bültenler; veli yalnızca yayındakileri görür", feature = BULLETIN)
    val bulletin = get<BulletinDto>("/api/bulletins/{bulletinId}", "Bülten", "Bülten", feature = BULLETIN)
    val createBulletin = send<SaveBulletinRequest, BulletinDto>(HttpVerb.POST, "/api/bulletins", "Bülten", "Taslak bülten (kurum geneli için ORG_BROADCAST izni)", CLASSROOM, feature = BULLETIN)
    val updateBulletin = send<SaveBulletinRequest, BulletinDto>(HttpVerb.PUT, "/api/bulletins/{bulletinId}", "Bülten", "Bülteni düzelt", CLASSROOM, feature = BULLETIN)
    val publishBulletin = send<OkResponse, BulletinDto>(HttpVerb.POST, "/api/bulletins/{bulletinId}/publish", "Bülten", "Yayınla; veliler bildirim alır", CLASSROOM, feature = BULLETIN)
    val deleteBulletin = delete("/api/bulletins/{bulletinId}", "Bülten", "Bülteni sil", CLASSROOM, feature = BULLETIN)

    // ---- Döküman paylaşımı ----
    val documents = get<List<DocumentDto>>("/api/documents", "Belge", "Paylaşılan belgeler, yeniden eskiye", feature = DOCUMENTS, query = listOf(QueryParam("participantId")))
    val createDocument = send<CreateDocumentRequest, DocumentUploadTicket>(HttpVerb.POST, "/api/documents", "Belge", "Belge kaydı aç ve süreli yükleme linki al (kitle: kurum, sınıf ya da tek çocuk)", CLASSROOM, feature = DOCUMENTS)
    val completeDocument = send<OkResponse, DocumentDto>(HttpVerb.POST, "/api/documents/{documentId}/complete", "Belge", "Yükleme bitti: belgeyi yayınla, velilere bildir", CLASSROOM, feature = DOCUMENTS)
    val documentDownload = get<DownloadLinkDto>("/api/documents/{documentId}/download", "Belge", "Süreli indirme linki", feature = DOCUMENTS)
    val deleteDocument = delete("/api/documents/{documentId}", "Belge", "Belgeyi sil (dosya da silinir)", CLASSROOM, feature = DOCUMENTS)

    // ---- Veli onayları ----
    val approvals = get<List<ApprovalRequestDto>>("/api/approvals", "Onay", "Onay formları, yeniden eskiye", feature = APPROVALS)
    val createApproval = send<CreateApprovalRequest, ApprovalRequestDto>(HttpVerb.POST, "/api/approvals", "Onay", "Onay formu gönder (gezi, fotoğraf izni ...)", CLASSROOM, feature = APPROVALS)
    val deleteApproval = delete("/api/approvals/{approvalId}", "Onay", "Onay formunu sil (yanıtlar da silinir)", CLASSROOM, feature = APPROVALS)
    val approvalResponses = get<List<ApprovalResponseDto>>("/api/approvals/{approvalId}/responses", "Onay", "Çocuk başına yanıt durumu", CLASSROOM, feature = APPROVALS)
    val respondApproval = send<RespondApprovalRequest, ApprovalResponseDto>(HttpVerb.POST, "/api/approvals/{approvalId}/responses", "Onay", "Veli onaylar ya da reddeder (son güne kadar değiştirilebilir)", setOf(GUARDIAN), feature = APPROVALS)

    // ---- Mesaj oluşturucu ----
    val messageTemplates = get<List<MessageTemplateDto>>("/api/message-templates", "Mesaj oluşturucu", "Kurumun hazır metinleri", CLASSROOM, query = listOf(QueryParam("category")))
    val createMessageTemplate = send<SaveMessageTemplateRequest, MessageTemplateDto>(HttpVerb.POST, "/api/message-templates", "Mesaj oluşturucu", "Şablon ekle", CLASSROOM)
    val updateMessageTemplate = send<SaveMessageTemplateRequest, MessageTemplateDto>(HttpVerb.PUT, "/api/message-templates/{templateId}", "Mesaj oluşturucu", "Şablonu düzelt", CLASSROOM)
    val deleteMessageTemplate = delete("/api/message-templates/{templateId}", "Mesaj oluşturucu", "Şablonu sil", CLASSROOM)
    val composeOptions = get<ComposeOptionsDto>("/api/compose/options", "Mesaj oluşturucu", "Yer tutucular ve açık kanallar (SMS yalnızca sağlayıcı tanımlıysa)", CLASSROOM, feature = ANNOUNCEMENTS)
    val composePreview = send<ComposeRequest, ComposePreviewDto>(HttpVerb.POST, "/api/compose/preview", "Mesaj oluşturucu", "Kişiye özel metinlerin önizlemesi; gönderilmez", CLASSROOM, feature = ANNOUNCEMENTS)
    val composeSend = send<ComposeRequest, ComposeResultDto>(HttpVerb.POST, "/api/compose/send", "Mesaj oluşturucu", "Velilere kişiye özel mesaj gönder", CLASSROOM, feature = ANNOUNCEMENTS, rateLimit = RateLimit.BULK)

    // ---- Gelişim ----
    val participantDevelopment = get<List<DevelopmentAssessmentDto>>("/api/participants/{participantId}/development", "Gelişim", "Çocuğun gelişim değerlendirmeleri, yeniden eskiye", CHILD_CARE_READERS, feature = DEVELOPMENT)
    val saveDevelopment = send<SaveDevelopmentRequest, DevelopmentAssessmentDto>(HttpVerb.PUT, "/api/participants/{participantId}/development", "Gelişim", "Değerlendirmeyi kaydet (aynı gün yeniden kaydedilirse yenilenir)", CLASSROOM, feature = DEVELOPMENT)
    val deleteDevelopment = delete("/api/development/{assessmentId}", "Gelişim", "Değerlendirmeyi sil", CLASSROOM, feature = DEVELOPMENT)

    // ---- Raporlar (müdür, öğretmen; aidat raporu muhasebe paketi ister) ----
    private val reportRange = listOf(
        QueryParam("from", ParamType.DATE, description = "Verilmezse ayın başı"), QueryParam("to", ParamType.DATE, description = "Verilmezse bugün"),
        QueryParam("groupId"),
    )
    val attendanceReport = get<AttendanceReportDto>("/api/reports/attendance", "Rapor", "Devam raporu: çocuk başına gün sayıları ve oran", permission = Permission.REPORTS, feature = ATTENDANCE, query = reportRange)
    val feeReport = get<FeeReportDto>(
        "/api/reports/fees", "Rapor", "Aidat raporu: aylara göre beklenen, tahsil edilen, kalan", permission = Permission.FEES, feature = FEES,
        query = listOf(QueryParam("from", description = "YYYY-AA"), QueryParam("to", description = "YYYY-AA")),
    )
    val developmentReport = get<DevelopmentReportDto>("/api/reports/development", "Rapor", "Gelişim raporu: alan ortalamaları ve çocuk başına son seviye", CLASSROOM, Permission.REPORTS, feature = DEVELOPMENT, query = reportRange)

    // ---- Servis rotaları (servis paketi; rotayı müdür kurar) ----
    val transportRoutes = get<List<TransportRouteDto>>("/api/transport/routes", "Servis", "Rotalar (servis görevlisi yalnızca kendi rotalarını görür)", permission = Permission.TRANSPORT, feature = HANDOVER)
    val createRoute = send<SaveRouteRequest, TransportRouteDto>(HttpVerb.POST, "/api/transport/routes", "Servis", "Rota oluştur: görevli ve duraklar (yalnızca müdür)", ADMIN_ONLY, feature = HANDOVER)
    val updateRoute = send<SaveRouteRequest, TransportRouteDto>(HttpVerb.PUT, "/api/transport/routes/{routeId}", "Servis", "Rotayı yenile (yalnızca müdür)", ADMIN_ONLY, feature = HANDOVER)
    val deleteRoute = delete("/api/transport/routes/{routeId}", "Servis", "Rotayı sil (yalnızca müdür); teslim kayıtları kalır", ADMIN_ONLY, feature = HANDOVER)
    val routeDay = get<RouteDayDto>("/api/transport/routes/{routeId}/day", "Servis", "Rotanın günü: duraklar, yoklama durumu, teslim zinciri", permission = Permission.TRANSPORT, feature = HANDOVER, query = listOf(date()))

    // ---- Anket ----
    val polls = get<List<PollDto>>("/api/polls", "Anket", "Anketler", feature = POLLS)
    val createPoll = send<CreatePollRequest, PollDto>(HttpVerb.POST, "/api/polls", "Anket", "Anket oluştur (kurum geneli için ORG_BROADCAST izni)", CLASSROOM, feature = POLLS)
    val deletePoll = delete("/api/polls/{pollId}", "Anket", "Anketi sil (oluşturan ya da yönetici)", CLASSROOM, feature = POLLS)
    val vote = send<VoteRequest, PollDto>(HttpVerb.POST, "/api/polls/{pollId}/votes", "Anket", "Oy ver (önceki oy değiştirilir)", setOf(GUARDIAN), feature = POLLS)

    // ---- Mesajlaşma ----
    val threads = get<List<ThreadDto>>("/api/threads", "Mesaj", "Konuşmalar", MESSAGING, feature = MESSAGES)
    val openThread = send<OpenThreadRequest, ThreadDto>(HttpVerb.POST, "/api/threads", "Mesaj", "Konuşmayı aç ya da var olanı getir", MESSAGING, feature = MESSAGES)
    val threadMessages = get<List<MessageDto>>("/api/threads/{threadId}/messages", "Mesaj", "Mesajlar, eskiden yeniye; okundu işaretlenir", MESSAGING, feature = MESSAGES)
    val sendMessage = send<SendMessageRequest, MessageDto>(HttpVerb.POST, "/api/threads/{threadId}/messages", "Mesaj", "Mesaj gönder", MESSAGING, feature = MESSAGES)

    // ---- Aidat (FEES izni: müdür, muhasebe) ----
    val feePeriods = get<List<FeePeriodDto>>("/api/fees/periods", "Aidat", "Aidat dönemleri", permission = Permission.FEES, feature = FEES)
    val createFeePeriod = send<CreateFeePeriodRequest, FeePeriodDto>(HttpVerb.POST, "/api/fees/periods", "Aidat", "Dönem aç; tüm aktif çocuklara borç yazılır", permission = Permission.FEES, feature = FEES)
    val feeCharges = get<List<FeeChargeDto>>(
        "/api/fees/charges", "Aidat", "Borçlar", permission = Permission.FEES, feature = FEES,
        query = listOf(QueryParam("periodId"), QueryParam("status", description = "PAID, UNPAID veya OVERDUE")),
    )
    val setPayment = send<SetPaymentRequest, FeeChargeDto>(
        HttpVerb.POST, "/api/fees/charges/{chargeId}/payment", "Aidat", "Eski: ödendi / ödenmedi işaretle (yerine ödeme kaydı kullanın)",
        permission = Permission.FEES, feature = FEES, deprecated = true,
    )
    val recordPayment = send<RecordPaymentRequest, FeeChargeDto>(HttpVerb.POST, "/api/fees/charges/{chargeId}/payments", "Aidat", "Ödeme kaydet: tarih, yöntem, not; kısmi ödeme olur", permission = Permission.FEES, feature = FEES)
    val deletePayment = delete("/api/fees/payments/{paymentId}", "Aidat", "Yanlış girilen ödemeyi sil", permission = Permission.FEES, feature = FEES)
    val feePlans = get<List<FeePlanDto>>("/api/fees/plans", "Aidat", "Aktif çocukların aylık planları", permission = Permission.FEES, feature = FEES)
    val saveFeePlan = send<SaveFeePlanRequest, FeePlanDto>(HttpVerb.PUT, "/api/participants/{participantId}/fee-plan", "Aidat", "Aylık plan: tutar ve ödeme günü", permission = Permission.FEES, feature = FEES)
    val endFeePlan = delete("/api/participants/{participantId}/fee-plan", "Aidat", "Planı kaldır (yazılmış borçlar kalır)", permission = Permission.FEES, feature = FEES)
    val feeMonth = get<FeeMonthSummaryDto>("/api/fees/months/{month}", "Aidat", "Ayın muhasebe özeti (YYYY-AA)", permission = Permission.FEES, feature = FEES)
    val generateFeeMonth = send<OkResponse, FeeMonthSummaryDto>(HttpVerb.POST, "/api/fees/months/{month}/generate", "Aidat", "Ayı oluştur: planı süren her çocuğa o ayın borcunu yaz (tekrar çağrılabilir)", permission = Permission.FEES, feature = FEES)
    val feeTemplates = get<List<MessageTemplateDto>>("/api/fees/templates", "Aidat", "Hazır hatırlatma şablonları", permission = Permission.FEES, feature = FEES)
    val sendFeeReminder = send<SendFeeReminderRequest, SendFeeReminderResponse>(HttpVerb.POST, "/api/fees/reminders", "Aidat", "Toplu ya da kişiye özel hatırlatma", permission = Permission.FEES, feature = FEES, rateLimit = RateLimit.BULK)
    val participantFees = get<List<FeeChargeDto>>("/api/participants/{participantId}/fees", "Aidat", "Velinin kendi çocuğunun aidat durumu", setOf(GUARDIAN), feature = FEES)

    // ---- Bildirim ----
    val notifications = get<List<NotificationDto>>(
        "/api/notifications", "Bildirim", "Uygulama içi bildirimler, yeniden eskiye (sayfalı)", allowWithoutConsent = true,
        query = listOf(
            QueryParam("before", description = "Bu bildirimden (id) eskiler; sonraki sayfa için son öğenin id'si"),
            QueryParam("limit", ParamType.INT, description = "1-100, varsayılan 50"),
            QueryParam("category", description = "NotificationCategory"),
            QueryParam("unread", ParamType.BOOLEAN, description = "true: yalnızca okunmamışlar"),
        ),
    )
    val notificationSummary = get<NotificationSummaryDto>("/api/notifications/summary", "Bildirim", "Okunmamış sayısı, kategorilere göre", allowWithoutConsent = true)
    val deleteNotification = delete("/api/notifications/{notificationId}", "Bildirim", "Bildirimi sil", allowWithoutConsent = true)
    val clearNotifications = send<OkResponse, OkResponse>(HttpVerb.POST, "/api/notifications/clear", "Bildirim", "Okunmuş bildirimlerin hepsini sil", allowWithoutConsent = true)
    val notificationPreferences = get<List<NotificationPreferenceDto>>("/api/me/notification-preferences", "Bildirim", "Kategori başına anlık bildirim tercihi", allowWithoutConsent = true)
    val saveNotificationPreferences = send<SaveNotificationPreferencesRequest, List<NotificationPreferenceDto>>(HttpVerb.PUT, "/api/me/notification-preferences", "Bildirim", "Anlık bildirim tercihini kaydet", allowWithoutConsent = true)
    val markNotificationsRead = send<MarkNotificationsReadRequest, OkResponse>(HttpVerb.POST, "/api/notifications/read", "Bildirim", "Okundu işaretle", allowWithoutConsent = true)

    /** Kurum uç noktaları (Veli Uygulaması ve Kurum Paneli). */
    val organization: List<Endpoint<*, *>> = listOf(
        login, invitePreview, redeemInvite, branding, brandingBySlug, languages, textPack, me, registerDevice, logout, exportOrganization, passwordTokenPreview, completePassword, meta,
        legalDocuments, decideConsent, publishLegalDocument,
        settings, updateFeatures, institutionNotices,
        staff, createStaff, updateStaff, staffPasswordReset, deactivateStaff, reactivateStaff, staffAccessLog,
        groups, groupParticipants, participant, createParticipant, updateParticipant, createInvite, invites,
        childToday,
        groupAttendance, saveAttendance, syncAttendance, reportAbsence,
        uploadMyPhoto, deleteMyPhoto, uploadParticipantPhoto, deleteParticipantPhoto, uploadEventCover, setEventCoverPreset,
        deleteEventCover, uploadVideoThumbnail, completeImageUpload,
        groupReports, saveGroupReports, participantReports,
        participantMedications, createMedication, updateMedication, deleteMedication, groupDoses, recordDose,
        participantVaccinations, createVaccination, updateVaccination, deleteVaccination,
        createUpload, completeUpload, deleteMedia, media,
        announcements, createAnnouncement, updateAnnouncement, deleteAnnouncement,
        events, createEvent, updateEvent, deleteEvent, eventConsents, giveConsent,
        menus, upsertMenus,
        groupHandovers, participantHandovers, recordHandover, deleteHandover,
        transportRoutes, createRoute, updateRoute, deleteRoute, routeDay,
        pickupPeople, addPickupPerson, updatePickupPerson, removePickupPerson,
        healthCard, saveHealthCard,
        groupSleep, startSleep, endSleep, updateSleep, deleteSleep, participantSleep,
        preRegistrationForm, submitPreRegistration, preRegistrations, approvePreRegistration, rejectPreRegistration,
        polls, createPoll, deletePoll, vote,
        threads, openThread, threadMessages, sendMessage,
        feePeriods, createFeePeriod, feeCharges, setPayment, feeTemplates, sendFeeReminder, participantFees,
        recordPayment, deletePayment, feePlans, saveFeePlan, endFeePlan, feeMonth, generateFeeMonth,
        participantDevelopment, saveDevelopment, deleteDevelopment,
        attendanceReport, feeReport, developmentReport,
        notifications, markNotificationsRead, notificationSummary, deleteNotification, clearNotifications,
        notificationPreferences, saveNotificationPreferences,
        bulletins, bulletin, createBulletin, updateBulletin, publishBulletin, deleteBulletin,
        documents, createDocument, completeDocument, documentDownload, deleteDocument,
        approvals, createApproval, deleteApproval, approvalResponses, respondApproval,
        messageTemplates, createMessageTemplate, updateMessageTemplate, deleteMessageTemplate, composeOptions, composePreview, composeSend,
    )

    /** Sözleşmedeki bütün uç noktalar: kurum + Platform Yönetimi. */
    val all: List<Endpoint<*, *>> by lazy { organization + PlatformApi.all }
}
