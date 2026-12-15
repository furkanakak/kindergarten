package app.kres.shared.model

import app.kres.shared.model.Role.*

/**
 * Kim neyi görebilir? Ürünün bütün rol kuralları bu dosyadadır.
 *
 * - Uç nokta düzeyi: `Api.kt` her uç noktaya gerekirse bir rol kümesi (veli / personel / müdür), bir izin ve bir
 *   modül verir. Personel uç noktayı ancak modülü açıksa kullanır ([staffModules], Modules.kt).
 * - Alan ve veri düzeyi: sunucu yanıt üretirken (ör. velinin telefonu, alerji, servisin rotası) buradaki
 *   fonksiyonlara sorar.
 * - Uygulama ve web aynı kuralı ekranları gizlemek için kullanır; asıl denetim sunucudadır.
 *
 * Onaylanan model:
 * - Öğretmen temel roldür: bütün sınıfları ve modülleri görür, bütün işlemleri yapar.
 * - Müdür = öğretmen + yalnız müdüre ait işler: çocuk kaydı açma (sınıfa atama), sınıf değiştirme ve arşivleme
 *   (kayıt silme), personel ekleme / düzenleme / sınıfa atama / sistemden çıkarma, ön kayıt onayı, kurum ayarları.
 * - Muhasebe ve servis paketleri öğretmene eklenir ya da tek başına verilir; roller birleşir. Öğretmen olan kişiden
 *   hiçbir şey gizlenmez.
 * - Yalnız muhasebe ve yalnız servis öğretmenin gördüğü uygulamayı, bazı modülleri gizli olarak görür
 *   ([StaffModules]); müdür gizli bir modülü kişiye özel açabilir. Servisin kapsamı kendi rotasındaki çocuklardır.
 * - Veli yalnızca kendi çocuğunu görür; ilaç talimatını ve onayları yalnız veli verir.
 * - Platform Yönetimi çocuk verisini hiç görmez.
 *
 * KVKK ilkesi "gerektiği kadar veri": bir rol işini yapmak için gerekmeyen veriyi görmez.
 */
object AccessRules {

    /**
     * Kurumun kaydını (başkasının girdiği dahil) düzeltebilenler: müdür ve öğretmen. Diğer personel ve veli yalnızca
     * kendi girdiğini değiştirir.
     */
    val CLASSROOM: Set<Role> = setOf(ADMIN, TEACHER)

    /** Veli dışındaki herkes. */
    val ALL_STAFF: Set<Role> = setOf(ADMIN, TEACHER, STAFF, DRIVER)

    /** Yalnızca müdür: yalnız müdüre ait işler ve platform duyuruları. */
    val ADMIN_ONLY: Set<Role> = setOf(ADMIN)

    /** Personel hesabı olabilen temel roller (veli davetle açılır, personel ekranında yönetilmez). */
    val STAFF_ROLES: Set<Role> = setOf(ADMIN, TEACHER, STAFF, DRIVER)

    /** Personel hesabına (düzenleme, şifre linki, sınıfa atama, çıkarma / geri açma) yalnızca müdür dokunur. */
    fun canManageStaff(actorRole: Role, @Suppress("UNUSED_PARAMETER") targetRole: Role): Boolean = actorRole == ADMIN

    /** Müdürün açabileceği / atayabileceği temel roller; başkası atayamaz. */
    fun assignableRoles(actorRole: Role): Set<Role> = if (actorRole == ADMIN) STAFF_ROLES else emptySet()

    /** Verilebilecek paketler: yalnızca müdür verir; rolden gelen yetkiler verilmez, hesaplanır. */
    fun grantablePermissions(actorRole: Role, @Suppress("UNUSED_PARAMETER") actorPermissions: Set<Permission>): Set<Permission> =
        if (actorRole == ADMIN) Permission.packages.toSet() else emptySet()

    /** Alerji ve çocuk notu gibi sağlık alanlarını görebilir mi? Veli kendi çocuğununkini; personel sağlık modülüyle. */
    fun canSeeHealth(role: Role, modules: Set<StaffModule>): Boolean = role == GUARDIAN || StaffModule.HEALTH in modules

    /**
     * Velinin ve acil durum kişisinin telefonunu görebilir mi? Kapsamındaki çocuklar için bütün personel görür
     * (servis yalnızca rotasındakileri). Veli başka velinin telefonunu görmez.
     */
    fun canSeeGuardianContact(role: Role): Boolean = role != GUARDIAN

    /**
     * Çocuk ayrıntısını (velileriyle) açabilir mi? Servis teslim alacak kişiyi bilmek için açar (yalnız rotası);
     * paket personeli kayıt bilgisiyle açar.
     */
    fun canOpenParticipant(role: Role, permissions: Set<Permission>): Boolean =
        role != STAFF || Permission.ENROLLMENT in permissions || Permission.TRANSPORT in permissions

    /**
     * Yalnız müdüre ait çocuk kaydı işleri: yeni kayıt (sınıfa atama), sınıf değiştirme, arşivleme.
     * Öğretmen ve muhasebe kayıt bilgisini (ad, doğum tarihi, not) düzeltebilir.
     */
    fun canAssignOrArchiveParticipant(role: Role): Boolean = role == ADMIN

    /**
     * Öğretmenin hangi sınıfları gördüğü. Onaylanan modelde bütün sınıflar. Hukuki görüşe göre ileride
     * "öğretmen yalnızca kendi sınıfı" kurum ayarı gelebilir: o gün bu değer kurum ayarından okunur;
     * sunucudaki tek kapsam noktası (Access.groupIds) [TeacherScope.OWN_CLASSES] için zaten atanmış sınıfları döner.
     */
    val defaultTeacherScope: TeacherScope = TeacherScope.ALL_CLASSES
}

/** Öğretmenin veri kapsamı (bkz. [AccessRules.defaultTeacherScope]). */
enum class TeacherScope { ALL_CLASSES, OWN_CLASSES }

/**
 * Üç ayrı yüz, tek sunucu. Adlar ekranlarda ve belgelerde bu biçimde kullanılır.
 */
enum class AppSurface(val title: String) {
    /** Velinin kullandığı uygulama (mobil, masaüstü, web). */
    PARENT("Veli Uygulaması"),
    /** Kurum yöneticisi, öğretmen, personel ve servisin kullandığı panel. */
    INSTITUTION("Kurum Paneli"),
    /** Bizim ekibimizin kurumları, paketleri ve ödeme takibini yönettiği panel. */
    PLATFORM("Platform Yönetimi"),
}

/** Bir kullanıcı rolünün hangi yüzü kullandığı. */
val Role.surface: AppSurface get() = if (this == GUARDIAN) AppSurface.PARENT else AppSurface.INSTITUTION
