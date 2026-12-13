package app.kres.shared.api

import app.kres.shared.model.*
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
 */

/** Sınıfla doğrudan çalışan personel. */
private val CLASSROOM = setOf(ADMIN, TEACHER)

/** Teslim zincirini kaydedebilenler. */
private val CLASSROOM_AND_DRIVER = setOf(ADMIN, TEACHER, DRIVER)

/** Veli dışındaki herkes. */
private val ALL_STAFF = setOf(ADMIN, TEACHER, STAFF, DRIVER)

private inline fun <reified Res : Any> get(
    path: String, tag: String, summary: String,
    roles: Set<Role>? = null, permission: Permission? = null, feature: Feature? = null,
    query: List<QueryParam> = emptyList(), authenticated: Boolean = true, allowWithoutConsent: Boolean = false,
) = Endpoint<Nothing, Res>(
    HttpVerb.GET, path, null, serializer<Res>(), tag, summary,
    authenticated, roles, permission, feature, allowWithoutConsent, query,
)

private inline fun <reified Req : Any, reified Res : Any> send(
    method: HttpVerb, path: String, tag: String, summary: String,
    roles: Set<Role>? = null, permission: Permission? = null, feature: Feature? = null,
    authenticated: Boolean = true, allowWithoutConsent: Boolean = false,
) = Endpoint<Req, Res>(
    method, path, serializer<Req>(), serializer<Res>(), tag, summary,
    authenticated, roles, permission, feature, allowWithoutConsent,
)

private fun date() = QueryParam("date", ParamType.DATE, description = "YYYY-AA-GG; verilmezse kurumun bugünü")

object Api {
    // ---- Oturum (KVKK onayından önce de çağrılabilir) ----
    val login = send<LoginRequest, AuthResponse>(HttpVerb.POST, "/api/auth/login", "Oturum", "E-posta ve şifreyle giriş", authenticated = false)
    val invitePreview = get<InvitePreviewResponse>("/api/auth/invites/{code}", "Oturum", "Davet kodunun hangi çocuğa ait olduğunu gösterir", authenticated = false)
    val redeemInvite = send<RedeemInviteRequest, AuthResponse>(HttpVerb.POST, "/api/auth/invites/redeem", "Oturum", "Veli davet koduyla hesabını açar", authenticated = false)
    val branding = get<BrandingDto>("/api/organizations/{organizationId}/branding", "Oturum", "Giriş ekranı için kurum markası (kuruma özel uygulama derlemesi kullanır)", authenticated = false)
    val me = get<MeResponse>("/api/me", "Oturum", "Kullanıcı, kurum, izinler, açık modüller, gruplar ve çocuklar", allowWithoutConsent = true)
    val registerDevice = send<RegisterDeviceRequest, OkResponse>(HttpVerb.POST, "/api/me/devices", "Oturum", "Anlık bildirim için cihaz kaydı", allowWithoutConsent = true)

    // ---- KVKK ----
    val legalDocuments = get<List<LegalDocumentDto>>("/api/legal/documents", "KVKK", "Yürürlükteki aydınlatma metni ve açık rıza metinleri, kullanıcının kararıyla", allowWithoutConsent = true)
    val decideConsent = send<DecideConsentRequest, LegalDocumentDto>(HttpVerb.POST, "/api/legal/decisions", "KVKK", "Metni onayla ya da açık rızayı reddet", allowWithoutConsent = true)
    val publishLegalDocument = send<PublishLegalDocumentRequest, LegalDocumentDto>(HttpVerb.POST, "/api/legal/documents", "KVKK", "Metnin yeni sürümünü yayınla; herkesten yeniden onay istenir", permission = Permission.SETTINGS)

    // ---- Kurum ayarları ----
    val settings = get<OrganizationSettingsDto>("/api/organization/settings", "Kurum", "Kurum bilgisi ve modüller", permission = Permission.SETTINGS)
    val updateFeatures = send<UpdateFeaturesRequest, OrganizationSettingsDto>(HttpVerb.PUT, "/api/organization/features", "Kurum", "Modülleri aç / kapat", permission = Permission.SETTINGS)

