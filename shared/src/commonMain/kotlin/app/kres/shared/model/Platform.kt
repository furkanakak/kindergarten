package app.kres.shared.model

import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable

/*
 * Bu dosya kurum yapılandırmasını (modül, izin, marka, KVKK) tanımlar. Platform Yönetimi (bizim panel)
 * modelleri PlatformAdmin.kt dosyasındadır.
 *
 * Uygulamayı kurumdan kuruma uyarlayan üç kavram:
 *
 *  1. Feature    → Kurumun satın aldığı / açtığı modüller. Kapalı modülün ekranı gizlenir, API'si 403 döner.
 *  2. Permission → Personelin yapabildikleri. Tek uygulama var; veli ile personeli ayıran rol + izinlerdir.
 *  3. Branding   → Kurumun adı, rengi ve logosu. Bugün ortak uygulama bu bilgiyle renklenir;
 *                  yarın aynı bilgi kuruma özel markalı uygulama derlemesinin girdisi olur.
 */

/** Kurum bazında açılıp kapatılabilen modüller. */
@Serializable
enum class Feature(val title: String) {
    ATTENDANCE("Yoklama"),
    DAILY_REPORT("Günlük rapor"),
    MEDICATION("İlaç takibi"),
    MEDIA("Fotoğraf ve video"),
    ANNOUNCEMENTS("Duyurular"),
    EVENTS("Etkinlik ve izin formu"),
    MENU("Yemek listesi"),
    HANDOVER("Teslim zinciri"),
    POLLS("Anket"),
    MESSAGES("Mesajlaşma"),
    FEES("Aidat takibi"),
    VACCINATION("Aşı takibi"),
    HEALTH_CARD("Sağlık kartı"),
    SLEEP("Uyku takibi"),
    PRE_REGISTRATION("Ön kayıt"),
    DEVELOPMENT("Gelişim takibi"),
    BULLETIN("Bülten"),
    DOCUMENTS("Döküman paylaşımı"),
    APPROVALS("Veli onayları"),
}

/**
 * Personel izinleri. İki çeşittir:
 *
 *  - **Paket** ([grantable] = true): müdürün personele verdiği ek görev. Öğretmene eklenebilir ya da tek başına
 *    verilir; roller birleşir (öğretmen + servis paketi ikisinin ekranlarını da görür).
 *      - [FEES] muhasebe paketi: aidat ve kayıt bilgisi.
 *      - [TRANSPORT] servis paketi: kendi rotası ve teslim bilgisi.
 *  - **Rolden gelen yetki** ([grantable] = false): kimseye ayrıca verilmez, rolden hesaplanır
 *    (bkz. [effectivePermissions]). Uç noktalar ve ekranlar bunlara bakar; kural tek yerde kalır.
 *
 * Yönetici (müdür) hepsine sahiptir. Veli izin taşımaz: velinin erişimi "kendi çocuğu" kuralıyla belirlenir.
 */
@Serializable
enum class Permission(val title: String, val grantable: Boolean) {
    /** Muhasebe paketi: aidat ekranı, ödeme kaydı, hatırlatma; kayıt bilgisi (çocuk ve veli iletişim) açılır. */
    FEES("Muhasebe paketi", true),
    /** Servis paketi: kendi rotasındaki çocuklar, yoklama durumu ve teslim zinciri. */
    TRANSPORT("Servis paketi", true),
    /** Çocuk ve veli kayıt bilgisi, veli daveti (öğretmen, müdür, muhasebe). Sınıfa atama ve arşivleme müdürdedir. */
    ENROLLMENT("Kayıt bilgisi ve davet", false),
    /** Tüm kuruma duyuru, etkinlik ve anket (öğretmen, müdür). */
    ORG_BROADCAST("Kurum geneli paylaşım", false),
    /** Yemek listesi (öğretmen, müdür). */
    MENU("Yemek listesi düzenleme", false),
    /** Kurum raporları (öğretmen, müdür, muhasebe; servis görmez). Aidat raporu ayrıca muhasebe paketi ister. */
    REPORTS("Raporlar", false),
    /** Modüller, KVKK metinleri ve kurum ayarları: yalnızca müdür. */
    SETTINGS("Kurum ayarları", false),
    /** Personel ekleme, düzenleme, sınıfa atama, paket verme, sistemden çıkarma: yalnızca müdür. */
    STAFF("Personel yönetimi", false),
    ;

