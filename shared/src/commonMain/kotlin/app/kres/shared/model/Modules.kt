package app.kres.shared.model

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * Personelden gizlenebilen modüller. Onaylanan model: personel öğretmenin gördüğü uygulamayı görür; yalnız muhasebe ya
 * da yalnız servis olan kişiden bazı modüller gizlenir. Müdür ve öğretmen hepsini görür. Veli bu kurala girmez
 * (kendi çocuğunun verisini kurumda açık modüllerde görür).
 *
 * Uç noktalar modülünü kurum özelliğinden ([Feature.staffModule]) alır; sunucu her istekte kişinin açık modüllerine
 * bakar ([staffModules]). Ekran aynı kümeye bakarak menüyü gösterir.
 */
enum class StaffModule(val title: String) {
    ATTENDANCE("Yoklama"),
    DAILY_CARE("Günlük yemek, uyku ve gelişim"),
    HEALTH("Sağlık kartı, ilaç ve aşı"),
    MEDIA("Fotoğraf ve video"),
    POLLS("Anket"),
    APPROVALS("Veli onayları"),
    PICKUP("Servis teslim ve teslim alacak kişiler"),
    ANNOUNCEMENTS("Duyuru, etkinlik ve takvim"),
    MENU("Aylık yemek listesi"),
    BULLETIN("Bülten"),
    DOCUMENTS("Döküman"),
    MESSAGES("Mesaj"),
    FEES("Aidat takibi ve muhasebe özeti"),
    REPORTS("Raporlar"),
    PRE_REGISTRATION("Ön kayıt"),
    HOMEWORK("Ödev takibi"),
    /** Veli görüşmeleri: notlar ve kararlar yalnız sınıf öğretmeni ve müdürde (paketlere açılmaz). */
    MEETINGS("Görüşme defteri"),
    LESSON_PLAN("Ders programı"),
}

object StaffModules {
    /** Paketi olmayan personel (ör. yeni açılmış hesap): herkese açık iletişim modülleri. */
    val BASE: Set<StaffModule> = setOf(StaffModule.ANNOUNCEMENTS, StaffModule.DOCUMENTS, StaffModule.MESSAGES)

    /** Muhasebe paketinin açtıkları. */
    val ACCOUNTING: Set<StaffModule> = BASE + setOf(
        StaffModule.ATTENDANCE, StaffModule.MENU, StaffModule.BULLETIN,
        StaffModule.FEES, StaffModule.REPORTS, StaffModule.PRE_REGISTRATION,
    )

    /** Servis paketinin açtıkları (kapsam: yalnız kendi rotasındaki çocuklar). */
    val TRANSPORT: Set<StaffModule> = BASE + setOf(StaffModule.ATTENDANCE, StaffModule.PICKUP)
}

/**
 * Kişinin açık modülleri: müdür ve öğretmen hepsi; diğer personel paketlerinin birleşimi ve müdürün kişiye özel
 * açtıkları ([granted]). Roller birleşir: öğretmen olan kişiden hiçbir modül gizlenmez.
 */
fun staffModules(role: Role, permissions: Collection<Permission>, granted: Collection<StaffModule>): Set<StaffModule> = when (role) {
    Role.ADMIN, Role.TEACHER -> StaffModule.entries.toSet()
    Role.GUARDIAN -> emptySet()
    Role.STAFF, Role.DRIVER -> buildSet {
        addAll(StaffModules.BASE)
        if (Permission.FEES in permissions) addAll(StaffModules.ACCOUNTING)
        if (Permission.TRANSPORT in permissions || role == Role.DRIVER) addAll(StaffModules.TRANSPORT)
        addAll(granted)
    }
}

