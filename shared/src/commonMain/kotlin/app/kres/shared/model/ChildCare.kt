package app.kres.shared.model

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

// =====================================================================================================
// Sağlık kartı: alerjiler, kronik durumlar, acil durum kişileri.
//
// Özel nitelikli sağlık verisidir: veli (kendi çocuğu), öğretmen ve müdür görür; muhasebe ve servis görmez.
// Kaydetmek velinin güncel sağlık açık rızasını ister. Çocuk kaydındaki "alerjiler" alanı bu karttan türetilir.
// =====================================================================================================

@Serializable
enum class AllergySeverity(val title: String) {
    MILD("Hafif"),
    MODERATE("Orta"),
    SEVERE("Ağır (acil müdahale)"),
}

@Serializable
data class AllergyDto(
    val name: String,
    val severity: AllergySeverity = AllergySeverity.MODERATE,
    /** Belirti ve ne yapılacağı, ör. "Kurdeşen; antihistaminik çantada". */
    val reaction: String? = null,
)

@Serializable
data class ChronicConditionDto(
    val name: String,
    /** Okulda dikkat edilecekler. */
    val note: String? = null,
)

@Serializable
data class EmergencyContactDto(
    val name: String,
    val relation: String,
    val phone: String,
)

@Serializable
data class HealthCardDto(
    val participantId: String,
    val bloodType: String? = null,
    val doctorName: String? = null,
    val doctorPhone: String? = null,
    val allergies: List<AllergyDto> = emptyList(),
    val conditions: List<ChronicConditionDto> = emptyList(),
    /** Sıralı: ilki birinci, ikincisi ikinci aranacak kişi. */
    val emergencyContacts: List<EmergencyContactDto> = emptyList(),
    val updatedAt: Instant? = null,
    val updatedByName: String? = null,
)

/** Kartı tamamen yeniler (listeler verildiği gibi yazılır). */
@Serializable
data class SaveHealthCardRequest(
    val bloodType: String? = null,
    val doctorName: String? = null,
    val doctorPhone: String? = null,
    val allergies: List<AllergyDto> = emptyList(),
    val conditions: List<ChronicConditionDto> = emptyList(),
    val emergencyContacts: List<EmergencyContactDto> = emptyList(),
) {
    companion object {
        const val MAX_ITEMS = 20
        const val MAX_CONTACTS = 5
        const val MAX_TEXT = 300
        val BLOOD_TYPES = listOf("0 Rh+", "0 Rh-", "A Rh+", "A Rh-", "B Rh+", "B Rh-", "AB Rh+", "AB Rh-")
    }
}

// =====================================================================================================
// Teslim alacak kişiler. Veliler kendiliğinden yetkilidir; veli ya da sınıf personeli ek kişi tanımlar
// (dede, bakıcı...). Çıkışta personel listeden seçer; listede olmayan biri teslim alırsa kayıt
// "doğrulanmadı" diye işaretlenir ve velilere ayrıca bildirilir.
// =====================================================================================================

@Serializable
enum class PickupPersonKind(val title: String) {
    GUARDIAN("Veli"),
    AUTHORIZED("Yetkili kişi"),
}

@Serializable
data class PickupPersonDto(
    /** Veli için kullanıcı kimliği, yetkili kişi için kaydın kimliği. */
    val id: String,
    val kind: PickupPersonKind,
    val name: String,
    val relation: String,
    /** Yalnızca telefonu görebilen role (sınıf personeli, kayıt bilgisi açık olan, velinin kendisi). */
    val phone: String? = null,
    val photoUrl: String? = null,
    /** Teslimde bakılacak not, ör. "Kimlikle teslim". */
    val note: String? = null,
)

@Serializable
data class SavePickupPersonRequest(
    val name: String,
    val relation: String,
    val phone: String? = null,
    val note: String? = null,
)

// =====================================================================================================
// Uyku takibi. Öğretmen sınıfta topluca "uyudu" / "uyandı" işaretler; veli çocuğunun gününde görür.
// =====================================================================================================

@Serializable
data class SleepRecordDto(
    val id: String,
    val participantId: String,
    val participantName: String,
    val date: LocalDate,
    val startedAt: Instant,
    /** Boşsa çocuk hâlâ uyuyor. */
    val endedAt: Instant? = null,
    val minutes: Int? = null,
    val note: String? = null,
    val recordedByName: String,
)

/** Toplu başlatma / bitirme. [at] verilmezse şimdiki zaman. */
@Serializable
data class SleepBulkRequest(
    val participantIds: List<String>,
    val at: Instant? = null,
)

@Serializable
data class UpdateSleepRequest(
    val startedAt: Instant,
    val endedAt: Instant? = null,
    val note: String? = null,
)

// =====================================================================================================
// Ön kayıt. Aday veli kurumun bağlantısından (slug) giriş yapmadan başvurur; müdür onaylarsa çocuk kaydı
// açılır ve veliye davet gider. Reddedilen başvurular 180 gün sonra silinir (KVKK: gerektiği kadar saklama).
// =====================================================================================================

@Serializable
enum class PreRegistrationStatus(val title: String) {
    PENDING("Bekliyor"),
    APPROVED("Onaylandı"),
    REJECTED("Reddedildi"),
}

/** Başvuru formunun ihtiyaç duyduğu kurum bilgisi (oturumsuz). */
@Serializable
data class PreRegistrationFormDto(
    val organizationName: String,
    val groups: List<PreRegistrationGroupDto>,
    /** Başvuru sahibine gösterilecek KVKK aydınlatma metni. */
    val privacyNoticeTitle: String? = null,
    val privacyNoticeBody: String? = null,
)

@Serializable
data class PreRegistrationGroupDto(val id: String, val name: String, val ageRange: String? = null)

@Serializable
data class SubmitPreRegistrationRequest(
    val childFirstName: String,
    val childLastName: String,
    val childBirthDate: LocalDate,
    val desiredGroupId: String? = null,
    val desiredStartDate: LocalDate? = null,
    val guardianName: String,
    val guardianRelation: String,
    val guardianPhone: String,
    val guardianEmail: String? = null,
    val note: String? = null,
    /** Aydınlatma metnini okuduğunu onaylar; onaysız başvuru alınmaz. */
    val privacyNoticeAccepted: Boolean,
) {
    companion object {
        const val MAX_TEXT = 500
    }
}

@Serializable
data class PreRegistrationReceiptDto(val id: String, val createdAt: Instant)

@Serializable
data class PreRegistrationDto(
    val id: String,
    val status: PreRegistrationStatus,
    val childFirstName: String,
    val childLastName: String,
    val childBirthDate: LocalDate,
    val desiredGroupId: String? = null,
    val desiredGroupName: String? = null,
    val desiredStartDate: LocalDate? = null,
    val guardianName: String,
    val guardianRelation: String,
    val guardianPhone: String,
    val guardianEmail: String? = null,
    val note: String? = null,
    val createdAt: Instant,
    val decidedAt: Instant? = null,
    val decidedByName: String? = null,
    val decisionNote: String? = null,
    /** Onaylanınca açılan çocuk kaydı ve veli daveti. */
    val participantId: String? = null,
    val invite: InviteDto? = null,
)

@Serializable
data class ApprovePreRegistrationRequest(val groupId: String)

@Serializable
data class RejectPreRegistrationRequest(val note: String? = null)