    companion object {
        /** Müdürün personele verebildiği paketler. */
        val packages: List<Permission> = entries.filter { it.grantable }
    }
}

/**
 * Bir kullanıcının etkin izinleri: rolünden gelenler + verilen paketler. Sunucu yetki denetiminde, uygulama ekranları
 * gösterirken aynı fonksiyonu kullanır; kural tek yerde durur.
 *
 * | Rol                | Rolden gelen                             | Paket      |
 * |--------------------|------------------------------------------|------------|
 * | ADMIN (müdür)      | hepsi                                    | —          |
 * | TEACHER (öğretmen) | ENROLLMENT, ORG_BROADCAST, MENU, REPORTS, FEES | TRANSPORT eklenebilir |
 * | STAFF (personel)   | açık modüllerinden (aşağıda); muhasebe paketi ENROLLMENT'ı açar | FEES, TRANSPORT |
 * | DRIVER (servis)    | TRANSPORT ve açık modüllerinden            | FEES       |
 * | GUARDIAN (veli)    | yok                                      | —          |
 *
 * Personel öğretmenin yaptığını açık modüllerinde yapar ([staffModules]): duyuru modülü kurum geneli paylaşımı,
 * yemek listesi modülü düzenlemeyi, raporlar modülü raporları açar. [grantedModules]: müdürün kişiye açtıkları.
 */
fun effectivePermissions(role: Role, granted: Collection<Permission>, grantedModules: Collection<StaffModule> = emptyList()): Set<Permission> {
    val packages = granted.filter { it.grantable }.toSet()
    return when (role) {
        Role.ADMIN -> Permission.entries.toSet()
        Role.GUARDIAN -> emptySet()
        // Öğretmen her modülü görür: aidat da açıktır. Servis paketi, rota sürecekse verilir (roller birleşir).
        Role.TEACHER -> setOf(Permission.ENROLLMENT, Permission.ORG_BROADCAST, Permission.MENU, Permission.REPORTS, Permission.FEES) + packages
        Role.STAFF, Role.DRIVER -> buildSet {
            addAll(packages)
            if (role == Role.DRIVER) add(Permission.TRANSPORT)
            // Muhasebe paketi: kayıt bilgisi ve kurum geneli duyuru (aidat, tatil duyuruları). Servis ve paketsiz
            // personel duyuruyu yalnızca kendi kapsamına yapar.
            if (Permission.FEES in packages) {
                add(Permission.ENROLLMENT)
                add(Permission.ORG_BROADCAST)
            }
            val modules = staffModules(role, this, grantedModules)
            if (StaffModule.MENU in modules) add(Permission.MENU)
            if (StaffModule.REPORTS in modules) add(Permission.REPORTS)
        }
    }
}

/**
 * Rollerin birleşimi: temel rol + paketten gelen rol. Servis paketi verilen öğretmen hem öğretmen hem servis
 * görevlisidir. Uç noktaların rol kümeleri bu birleşime göre denetlenir.
 */
fun effectiveRoles(role: Role, permissions: Collection<Permission>): Set<Role> =
    if (Permission.TRANSPORT in permissions && role != Role.GUARDIAN && role != Role.ADMIN) setOf(role, Role.DRIVER) else setOf(role)

/**
 * Kurumun markası: ad, logo ve renk paleti. Uygulama ve web girişte ve her açılışta bunu sunucudan alır;
 * Platform Yönetimi'nde yapılan değişiklik yeni sürüm gerektirmeden görünür.
 */