    // ---- Kurum, grup, çocuk ----
    val groups = get<List<GroupDto>>("/api/groups", "Kurum", "Erişilebilen gruplar (sınıflar)")
    val groupParticipants = get<List<ParticipantDto>>("/api/groups/{groupId}/participants", "Kurum", "Gruptaki çocuklar", ALL_STAFF)
    val participant = get<ParticipantDetailDto>("/api/participants/{participantId}", "Kurum", "Çocuk ayrıntısı ve velileri")
    val createParticipant = send<CreateParticipantRequest, ParticipantDto>(HttpVerb.POST, "/api/participants", "Kurum", "Yeni çocuk kaydı", permission = Permission.ENROLLMENT)
    val createInvite = send<CreateInviteRequest, InviteDto>(HttpVerb.POST, "/api/invites", "Kurum", "Veli için davet kodu üretir", permission = Permission.ENROLLMENT)
    val invites = get<List<InviteDto>>("/api/participants/{participantId}/invites", "Kurum", "Çocuğun davet kodları", permission = Permission.ENROLLMENT)

    // ---- Veli ana ekranı ----
    val childToday = get<ChildTodayDto>("/api/participants/{participantId}/today", "Veli", "Çocuğun günü tek ekranda (kapalı modüllerin alanları boş gelir)", query = listOf(date()))

    // ---- Yoklama ----
    val groupAttendance = get<List<AttendanceEntryDto>>("/api/groups/{groupId}/attendance", "Yoklama", "Grubun günlük yoklaması", CLASSROOM_AND_DRIVER, feature = ATTENDANCE, query = listOf(date()))
    val saveAttendance = send<BulkAttendanceRequest, List<AttendanceEntryDto>>(HttpVerb.PUT, "/api/groups/{groupId}/attendance", "Yoklama", "Toplu yoklama kaydı", CLASSROOM, feature = ATTENDANCE)
    val reportAbsence = send<ReportAbsenceRequest, AttendanceEntryDto>(HttpVerb.POST, "/api/participants/{participantId}/absence", "Yoklama", "Veli: bugün gelmiyor bildirimi", setOf(GUARDIAN), feature = ATTENDANCE)

    // ---- Günlük rapor ----
    val groupReports = get<List<DailyReportDto>>("/api/groups/{groupId}/daily-reports", "Günlük rapor", "Grubun günlük raporları", CLASSROOM, feature = DAILY_REPORT, query = listOf(date()))
    val saveGroupReports = send<BulkDailyReportRequest, List<DailyReportDto>>(HttpVerb.PUT, "/api/groups/{groupId}/daily-reports", "Günlük rapor", "Toplu giriş: varsayılan + istisnalar", CLASSROOM, feature = DAILY_REPORT)
    val participantReports = get<List<DailyReportDto>>(
        "/api/participants/{participantId}/daily-reports", "Günlük rapor", "Çocuğun rapor geçmişi", feature = DAILY_REPORT,
        query = listOf(QueryParam("from", ParamType.DATE), QueryParam("to", ParamType.DATE)),
    )

    // ---- İlaç ----
    val participantMedications = get<List<MedicationDto>>("/api/participants/{participantId}/medications", "İlaç", "Çocuğun ilaç talimatları", feature = MEDICATION)
    val createMedication = send<CreateMedicationRequest, MedicationDto>(HttpVerb.POST, "/api/participants/{participantId}/medications", "İlaç", "Veli ilaç talimatı girer", setOf(GUARDIAN, ADMIN), feature = MEDICATION)
    val groupDoses = get<List<MedicationDoseDto>>("/api/groups/{groupId}/medication-doses", "İlaç", "Grubun o günkü verilecek ilaçları", CLASSROOM, feature = MEDICATION, query = listOf(date()))
    val recordDose = send<RecordDoseRequest, MedicationDoseDto>(HttpVerb.POST, "/api/medications/{medicationId}/doses", "İlaç", "Öğretmen 'verildi' işaretler, veliye bildirim gider", CLASSROOM, feature = MEDICATION)

