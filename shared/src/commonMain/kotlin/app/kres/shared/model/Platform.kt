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
}

/**
 * Personel izinleri. Yönetici (ADMIN) hepsine sahiptir; diğer personele tek tek verilir.
 * Veli izin taşımaz: velinin erişimi "kendi çocuğu" kuralıyla belirlenir.
 */
@Serializable
enum class Permission(val title: String) {
    /** Aidat ekranı, ödeme işaretleme, hatırlatma gönderme (müdür, muhasebe). */
    FEES("Aidat yönetimi"),
    /** Çocuk kaydı ve veli daveti. */
    ENROLLMENT("Kayıt ve davet"),
    /** Tüm kuruma duyuru, etkinlik ve anket. */
    ORG_BROADCAST("Kurum geneli paylaşım"),
    /** Yemek listesi. */
    MENU("Yemek listesi düzenleme"),
    /** Modülleri, KVKK metinlerini ve kurum ayarlarını yönetme. */
    SETTINGS("Kurum ayarları"),
    /**
     * Personel ekleme, düzenleme, sistemden çıkarma ve geri açma. Yönetici varsayılan olarak sahiptir;
     * istediği öğretmene ya da personele verebilir. Yönetici olmayan bu izinle yönetici hesaplarına dokunamaz
     * ve yalnızca kendi sahip olduğu izinleri verebilir (bkz. [AccessRules.canManageStaff]).
     */
    STAFF("Personel yönetimi"),
}

/**
 * Bir kullanıcının etkin izinleri. Sunucu yetki denetiminde, uygulama ekranları gösterirken
 * aynı fonksiyonu kullanır; kural tek yerde durur.
 */
fun effectivePermissions(role: Role, granted: Collection<Permission>): Set<Permission> = when (role) {
    Role.ADMIN -> Permission.entries.toSet()
    Role.GUARDIAN -> emptySet()
    Role.TEACHER, Role.STAFF, Role.DRIVER -> granted.toSet()
}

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

@Serializable
data class UpdateFeaturesRequest(val enabled: List<Feature>)

@Serializable
data class OrganizationSettingsDto(
    val organization: OrganizationDto,
    val enabledFeatures: List<Feature>,
    /** Kurumun paketine dahil modüller; yönetici yalnızca bunları açabilir. */
    val availableFeatures: List<Feature> = emptyList(),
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
