package app.kres.shared.api

import app.kres.shared.i18n.LanguageDto
import app.kres.shared.i18n.TextPackDto
import app.kres.shared.model.*
import app.kres.shared.model.AccessRules.ADMIN_ONLY
import app.kres.shared.model.AccessRules.ALL_STAFF
import app.kres.shared.model.AccessRules.CLASSROOM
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
 * Personel uç noktaları modül kuralına bağlıdır (bkz. Modules.kt): öğretmen ve müdür her modülü, yalnız muhasebe ve
 * yalnız servis kendi modüllerini kullanır. Rol kümesi (ALL_STAFF, ADMIN_ONLY) yalnızca veli / personel ayrımını ve
 * müdüre ait işleri belirtir. Veriye kimin ne kadar eriştiği (veli kendi çocuğu, servis kendi rotası) işleyicidedir.
 * Platform Yönetimi uç noktaları [PlatformApi] nesnesindedir.
 */

private inline fun <reified Res> get(
    path: String, tag: String, summary: String,
    roles: Set<Role>? = null, permission: Permission? = null, feature: Feature? = null,
    query: List<QueryParam> = emptyList(), authenticated: Boolean = true, allowWithoutConsent: Boolean = false,
    allowWhenClosed: Boolean = false, rateLimit: RateLimit? = null, deprecated: Boolean = false,
    module: StaffModule? = feature?.staffModule, accountLevel: Boolean = false,
) = Endpoint<Nothing, Res>(
    HttpVerb.GET, path, null, serializer<Res>(), tag, summary,
    authenticated, roles, permission, feature, allowWithoutConsent, query, allowWhenClosed = allowWhenClosed,
    rateLimit = rateLimit, deprecated = deprecated, module = module, accountLevel = accountLevel,
)

/** Gövdesiz silme. */
private fun delete(
    path: String, tag: String, summary: String,
    roles: Set<Role>? = null, permission: Permission? = null, feature: Feature? = null, allowWithoutConsent: Boolean = false,
    module: StaffModule? = feature?.staffModule,
) = Endpoint<Nothing, OkResponse>(
    HttpVerb.DELETE, path, null, serializer<OkResponse>(), tag, summary,
    true, roles, permission, feature, allowWithoutConsent, module = module,
)