    // ---- Medya ----
    val createUpload = send<CreateUploadRequest, UploadTicket>(HttpVerb.POST, "/api/media/uploads", "Medya", "Yükleme için süreli link alır", CLASSROOM, feature = MEDIA)
    val completeUpload = send<OkResponse, MediaDto>(HttpVerb.POST, "/api/media/{mediaId}/complete", "Medya", "Yükleme bitti; etiketli çocukların velilerine bildirim", CLASSROOM, feature = MEDIA)
    val media = get<MediaPage>(
        "/api/media", "Medya", "Medya akışı (veli yalnızca kendi çocuğunun etiketli olduğu medyayı görür)", feature = MEDIA,
        query = listOf(
            QueryParam("groupId"), QueryParam("participantId"),
            QueryParam("cursor", description = "Önceki sayfanın nextCursor değeri"),
            QueryParam("limit", ParamType.INT),
        ),
    )

    // ---- Duyuru ve etkinlik ----
    val announcements = get<List<AnnouncementDto>>("/api/announcements", "Duyuru", "Duyurular, yeniden eskiye", feature = ANNOUNCEMENTS)
    val createAnnouncement = send<CreateAnnouncementRequest, AnnouncementDto>(HttpVerb.POST, "/api/announcements", "Duyuru", "Duyuru yayınla (kurum geneli için ORG_BROADCAST izni)", CLASSROOM, feature = ANNOUNCEMENTS)
    val events = get<List<EventDto>>("/api/events", "Etkinlik", "Etkinlik takvimi", feature = EVENTS, query = listOf(QueryParam("from", ParamType.DATE), QueryParam("to", ParamType.DATE)))
    val createEvent = send<CreateEventRequest, EventDto>(HttpVerb.POST, "/api/events", "Etkinlik", "Etkinlik oluştur (kurum geneli için ORG_BROADCAST izni)", CLASSROOM, feature = EVENTS)
    val eventConsents = get<List<ConsentDto>>("/api/events/{eventId}/consents", "Etkinlik", "İzin formu durumu", CLASSROOM, feature = EVENTS)
    val giveConsent = send<ConsentRequest, ConsentDto>(HttpVerb.POST, "/api/events/{eventId}/consents", "Etkinlik", "Veli izin verir ya da vermez", setOf(GUARDIAN), feature = EVENTS)

    // ---- Yemek listesi ----
    val menus = get<List<MenuDayDto>>("/api/menus", "Yemek", "Aylık yemek listesi", feature = MENU, query = listOf(QueryParam("month", required = true, description = "YYYY-AA")))
    val upsertMenus = send<UpsertMenuRequest, List<MenuDayDto>>(HttpVerb.PUT, "/api/menus", "Yemek", "Yemek listesini kaydet", permission = Permission.MENU, feature = MENU)

    // ---- Teslim zinciri ----
    val groupHandovers = get<List<HandoverDto>>("/api/groups/{groupId}/handovers", "Teslim", "Grubun teslim kayıtları", CLASSROOM_AND_DRIVER, feature = HANDOVER, query = listOf(date()))
    val participantHandovers = get<List<HandoverDto>>("/api/participants/{participantId}/handovers", "Teslim", "Çocuğun teslim zinciri", feature = HANDOVER, query = listOf(date()))
    val recordHandover = send<RecordHandoverRequest, HandoverDto>(HttpVerb.POST, "/api/participants/{participantId}/handovers", "Teslim", "Okula ulaştı / veliye teslim edildi", CLASSROOM_AND_DRIVER, feature = HANDOVER)

    // ---- Anket ----
    val polls = get<List<PollDto>>("/api/polls", "Anket", "Anketler", feature = POLLS)
    val createPoll = send<CreatePollRequest, PollDto>(HttpVerb.POST, "/api/polls", "Anket", "Anket oluştur (kurum geneli için ORG_BROADCAST izni)", CLASSROOM, feature = POLLS)
    val vote = send<VoteRequest, PollDto>(HttpVerb.POST, "/api/polls/{pollId}/votes", "Anket", "Oy ver (önceki oy değiştirilir)", setOf(GUARDIAN), feature = POLLS)

