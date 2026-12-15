package app.kres.shared.model

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/*
 * Görsel yüklemeleri (profil fotoğrafı, çocuk fotoğrafı, etkinlik kapağı, video küçük resmi) tek akıştan geçer:
 *   1. ilgili uç nokta süreli yükleme linki verir ([ImageUploadTicket]),
 *   2. istemci dosyayı doğrudan depolamaya yükler,
 *   3. [Api.completeImageUpload] boyutu denetler ve görseli yerine koyar (eskisi silinir).
 * Video küçük resmini istemci üretir (web: video karesinden canvas; mobil: platform API'si) ve bu akışla yükler.
 */

object ImageRules {
    val contentTypes: List<String> = listOf("image/jpeg", "image/png", "image/webp")
    const val MAX_BYTES: Long = 5L * 1024 * 1024
}

@Serializable
enum class ImageUploadPurpose(val title: String) {
    USER_PHOTO("Profil fotoğrafı"),
    PARTICIPANT_PHOTO("Çocuk fotoğrafı"),
    EVENT_COVER("Etkinlik kapağı"),
    VIDEO_THUMBNAIL("Video küçük resmi"),
}

@Serializable
data class ImageUploadRequest(val contentType: String, val sizeBytes: Long)

@Serializable
data class ImageUploadTicket(
    val uploadId: String,
    val purpose: ImageUploadPurpose,
    val uploadUrl: String,
    val method: String,
    val headers: Map<String, String>,
    val expiresAt: Instant,
)

/** Yerine konan görselin süreli adresi. */
@Serializable
data class ImageDto(val purpose: ImageUploadPurpose, val url: String)

/**
 * Etkinlik için hazır kapak seti. Sunucu yalnızca kimliği saklar; görselleri istemciler kendi tasarım sistemiyle
 * çizer (yeni arayüz tasarımı onaylanınca). Yüklenen kapak varsa o önce gelir.
 */
@Serializable
enum class EventCoverPreset(val title: String) {
    CELEBRATION("Kutlama"),
    BIRTHDAY("Doğum günü"),
    TRIP("Gezi"),
    NATURE("Doğa"),
    SPORTS("Spor"),
    ART("Sanat"),
    MUSIC("Müzik"),
    THEATER("Tiyatro"),
    SCIENCE("Bilim"),
    MEETING("Veli toplantısı"),
    HOLIDAY("Bayram ve tatil"),
}

@Serializable
data class SetEventCoverRequest(val preset: EventCoverPreset)

// ---------- Çevrimdışı yoklama eşitlemesi ----------

/**
 * Bağlantı yokken alınan yoklama, cihazda sırayla bekletilir ve bağlantı gelince tek istekte gönderilir.
 * [opId] cihazın ürettiği benzersiz kimliktir: aynı işlem yeniden gönderilirse ikinci kez uygulanmaz.
 * [recordedAt] yoklamanın cihazda alındığı an; sunucudaki kayıt bundan sonra değiştiyse o çocuğun işareti
 * uygulanmaz (çakışma), diğerleri uygulanır. Yalnızca kurumun bugünü eşitlenir: gece yarısı geçtiyse önceki günün
 * işlemi [DayLock.PAST_DAY_LOCKED] ile reddedilir (geçmiş günler değiştirilemez).
 */
@Serializable
data class AttendanceSyncOp(
    val opId: String,
    val groupId: String,
    val date: LocalDate,
    val recordedAt: Instant,
    val marks: List<AttendanceMark>,
)

@Serializable
data class AttendanceSyncRequest(val ops: List<AttendanceSyncOp>) {
    companion object {
        const val MAX_OPS = 50
    }
}

@Serializable
enum class SyncOpStatus(val title: String) {
    APPLIED("Uygulandı"),
    /** Bir kısmı uygulandı; [AttendanceSyncResultDto.conflicts] sunucuda daha yeni olan işaretleri listeler. */
    PARTIAL("Kısmen uygulandı"),
    /** Bu işlem daha önce uygulanmıştı; yeniden uygulanmadı. */
    DUPLICATE("Daha önce uygulandı"),
    REJECTED("Reddedildi"),
}

@Serializable
data class AttendanceSyncResultDto(
    val opId: String,
    val status: SyncOpStatus,
    /** Sunucuda cihazdakinden sonra değiştirildiği için uygulanmayan çocuklar. */
    val conflicts: List<String> = emptyList(),
    /** Reddedildiyse nedeni. */
    val error: String? = null,
    /**
     * Reddedildiyse hata kodu (ör. [DayLock.PAST_DAY_LOCKED]: cihaz dün kuyruğa aldı, bugün eşitledi). Reddedilen
     * işlem kalıcıdır; cihaz kuyruktan çıkarır, kullanıcıya bildirir ve yeniden denemez.
     */
    val errorCode: String? = null,
)
