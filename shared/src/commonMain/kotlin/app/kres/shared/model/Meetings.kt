package app.kres.shared.model

import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable

// =====================================================================================================
// Görüşme defteri: veli ile öğretmen / müdür görüşmeleri.
//
// Randevu: veli çocuğunun sayfasından görüşme ister (konu + uygun olduğu birkaç zaman aralığı). Sınıf öğretmeni ya da
// müdür bir aralığı seçip onaylar, başka bir saat önerir ya da reddeder. Veli önerilen saati kabul eder ya da iptal
// eder. Personel istek olmadan da görüşme planlayabilir. Görüşme saati geçince personel "Görüştüm" der (HELD).
//
// Kayıt: görüşmeden sonra personel tarih, katılımcılar, konu, notlar, kararlar ve takip maddelerini yazar. Aynı çocuğun
// önceki görüşmelerinden açık kalan takip maddeleri yeni görüşmede görünür ve "yapıldı" işaretlenir.
//
// Görünürlük (sunucuda uygulanır): notlar, kararlar ve takip maddeleri yalnızca çocuğun sınıf öğretmenleri ve müdüre
// gelir. Veli yalnızca kendi randevularını ve paylaşılmış özeti görür; hiçbir yanıtta notlar, kararlar ya da takip
// maddeleri veliye dönmez ([MeetingDto.record] veliye her zaman null).
// =====================================================================================================

/**
 * Görüşmenin durumu.
 *
 * ```
 * REQUESTED ──onay──▶ SCHEDULED ──"Görüştüm" (saat geçince)──▶ HELD
 *     │  └─öneri─▶ PROPOSED ──veli kabul──▶ SCHEDULED
 *     └─ret─▶ REJECTED          (personel yeniden önerebilir: SCHEDULED → PROPOSED)
 * REQUESTED / PROPOSED / SCHEDULED ──iptal (veli ya da personel)──▶ CANCELLED
 * ```
 */
@Serializable
enum class MeetingStatus(val title: String) {
    /** Veli istedi, personelin yanıtını bekliyor. */
    REQUESTED("Onay bekliyor"),
    /** Personel başka bir saat önerdi, velinin yanıtını bekliyor. */
    PROPOSED("Yeni saat önerildi"),
    /** Saati kesinleşti. */
    SCHEDULED("Planlandı"),
    /** Görüşme yapıldı; kaydı (notlar, kararlar, özet) yazılabilir. */
    HELD("Görüşüldü"),
    REJECTED("Reddedildi"),
    CANCELLED("İptal edildi"),
    ;

    /** Henüz sonuçlanmamış (bekleyen ya da yaklaşan). */
    val isOpen: Boolean get() = this == REQUESTED || this == PROPOSED || this == SCHEDULED
}

/** Velinin uygun olduğu zaman aralığı. */
@Serializable
data class MeetingSlotDto(val id: String, val startsAt: Instant, val endsAt: Instant)

@Serializable
data class MeetingSlotInput(val startsAt: Instant, val endsAt: Instant)

/** Takip maddesi: bir görüşmede yazılır, yapılana kadar sonraki görüşmelerde açık görünür. */
@Serializable
data class MeetingFollowUpDto(
    val id: String,
    /** Maddenin yazıldığı görüşme. */
    val meetingId: String,
    val text: String,
    val done: Boolean,
    val doneAt: Instant? = null,
    val doneByName: String? = null,
    /** Maddenin yazıldığı görüşmenin tarihi (önceki görüşmelerden gelen maddelerde gösterilir). */
    val meetingAt: Instant? = null,
)

/** Görüşme kaydı: yalnızca sınıf öğretmenleri ve müdür görür. */
@Serializable
data class MeetingRecordDto(
    val heldAt: Instant? = null,
    val attendees: String? = null,
    val notes: String? = null,
    val decisions: String? = null,
    /** Bu görüşmede yazılan takip maddeleri. */
    val followUps: List<MeetingFollowUpDto> = emptyList(),
    /**
     * Aynı çocuğun önceki görüşmelerinden açık kalan (ya da bu görüşmede yapıldı işaretlenen) maddeler. Yalnızca tek
     * görüşme ayrıntısında dolar; listelerde boştur.
     */
    val carriedFollowUps: List<MeetingFollowUpDto> = emptyList(),
    val recordedByName: String? = null,
    val recordedAt: Instant? = null,
)

