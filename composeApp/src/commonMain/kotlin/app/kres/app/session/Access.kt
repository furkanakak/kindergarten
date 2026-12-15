package app.kres.app.session

import app.kres.shared.i18n.TextKey
import app.kres.shared.i18n.AppText
import app.kres.shared.api.Api
import app.kres.shared.api.Endpoint
import app.kres.shared.model.AccessRules
import app.kres.shared.model.Feature
import app.kres.shared.model.GroupDto
import app.kres.shared.model.MeResponse
import app.kres.shared.model.ParticipantDto
import app.kres.shared.model.Permission
import app.kres.shared.model.Role
import app.kres.shared.model.StaffModule
import app.kres.shared.model.effectivePermissions
import app.kres.shared.model.effectiveRoles
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

/**
 * Oturum açmış kullanıcının neyi görüp neyi yapabileceği.
 *
 * Kural tek yerde durur: bir düğmenin görünüp görünmeyeceğine, o düğmenin çağırdığı uç noktanın
 * sözleşmesine bakarak karar verilir ([can]). Uç noktanın rolü, izni ve modülü `:shared` modülündeki
 * `Api.kt` içinde tanımlıdır; sunucu da aynı tanımla denetler. Böylece "öğretmen aidat ekranını görüyor ama
 * sunucu 403 dönüyor" gibi tutarsızlıklar oluşamaz.
 *
 * Ekranı gizlemek yalnızca kolaylıktır; asıl yetki denetimi her zaman sunucudadır.
 */
class Access(val me: MeResponse, selectedChildId: String? = null) {
    val role: Role = me.user.role
    val isGuardian: Boolean = role == Role.GUARDIAN

    private val features: Set<Feature> = me.enabledFeatures.toSet()
    private val permissions: Set<Permission> = effectivePermissions(role, me.user.permissions)
    /** Birleşik roller: temel rol + paketten gelen (servis paketli öğretmen: TEACHER + DRIVER). */
    private val roles: Set<Role> = effectiveRoles(role, permissions)

    /** Personelin açık modülleri: rol, paket ve müdürün kişiye özel açtıkları (sunucu hesaplar). */
    private val modules: Set<StaffModule> = me.user.modules.toSet()

    fun has(feature: Feature): Boolean = feature in features
    fun has(permission: Permission): Boolean = permission in permissions
    fun has(module: StaffModule): Boolean = isGuardian || module in modules

    /** Bu kullanıcı [endpoint] uç noktasını çağırabilir mi? (rol + izin + kurumda açık özellik + kişide açık modül) */
    fun can(endpoint: Endpoint<*, *>): Boolean {
        val roleAllowed = endpoint.roles?.let { allowed -> roles.any { it in allowed } } ?: true // null: her rol
        val permissionHeld = endpoint.permission?.let { it in permissions } ?: true // null: izin gerekmez
        val featureEnabled = endpoint.feature?.let { it in features } ?: true // null: her zaman açık
        val moduleOpen = endpoint.module?.let { has(it) } ?: true // veliye modül denetimi yok
        return roleAllowed && permissionHeld && featureEnabled && moduleOpen
    }

    /** Velinin çocukları (bu bağlamda, yani bu kurumda). */
    val children: List<ParticipantDto> = me.children

    /**
     * Seçili çocuk: üstteki seçiciden. Aynı kurumdaki kardeşler arasında seçim yalnızca bunu değiştirir; başka
     * kurumdaki çocuğa geçmek bağlamı (token, kurum) değiştirir (bkz. [SessionManager.selectChild]).
     */
    val selectedChild: ParticipantDto? = children.firstOrNull { it.id == selectedChildId } ?: children.firstOrNull()

    /** Hesabın bağlamları (kurum üyelikleri); seçici bunlardan kurulur. */
    val contexts get() = me.contexts

    /** Seçici gösterilsin mi: hesapta birden çok çocuk ya da birden çok bağlam varsa. */
    val showContextPicker: Boolean
        get() = me.contexts.size > 1 || me.contexts.sumOf { it.children.size } > 1

    /** Personel için erişebildiği sınıflar, veli için çocuklarının sınıfları. */
    val groups: List<GroupDto> = me.groups