private inline fun <reified Req : Any, reified Res : Any> send(
    method: HttpVerb, path: String, tag: String, summary: String,
    roles: Set<Role>? = null, permission: Permission? = null, feature: Feature? = null,
    authenticated: Boolean = true, allowWithoutConsent: Boolean = false, allowWhenClosed: Boolean = false,
    rateLimit: RateLimit? = null, deprecated: Boolean = false, module: StaffModule? = feature?.staffModule,
    accountLevel: Boolean = false,
) = Endpoint<Req, Res>(
    method, path, serializer<Req>(), serializer<Res>(), tag, summary,
    authenticated, roles, permission, feature, allowWithoutConsent, allowWhenClosed = allowWhenClosed,
    rateLimit = rateLimit, deprecated = deprecated, module = module, accountLevel = accountLevel,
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
    val logout = send<OkResponse, OkResponse>(HttpVerb.POST, "/api/auth/logout", "Oturum", "Bu oturumu kapatır; token sunucuda iptal edilir", allowWithoutConsent = true, allowWhenClosed = true, accountLevel = true)
    val contexts = get<List<ContextDto>>(
        "/api/me/contexts", "Oturum",
        "Hesabın bağlamları (kurum üyelikleri): kurum adı, logosu, renkleri, çocuklar ve okunmamış bildirim sayısı. Kurum içeriği dönmez.",
        accountLevel = true,
    )
    val switchContext = send<SwitchContextRequest, AuthResponse>(
        HttpVerb.POST, "/api/auth/context", "Oturum",
        "Aynı cihaz oturumunda başka bir bağlama (kurum üyeliğine) geçer; yeni token döner, çıkış gerekmez",
        accountLevel = true,
    )
    val acceptInvite = send<AcceptInviteRequest, AuthResponse>(
        HttpVerb.POST, "/api/auth/invites/accept", "Oturum",
        "Girişli hesap davet kodunu kabul eder: çocuk bu hesaba bağlanır (başka kurumdaysa yeni bağlam açılır) ve o bağlama geçilir",
        accountLevel = true, rateLimit = RateLimit.SENSITIVE,
    )
    val invitePhoneCode = send<OkResponse, PhoneCodeSentResponse>(
        HttpVerb.POST, "/api/auth/invites/{code}/phone-code", "Oturum",
        "Davetteki numaraya doğrulama kodu gönderir (10 dakika geçerli, en çok 5 deneme)",
        authenticated = false, rateLimit = RateLimit.SENSITIVE,
    )
    val phoneChangeCode = send<StartPhoneChangeRequest, PhoneCodeSentResponse>(
        HttpVerb.POST, "/api/me/phone/code", "Oturum", "Telefon numarasını değiştirme: yeni numaraya doğrulama kodu gönderir",
        accountLevel = true, rateLimit = RateLimit.SENSITIVE,
    )
    val changePhone = send<ConfirmPhoneChangeRequest, OkResponse>(
        HttpVerb.PUT, "/api/me/phone", "Oturum", "Yeni numaraya gelen kodla telefon numarasını değiştirir; hesap ve çocuklar aynı kalır",
        accountLevel = true, rateLimit = RateLimit.SENSITIVE,
    )
    val emailChangeCode = send<StartEmailChangeRequest, EmailCodeSentResponse>(
        HttpVerb.POST, "/api/me/email/code", "Oturum",
        "Giriş e-postasını değiştirme: mevcut şifreyle yeni adrese 6 haneli doğrulama kodu gönderir (30 dakika geçerli)",
        accountLevel = true, rateLimit = RateLimit.SENSITIVE,
    )
    val changeEmail = send<ConfirmEmailChangeRequest, OkResponse>(
        HttpVerb.PUT, "/api/me/email", "Oturum",
        "Yeni adrese gelen kodla giriş e-postasını değiştirir; eski adrese bilgi gider, oturumlar kalır",
        accountLevel = true, rateLimit = RateLimit.SENSITIVE,
    )
    val passwordTokenPreview = get<PasswordTokenPreview>("/api/auth/password-tokens/{token}", "Oturum", "Şifre belirleme linkinin kime ait olduğunu gösterir", authenticated = false, rateLimit = RateLimit.SENSITIVE)
    val completePassword = send<CompletePasswordRequest, AuthResponse>(HttpVerb.POST, "/api/auth/password-tokens/complete", "Oturum", "Linkle yeni şifre belirler; eski oturumlar kapanır", authenticated = false, rateLimit = RateLimit.SENSITIVE)
    val forgotPassword = send<ForgotPasswordRequest, OkResponse>(
        HttpVerb.POST, "/api/auth/password-reset", "Oturum",
        "Şifremi unuttum: hesap varsa e-postaya tek kullanımlık, 1 saat geçerli sıfırlama linki gider. Yanıt her durumda aynıdır (hesabın varlığı anlaşılmaz)",
        authenticated = false, rateLimit = RateLimit.SENSITIVE,
    )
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
    val saveHealthScope = send<SaveHealthScopeRequest, OrganizationSettingsDto>(HttpVerb.PUT, "/api/organization/health-scope", "Kurum", "Öğretmen sağlık ve ilaç verisini yalnız kendi sınıfında görsün (varsayılan kapalı)", permission = Permission.SETTINGS)
    val organizationLogo = send<UpdateLogoRequest, BrandingDto>(
        HttpVerb.PUT, "/api/organization/branding/logo", "Kurum",
        "Kurum logosu (PNG, JPEG, WebP); yalnız logo olarak görünür, uygulamanın rengini değiştirmez", ADMIN_ONLY,
    )
    val recordAudit = get<List<RecordAuditDto>>(
        "/api/audit", "Kurum", "İşlem kaydı: yoklama, aidat, ilaç ve çocuk kaydı değişiklikleri; kim, ne, ne zaman (yeniden eskiye)", ADMIN_ONLY,
        query = listOf(
            QueryParam("entity", description = "AuditEntity"), QueryParam("participantId"),
            QueryParam("before", description = "Sayfalama: önceki sayfanın son kaydının zamanı"), QueryParam("limit", ParamType.INT),
        ),
    )

    // ---- Personel ve paket yönetimi (yalnızca müdür: STAFF yetkisi rolden gelir, devredilemez) ----
    val staff = get<List<StaffMemberDto>>("/api/staff", "Personel", "Personel hesapları, izinleri ve sınıfları", ADMIN_ONLY, Permission.STAFF)
    val createStaff = send<CreateStaffRequest, StaffAccountResponse>(HttpVerb.POST, "/api/staff", "Personel", "Personel hesabı açar; şifre belirleme linki döner", ADMIN_ONLY, Permission.STAFF)
    val updateStaff = send<UpdateStaffRequest, StaffMemberDto>(HttpVerb.PUT, "/api/staff/{userId}", "Personel", "Ad, telefon, e-posta, rol, izin ve sınıf (sistemden çıkarma ayrı uç noktadadır)", ADMIN_ONLY, Permission.STAFF)
    val staffPasswordReset = send<OkResponse, PasswordLinkDto>(HttpVerb.POST, "/api/staff/{userId}/password-reset", "Personel", "Personel için şifre sıfırlama linki üretir", ADMIN_ONLY, Permission.STAFF)
    val deactivateStaff = send<StaffStatusRequest, StaffMemberDto>(HttpVerb.POST, "/api/staff/{userId}/deactivate", "Personel", "Kişiyi sistemden çıkarır: hesap pasife alınır, oturumları hemen düşer; kayıt silinmez", ADMIN_ONLY, Permission.STAFF)
    val reactivateStaff = send<StaffStatusRequest, StaffMemberDto>(HttpVerb.POST, "/api/staff/{userId}/reactivate", "Personel", "Sistemden çıkarılan kişinin hesabını geri açar", ADMIN_ONLY, Permission.STAFF)
    val saveStaffModules = send<SaveStaffModulesRequest, StaffMemberDto>(HttpVerb.PUT, "/api/staff/{userId}/modules", "Personel", "Kişiye özel modül izni: yalnız muhasebe / yalnız servis olan kişide gizli modülleri tek tek aç", ADMIN_ONLY, Permission.STAFF)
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
    val deleteParticipant = delete("/api/participants/{participantId}", "Kurum", "Çocuk kaydını sil: 30 gün içinde geri alınabilir, sonra kalıcı silinir (yalnızca müdür)", ADMIN_ONLY)
    val deletedParticipants = get<List<DeletedParticipantDto>>("/api/participants/deleted", "Kurum", "Silinen ve henüz geri alınabilen çocuk kayıtları", ADMIN_ONLY)
    val restoreParticipant = send<OkResponse, ParticipantDto>(HttpVerb.POST, "/api/participants/{participantId}/restore", "Kurum", "Silinen çocuk kaydını geri al (30 gün içinde)", ADMIN_ONLY)
    val guardians = get<List<GuardianSummaryDto>>(
        "/api/guardians", "Kurum",
        "Veliler: personelin kapsamındaki çocukların velileri ve bu çocuklar (arama istemcide; telefon yalnızca personele)", ALL_STAFF,
    )
    val guardian = get<GuardianSummaryDto>("/api/guardians/{userId}", "Kurum", "Bir veli: telefonu ve personelin kapsamındaki çocukları", ALL_STAFF)
    val unlinkGuardian = send<GuardianActionRequest, OkResponse>(
        HttpVerb.POST, "/api/participants/{participantId}/guardians/{userId}/unlink", "Kurum",
        "Veliyi çocuktan ayır: o çocuğun verisine erişimi hemen kapanır, geçmiş kalır (yalnızca müdür)", ADMIN_ONLY,
    )
    val relinkGuardian = send<GuardianActionRequest, OkResponse>(
        HttpVerb.POST, "/api/participants/{participantId}/guardians/{userId}/relink", "Kurum", "Ayrılmış veliyi yeniden bağla (yalnızca müdür)", ADMIN_ONLY,
    )
    val deactivateGuardian = send<GuardianActionRequest, OkResponse>(
        HttpVerb.POST, "/api/guardians/{userId}/deactivate", "Kurum", "Veli hesabını pasife al: oturumları kapanır, bildirim almaz (yalnızca müdür)", ADMIN_ONLY,
    )
    val reactivateGuardian = send<GuardianActionRequest, OkResponse>(
        HttpVerb.POST, "/api/guardians/{userId}/reactivate", "Kurum", "Pasif veli hesabını yeniden aç (yalnızca müdür)", ADMIN_ONLY,
    )
    val guardianPasswordReset = send<OkResponse, PasswordResetSentResponse>(
        HttpVerb.POST, "/api/guardians/{userId}/password-reset", "Kurum",
        "Hesabı açık veliye tek kullanımlık şifre sıfırlama bağlantısını yalnızca velinin kendi e-postasına gönderir; bağlantı personele dönmez (yalnızca müdür)",
        ADMIN_ONLY, rateLimit = RateLimit.SENSITIVE,
    )
    val createInvite = send<CreateInviteRequest, InviteDto>(
        HttpVerb.POST, "/api/invites", "Kurum",
        "Çocuğa veli ekle (yalnızca müdür). Davet kurumdaki veli numarası başınadır: açık davet varsa çocuk ona eklenir; veli kurumda zaten bağlıysa uygulamadan onaylar",
        ADMIN_ONLY,
    )
    val resendInvite = send<ResendInviteRequest, InviteDto>(
        HttpVerb.POST, "/api/invites/{code}/resend", "Kurum", "Daveti yeniden gönder: eski link geçersiz olur, yenisi üretilir (yalnızca müdür)", ADMIN_ONLY,
    )
    val cancelInvite = send<OkResponse, InviteDto>(
        HttpVerb.POST, "/api/invites/{code}/cancel", "Kurum", "Kullanılmamış daveti iptal et (yalnızca müdür)", ADMIN_ONLY,
    )
    val guardianInvite = send<ResendInviteRequest, InviteDto>(
        HttpVerb.POST, "/api/guardians/{userId}/invite", "Kurum",
        "Hesabı kapalı (sistemden çıkarılmış) veliye yeni, tek kullanımlık davet linki: velinin kayıtlı çocuklarını kapsar, " +
            "önceki kullanılmamış linki geçersiz olur. Hesabı açık veliye şifre sıfırlama linki gönderilir (yalnızca müdür)",
        ADMIN_ONLY,
    )
    val invites = get<List<InviteDto>>("/api/participants/{participantId}/invites", "Kurum", "Çocuğun davet kodları", permission = Permission.ENROLLMENT)
    val pendingInvites = get<List<PendingInviteDto>>(
        "/api/me/invites", "Kurum", "Velinin uygulamada onayını bekleyen çocuk ekleme istekleri (bu kurumda)", setOf(GUARDIAN),
    )
    val declineInvite = send<OkResponse, OkResponse>(
        HttpVerb.POST, "/api/me/invites/{code}/decline", "Kurum", "Veli çocuk ekleme isteğini reddeder", setOf(GUARDIAN),
    )

    // ---- Veli ana ekranı ----
    val childToday = get<ChildTodayDto>("/api/participants/{participantId}/today", "Veli", "Çocuğun günü tek ekranda (kapalı modüllerin alanları boş gelir)", module = StaffModule.DAILY_CARE, query = listOf(date()))

    // ---- Yoklama ----
    val groupAttendance = get<List<AttendanceEntryDto>>("/api/groups/{groupId}/attendance", "Yoklama", "Grubun günlük yoklaması", ALL_STAFF, feature = ATTENDANCE, query = listOf(date()))
    val saveAttendance = send<BulkAttendanceRequest, List<AttendanceEntryDto>>(HttpVerb.PUT, "/api/groups/{groupId}/attendance", "Yoklama", "Toplu yoklama kaydı (yalnızca bugün; geçmiş gün 409 past_day_locked)", ALL_STAFF, feature = ATTENDANCE)
    val allAttendance = get<List<AttendanceEntryDto>>(
        "/api/attendance", "Yoklama",
        "Tüm öğrenciler: yetkili olunan bütün sınıfların yoklaması, sınıf adına göre sıralı (öğretmen yalnız atandığı sınıflar)",
        ALL_STAFF, feature = ATTENDANCE, query = listOf(date()),
    )
    val syncAttendance = send<AttendanceSyncRequest, List<AttendanceSyncResultDto>>(
        HttpVerb.POST, "/api/sync/attendance", "Yoklama", "Çevrimdışı alınan yoklamaları eşitle (opId ile tekrar güvenli; önceki günün işlemi errorCode past_day_locked ile reddedilir)", ALL_STAFF, feature = ATTENDANCE,
    )
    val reportAbsence = send<ReportAbsenceRequest, AttendanceEntryDto>(HttpVerb.POST, "/api/participants/{participantId}/absence", "Yoklama", "Veli: bugün gelmiyor bildirimi", setOf(GUARDIAN), feature = ATTENDANCE)

    // ---- Günlük rapor ----
    val groupReports = get<List<DailyReportDto>>("/api/groups/{groupId}/daily-reports", "Günlük rapor", "Grubun günlük raporları", ALL_STAFF, feature = DAILY_REPORT, query = listOf(date()))
    val saveGroupReports = send<BulkDailyReportRequest, List<DailyReportDto>>(HttpVerb.PUT, "/api/groups/{groupId}/daily-reports", "Günlük rapor", "Toplu giriş: varsayılan + istisnalar (yemek yalnızca bugün değişir; geçmiş gün 409 past_day_locked)", ALL_STAFF, feature = DAILY_REPORT)
    val participantReports = get<List<DailyReportDto>>(
        "/api/participants/{participantId}/daily-reports", "Günlük rapor", "Çocuğun rapor geçmişi", feature = DAILY_REPORT,
        query = listOf(QueryParam("from", ParamType.DATE), QueryParam("to", ParamType.DATE)),
    )

    // ---- İlaç ----
    val participantMedications = get<List<MedicationDto>>("/api/participants/{participantId}/medications", "İlaç", "Çocuğun ilaç talimatları", feature = MEDICATION)
    val createMedication = send<CreateMedicationRequest, MedicationDto>(HttpVerb.POST, "/api/participants/{participantId}/medications", "İlaç", "Veli ilaç talimatı girer (sağlık rızası gerekir); talimatı yalnız veli verir", setOf(GUARDIAN), feature = MEDICATION)
    val updateMedication = send<UpdateMedicationRequest, MedicationDto>(HttpVerb.PUT, "/api/medications/{medicationId}", "İlaç", "Talimatı düzelt ya da erken bitir (yalnız talimatı veren veli)", setOf(GUARDIAN), feature = MEDICATION)
    val cancelMedication = send<CancelRecordRequest, MedicationDto>(HttpVerb.POST, "/api/medications/{medicationId}/cancel", "İlaç", "Talimatı iptal et (silinmez; veli ya da personel, gerekçeyle)", feature = MEDICATION)
    val groupDoses = get<List<MedicationDoseDto>>("/api/groups/{groupId}/medication-doses", "İlaç", "Grubun o günkü verilecek ilaçları", ALL_STAFF, feature = MEDICATION, query = listOf(date()))
    val recordDose = send<RecordDoseRequest, MedicationDoseDto>(HttpVerb.POST, "/api/medications/{medicationId}/doses", "İlaç", "Öğretmen 'verildi' işaretler, veliye bildirim gider (yalnızca bugün; geçmiş gün 409 past_day_locked)", ALL_STAFF, feature = MEDICATION)

    // ---- Aşı ----
    val participantVaccinations = get<List<VaccinationDto>>("/api/participants/{participantId}/vaccinations", "Aşı", "Çocuğun aşı kayıtları ve planı", feature = VACCINATION)
    val createVaccination = send<SaveVaccinationRequest, VaccinationDto>(HttpVerb.POST, "/api/participants/{participantId}/vaccinations", "Aşı", "Aşı kaydı ekle (sağlık rızası gerekir)", feature = VACCINATION)
    val updateVaccination = send<SaveVaccinationRequest, VaccinationDto>(HttpVerb.PUT, "/api/vaccinations/{vaccinationId}", "Aşı", "Aşı kaydını düzelt", feature = VACCINATION)
    val deleteVaccination = delete("/api/vaccinations/{vaccinationId}", "Aşı", "Aşı kaydını sil", feature = VACCINATION)

    // ---- Medya ----
    val createPost = send<CreatePostRequest, PostUploadTicket>(HttpVerb.POST, "/api/posts", "Gönderi", "Gönderi aç: her fotoğraf / video için süreli yükleme linki (sınıflar ya da tüm okul; tüm okul için ORG_BROADCAST izni; video en fazla 100 MB)", ALL_STAFF, feature = MEDIA)
    val completePost = send<OkResponse, PostDto>(HttpVerb.POST, "/api/posts/{postId}/complete", "Gönderi", "Dosyalar yüklendi; gönderi yayınlanır, kitledeki velilere bildirim gider", ALL_STAFF, feature = MEDIA)
    val deletePost = delete("/api/posts/{postId}", "Gönderi", "Gönderiyi kaldır (paylaşan ya da sınıf personeli); dosyaları da silinir", ALL_STAFF, feature = MEDIA)
    val posts = get<PostPage>(
        "/api/posts", "Gönderi", "Gönderiler (veli: çocuğunun sınıfına ve tüm okula gidenler)", feature = MEDIA,
        query = listOf(
            QueryParam("groupId"),
            QueryParam("cursor", description = "Önceki sayfanın nextCursor değeri"),
            QueryParam("limit", ParamType.INT),
        ),
    )
    val media = get<MediaPage>(
        "/api/media", "Medya", "Gönderilerdeki fotoğraf ve videolar tek tek (participantId: o çocuğun sınıfına giden gönderiler)", feature = MEDIA,
        query = listOf(
            QueryParam("groupId"), QueryParam("participantId"),
            QueryParam("cursor", description = "Önceki sayfanın nextCursor değeri"),
            QueryParam("limit", ParamType.INT),
        ),
    )

    // ---- Duyuru ve etkinlik ----
    val announcements = get<List<AnnouncementDto>>("/api/announcements", "Duyuru", "Duyurular, yeniden eskiye", feature = ANNOUNCEMENTS)
    val createAnnouncement = send<CreateAnnouncementRequest, AnnouncementDto>(HttpVerb.POST, "/api/announcements", "Duyuru", "Duyuru yayınla (kurum geneli için ORG_BROADCAST izni)", ALL_STAFF, feature = ANNOUNCEMENTS)
    val updateAnnouncement = send<UpdateAnnouncementRequest, AnnouncementDto>(HttpVerb.PUT, "/api/announcements/{announcementId}", "Duyuru", "Duyuruyu düzelt (yazan ya da yönetici)", ALL_STAFF, feature = ANNOUNCEMENTS)
    val deleteAnnouncement = delete("/api/announcements/{announcementId}", "Duyuru", "Duyuruyu sil (yazan ya da yönetici)", ALL_STAFF, feature = ANNOUNCEMENTS)
    val markAnnouncementSeen = send<OkResponse, OkResponse>(
        HttpVerb.POST, "/api/announcements/{announcementId}/seen", "Duyuru",
        "Veli duyuruyu gördü: ilk görme anı kaydedilir, tekrarı bir şey değiştirmez. Veli duyurunun kitlesinde olmalı",
        setOf(GUARDIAN), feature = ANNOUNCEMENTS,
    )
    val announcementReads = get<AnnouncementReadReportDto>(
        "/api/announcements/{announcementId}/reads", "Duyuru",
        "Okundu raporu: kitledeki velilerden görenler (ilk görme anıyla) ve henüz görmeyenler",
        ALL_STAFF, feature = ANNOUNCEMENTS,
    )
    val events = get<List<EventDto>>("/api/events", "Etkinlik", "Etkinlik takvimi", feature = EVENTS, query = listOf(QueryParam("from", ParamType.DATE), QueryParam("to", ParamType.DATE)))
    val createEvent = send<CreateEventRequest, EventDto>(HttpVerb.POST, "/api/events", "Etkinlik", "Etkinlik oluştur (kurum geneli için ORG_BROADCAST izni)", ALL_STAFF, feature = EVENTS)
    val updateEvent = send<UpdateEventRequest, EventDto>(HttpVerb.PUT, "/api/events/{eventId}", "Etkinlik", "Etkinliği düzelt (oluşturan ya da yönetici)", ALL_STAFF, feature = EVENTS)
    val deleteEvent = delete("/api/events/{eventId}", "Etkinlik", "Etkinliği sil; izin formları da silinir", ALL_STAFF, feature = EVENTS)
    val eventConsents = get<List<ConsentDto>>("/api/events/{eventId}/consents", "Etkinlik", "İzin formu durumu", ALL_STAFF, feature = EVENTS)
    val giveConsent = send<ConsentRequest, ConsentDto>(HttpVerb.POST, "/api/events/{eventId}/consents", "Etkinlik", "Veli izin verir ya da vermez", setOf(GUARDIAN), feature = EVENTS)

    // ---- Yemek listesi ----
    val menus = get<List<MenuDayDto>>("/api/menus", "Yemek", "Aylık yemek listesi", feature = MENU, query = listOf(QueryParam("month", required = true, description = "YYYY-AA")))
    val upsertMenus = send<UpsertMenuRequest, List<MenuDayDto>>(HttpVerb.PUT, "/api/menus", "Yemek", "Yemek listesini kaydet", permission = Permission.MENU, feature = MENU)

    // ---- Ders programı (öğretmen kendi sınıfını, müdür bütün sınıfları düzenler; veli yalnız yayındakini görür) ----
    val lessonPlan = get<LessonPlanWeekDto>(
        "/api/groups/{groupId}/lesson-plan", "Ders programı", "Sınıfın haftalık ders programı (veli yalnız yayındaki haftayı görür)", feature = LESSON_PLAN,
        query = listOf(QueryParam("week", ParamType.DATE, description = "Haftanın herhangi bir günü; verilmezse kurumun bu haftası")),
    )
    val addLessonEntry = send<SaveLessonEntryRequest, LessonPlanWeekDto>(HttpVerb.POST, "/api/groups/{groupId}/lesson-plan/entries", "Ders programı", "Satır ekle (hafta yoksa taslak açılır)", ALL_STAFF, Permission.LESSON_PLAN, LESSON_PLAN)
    val updateLessonEntry = send<SaveLessonEntryRequest, LessonPlanWeekDto>(HttpVerb.PUT, "/api/lesson-plan-entries/{entryId}", "Ders programı", "Satırı düzelt (aynı hafta içinde)", ALL_STAFF, Permission.LESSON_PLAN, LESSON_PLAN)
    val deleteLessonEntry = delete("/api/lesson-plan-entries/{entryId}", "Ders programı", "Satırı sil", ALL_STAFF, Permission.LESSON_PLAN, LESSON_PLAN)
    val copyLessonWeek = send<LessonWeekRequest, LessonPlanWeekDto>(HttpVerb.POST, "/api/groups/{groupId}/lesson-plan/copy-previous", "Ders programı", "Boş haftayı önceki haftadan başlat (tarihler bir hafta kaydırılır, taslak)", ALL_STAFF, Permission.LESSON_PLAN, LESSON_PLAN)
    val publishLessonWeek = send<LessonWeekRequest, LessonPlanWeekDto>(HttpVerb.POST, "/api/groups/{groupId}/lesson-plan/publish", "Ders programı", "Yayınla ya da değişiklikleri bildir; sınıfın velileri bildirim alır (bitmiş hafta hariç, saatte en çok bir)", ALL_STAFF, Permission.LESSON_PLAN, LESSON_PLAN)

    // ---- Teslim zinciri ----
    val groupHandovers = get<List<HandoverDto>>("/api/groups/{groupId}/handovers", "Teslim", "Grubun teslim kayıtları", ALL_STAFF, feature = HANDOVER, query = listOf(date()))
    val participantHandovers = get<List<HandoverDto>>("/api/participants/{participantId}/handovers", "Teslim", "Çocuğun teslim zinciri", feature = HANDOVER, query = listOf(date()))
    val recordHandover = send<RecordHandoverRequest, HandoverDto>(HttpVerb.POST, "/api/participants/{participantId}/handovers", "Teslim", "Okula ulaştı / veliye teslim edildi", ALL_STAFF, feature = HANDOVER)
    val deleteHandover = delete("/api/handovers/{handoverId}", "Teslim", "Bugünkü yanlış teslim kaydını geri al (kaydeden ya da yönetici; geçmiş gün 409 past_day_locked)", ALL_STAFF, feature = HANDOVER)

    // ---- Teslim alacak kişiler ----
    val pickupPeople = get<List<PickupPersonDto>>("/api/participants/{participantId}/pickup-people", "Teslim zinciri", "Çocuğu teslim alabilecek kişiler: veliler ve yetkili kişiler", feature = HANDOVER)
    val addPickupPerson = send<SavePickupPersonRequest, PickupPersonDto>(HttpVerb.POST, "/api/participants/{participantId}/pickup-people", "Teslim zinciri", "Yetkili kişi ekle (veli ya da sınıf personeli)", feature = HANDOVER)
    val updatePickupPerson = send<SavePickupPersonRequest, PickupPersonDto>(HttpVerb.PUT, "/api/pickup-people/{pickupPersonId}", "Teslim zinciri", "Yetkili kişiyi düzelt", feature = HANDOVER)
    val removePickupPerson = delete("/api/pickup-people/{pickupPersonId}", "Teslim zinciri", "Yetkili kişiyi listeden çıkar (geçmiş teslim kayıtları kalır)", feature = HANDOVER)

    // ---- Velinin bugünkü teslim planı ("Bugün kim alacak?") ----
    val pickupPlan = get<PickupPlanDto?>("/api/participants/{participantId}/pickup-plan", "Teslim zinciri", "Velinin bugün için bildirdiği teslim planı (yoksa null; veli ya da kapsamdaki personel)", feature = HANDOVER)
    val savePickupPlan = send<PickupPlanRequest, PickupPlanDto>(HttpVerb.PUT, "/api/participants/{participantId}/pickup-plan", "Teslim zinciri", "Veli bugün çocuğu kimin alacağını bildirir (gün başına tek kayıt, üzerine yazılır)", setOf(GUARDIAN), feature = HANDOVER)
    val groupPickupPlans = get<List<PickupPlanDto>>("/api/groups/{groupId}/pickup-plans", "Teslim zinciri", "Sınıfın bugünkü teslim planları", ALL_STAFF, feature = HANDOVER)

    // ---- Sağlık kartı ----
    val healthCard = get<HealthCardDto>("/api/participants/{participantId}/health-card", "Sağlık kartı", "Alerjiler, kronik durumlar, acil durum kişileri", feature = HEALTH_CARD)
    val saveHealthCard = send<SaveHealthCardRequest, HealthCardDto>(HttpVerb.PUT, "/api/participants/{participantId}/health-card", "Sağlık kartı", "Kartı kaydet (sağlık rızası gerekir)", feature = HEALTH_CARD)

    // ---- Uyku ----
    val groupSleep = get<List<SleepRecordDto>>("/api/groups/{groupId}/sleep", "Uyku", "Sınıfın o günkü uyku kayıtları", ALL_STAFF, feature = SLEEP, query = listOf(date()))
    val startSleep = send<SleepBulkRequest, List<SleepRecordDto>>(HttpVerb.POST, "/api/groups/{groupId}/sleep/start", "Uyku", "Seçilen çocuklar uyudu (zaten uyuyanlar atlanır)", ALL_STAFF, feature = SLEEP)
    val endSleep = send<SleepBulkRequest, List<SleepRecordDto>>(HttpVerb.POST, "/api/groups/{groupId}/sleep/end", "Uyku", "Seçilen çocuklar uyandı", ALL_STAFF, feature = SLEEP)
    val updateSleep = send<UpdateSleepRequest, SleepRecordDto>(HttpVerb.PUT, "/api/sleep/{sleepId}", "Uyku", "Uyku kaydını düzelt", ALL_STAFF, feature = SLEEP)
    val deleteSleep = delete("/api/sleep/{sleepId}", "Uyku", "Uyku kaydını sil", ALL_STAFF, feature = SLEEP)
    val participantSleep = get<List<SleepRecordDto>>(
        "/api/participants/{participantId}/sleep", "Uyku", "Çocuğun uyku geçmişi", feature = SLEEP,
        query = listOf(QueryParam("from", ParamType.DATE), QueryParam("to", ParamType.DATE)),
    )

    // ---- Ön kayıt ----
    val preRegistrationForm = get<PreRegistrationFormDto>("/api/public/{slug}/pre-registration", "Ön kayıt", "Başvuru formu için kurum bilgisi ve aydınlatma metni (oturumsuz)", authenticated = false)
    val submitPreRegistration = send<SubmitPreRegistrationRequest, PreRegistrationReceiptDto>(
        HttpVerb.POST, "/api/public/{slug}/pre-registration", "Ön kayıt", "Ön kayıt başvurusu (oturumsuz)", authenticated = false, rateLimit = RateLimit.SENSITIVE,
    )
    val preRegistrations = get<List<PreRegistrationDto>>(
        "/api/pre-registrations", "Ön kayıt", "Başvurular, yeniden eskiye", ALL_STAFF, feature = PRE_REGISTRATION,
        query = listOf(QueryParam("status", description = "PENDING, APPROVED veya REJECTED")),
    )
    val approvePreRegistration = send<ApprovePreRegistrationRequest, PreRegistrationDto>(HttpVerb.POST, "/api/pre-registrations/{preRegistrationId}/approve", "Ön kayıt", "Onayla: çocuk kaydı açılır, veliye davet gider (yalnızca müdür)", ADMIN_ONLY, feature = PRE_REGISTRATION)
    val rejectPreRegistration = send<RejectPreRegistrationRequest, PreRegistrationDto>(HttpVerb.POST, "/api/pre-registrations/{preRegistrationId}/reject", "Ön kayıt", "Reddet (yalnızca müdür)", ADMIN_ONLY, feature = PRE_REGISTRATION)

    // ---- Görseller ----
    val uploadMyPhoto = send<ImageUploadRequest, ImageUploadTicket>(HttpVerb.POST, "/api/me/photo", "Görsel", "Profil fotoğrafı için yükleme linki", allowWithoutConsent = true)
    val deleteMyPhoto = delete("/api/me/photo", "Görsel", "Profil fotoğrafını kaldır", allowWithoutConsent = true)
    val uploadParticipantPhoto = send<ImageUploadRequest, ImageUploadTicket>(HttpVerb.POST, "/api/participants/{participantId}/photo", "Görsel", "Çocuk fotoğrafı için yükleme linki (veli ya da personel, velinin fotoğraf izniyle)", module = StaffModule.MEDIA)
    val deleteParticipantPhoto = delete("/api/participants/{participantId}/photo", "Görsel", "Çocuk fotoğrafını kaldır", module = StaffModule.MEDIA)
    val uploadEventCover = send<ImageUploadRequest, ImageUploadTicket>(HttpVerb.POST, "/api/events/{eventId}/cover", "Görsel", "Etkinlik kapağı için yükleme linki", ALL_STAFF, feature = EVENTS)
    val setEventCoverPreset = send<SetEventCoverRequest, EventDto>(HttpVerb.PUT, "/api/events/{eventId}/cover", "Görsel", "Hazır kapak setinden seç (yüklenen kapak kaldırılır)", ALL_STAFF, feature = EVENTS)
    val deleteEventCover = delete("/api/events/{eventId}/cover", "Görsel", "Kapağı kaldır", ALL_STAFF, feature = EVENTS)
    val uploadVideoThumbnail = send<ImageUploadRequest, ImageUploadTicket>(HttpVerb.POST, "/api/media/{mediaId}/thumbnail", "Görsel", "Video küçük resmi için yükleme linki", ALL_STAFF, feature = MEDIA)
    val completeImageUpload = send<OkResponse, ImageDto>(HttpVerb.POST, "/api/uploads/{uploadId}/complete", "Görsel", "Yükleme bitti: görseli yerine koy", allowWithoutConsent = true)

    // ---- Bülten ----
    val bulletins = get<List<BulletinDto>>("/api/bulletins", "Bülten", "Bültenler; veli yalnızca yayındakileri görür", feature = BULLETIN)
    val bulletin = get<BulletinDto>("/api/bulletins/{bulletinId}", "Bülten", "Bülten", feature = BULLETIN)
    val createBulletin = send<SaveBulletinRequest, BulletinDto>(HttpVerb.POST, "/api/bulletins", "Bülten", "Taslak bülten (kurum geneli için ORG_BROADCAST izni)", ALL_STAFF, feature = BULLETIN)
    val updateBulletin = send<SaveBulletinRequest, BulletinDto>(HttpVerb.PUT, "/api/bulletins/{bulletinId}", "Bülten", "Bülteni düzelt", ALL_STAFF, feature = BULLETIN)
    val publishBulletin = send<OkResponse, BulletinDto>(HttpVerb.POST, "/api/bulletins/{bulletinId}/publish", "Bülten", "Yayınla; veliler bildirim alır", ALL_STAFF, feature = BULLETIN)
    val deleteBulletin = delete("/api/bulletins/{bulletinId}", "Bülten", "Bülteni sil", ALL_STAFF, feature = BULLETIN)

    // ---- Döküman paylaşımı ----
    val documents = get<List<DocumentDto>>("/api/documents", "Belge", "Paylaşılan belgeler, yeniden eskiye", feature = DOCUMENTS, query = listOf(QueryParam("participantId")))
    val createDocument = send<CreateDocumentRequest, DocumentUploadTicket>(HttpVerb.POST, "/api/documents", "Belge", "Belge kaydı aç ve süreli yükleme linki al (kitle: kurum, sınıf ya da tek çocuk)", ALL_STAFF, feature = DOCUMENTS)
    val completeDocument = send<OkResponse, DocumentDto>(HttpVerb.POST, "/api/documents/{documentId}/complete", "Belge", "Yükleme bitti: belgeyi yayınla, velilere bildir", ALL_STAFF, feature = DOCUMENTS)
    val documentDownload = get<DownloadLinkDto>("/api/documents/{documentId}/download", "Belge", "Süreli indirme linki", feature = DOCUMENTS)
    val deleteDocument = delete("/api/documents/{documentId}", "Belge", "Belgeyi sil (dosya da silinir)", ALL_STAFF, feature = DOCUMENTS)

    // ---- Veli onayları ----
    val approvals = get<List<ApprovalRequestDto>>("/api/approvals", "Onay", "Onay formları, yeniden eskiye", feature = APPROVALS)
    val createApproval = send<CreateApprovalRequest, ApprovalRequestDto>(HttpVerb.POST, "/api/approvals", "Onay", "Onay formu gönder (gezi, fotoğraf izni ...)", ALL_STAFF, feature = APPROVALS)
    val deleteApproval = delete("/api/approvals/{approvalId}", "Onay", "Onay formunu sil (yanıtlar da silinir)", ALL_STAFF, feature = APPROVALS)
    val approvalResponses = get<List<ApprovalResponseDto>>("/api/approvals/{approvalId}/responses", "Onay", "Çocuk başına yanıt durumu", ALL_STAFF, feature = APPROVALS)
    val respondApproval = send<RespondApprovalRequest, ApprovalResponseDto>(HttpVerb.POST, "/api/approvals/{approvalId}/responses", "Onay", "Veli onaylar ya da reddeder (son güne kadar değiştirilebilir)", setOf(GUARDIAN), feature = APPROVALS)

    // ---- Mesaj oluşturucu ----
    val messageTemplates = get<List<MessageTemplateDto>>("/api/message-templates", "Mesaj oluşturucu", "Kurumun hazır metinleri", ALL_STAFF, module = StaffModule.MESSAGES, query = listOf(QueryParam("category")))
    val createMessageTemplate = send<SaveMessageTemplateRequest, MessageTemplateDto>(HttpVerb.POST, "/api/message-templates", "Mesaj oluşturucu", "Şablon ekle", CLASSROOM, module = StaffModule.MESSAGES)
    val updateMessageTemplate = send<SaveMessageTemplateRequest, MessageTemplateDto>(HttpVerb.PUT, "/api/message-templates/{templateId}", "Mesaj oluşturucu", "Şablonu düzelt", CLASSROOM, module = StaffModule.MESSAGES)
    val deleteMessageTemplate = delete("/api/message-templates/{templateId}", "Mesaj oluşturucu", "Şablonu sil", CLASSROOM, module = StaffModule.MESSAGES)
    val composeOptions = get<ComposeOptionsDto>("/api/compose/options", "Mesaj oluşturucu", "Yer tutucular ve açık kanallar (SMS yalnızca sağlayıcı tanımlıysa)", CLASSROOM, feature = ANNOUNCEMENTS, module = StaffModule.MESSAGES)
    val composePreview = send<ComposeRequest, ComposePreviewDto>(HttpVerb.POST, "/api/compose/preview", "Mesaj oluşturucu", "Kişiye özel metinlerin önizlemesi; gönderilmez", CLASSROOM, feature = ANNOUNCEMENTS, module = StaffModule.MESSAGES)
    val composeSend = send<ComposeRequest, ComposeResultDto>(HttpVerb.POST, "/api/compose/send", "Mesaj oluşturucu", "Velilere kişiye özel mesaj gönder", CLASSROOM, feature = ANNOUNCEMENTS, module = StaffModule.MESSAGES, rateLimit = RateLimit.BULK)

    // ---- Gelişim ----
    val participantDevelopment = get<List<DevelopmentAssessmentDto>>("/api/participants/{participantId}/development", "Gelişim", "Çocuğun gelişim değerlendirmeleri, yeniden eskiye", feature = DEVELOPMENT)
    val saveDevelopment = send<SaveDevelopmentRequest, DevelopmentAssessmentDto>(HttpVerb.PUT, "/api/participants/{participantId}/development", "Gelişim", "Değerlendirmeyi kaydet (aynı gün yeniden kaydedilirse yenilenir)", ALL_STAFF, feature = DEVELOPMENT)
    val deleteDevelopment = delete("/api/development/{assessmentId}", "Gelişim", "Değerlendirmeyi sil", ALL_STAFF, feature = DEVELOPMENT)

    // ---- Raporlar (müdür, öğretmen; aidat raporu muhasebe paketi ister) ----
    private val reportRange = listOf(
        QueryParam("from", ParamType.DATE, description = "Verilmezse ayın başı"), QueryParam("to", ParamType.DATE, description = "Verilmezse bugün"),
        QueryParam("groupId"),
    )
    val attendanceReport = get<AttendanceReportDto>("/api/reports/attendance", "Rapor", "Devam raporu: çocuk başına gün sayıları ve oran", permission = Permission.REPORTS, feature = ATTENDANCE, query = reportRange, module = StaffModule.REPORTS)
    val feeReport = get<FeeReportDto>(
        "/api/reports/fees", "Rapor", "Aidat raporu: aylara göre beklenen, tahsil edilen, kalan", permission = Permission.FEES, feature = FEES, module = StaffModule.REPORTS,
        query = listOf(QueryParam("from", description = "YYYY-AA"), QueryParam("to", description = "YYYY-AA")),
    )
    val developmentReport = get<DevelopmentReportDto>("/api/reports/development", "Rapor", "Gelişim raporu: alan ortalamaları ve çocuk başına son seviye", ALL_STAFF, Permission.REPORTS, feature = DEVELOPMENT, query = reportRange, module = StaffModule.DAILY_CARE)

    // ---- Servis rotaları (servis paketi; rotayı müdür kurar) ----
    val transportRoutes = get<List<TransportRouteDto>>("/api/transport/routes", "Servis", "Rotalar (servis görevlisi yalnızca kendi rotalarını görür)", ALL_STAFF, feature = HANDOVER)
    val createRoute = send<SaveRouteRequest, TransportRouteDto>(HttpVerb.POST, "/api/transport/routes", "Servis", "Rota oluştur: görevli ve duraklar (yalnızca müdür)", ADMIN_ONLY, feature = HANDOVER)
    val updateRoute = send<SaveRouteRequest, TransportRouteDto>(HttpVerb.PUT, "/api/transport/routes/{routeId}", "Servis", "Rotayı yenile (yalnızca müdür)", ADMIN_ONLY, feature = HANDOVER)
    val deleteRoute = delete("/api/transport/routes/{routeId}", "Servis", "Rotayı sil (yalnızca müdür); teslim kayıtları kalır", ADMIN_ONLY, feature = HANDOVER)
    val routeDay = get<RouteDayDto>("/api/transport/routes/{routeId}/day", "Servis", "Rotanın günü: duraklar, yoklama durumu, teslim zinciri", ALL_STAFF, feature = HANDOVER, query = listOf(date()))

    // ---- Anket ----
    val polls = get<List<PollDto>>("/api/polls", "Anket", "Anketler", feature = POLLS)
    val createPoll = send<CreatePollRequest, PollDto>(HttpVerb.POST, "/api/polls", "Anket", "Anket oluştur (kurum geneli için ORG_BROADCAST izni)", ALL_STAFF, feature = POLLS)
    val deletePoll = delete("/api/polls/{pollId}", "Anket", "Anketi sil (oluşturan ya da yönetici)", ALL_STAFF, feature = POLLS)
    val vote = send<VoteRequest, PollDto>(HttpVerb.POST, "/api/polls/{pollId}/votes", "Anket", "Oy ver (önceki oy değiştirilir)", setOf(GUARDIAN), feature = POLLS)
    val pollVoters = get<PollVotersDto>(
        "/api/polls/{pollId}/voters", "Anket",
        "Seçenek başına oy veren veliler ve çocukları; anonim ankette 403 poll_anonymous", ALL_STAFF, feature = POLLS,
    )

    // ---- Mesajlaşma ----
    val threads = get<List<ThreadDto>>("/api/threads", "Mesaj", "Konuşmalar", feature = MESSAGES)
    val openThread = send<OpenThreadRequest, ThreadDto>(HttpVerb.POST, "/api/threads", "Mesaj", "Konuşmayı aç ya da var olanı getir", feature = MESSAGES)
    val openDirectThread = send<OpenDirectThreadRequest, ThreadDto>(
        HttpVerb.POST, "/api/threads/direct", "Mesaj",
        "Personelle birebir konuşmayı aç ya da var olanı getir (aynı kurumda, hesabı ve mesaj modülü açık personel; kendine olmaz)",
        ALL_STAFF, feature = MESSAGES,
    )
    val threadMessages = get<List<MessageDto>>("/api/threads/{threadId}/messages", "Mesaj", "Mesajlar, eskiden yeniye; okundu işaretlenir", feature = MESSAGES)
    val sendMessage = send<SendMessageRequest, MessageDto>(HttpVerb.POST, "/api/threads/{threadId}/messages", "Mesaj", "Mesaj gönder", feature = MESSAGES)

    // ---- Platform Yönetimi'nin yöneticiye mesajları (Mesajlar modülüne bağlı değil: platformun kuruma tek kanalı) ----
    val platformInbox = get<List<ThreadDto>>(
        "/api/platform-inbox", "Mesaj", "Platform Yönetimi'nin size yazdığı konuşmalar (\"Platform · Sistem mesajı\"); Mesajlar modülü kapalı olsa da açık", ADMIN_ONLY,
    )
    val platformInboxMessages = get<List<MessageDto>>(
        "/api/platform-inbox/{threadId}/messages", "Mesaj", "Platform konuşmasının mesajları; okundu ve görüldü işaretlenir", ADMIN_ONLY,
    )
    val replyPlatformInbox = send<SendMessageRequest, MessageDto>(
        HttpVerb.POST, "/api/platform-inbox/{threadId}/messages", "Mesaj", "Platform Yönetimi'ne cevap yaz", ADMIN_ONLY,
    )

    // ---- Aidat (FEES izni: müdür, muhasebe) ----
    val feePeriods = get<List<FeePeriodDto>>("/api/fees/periods", "Aidat", "Aidat dönemleri", permission = Permission.FEES, feature = FEES)
    val createFeePeriod = send<CreateFeePeriodRequest, FeePeriodDto>(HttpVerb.POST, "/api/fees/periods", "Aidat", "Dönem aç; tüm aktif çocuklara borç yazılır", permission = Permission.FEES, feature = FEES)
    val feeCharges = get<List<FeeChargeDto>>(
        "/api/fees/charges", "Aidat", "Borçlar", permission = Permission.FEES, feature = FEES,
        query = listOf(
            QueryParam("periodId"), QueryParam("status", description = "PAID, UNPAID veya OVERDUE"),
            QueryParam("month", description = "YYYY-AA: o ayın aylık aidatları ve son ödeme günü o aya düşen tek seferlik borçlar"),
            QueryParam("participantId", description = "Bir çocuğun bütün borçları (aidat geçmişi)"),
        ),
    )
    val setPayment = send<SetPaymentRequest, FeeChargeDto>(
        HttpVerb.POST, "/api/fees/charges/{chargeId}/payment", "Aidat", "Eski: ödendi / ödenmedi işaretle (yerine ödeme kaydı kullanın)",
        permission = Permission.FEES, feature = FEES, deprecated = true,
    )
    val recordPayment = send<RecordPaymentRequest, FeeChargeDto>(HttpVerb.POST, "/api/fees/charges/{chargeId}/payments", "Aidat", "Ödeme kaydet: tarih, yöntem, not; kısmi ödeme olur", permission = Permission.FEES, feature = FEES)
    val cancelPayment = send<CancelRecordRequest, FeeChargeDto>(HttpVerb.POST, "/api/fees/payments/{paymentId}/cancel", "Aidat", "Yanlış girilen ödemeyi iptal et (silinmez, işlem kaydında kalır)", permission = Permission.FEES, feature = FEES)
    val feePlans = get<List<FeePlanDto>>("/api/fees/plans", "Aidat", "Aktif çocukların aylık planları", permission = Permission.FEES, feature = FEES)
    val saveFeePlan = send<SaveFeePlanRequest, FeePlanDto>(HttpVerb.PUT, "/api/participants/{participantId}/fee-plan", "Aidat", "Aylık plan: tutar ve ödeme günü", permission = Permission.FEES, feature = FEES)
    val endFeePlan = delete("/api/participants/{participantId}/fee-plan", "Aidat", "Planı kaldır (yazılmış borçlar kalır)", permission = Permission.FEES, feature = FEES)
    val feeMonth = get<FeeMonthSummaryDto>("/api/fees/months/{month}", "Aidat", "Ayın muhasebe özeti (YYYY-AA); aylık borçları sunucu kendisi yazar", permission = Permission.FEES, feature = FEES)
    val remindUnpaid = send<OkResponse, RemindUnpaidResponse>(
        HttpVerb.POST, "/api/fees/months/{month}/reminders", "Aidat",
        "Hepsine hatırlat: ayın ödenmemiş borçları için her veliye kişisel tek mesaj (aynı borç 24 saatte bir kez)",
        permission = Permission.FEES, feature = FEES, rateLimit = RateLimit.BULK,
    )
    val feeTemplates = get<List<MessageTemplateDto>>("/api/fees/templates", "Aidat", "Hazır hatırlatma şablonları", permission = Permission.FEES, feature = FEES)
    val sendFeeReminder = send<SendFeeReminderRequest, SendFeeReminderResponse>(HttpVerb.POST, "/api/fees/reminders", "Aidat", "Toplu ya da kişiye özel hatırlatma", permission = Permission.FEES, feature = FEES, rateLimit = RateLimit.BULK)
    val participantFees = get<List<FeeChargeDto>>("/api/participants/{participantId}/fees", "Aidat", "Velinin kendi çocuğunun aidat durumu", setOf(GUARDIAN), feature = FEES)

    // ---- Görüşme defteri (notlar ve kararlar yalnız sınıf öğretmeni ve müdürde; veli yalnız kendi randevusunu ve paylaşılan özeti görür) ----
    val meetings = get<List<MeetingDto>>(
        "/api/meetings", "Görüşme", "Görüşmeler, yeniden eskiye (personel: yetkili sınıfları; veli: kendi randevuları)", feature = MEETINGS,
        query = listOf(QueryParam("participantId"), QueryParam("mine", ParamType.BOOLEAN, description = "true: yalnız üstlendiğim görüşmeler (personel)")),
    )
    val meeting = get<MeetingDto>("/api/meetings/{meetingId}", "Görüşme", "Görüşme ayrıntısı; personele önceki görüşmelerden açık takip maddeleri de gelir", feature = MEETINGS)
    val meetingPendingCount = get<MeetingPendingCountDto>("/api/meetings/pending-count", "Görüşme", "Yanıt bekleyen görüşme istekleri (Menü rozeti)", CLASSROOM, feature = MEETINGS)
    val requestMeeting = send<RequestMeetingRequest, MeetingDto>(HttpVerb.POST, "/api/participants/{participantId}/meetings", "Görüşme", "Veli görüşme ister: konu ve uygun aralıklar", setOf(GUARDIAN), feature = MEETINGS)
    val createMeeting = send<CreateMeetingRequest, MeetingDto>(HttpVerb.POST, "/api/meetings", "Görüşme", "Personel istek olmadan görüşme planlar; velilere bildirim gider", CLASSROOM, feature = MEETINGS)
    val approveMeeting = send<ApproveMeetingRequest, MeetingDto>(HttpVerb.POST, "/api/meetings/{meetingId}/approve", "Görüşme", "İstekteki bir aralığı onayla", CLASSROOM, feature = MEETINGS)
    val proposeMeeting = send<ProposeMeetingRequest, MeetingDto>(HttpVerb.POST, "/api/meetings/{meetingId}/propose", "Görüşme", "Başka saat öner ya da saati değiştir (veli kabul eder)", CLASSROOM, feature = MEETINGS)
    val rejectMeeting = send<CloseMeetingRequest, MeetingDto>(HttpVerb.POST, "/api/meetings/{meetingId}/reject", "Görüşme", "İsteği reddet (gerekçe isteğe bağlı)", CLASSROOM, feature = MEETINGS)
    val acceptMeeting = send<OkResponse, MeetingDto>(HttpVerb.POST, "/api/meetings/{meetingId}/accept", "Görüşme", "Veli önerilen saati kabul eder", setOf(GUARDIAN), feature = MEETINGS)
    val cancelMeeting = send<CloseMeetingRequest, MeetingDto>(HttpVerb.POST, "/api/meetings/{meetingId}/cancel", "Görüşme", "Görüşmeyi iptal et (veli kendi randevusunu, personel yetkili olduğunu)", feature = MEETINGS)
    val markMeetingHeld = send<OkResponse, MeetingDto>(HttpVerb.POST, "/api/meetings/{meetingId}/held", "Görüşme", "Görüştüm: saati geçmiş planlı görüşmeyi yapıldı işaretle", CLASSROOM, feature = MEETINGS)
    val saveMeetingRecord = send<SaveMeetingRecordRequest, MeetingDto>(HttpVerb.PUT, "/api/meetings/{meetingId}/record", "Görüşme", "Görüşme kaydı: katılımcılar, notlar, kararlar, takip maddeleri, özet", CLASSROOM, feature = MEETINGS)
    val shareMeetingSummary = send<OkResponse, MeetingDto>(HttpVerb.POST, "/api/meetings/{meetingId}/share-summary", "Görüşme", "Özeti veliyle paylaş; veliye bildirim gider", CLASSROOM, feature = MEETINGS)
    val setFollowUpDone = send<SetFollowUpDoneRequest, MeetingFollowUpDto>(HttpVerb.POST, "/api/meeting-follow-ups/{followUpId}/done", "Görüşme", "Takip maddesini yapıldı / yapılmadı işaretle", CLASSROOM, feature = MEETINGS)

    // ---- Bildirim ----
    // Bildirim tek yönlüdür: kurum gönderir, veli alır. Kurum tarafının (personel) bildirim alanı yok; uçlar yalnızca velinin.
    val notifications = get<List<NotificationDto>>(
        "/api/notifications", "Bildirim", "Uygulama içi bildirimler, yeniden eskiye (sayfalı)", setOf(GUARDIAN), allowWithoutConsent = true,
        query = listOf(
            QueryParam("before", description = "Bu bildirimden (id) eskiler; sonraki sayfa için son öğenin id'si"),
            QueryParam("limit", ParamType.INT, description = "1-100, varsayılan 50"),
            QueryParam("category", description = "NotificationCategory"),
            QueryParam("unread", ParamType.BOOLEAN, description = "true: yalnızca okunmamışlar"),
        ),
    )
    val notificationSummary = get<NotificationSummaryDto>("/api/notifications/summary", "Bildirim", "Okunmamış sayısı, kategorilere göre", setOf(GUARDIAN), allowWithoutConsent = true)
    val deleteNotification = delete("/api/notifications/{notificationId}", "Bildirim", "Bildirimi sil", setOf(GUARDIAN), allowWithoutConsent = true)
    val clearNotifications = send<OkResponse, OkResponse>(HttpVerb.POST, "/api/notifications/clear", "Bildirim", "Okunmuş bildirimlerin hepsini sil", setOf(GUARDIAN), allowWithoutConsent = true)
    val notificationPreferences = get<List<NotificationPreferenceDto>>("/api/me/notification-preferences", "Bildirim", "Kategori başına anlık bildirim tercihi", setOf(GUARDIAN), allowWithoutConsent = true)
    val saveNotificationPreferences = send<SaveNotificationPreferencesRequest, List<NotificationPreferenceDto>>(HttpVerb.PUT, "/api/me/notification-preferences", "Bildirim", "Anlık bildirim tercihini kaydet", setOf(GUARDIAN), allowWithoutConsent = true)
    val markNotificationsRead = send<MarkNotificationsReadRequest, OkResponse>(HttpVerb.POST, "/api/notifications/read", "Bildirim", "Okundu işaretle", setOf(GUARDIAN), allowWithoutConsent = true)

    /** Kurum uç noktaları (Veli Uygulaması ve Kurum Paneli). */
    val organization: List<Endpoint<*, *>> = listOf(
        login, invitePreview, redeemInvite, branding, brandingBySlug, languages, textPack, me, registerDevice, logout, contexts, switchContext, acceptInvite, invitePhoneCode, phoneChangeCode, changePhone, emailChangeCode, changeEmail, exportOrganization, passwordTokenPreview, completePassword, forgotPassword, guardianPasswordReset, meta,
        legalDocuments, decideConsent, publishLegalDocument,
        settings, updateFeatures, saveHealthScope, organizationLogo, recordAudit,
        staff, createStaff, updateStaff, staffPasswordReset, deactivateStaff, reactivateStaff, saveStaffModules, staffAccessLog,
        groups, groupParticipants, participant, createParticipant, updateParticipant, deleteParticipant, deletedParticipants, restoreParticipant, guardians, guardian, unlinkGuardian, relinkGuardian, deactivateGuardian, reactivateGuardian, createInvite, resendInvite, cancelInvite, guardianInvite, invites, pendingInvites, declineInvite,
        childToday,
        groupAttendance, allAttendance, saveAttendance, syncAttendance, reportAbsence,
        uploadMyPhoto, deleteMyPhoto, uploadParticipantPhoto, deleteParticipantPhoto, uploadEventCover, setEventCoverPreset,
        deleteEventCover, uploadVideoThumbnail, completeImageUpload,
        groupReports, saveGroupReports, participantReports,
        participantMedications, createMedication, updateMedication, cancelMedication, groupDoses, recordDose,
        participantVaccinations, createVaccination, updateVaccination, deleteVaccination,
        createPost, completePost, deletePost, posts, media,
        announcements, createAnnouncement, updateAnnouncement, deleteAnnouncement, markAnnouncementSeen, announcementReads,
        events, createEvent, updateEvent, deleteEvent, eventConsents, giveConsent,
        menus, upsertMenus,
        lessonPlan, addLessonEntry, updateLessonEntry, deleteLessonEntry, copyLessonWeek, publishLessonWeek,
        groupHandovers, participantHandovers, recordHandover, deleteHandover,
        transportRoutes, createRoute, updateRoute, deleteRoute, routeDay,
        pickupPeople, addPickupPerson, updatePickupPerson, removePickupPerson,
        pickupPlan, savePickupPlan, groupPickupPlans,
        healthCard, saveHealthCard,
        groupSleep, startSleep, endSleep, updateSleep, deleteSleep, participantSleep,
        preRegistrationForm, submitPreRegistration, preRegistrations, approvePreRegistration, rejectPreRegistration,
        polls, createPoll, deletePoll, vote, pollVoters,
        threads, openThread, openDirectThread, threadMessages, sendMessage,
        platformInbox, platformInboxMessages, replyPlatformInbox,
        feePeriods, createFeePeriod, feeCharges, setPayment, feeTemplates, sendFeeReminder, participantFees,
        recordPayment, cancelPayment, feePlans, saveFeePlan, endFeePlan, feeMonth, remindUnpaid,
        participantDevelopment, saveDevelopment, deleteDevelopment,
        attendanceReport, feeReport, developmentReport,
        notifications, markNotificationsRead, notificationSummary, deleteNotification, clearNotifications,
        notificationPreferences, saveNotificationPreferences,
        bulletins, bulletin, createBulletin, updateBulletin, publishBulletin, deleteBulletin,
        documents, createDocument, completeDocument, documentDownload, deleteDocument,
        approvals, createApproval, deleteApproval, approvalResponses, respondApproval,
        messageTemplates, createMessageTemplate, updateMessageTemplate, deleteMessageTemplate, composeOptions, composePreview, composeSend,
        meetings, meeting, meetingPendingCount, requestMeeting, createMeeting, approveMeeting, proposeMeeting, rejectMeeting, acceptMeeting,
        cancelMeeting, markMeetingHeld, saveMeetingRecord, shareMeetingSummary, setFollowUpDone,
    ) + HomeworkApi.all

    /** Sözleşmedeki bütün uç noktalar: kurum + Platform Yönetimi. */
    val all: List<Endpoint<*, *>> by lazy { organization + PlatformApi.all }
}