    // ---- Mesajlaşma ----
    val threads = get<List<ThreadDto>>("/api/threads", "Mesaj", "Konuşmalar", setOf(ADMIN, TEACHER, GUARDIAN), feature = MESSAGES)
    val openThread = send<OpenThreadRequest, ThreadDto>(HttpVerb.POST, "/api/threads", "Mesaj", "Konuşmayı aç ya da var olanı getir", setOf(ADMIN, TEACHER, GUARDIAN), feature = MESSAGES)
    val threadMessages = get<List<MessageDto>>("/api/threads/{threadId}/messages", "Mesaj", "Mesajlar, eskiden yeniye; okundu işaretlenir", setOf(ADMIN, TEACHER, GUARDIAN), feature = MESSAGES)
    val sendMessage = send<SendMessageRequest, MessageDto>(HttpVerb.POST, "/api/threads/{threadId}/messages", "Mesaj", "Mesaj gönder", setOf(ADMIN, TEACHER, GUARDIAN), feature = MESSAGES)

    // ---- Aidat (FEES izni: müdür, muhasebe) ----
    val feePeriods = get<List<FeePeriodDto>>("/api/fees/periods", "Aidat", "Aidat dönemleri", permission = Permission.FEES, feature = FEES)
    val createFeePeriod = send<CreateFeePeriodRequest, FeePeriodDto>(HttpVerb.POST, "/api/fees/periods", "Aidat", "Dönem aç; tüm aktif çocuklara borç yazılır", permission = Permission.FEES, feature = FEES)
    val feeCharges = get<List<FeeChargeDto>>(
        "/api/fees/charges", "Aidat", "Borçlar", permission = Permission.FEES, feature = FEES,
        query = listOf(QueryParam("periodId"), QueryParam("status", description = "PAID, UNPAID veya OVERDUE")),
    )
    val setPayment = send<SetPaymentRequest, FeeChargeDto>(HttpVerb.POST, "/api/fees/charges/{chargeId}/payment", "Aidat", "Ödendi / ödenmedi işaretle", permission = Permission.FEES, feature = FEES)
    val feeTemplates = get<List<MessageTemplateDto>>("/api/fees/templates", "Aidat", "Hazır hatırlatma şablonları", permission = Permission.FEES, feature = FEES)
    val sendFeeReminder = send<SendFeeReminderRequest, SendFeeReminderResponse>(HttpVerb.POST, "/api/fees/reminders", "Aidat", "Toplu ya da kişiye özel hatırlatma", permission = Permission.FEES, feature = FEES)
    val participantFees = get<List<FeeChargeDto>>("/api/participants/{participantId}/fees", "Aidat", "Velinin kendi çocuğunun aidat durumu", setOf(GUARDIAN), feature = FEES)

    // ---- Bildirim ----
    val notifications = get<List<NotificationDto>>("/api/notifications", "Bildirim", "Uygulama içi bildirimler", allowWithoutConsent = true)
    val markNotificationsRead = send<MarkNotificationsReadRequest, OkResponse>(HttpVerb.POST, "/api/notifications/read", "Bildirim", "Okundu işaretle", allowWithoutConsent = true)

    val all: List<Endpoint<*, *>> = listOf(
        login, invitePreview, redeemInvite, branding, me, registerDevice,
        legalDocuments, decideConsent, publishLegalDocument,
        settings, updateFeatures,
        groups, groupParticipants, participant, createParticipant, createInvite, invites,
        childToday,
        groupAttendance, saveAttendance, reportAbsence,
        groupReports, saveGroupReports, participantReports,
        participantMedications, createMedication, groupDoses, recordDose,
        createUpload, completeUpload, media,
        announcements, createAnnouncement, events, createEvent, eventConsents, giveConsent,
        menus, upsertMenus,
        groupHandovers, participantHandovers, recordHandover,
        polls, createPoll, vote,
        threads, openThread, threadMessages, sendMessage,
        feePeriods, createFeePeriod, feeCharges, setPayment, feeTemplates, sendFeeReminder, participantFees,
        notifications, markNotificationsRead,
    )
}
