package app.kres.shared.model

import app.kres.shared.model.Role.*

/**
 * Kim neyi görebilir? Ürünün bütün rol kuralları bu dosyadadır.
 *
 * - Uç nokta düzeyi: `Api.kt` her uç noktaya buradaki rol kümelerinden birini verir.
 * - Alan düzeyi: sunucu yanıt üretirken (ör. velinin telefonu, alerji) buradaki fonksiyonlara sorar.
 * - Uygulama ve web aynı kuralı ekranları gizlemek için kullanır; asıl denetim sunucudadır.
 *
 * KVKK ilkesi "gerektiği kadar veri": bir rol işini yapmak için gerekmeyen veriyi görmez.
 * Servis görevlisi çocuğun adını, fotoğrafını ve teslim alacak velinin adını görür; sağlık bilgisini,
 * günlük raporu, fotoğraf galerisini ve velinin telefonunu görmez. Muhasebe gibi personel yalnızca
 * izni olan ekranı (ör. aidat) görür.
 */
object AccessRules {

    /** Sınıfla doğrudan çalışan personel: yoklama, rapor, ilaç, fotoğraf. */
    val CLASSROOM: Set<Role> = setOf(ADMIN, TEACHER)

    /** Teslim zincirini ve yoklamayı görenler: sınıf personeli ve servis. */
    val CLASSROOM_AND_DRIVER: Set<Role> = setOf(ADMIN, TEACHER, DRIVER)

    /** Veli dışındaki herkes. */
    val ALL_STAFF: Set<Role> = setOf(ADMIN, TEACHER, STAFF, DRIVER)

    /**
     * Çocuğun özel nitelikli ya da hassas verisi: sağlık (ilaç, aşı, alerji, not), günlük rapor,
     * fotoğraf/video. Sınıf personeli ve velinin kendisi görür; diğer personel ve servis görmez.
     */
    val CHILD_CARE_READERS: Set<Role> = setOf(ADMIN, TEACHER, GUARDIAN)

    /** Mesajlaşma: veli ile sınıf personeli arasında. */
    val MESSAGING: Set<Role> = setOf(ADMIN, TEACHER, GUARDIAN)

    /** Teslim zincirini görebilenler (veli kendi çocuğununkini). */
    val HANDOVER_READERS: Set<Role> = setOf(ADMIN, TEACHER, DRIVER, GUARDIAN)

    /** Yalnızca kurum yöneticisi: platform duyuruları. */
    val ADMIN_ONLY: Set<Role> = setOf(ADMIN)

    /** Personel hesabı olabilen roller (veli davetle açılır, personel ekranında yönetilmez). */
    val STAFF_ROLES: Set<Role> = setOf(ADMIN, TEACHER, STAFF, DRIVER)

    /**
     * Personel yönetimi izni ([Permission.STAFF]) olan kişi bu hesaba dokunabilir mi (düzenleme, şifre linki,
     * sistemden çıkarma / geri açma)? Yönetici olmayan, yönetici hesaplarını yönetemez; böylece izin
     * verilen bir öğretmen müdürü sistemden çıkaramaz.
     */
    fun canManageStaff(actorRole: Role, targetRole: Role): Boolean =
        actorRole == ADMIN || targetRole != ADMIN

    /** Personel yönetimi izni olan kişinin açabileceği / atayabileceği roller. */
    fun assignableRoles(actorRole: Role): Set<Role> =
        if (actorRole == ADMIN) STAFF_ROLES else STAFF_ROLES - ADMIN

    /**
     * Verebileceği izinler: yönetici hepsini, diğerleri yalnızca kendi sahip olduklarını.
     * Böylece kimse kendinde olmayan bir yetkiyi başkasına (ya da dolaylı yoldan kendine) veremez.
     */
    fun grantablePermissions(actorRole: Role, actorPermissions: Set<Permission>): Set<Permission> =
        if (actorRole == ADMIN) Permission.entries.toSet() else actorPermissions

    /** Alerji ve çocuk notu gibi sağlık alanlarını görebilir mi? */
    fun canSeeHealth(role: Role): Boolean = role in CHILD_CARE_READERS

    /**
     * Velinin telefonunu görebilir mi? Sınıf personeli ve kayıt işini yapan personel (ENROLLMENT) görür.
     * Servis görevlisi ve diğer personel görmez; veli başka velinin telefonunu görmez.
     */
    fun canSeeGuardianContact(role: Role, permissions: Set<Permission>): Boolean =
        role in CLASSROOM || (role == STAFF && Permission.ENROLLMENT in permissions)

    /**
     * Çocuk ayrıntısını (velileriyle) açabilir mi? Servis teslim alacak kişiyi bilmek için açar;
     * diğer personel yalnızca kayıt izniyle açar.
     */
    fun canOpenParticipant(role: Role, permissions: Set<Permission>): Boolean =
        role != STAFF || Permission.ENROLLMENT in permissions
}

/**
 * Üç ayrı yüz, tek sunucu. Adlar ekranlarda ve belgelerde bu biçimde kullanılır.
 */
enum class AppSurface(val title: String) {
    /** Velinin kullandığı uygulama (mobil, masaüstü, web). */
    PARENT("Veli Uygulaması"),
    /** Kurum yöneticisi, öğretmen, personel ve servisin kullandığı panel. */
    INSTITUTION("Kurum Paneli"),
    /** Bizim ekibimizin kurumları, paketleri ve faturaları yönettiği panel. */
    PLATFORM("Platform Yönetimi"),
}

/** Bir kullanıcı rolünün hangi yüzü kullandığı. */
val Role.surface: AppSurface get() = if (this == GUARDIAN) AppSurface.PARENT else AppSurface.INSTITUTION
