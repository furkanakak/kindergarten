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
    /**
     * Aylık aidat (kuruş) ve ödeme günü (1-31): ikisi birlikte verilir, aidat izni gerekir. Verilmezse aidat değişmez;
     * kaldırmak için `DELETE /api/participants/{id}/fee-plan`.
     */
    val monthlyFeeKurus: Long? = null,
    val feeDueDay: Int? = null,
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
    /** Son çıkarma / geri açma işlemi: kim, ne zaman. Hiç değişmediyse null. */
    val lastStatusChange: StaffStatusChangeDto? = null,
    /** Açık modülleri (rol, paket ve kişiye özel izinden). */
    val modules: List<StaffModule> = emptyList(),
    /** Müdürün kişiye özel açtığı modüller. */
    val grantedModules: List<StaffModule> = emptyList(),
)

@Serializable
data class CreateStaffRequest(
    val displayName: String,
    val email: String,
    val role: Role,
    val phone: String? = null,
    val permissions: List<Permission> = emptyList(),
    /** Öğretmenin atandığı sınıflar (yalnızca öğretmen; servis görevlisi rotaya atanır). */
    val groupIds: List<String> = emptyList(),
)

@Serializable
data class UpdateStaffRequest(
    val displayName: String,
    val role: Role,
    val phone: String? = null,
    val permissions: List<Permission> = emptyList(),
    val groupIds: List<String> = emptyList(),
    /**
     * Yeni giriş e-postası. Null (ya da eski istemcilerde hiç gönderilmemesi) değiştirmez. Yalnız bu kurumda
     * kullanılan hesapta değişir; hesap başka kurumda da kullanılıyorsa kişi kendi profilinden değiştirir.
     */
    val email: String? = null,
)

/**
 * Personeli sistemden çıkarma ya da geri açma. Hesap silinmez, pasife alınır: açık oturumları hemen düşer,
 * bildirim cihazları ve bekleyen şifre linkleri iptal olur, bir daha giriş yapamaz. Geçmiş kayıtları kalır.
 * Kurum Paneli (personel yönetimi izni) ve Platform Yönetimi aynı kuralla çalışır.
 */
@Serializable
data class StaffStatusRequest(
    /** İsteğe bağlı gerekçe (ör. "işten ayrıldı"); en fazla [MAX_REASON_LENGTH] karakter. */
    val reason: String? = null,
) {
    companion object {
        const val MAX_REASON_LENGTH = 300
    }
}

/** Platform Yönetimi'nden kurum personelinin rolünü ve izinlerini değiştirme (ör. müdür ayrıldığında). */
@Serializable
data class StaffAccessRequest(
    val role: Role,
    /** Yönetici için boş gönderilir: yönetici bütün izinlere sahiptir. */
    val permissions: List<Permission> = emptyList(),
    val reason: String? = null,
)

/** Son çıkarma / geri açma işleminin özeti. */
@Serializable
data class StaffStatusChangeDto(
    /** İşlemden sonraki durum: false = çıkarıldı, true = geri açıldı. */
    val active: Boolean,
    /** İşlemi yapan. Kurum tarafında platform ekibinin işlemleri "Platform Yönetimi" olarak görünür. */
    val by: String,
    val at: Instant,
    val reason: String? = null,
)

/** Yetki değişikliği türleri; her biri değişiklik kaydına ayrı satır olarak düşer. */
@Serializable
enum class StaffAccessAction(val title: String) {
    CREATED("Hesap açıldı"),
    ROLE_CHANGED("Rol değişti"),
    PERMISSION_GRANTED("İzin verildi"),
    PERMISSION_REVOKED("İzin geri alındı"),
    MODULE_GRANTED("Modül açıldı"),
    MODULE_REVOKED("Modül kapatıldı"),
    DEACTIVATED("Sistemden çıkarıldı"),
    REACTIVATED("Hesap geri açıldı"),
    EMAIL_CHANGED("E-posta değişti"),
}

/** Değişiklik kaydı satırı: kim, kimin, neyini, ne zaman değiştirdi. */
@Serializable
data class StaffAccessEventDto(
    val id: String,
    val userId: String,
    val userName: String,
    val action: StaffAccessAction,
    /** Ayrıntı: rol için "Öğretmen → Yönetici", izin için iznin adı. */
    val detail: String? = null,
    /** İşlemi yapan. Kurum tarafında platform ekibinin işlemleri "Platform Yönetimi" olarak görünür. */
    val by: String,
    val at: Instant,
    val reason: String? = null,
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
<<<<<<< HEAD

/**
 * Müdür veli profilinden şifre sıfırlattı: bağlantı yalnızca velinin e-postasına gitti (yanıtta bağlantı yoktur,
 * personel velinin hesabını devralamaz). [maskedEmail]: gönderilen adres, maskeli (ör. a***@ornek.com).
 */
@Serializable
data class PasswordResetSentResponse(val maskedEmail: String, val message: String)

/** "Şifremi unuttum": giriş e-postası. Yanıt her durumda aynıdır. */
@Serializable
data class ForgotPasswordRequest(val email: String)

// ---------- Platform duyurusu (Kurum Paneli'nde görünür) ----------

@Serializable
data class InstitutionNoticeDto(
    val id: String,
    val title: String,
    val body: String,
    val publishedAt: Instant,
)
=======
>>>>>>> 64470c1 (Platform mesajları (sunucu): kurum yöneticisiyle konuşma, görüldü, platform duyuruları kaldırıldı)
