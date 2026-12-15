package app.kres.shared.api

import app.kres.shared.i18n.*
import app.kres.shared.model.*
import app.kres.shared.model.PlatformRole.*
import kotlinx.serialization.serializer

/*
 * Platform Yönetimi (bizim panel) uç noktaları. Hepsi `/api/platform/` altındadır ve yalnızca
 * platform oturumuyla çağrılır; kurum oturumu (veli, öğretmen, kurum yöneticisi) 401 alır.
 *
 * Bu uç noktalar hiçbir zaman çocuğun fotoğrafını, raporunu, sağlık verisini ya da mesajını döndürmez.
 * Kurum hakkında yalnızca durum, paket, sayılar (kullanım) ve kurum yöneticilerinin hesap bilgisi görünür.
 */

private const val TAG = "Platform Yönetimi"

private val SUPPORT_DESK = setOf(ADMIN, SUPPORT)
private val BILLING = setOf(ADMIN, FINANCE)

private inline fun <reified Res : Any> pget(
    path: String, summary: String, roles: Set<PlatformRole>? = null, query: List<QueryParam> = emptyList(),
) = Endpoint<Nothing, Res>(
    HttpVerb.GET, path, null, serializer<Res>(), TAG, summary,
    query = query, realm = Realm.PLATFORM, platformRoles = roles,
)

private inline fun <reified Req : Any, reified Res : Any> psend(
    method: HttpVerb, path: String, summary: String, roles: Set<PlatformRole>? = null, authenticated: Boolean = true,
    rateLimit: RateLimit? = null,
) = Endpoint<Req, Res>(
    method, path, serializer<Req>(), serializer<Res>(), TAG, summary,
    authenticated = authenticated, realm = Realm.PLATFORM, platformRoles = roles, rateLimit = rateLimit,
)

object PlatformApi {
    // ---- Oturum ----
    val login = psend<LoginRequest, PlatformAuthResponse>(HttpVerb.POST, "/api/platform/auth/login", "Platform ekibi girişi", authenticated = false, rateLimit = RateLimit.SENSITIVE)
    val logout = psend<OkResponse, OkResponse>(HttpVerb.POST, "/api/platform/auth/logout", "Platform oturumunu kapatır")
    val me = pget<PlatformUserDto>("/api/platform/me", "Oturumdaki platform kullanıcısı")

    // ---- Kurumlar ----
    val organizations = pget<List<PlatformOrganizationDto>>(
        "/api/platform/organizations", "Kurumlar, durum ve kullanım özetiyle",
        query = listOf(QueryParam("status", description = "TRIAL, ACTIVE, SUSPENDED veya CANCELLED")),
    )
    val organization = pget<PlatformOrganizationDetailDto>("/api/platform/organizations/{organizationId}", "Kurum ayrıntısı: modüller, notlar, yöneticiler")
    val createOrganization = psend<CreateOrganizationRequest, CreateOrganizationResponse>(HttpVerb.POST, "/api/platform/organizations", "Kurum aç; yönetici hesabı açılır, şifre belirleme linki yalnızca yöneticinin e-postasına gider", SUPPORT_DESK)
    val updateOrganization = psend<UpdateOrganizationRequest, PlatformOrganizationDto>(HttpVerb.PUT, "/api/platform/organizations/{organizationId}", "Durum (askıya al / aç), paket, ücretlendirme dönemi, deneme ve abonelik tarihleri")
    val closeOrganization = psend<CloseOrganizationRequest, PlatformOrganizationDto>(
        HttpVerb.POST, "/api/platform/organizations/{organizationId}/close",
        "Kurumu kapat: giriş kapanır, ${LifecycleRules.GRACE_DAYS} gün sonra veriler kalıcı silinir (o sürede yönetici dışa aktarabilir)", setOf(ADMIN),
    )
    val reopenOrganization = psend<OkResponse, PlatformOrganizationDto>(
        HttpVerb.POST, "/api/platform/organizations/{organizationId}/reopen", "Kapatılan kurumu bekleme süresi içinde geri aç (aktif)", setOf(ADMIN),
    )
    val deleteOrganization = psend<DeleteOrganizationRequest, OrganizationDeletionDto>(
        HttpVerb.POST, "/api/platform/organizations/{organizationId}/delete", "Kurumu beklemeden kalıcı sil (medya dahil). Geri alınamaz; kurum adı yazılarak onaylanır", setOf(ADMIN),
    )
    val deletions = pget<List<OrganizationDeletionDto>>("/api/platform/deletions", "KVKK silme kayıtları: silinen kurumlar, kim ve ne zaman", SUPPORT_DESK)
    val updateFeatureOverrides = psend<UpdateFeatureOverridesRequest, PlatformOrganizationDetailDto>(HttpVerb.PUT, "/api/platform/organizations/{organizationId}/features", "Kuruma özel modül aç / kapat (paket varsayılanının üstüne)", SUPPORT_DESK)
    val addNote = psend<AddNoteRequest, OrganizationNoteDto>(HttpVerb.POST, "/api/platform/organizations/{organizationId}/notes", "Kuruma iç not ekle")

