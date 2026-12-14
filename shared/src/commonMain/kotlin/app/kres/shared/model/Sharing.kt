package app.kres.shared.model

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/*
 * Kurumdan velilere paylaşımlar: bülten, belge (döküman), veli onayı.
 * Hedef kitle duyurudaki gibidir: grup boşsa tüm kurum (ORG_BROADCAST izni ister), doluysa o sınıf.
 * Belge ayrıca tek bir çocuğa (ör. gelişim karnesi) gönderilebilir.
 */

// ---------- Bülten ----------

@Serializable
enum class BulletinStatus(val title: String) {
    DRAFT("Taslak"),
    PUBLISHED("Yayında"),
}

/** Dönemlik bülten (ör. "Aralık 2026 bülteni"). Taslak yalnızca personele görünür; yayınlanınca veliler bildirim alır. */
@Serializable
data class BulletinDto(
    val id: String,
    val groupId: String? = null,
    val groupName: String? = null,
    val title: String,
    /** Dönem etiketi, ör. "Aralık 2026". */
    val periodLabel: String? = null,
    /** Liste ve bildirim için kısa özet. */
    val summary: String? = null,
    /** Düz metin; paragraflar boş satırla ayrılır. */
    val body: String,
    val status: BulletinStatus,
    val publishedAt: Instant? = null,
    val createdByName: String,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class SaveBulletinRequest(
    val title: String,
    val body: String,
    val periodLabel: String? = null,
    val summary: String? = null,
    /** Yalnızca oluştururken; sonradan kitle değişmez. */
    val groupId: String? = null,
) {
    companion object {
        const val MAX_TITLE = 200
        const val MAX_SUMMARY = 500
        const val MAX_BODY = 20_000
    }
}

// ---------- Belge ----------

object DocumentRules {
    val contentTypes: Map<String, String> = mapOf(
        "application/pdf" to "PDF",
        "image/jpeg" to "Görsel",
        "image/png" to "Görsel",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "Word",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "Excel",
    )
    const val MAX_BYTES: Long = 25L * 1024 * 1024
    const val MAX_TITLE = 200
    const val MAX_DESCRIPTION = 1000
    const val MAX_FILE_NAME = 200
}

@Serializable
data class DocumentDto(
    val id: String,
    val title: String,
    val description: String? = null,
    val groupId: String? = null,
    val groupName: String? = null,
    /** Tek çocuğa gönderilen belgede dolu. */
    val participantId: String? = null,
    val participantName: String? = null,
    val fileName: String,
    val contentType: String,
    val sizeBytes: Long,
    val createdByName: String,
    val createdAt: Instant,
)

/** Önce kayıt açılır ve süreli yükleme linki alınır; dosya yüklenince [Api.completeDocument] çağrılır. */
@Serializable
data class CreateDocumentRequest(
    val title: String,
    val fileName: String,
    val contentType: String,
    val sizeBytes: Long,
    val description: String? = null,
    val groupId: String? = null,
    val participantId: String? = null,
)

@Serializable
data class DocumentUploadTicket(
    val documentId: String,
    val uploadUrl: String,
    val method: String,
    val headers: Map<String, String>,
    val expiresAt: Instant,
)

@Serializable
data class DownloadLinkDto(val url: String, val expiresAt: Instant)

// ---------- Veli onayı ----------

/**
 * [PHOTO]: belirli bir kullanım için fotoğraf izni (ör. yerel gazete, yıl sonu albümü). Uygulamadaki
 * fotoğraf / video paylaşımı ayrıca KVKK açık rızasına bağlıdır (ConsentPurpose.MEDIA), bu onay onun yerine geçmez.
 * [TRIP]: gezi izni. Takvimdeki etkinliğe bağlı izin için etkinliğin kendi izin formu da kullanılabilir.
 */
@Serializable
enum class ApprovalKind(val title: String) {
    TRIP("Gezi izni"),
    PHOTO("Fotoğraf izni"),
    OTHER("Diğer onay"),
}

@Serializable
data class ApprovalResponseDto(
    val participantId: String,
    val participantName: String,
    /** Yanıt verilmediyse boş. */
    val decision: ConsentDecision? = null,
    val note: String? = null,
    val decidedByName: String? = null,
    val decidedAt: Instant? = null,
)

@Serializable
data class ApprovalRequestDto(
    val id: String,
    val kind: ApprovalKind,
    val title: String,
    val description: String,
    val groupId: String? = null,
    val groupName: String? = null,
    /** Bu tarihten sonra yanıt verilemez / değiştirilemez (dahil). */
    val dueDate: LocalDate? = null,
    val createdByName: String,
    val createdAt: Instant,
    val approvedCount: Int,
    val declinedCount: Int,
    val pendingCount: Int,
    /** Veliye: kendi çocuklarının yanıtları. */
    val myResponses: List<ApprovalResponseDto> = emptyList(),
)

@Serializable
data class CreateApprovalRequest(
    val kind: ApprovalKind,
    val title: String,
    val description: String,
    val groupId: String? = null,
    val dueDate: LocalDate? = null,
) {
    companion object {
        const val MAX_TITLE = 200
        const val MAX_DESCRIPTION = 4000
        const val MAX_NOTE = 500
    }
}

@Serializable
data class RespondApprovalRequest(val participantId: String, val decision: ConsentDecision, val note: String? = null)