/** Kurum özelliğinin personel modülü: uç noktalar modülünü buradan alır. */
val Feature.staffModule: StaffModule
    get() = when (this) {
        Feature.ATTENDANCE -> StaffModule.ATTENDANCE
        Feature.DAILY_REPORT, Feature.SLEEP, Feature.DEVELOPMENT -> StaffModule.DAILY_CARE
        Feature.MEDICATION, Feature.VACCINATION, Feature.HEALTH_CARD -> StaffModule.HEALTH
        Feature.MEDIA -> StaffModule.MEDIA
        Feature.POLLS -> StaffModule.POLLS
        Feature.APPROVALS -> StaffModule.APPROVALS
        Feature.HANDOVER -> StaffModule.PICKUP
        Feature.ANNOUNCEMENTS, Feature.EVENTS -> StaffModule.ANNOUNCEMENTS
        Feature.MENU -> StaffModule.MENU
        Feature.BULLETIN -> StaffModule.BULLETIN
        Feature.DOCUMENTS -> StaffModule.DOCUMENTS
        Feature.MESSAGES -> StaffModule.MESSAGES
        Feature.FEES -> StaffModule.FEES
        Feature.PRE_REGISTRATION -> StaffModule.PRE_REGISTRATION
        Feature.HOMEWORK -> StaffModule.HOMEWORK
        Feature.MEETINGS -> StaffModule.MEETINGS
        Feature.LESSON_PLAN -> StaffModule.LESSON_PLAN
    }

/** Müdürün bir kişide gizli modülleri açması: istenen tam küme (rol ve paketten gelenler ayrıca yazılmaz). */
@Serializable
data class SaveStaffModulesRequest(val modules: List<StaffModule>, val reason: String? = null)

/** "Öğretmen sağlık ve ilaç verisini yalnız kendi sınıfında görsün" (KVKK ölçülülük; varsayılan kapalı). */
@Serializable
data class SaveHealthScopeRequest(val teacherOwnClassOnly: Boolean)

/** Silinmeyen kayıtları (aidat ödemesi, ilaç talimatı) iptal etme. Gerekçe zorunlu; işlem kaydında kalır. */
@Serializable
data class CancelRecordRequest(val reason: String) {
    companion object {
        const val MAX_REASON = 300
    }
}

/** Müdürün sildiği çocuk kaydı: [restorableUntil] tarihine kadar geri alınabilir, sonra kalıcı silinir. */
@Serializable
data class DeletedParticipantDto(
    val id: String,
    val firstName: String,
    val lastName: String,
    val groupId: String,
    val birthDate: LocalDate? = null,
    val deletedAt: Instant,
    val deletedByName: String? = null,
    val restorableUntil: Instant,
)

/** İşlem kaydına giren kayıt türleri. */
enum class AuditEntity(val title: String) {
    ATTENDANCE("Yoklama"),
    FEE_PAYMENT("Aidat ödemesi"),
    FEE_PLAN("Aidat planı"),
    MEDICATION("İlaç talimatı"),
    MEDICATION_DOSE("İlaç dozu"),
    PARTICIPANT("Çocuk kaydı"),
    GUARDIANSHIP("Veli bağlantısı"),
    GUARDIAN_ACCOUNT("Veli hesabı"),
    MEETING("Görüşme"),
}

enum class AuditAction(val title: String) {
    CREATED("Oluşturuldu"),
    UPDATED("Değiştirildi"),
    CANCELLED("İptal edildi"),
    DELETED("Silindi"),
    RESTORED("Geri alındı"),
    UNLINKED("Çocuktan ayrıldı"),
    RELINKED("Yeniden bağlandı"),
    DEACTIVATED("Pasife alındı"),
    REACTIVATED("Yeniden açıldı"),
    PASSWORD_RESET("Şifre sıfırlama linki gönderildi"),
    REQUESTED("İstendi"),
    APPROVED("Onaylandı"),
    PROPOSED("Yeni saat önerildi"),
    ACCEPTED("Kabul edildi"),
    REJECTED("Reddedildi"),
    HELD("Görüşüldü"),
    SHARED("Veliyle paylaşıldı"),
    INVITED("Davet linki gönderildi"),
}

/** Kim, neyi, ne zaman değiştirdi. [participantName] kaydın ait olduğu çocuk (varsa). */
@Serializable
data class RecordAuditDto(
    val id: String,
    val entity: AuditEntity,
    val entityId: String,
    val action: AuditAction,
    val detail: String? = null,
    val participantId: String? = null,
    val participantName: String? = null,
    val actorName: String,
    val at: Instant,
)