    // ---- Marka ----
    val organizationBranding = pget<BrandingDto>("/api/platform/organizations/{organizationId}/branding", "Kurumun markası: ad, kısa ad, logo", SUPPORT_DESK)
    val updateBranding = psend<UpdateBrandingRequest, BrandingDto>(HttpVerb.PUT, "/api/platform/organizations/{organizationId}/branding", "Kurumun adını ve kısa adını değiştir (renk kuruma göre değişmez)", SUPPORT_DESK)
    val updateLogo = psend<UpdateLogoRequest, BrandingDto>(HttpVerb.PUT, "/api/platform/organizations/{organizationId}/logo", "Kurum logosunu yükle ya da kaldır (PNG, JPEG, WebP; en çok 512 KB)", SUPPORT_DESK)

    // ---- Diller ve metinler ----
    val platformLanguages = pget<List<LanguageDto>>("/api/platform/languages", "Bütün diller (kapalılar dahil)", SUPPORT_DESK)
    val createLanguage = psend<CreateLanguageRequest, LanguageDto>(HttpVerb.POST, "/api/platform/languages", "Yeni dil ekle (ör. de, ar); metinleri boş başlar, eksikler Türkçeye düşer", setOf(ADMIN))
    val updateLanguage = psend<UpdateLanguageRequest, LanguageDto>(HttpVerb.PUT, "/api/platform/languages/{locale}", "Dilin adını, yönünü değiştir; dili aç / kapat", setOf(ADMIN))
    val texts = pget<List<TextEntryDto>>("/api/platform/texts/{locale}", "Bir dilin bütün metinleri: Türkçe kaynak, gömülü çeviri, sunucudaki değer", SUPPORT_DESK)
    val updateTexts = psend<UpdateTextsRequest, LanguageDto>(HttpVerb.PUT, "/api/platform/texts/{locale}", "Metinleri değiştir ve yeni paket sürümü yayınla (yer tutucular korunmalı)", SUPPORT_DESK)

    // ---- Destek ----
    val createInstitutionAdmin = psend<CreateInstitutionAdminRequest, InstitutionAdminResponse>(HttpVerb.POST, "/api/platform/organizations/{organizationId}/admins", "Kurum yöneticisi hesabı aç; şifre belirleme linki yalnızca verilen adrese e-postayla gider", SUPPORT_DESK, rateLimit = RateLimit.SENSITIVE)
    val organizationStaff = pget<List<PlatformStaffMemberDto>>("/api/platform/organizations/{organizationId}/staff", "Kurumun öğretmen ve personeli: ad, rol, son giriş, durum (çocuk verisi yok)", SUPPORT_DESK)
    val deactivateStaff = psend<StaffStatusRequest, PlatformStaffMemberDto>(HttpVerb.POST, "/api/platform/organizations/{organizationId}/staff/{userId}/deactivate", "Personeli sistemden çıkar: hesap pasife alınır, oturumları hemen düşer", setOf(ADMIN))
    val reactivateStaff = psend<StaffStatusRequest, PlatformStaffMemberDto>(HttpVerb.POST, "/api/platform/organizations/{organizationId}/staff/{userId}/reactivate", "Sistemden çıkarılan personelin hesabını geri aç", setOf(ADMIN))
    val updateStaffAccess = psend<StaffAccessRequest, PlatformStaffMemberDto>(HttpVerb.PUT, "/api/platform/organizations/{organizationId}/staff/{userId}/access", "Personelin rolünü ve izinlerini değiştir (ör. yeni müdür ata, personel yönetimi iznini ver / geri al)", setOf(ADMIN))
    val organizationStaffLog = pget<List<StaffAccessEventDto>>("/api/platform/organizations/{organizationId}/staff-log", "Kurumun personel yetki değişiklik kaydı", SUPPORT_DESK)
    val startPasswordReset = psend<StartPasswordResetRequest, PasswordMailDto>(HttpVerb.POST, "/api/platform/organizations/{organizationId}/password-resets", "Kurum personeline şifre sıfırlama linkini kendi e-postasına gönder (veli hesapları hariç; link yanıtta dönmez)", SUPPORT_DESK, rateLimit = RateLimit.SENSITIVE)

    // ---- Paketler ----
    val plans = pget<List<PlanDto>>("/api/platform/plans", "Paketler ve varsayılan modülleri")
    val createPlan = psend<SavePlanRequest, PlanDto>(HttpVerb.POST, "/api/platform/plans", "Paket oluştur", setOf(ADMIN))
    val updatePlan = psend<SavePlanRequest, PlanDto>(HttpVerb.PUT, "/api/platform/plans/{planId}", "Paketi güncelle (mevcut kurumların açık modülleri değişmez)", setOf(ADMIN))