    // ---- Ekranlar: hangi sekme ve menü öğesi gösterilir ----

    /** Velinin "Bugün" ekranı. */
    val showChildToday: Boolean get() = isGuardian && children.isNotEmpty()

    /** Sınıf ekranının bölümleri. */
    val classroomSections: List<ClassroomSection>
        get() = buildList {
            if (can(Api.groupAttendance)) add(ClassroomSection.ATTENDANCE)
            if (can(Api.groupReports)) add(ClassroomSection.MEALS)
            if (can(Api.groupDoses)) add(ClassroomSection.MEDICATION)
            if (can(Api.groupHandovers)) add(ClassroomSection.HANDOVER)
        }

    val showClassroom: Boolean get() = !isGuardian && groups.isNotEmpty() && classroomSections.isNotEmpty()

    /** Kurum sekmesi "Yoklama": yoklama modülü açık ve en az bir sınıfı olan personel. */
    val showAttendanceTab: Boolean get() = !isGuardian && groups.isNotEmpty() && can(Api.groupAttendance)

    /** Müdür: sınıf seçicide "Tüm sınıflar" ilk sırada durur. */
    val canSeeAllClasses: Boolean get() = role == Role.ADMIN

    /**
     * Sınıf seçicide görünen sınıflar: öğretmen yalnızca kendi (müdürün atadığı) sınıflarını görür; ataması yoksa ya da
     * başka rolde erişebildiği bütün sınıflar.
     */
    val pickerGroups: List<GroupDto>
        get() {
            if (role != Role.TEACHER) return groups
            val own = me.assignedGroupIds.toSet()
            return groups.filter { it.id in own }.ifEmpty { groups }
        }

    /** Veli: "bugün kim alacak?" seçimi (teslim modülü). */
    val canSetPickupPlan: Boolean get() = isGuardian && can(Api.savePickupPlan)

    val showAnnouncements: Boolean get() = can(Api.announcements)
    val showMedia: Boolean get() = can(Api.posts)
    val showFeed: Boolean get() = showAnnouncements || showMedia

    val showEvents: Boolean get() = can(Api.events)
    val showMenu: Boolean get() = can(Api.menus)
    /** Takvim sekmesi yalnız etkinlikleri gösterir; yemek listesi kendi ekranındadır (Menü'den açılır). */
    val showCalendar: Boolean get() = showEvents

    val showPolls: Boolean get() = can(Api.polls)

    /**
     * Bildirim kutusu yalnızca velinin: bildirim tek yönlüdür (kurum gönderir, veli alır), kurum tarafının (müdür,
     * öğretmen, bütün personel) bildirim alanı yok. Hem veli hem personel olan hesap bildirimlerini veli bağlamında görür.
     */
    val showNotifications: Boolean get() = isGuardian && can(Api.notifications)

    /** Hesabın en az bir veli bağlamı var mı (anlık bildirim yalnızca veli üyeliklerine gider). */
    val hasGuardianContext: Boolean get() = isGuardian || me.contexts.any { it.role == Role.GUARDIAN }

    /**
     * Cihaz anlık bildirim için kaydolsun mu: veli bağlamı varsa, ya da hesap bir kurumda yönetici (müdür) ise —
     * Platform Yönetimi'nin mesajı ([app.kres.shared.model.NotificationType.PLATFORM_MESSAGE]) yöneticiye anlık bildirimle
     * gelir. Diğer personel bildirimleri sunucuda elenir.
     */
    val receivesPush: Boolean get() = hasGuardianContext || me.user.role == Role.ADMIN || me.contexts.any { it.role == Role.ADMIN }

    /** Personel ↔ veli mesajlaşma (muhasebe ve servis veliyle birebir; sınıf konuşmasını görmez). */
    val showMessages: Boolean get() = can(Api.threads)

    /** Platform Yönetimi'nin yöneticiye konuşmaları; Mesajlar modülü kapalıyken de açık (platformun kuruma tek kanalı). */
    val showPlatformMessages: Boolean get() = can(Api.platformInbox)

