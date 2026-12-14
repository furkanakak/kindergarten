package app.kres.shared.model

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/*
 * Kayıt düzenleme / silme, aşı takibi, personel yönetimi ve şifre belirleme modelleri.
 */

// ---------- Aşı ----------

@Serializable
enum class VaccinationStatus(val title: String) {
    /** Yapıldı: [VaccinationDto.administeredOn] dolu. */
    DONE("Yapıldı"),
    /** Planlandı: son tarih bugün ya da sonra. */
    PLANNED("Planlandı"),
    /** Gecikti: son tarih geçti, yapılmadı. */
    OVERDUE("Gecikti"),
}

@Serializable
data class VaccinationDto(
    val id: String,
    val participantId: String,
    /** Aşının adı, ör. "KKK (Kızamık, Kızamıkçık, Kabakulak)". */
    val vaccine: String,
    /** Doz bilgisi, ör. "2. doz" ya da "Rapel". */
    val doseLabel: String? = null,
    val administeredOn: LocalDate? = null,
    val dueOn: LocalDate? = null,
    /** Sunucu bugüne göre hesaplar. */
    val status: VaccinationStatus,
    val note: String? = null,
    val recordedByName: String,
    val updatedAt: Instant,
)

/** Yapılmış aşı için [administeredOn], planlanan için [dueOn] gerekir (ikisi birden de olabilir). */
@Serializable
data class SaveVaccinationRequest(
    val vaccine: String,
    val doseLabel: String? = null,
    val administeredOn: LocalDate? = null,
    val dueOn: LocalDate? = null,
    val note: String? = null,
)

// ---------- Düzenleme istekleri ----------

@Serializable
data class UpdateAnnouncementRequest(val title: String, val body: String)

@Serializable
data class UpdateEventRequest(
    val title: String,
    val description: String,
    val startsAt: Instant,
    val endsAt: Instant? = null,
    val location: String? = null,
)

@Serializable
data class UpdateMedicationRequest(
    val dosage: String,
    val instructions: String? = null,
    val timeOfDay: String,
    /** Erken bitirmek için bitiş tarihi öne çekilir; geçmiş doz kayıtları saklanır. */
    val endDate: LocalDate,
)

/** Çocuk kaydını günceller. [active] false ise kayıt arşivlenir (ayrılan çocuk); verisi silinmez. */
@Serializable
data class UpdateParticipantRequest(
    val groupId: String,
    val firstName: String,
    val lastName: String,
    val birthDate: LocalDate? = null,
    val allergies: String? = null,
    val notes: String? = null,
    val active: Boolean = true,
)

// ---------- Personel ve izin yönetimi (Kurum Paneli, yalnızca yönetici) ----------

@Serializable
data class StaffMemberDto(
    val id: String,
    val displayName: String,
    val role: Role,
    val email: String? = null,
    val phone: String? = null,
    /** Yalnızca verilen izinler (yönetici için boş; yönetici hepsine sahiptir). */
    val grantedPermissions: List<Permission>,
    val groupIds: List<String>,
    val active: Boolean,
    /** Henüz şifre belirlememişse false. */
    val passwordSet: Boolean,
    val lastLoginAt: Instant? = null,
)

@Serializable
data class CreateStaffRequest(
    val displayName: String,
    val email: String,
    val role: Role,
    val phone: String? = null,
    val permissions: List<Permission> = emptyList(),
    /** Öğretmen ve servis görevlisinin sorumlu olduğu sınıflar. */
    val groupIds: List<String> = emptyList(),
)

@Serializable
data class UpdateStaffRequest(
    val displayName: String,
    val role: Role,
    val phone: String? = null,
    val permissions: List<Permission> = emptyList(),
    val groupIds: List<String> = emptyList(),
    /** false: hesap kapatılır, açık oturumları hemen düşer. */
    val active: Boolean = true,
)

/** Personel hesabı açıldığında ya da şifre sıfırlandığında dönen tek kullanımlık link. */
@Serializable
data class PasswordLinkDto(
    val link: String,
    val expiresAt: Instant,
)

@Serializable
data class StaffAccountResponse(val member: StaffMemberDto, val passwordLink: PasswordLinkDto)

// ---------- Şifre belirleme (oturumsuz) ----------

@Serializable
enum class PasswordTokenPurpose(val title: String) {
    SETUP("Hesap açılışı"),
    RESET("Şifre sıfırlama"),
}

@Serializable
data class PasswordTokenPreview(
    val displayName: String,
    val organizationName: String,
    val purpose: PasswordTokenPurpose,
    val expiresAt: Instant,
)

@Serializable
data class CompletePasswordRequest(val token: String, val password: String)

// ---------- Platform duyurusu (Kurum Paneli'nde görünür) ----------

@Serializable
data class InstitutionNoticeDto(
    val id: String,
    val title: String,
    val body: String,
    val publishedAt: Instant,
)