    // ---- Mesajlar (kurum yöneticileriyle uygulama içi mesajlaşma; yalnızca yönetim ve destek) ----
    val messageRecipients = pget<List<PlatformMessageRecipientDto>>(
        "/api/platform/organizations/{organizationId}/message-recipients", "Mesaj yazılabilecek kurum yöneticileri: hesabı açık müdürler (ad, e-posta; çocuk verisi yok)", SUPPORT_DESK,
    )
    val platformThreads = pget<List<PlatformThreadDto>>(
        "/api/platform/threads", "Kurum yöneticileriyle konuşmalar, son mesaja göre (okunmamış sayısıyla)", SUPPORT_DESK,
        query = listOf(QueryParam("organizationId")),
    )
    val platformThread = pget<PlatformThreadDetailDto>("/api/platform/threads/{threadId}", "Konuşma geçmişi; yöneticinin mesajları görüldü işaretlenir", SUPPORT_DESK)
    val sendPlatformMessage = psend<SendPlatformMessageRequest, List<PlatformThreadDto>>(
        HttpVerb.POST, "/api/platform/threads", "Kurumun seçilen yöneticilerine mesaj: her yöneticiye ayrı konuşma, uygulamada \"Platform · Sistem mesajı\" olarak ve anlık bildirimle gider", SUPPORT_DESK,
    )
    val replyPlatformThread = psend<SendMessageRequest, PlatformMessageDto>(HttpVerb.POST, "/api/platform/threads/{threadId}/messages", "Konuşmaya yaz (alıcı hâlâ hesabı açık yönetici olmalı)", SUPPORT_DESK)

    // ---- Ödemeler ----
    // Fatura kesilmez, ödeme entegrasyonu yoktur: kurum havale / EFT yapar, platform ekibi dönemi elle işaretler.
    val payments = pget<List<PlatformPaymentDto>>(
        "/api/platform/payments", "Ödeme dönemleri (aylık kurumda her ay, yıllık kurumda her yıl); eksik dönemler okurken üretilir", BILLING,
        query = listOf(
            QueryParam("organizationId"),
            QueryParam("status", description = "PAID veya UNPAID"),
            QueryParam("year", ParamType.INT, description = "Dönem başlangıç yılı"),
            QueryParam("month", ParamType.INT, description = "Dönem başlangıç ayı (1-12); year ile birlikte"),
        ),
    )
    val setPaymentStatus = psend<SetPlatformPaymentStatusRequest, PlatformPaymentDto>(
        HttpVerb.POST, "/api/platform/payments/{paymentId}/status", "Dönemi ödendi / ödenmedi işaretle (isteğe bağlı not)", BILLING,
    )

    // ---- Talepler / İletişim ----
    /** Tanıtım sitesindeki iletişim formu: oturumsuz, istemci adresi başına ayrıca saatlik sınırlı. */
    val submitContactRequest = psend<SubmitContactRequest, ContactRequestReceiptDto>(
        HttpVerb.POST, "/api/platform/contact-requests", "Tanıtım sitesinden iletişim talebi gönder (oturumsuz)",
        authenticated = false, rateLimit = RateLimit.SENSITIVE,
    )
    val contactRequests = pget<List<ContactRequestDto>>(
        "/api/platform/contact-requests", "Tanıtım sitesinden gelen iletişim talepleri, yeniden eskiye", SUPPORT_DESK,
        query = listOf(QueryParam("status", description = "NEW, CALLED veya DONE")),
    )
    val updateContactRequestStatus = psend<UpdateContactRequestStatusRequest, ContactRequestDto>(
        HttpVerb.PUT, "/api/platform/contact-requests/{contactRequestId}/status", "Talebin durumunu değiştir (Yeni, Arandı, Tamamlandı)", SUPPORT_DESK,
    )

    // ---- Değişiklik kaydı ----
    val audit = pget<List<AuditEntryDto>>(
        "/api/platform/audit", "Platform ekibinin yaptığı değişiklikler, yeniden eskiye", setOf(ADMIN),
        query = listOf(QueryParam("organizationId"), QueryParam("limit", ParamType.INT)),
    )

    val all: List<Endpoint<*, *>> = listOf(
        login, logout, me,
        organizations, organization, createOrganization, updateOrganization, closeOrganization, reopenOrganization, deleteOrganization, deletions, updateFeatureOverrides, addNote,
        organizationBranding, updateBranding, updateLogo,
        platformLanguages, createLanguage, updateLanguage, texts, updateTexts,
        createInstitutionAdmin, organizationStaff, deactivateStaff, reactivateStaff, updateStaffAccess, organizationStaffLog, startPasswordReset,
        plans, createPlan, updatePlan,
        messageRecipients, platformThreads, platformThread, sendPlatformMessage, replyPlatformThread,
        payments, setPaymentStatus,
        submitContactRequest, contactRequests, updateContactRequestStatus,
        audit,
    )
}