@Serializable
data class BrandingDto(
    /** Uygulamada görünen ad (ör. "Papatya Kreş"). */
    val displayName: String,
    /** Ana renk, #RRGGBB. [palette]'in primary değeriyle aynıdır; eski istemciler için durur. */
    val primaryColor: String,
    val logoUrl: String? = null,
    val palette: BrandPalette,
    /** Hazır şablonun kimliği ([BrandPalettes]); özel palette null. */
    val paletteId: String? = null,
    /** Her marka değişikliğinde artar; istemci önbelleği bununla tazelenir. */
    val version: Int,
    /** Palet logodan otomatik mi seçildi (müdür bir palet seçene kadar). */
    val paletteAuto: Boolean = true,
    /** Logodan çıkarılan baskın renk (beyaz, siyah ve gri sayılmaz); otomatik palet buna en yakın hazır palettir. */
    val logoColor: String? = null,
    /** Kuruma özel giriş adresi için kısa ad (web: /giris?kurum=slug). */
    val slug: String? = null,
)

/**
 * Platform Yönetimi'nden marka güncelleme. [paletteId] verilirse o şablon kullanılır, verilmezse [palette] zorunludur.
 * Sunucu renkleri ve kontrastı denetler; okunmayan palet 400 ile reddedilir.
 */
@Serializable
data class UpdateBrandingRequest(
    val displayName: String,
    val slug: String? = null,
    val paletteId: String? = null,
    val palette: BrandPalette? = null,
)

/** Logo yükleme: base64 kodlu PNG, JPEG ya da WebP (en çok [BrandLogo.MAX_BYTES]). null logoyu kaldırır. */
@Serializable
data class UpdateLogoRequest(val dataBase64: String? = null)

/** Müdürün palet seçimi: hazır paletlerden biri; null logodan otomatik seçime döner. */
@Serializable
data class SetPaletteRequest(val paletteId: String? = null)

@Serializable
data class UpdateFeaturesRequest(val enabled: List<Feature>)

@Serializable
data class OrganizationSettingsDto(
    val organization: OrganizationDto,
    val enabledFeatures: List<Feature>,
    /** Kurumun paketine dahil modüller; yönetici yalnızca bunları açabilir. */
    val availableFeatures: List<Feature> = emptyList(),
    /** Öğretmen sağlık ve ilaç verisini yalnız kendi sınıfında görür (varsayılan kapalı; KVKK ölçülülük). */
    val teacherHealthOwnClassOnly: Boolean = false,
)

// ---------- KVKK ----------

@Serializable
enum class LegalDocumentKind(val title: String) {
    /** Aydınlatma metni: bilgilendirme. "Okudum, anladım" ile onaylanır; reddedilemez. */
    PRIVACY_NOTICE("Aydınlatma metni"),
    /** Açık rıza: kullanıcı verebilir ya da vermeyebilir; vermezse ilgili işlem yapılmaz. */
    EXPLICIT_CONSENT("Açık rıza"),
}

/**
 * Açık rızanın neyi kapsadığı. Sunucu rızayı bu amaçla denetler:
 * ör. MEDIA rızası olmayan çocuk fotoğrafa etiketlenemez.
 */
@Serializable
enum class ConsentPurpose(val title: String) {
    GENERAL("Genel"),
    MEDIA("Fotoğraf ve video paylaşımı"),
    HEALTH("Sağlık verisi (ilaç, alerji)"),
}

@Serializable
data class LegalDocumentDto(
    val id: String,
    val kind: LegalDocumentKind,
    val purpose: ConsentPurpose,
    val version: Int,
    val title: String,
    /** Düz metin; paragraflar boş satırla ayrılır. */
    val body: String,
    val publishedAt: Instant,
    /** Bu kullanıcının son kararı (yoksa henüz karar vermemiş). */
    val myDecision: ConsentDecisionDto? = null,
)

@Serializable
data class ConsentDecisionDto(val accepted: Boolean, val decidedAt: Instant)

@Serializable
data class DecideConsentRequest(val documentId: String, val accepted: Boolean)

@Serializable
data class PublishLegalDocumentRequest(
    val kind: LegalDocumentKind,
    val purpose: ConsentPurpose,
    val title: String,
    val body: String,
)