@Serializable
data class MeetingDto(
    val id: String,
    val participantId: String,
    val participantName: String,
    val groupId: String,
    val groupName: String? = null,
    val status: MeetingStatus,
    val topic: String,
    /** Velinin isteğe eklediği kısa not. */
    val requestNote: String? = null,
    /** Velinin önerdiği aralıklar (personel planladıysa boş). */
    val slots: List<MeetingSlotDto> = emptyList(),
    /** Kesinleşen ya da önerilen saat (durum PROPOSED ise öneri). */
    val startsAt: Instant? = null,
    val endsAt: Instant? = null,
    val location: String? = null,
    /** Ret ya da iptal gerekçesi (varsa). */
    val closedReason: String? = null,
    val requestedByName: String? = null,
    /** İsteği bu kullanıcı mı açtı (veli: kendi randevusu). */
    val requestedByMe: Boolean = false,
    /** Görüşmeyi üstlenen personel (onaylayan, öneren ya da planlayan). */
    val handledByName: String? = null,
    val handledByMe: Boolean = false,
    val createdAt: Instant,
    val updatedAt: Instant,
    /**
     * Veliyle paylaşılan özet. Personel taslağı da görür; veliye yalnızca paylaşıldıktan sonra gelir.
     */
    val summary: String? = null,
    val summarySharedAt: Instant? = null,
    /** Notlar, kararlar ve takip maddeleri: yalnızca personel (sınıf öğretmeni ve müdür); veliye her zaman null. */
    val record: MeetingRecordDto? = null,
)

/** Menüdeki rozet: personelin yanıt bekleyen görüşme istekleri. */
@Serializable
data class MeetingPendingCountDto(val count: Int)

/** Veli görüşme ister. */
@Serializable
data class RequestMeetingRequest(val topic: String, val slots: List<MeetingSlotInput>, val note: String? = null) {
    companion object {
        const val MAX_SLOTS = 5
        const val MAX_TOPIC = 200
        const val MAX_NOTE = 1000
    }
}

/** Personel istek olmadan görüşme planlar (saati kesin). */
@Serializable
data class CreateMeetingRequest(
    val participantId: String,
    val topic: String,
    val startsAt: Instant,
    val endsAt: Instant,
    val location: String? = null,
)

/** İstekteki aralıklardan biri onaylanır. */
@Serializable
data class ApproveMeetingRequest(val slotId: String, val location: String? = null)

/** Başka bir saat önerme (ya da planlanmış görüşmenin saatini değiştirme): veli kabul edince kesinleşir. */
@Serializable
data class ProposeMeetingRequest(val startsAt: Instant, val endsAt: Instant, val location: String? = null)

/** Ret ve iptal: gerekçe isteğe bağlı. */
@Serializable
data class CloseMeetingRequest(val reason: String? = null) {
    companion object {
        const val MAX_REASON = 300
    }
}

/** Takip maddesi: [id] doluysa var olan madde (metni güncellenir), boşsa yeni madde. */
@Serializable
data class MeetingFollowUpInput(val id: String? = null, val text: String)

/**
 * Görüşme kaydı (yalnız HELD durumunda). Bu görüşmenin kendi takip maddeleri tam liste olarak gelir: listede olmayan
 * eski madde silinir. Özet değişse de paylaşım durumu korunur.
 */
@Serializable
data class SaveMeetingRecordRequest(
    val heldAt: Instant,
    val topic: String,
    val attendees: String? = null,
    val notes: String? = null,
    val decisions: String? = null,
    val followUps: List<MeetingFollowUpInput> = emptyList(),
    val summary: String? = null,
) {
    companion object {
        const val MAX_TEXT = 5000
        const val MAX_FOLLOW_UPS = 20
        const val MAX_FOLLOW_UP = 300
    }
}

/** Takip maddesini yapıldı / yapılmadı işaretleme; [meetingId] işaretin yapıldığı görüşme (isteğe bağlı). */
@Serializable
data class SetFollowUpDoneRequest(val done: Boolean, val meetingId: String? = null)