    /** Mesajlar girişi: modül açıksa tüm konuşmalar, kapalıysa yöneticide yalnızca platform konuşmaları. */
    val showMessagesEntry: Boolean get() = showMessages || showPlatformMessages
    val canStartThread: Boolean get() = can(Api.openThread) && (if (isGuardian) children.isNotEmpty() else groups.isNotEmpty())

    /** Personel: velinin satırında "Mesaj gönder" (çocuğun konuşmasını açar ya da var olanı getirir). */
    val canMessageGuardians: Boolean get() = !isGuardian && can(Api.openThread)

    /** Personel: başka bir personelle birebir konuşma ("Mesaj gönder"). */
    val canMessageStaff: Boolean get() = !isGuardian && can(Api.openDirectThread)

    /** Veli: çocuğunun ilaç talimatları. */
    val showChildMedications: Boolean get() = isGuardian && can(Api.participantMedications)

    /** Veli: çocuğunun aşı kartı. */
    val showChildVaccinations: Boolean get() = isGuardian && can(Api.participantVaccinations)

    /** Veli: kendi çocuğunun aidatı. */
    val showOwnFees: Boolean get() = isGuardian && can(Api.participantFees)

    /** Personel: aidat yönetimi (FEES izni + aidat modülü). */
    val showFeesAdmin: Boolean get() = can(Api.feePeriods)

    /** Personel listesi ve sistemden çıkarma: "personel yönetimi" izni (yönetici varsayılan olarak sahiptir). */
    val showStaff: Boolean get() = can(Api.staff)

    /** Veli listesi (personel): çocuk ayrıntısını açabilen personel; servis yalnız rotasındaki çocukların velilerini görür. */
    val showParents: Boolean get() = !isGuardian && can(Api.guardians) && AccessRules.canOpenParticipant(role, permissions)

    /** Çocuk ayrıntısı ekranı (velileriyle). */
    val canOpenChild: Boolean get() = !isGuardian && can(Api.participant) && AccessRules.canOpenParticipant(role, permissions)

    // ---- Eylemler ----

    val canPublish: Boolean get() = can(Api.createAnnouncement)
    val canCreateEvent: Boolean get() = can(Api.createEvent)
    val canCreatePoll: Boolean get() = can(Api.createPoll)

    /** Duyuru, etkinlik ve anketi "tüm kurum" hedefiyle paylaşabilir mi? Yoksa yalnızca kendi sınıfları. */
    val canBroadcastToOrganization: Boolean get() = has(Permission.ORG_BROADCAST)

    val canUploadMedia: Boolean get() = can(Api.createPost)
    val canEditMenu: Boolean get() = can(Api.upsertMenus)
    val canVote: Boolean get() = can(Api.vote)

    /** Anket sonuçlarında seçeneğe dokununca oy verenleri görebilir mi (personel; anonim ankette hiç görünmez). */
    val canSeePollVoters: Boolean get() = can(Api.pollVoters)
    val canGiveEventConsent: Boolean get() = can(Api.giveConsent)
    /** Etkinlik izin listesi: hangi çocuk izin verdi, hangisi vermedi, hangisi bekliyor (personel). */
    val canSeeEventConsents: Boolean get() = can(Api.eventConsents)
    val canReportAbsence: Boolean get() = can(Api.reportAbsence)
    val canAddMedication: Boolean get() = can(Api.createMedication)
    val canCancelMedication: Boolean get() = can(Api.cancelMedication)
    val canEditVaccinations: Boolean get() = can(Api.createVaccination)

    /** Kurumun bugünkü tarihi (cihazın değil, kurumun saat dilimine göre). */
    fun today(): LocalDate = Clock.System.todayIn(timeZone)

    val timeZone: TimeZone = runCatching { TimeZone.of(me.organization.timezone) }.getOrDefault(TimeZone.currentSystemDefault())
}

enum class ClassroomSection(private val text: TextKey) {
    ATTENDANCE(AppText.classroomYoklama),
    MEALS(AppText.classroomYemek),
    MEDICATION(AppText.classroomIlac),
    HANDOVER(AppText.classroomTeslim),
    ;

    val title: String get() = text()
}
