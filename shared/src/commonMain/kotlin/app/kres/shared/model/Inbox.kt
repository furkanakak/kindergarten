package app.kres.shared.model

import kotlinx.serialization.Serializable

/*
 * Bildirim merkezi ve öğretmenin mesaj oluşturucusu.
 */

// ---------- Bildirim merkezi ----------

@Serializable
data class NotificationCategoryCountDto(val category: NotificationCategory, val unread: Int)

@Serializable
data class NotificationSummaryDto(val unread: Int, val byCategory: List<NotificationCategoryCountDto>)

/** Kategori başına anlık bildirim tercihi. Kapalı kategori uygulama içi kutuya yine düşer, telefona gelmez. */
@Serializable
data class NotificationPreferenceDto(val category: NotificationCategory, val push: Boolean)

@Serializable
data class SaveNotificationPreferencesRequest(val preferences: List<NotificationPreferenceDto>)

// ---------- Mesaj oluşturucu ----------

@Serializable
enum class ComposeChannel(val title: String) {
    /** Uygulama içi bildirim (+ açıksa anlık bildirim). Her zaman açık. */
    IN_APP("Uygulama bildirimi"),
    /** SMS; yalnızca sunucuda bir SMS sağlayıcısı tanımlıysa açık. */
    SMS("SMS"),
}

/** Metinde kullanılabilen yer tutucular; gönderilirken her veli / çocuk için doldurulur. */
@Serializable
enum class MessagePlaceholder(val token: String, val title: String) {
    GUARDIAN("{veli}", "Velinin adı soyadı"),
    CHILD("{cocuk}", "Çocuğun adı"),
    CHILD_FULL("{cocukTam}", "Çocuğun adı soyadı"),
    GROUP("{sinif}", "Çocuğun sınıfı"),
    SENDER("{ogretmen}", "Gönderenin adı"),
    ORGANIZATION("{kurum}", "Kurumun adı"),
    DATE("{tarih}", "Bugünün tarihi (GG.AA.YYYY)"),
}

@Serializable
enum class TemplateCategory(val title: String) {
    GENERAL("Genel"),
    FEE("Aidat"),
}

@Serializable
data class SaveMessageTemplateRequest(val title: String, val body: String, val category: TemplateCategory = TemplateCategory.GENERAL) {
    companion object {
        const val MAX_TITLE = 100
        const val MAX_BODY = 2000
    }
}

@Serializable
data class ComposeOptionsDto(
    val placeholders: List<MessagePlaceholder>,
    val channels: List<ComposeChannel>,
    /** Tek SMS'in karakter sınırı (Türkçe karakterli metin için 70; daha uzunu birden çok SMS sayılır). */
    val smsSegmentLength: Int,
)

/**
 * Alıcılar: [participantIds] doluysa o çocukların velileri; boşsa [groupId] sınıfının bütün velileri.
 * Her veli, çocuğu başına bir mesaj alır (yer tutucular o çocuğa göre dolar).
 */
@Serializable
data class ComposeRequest(
    val title: String,
    val body: String,
    val channels: List<ComposeChannel> = listOf(ComposeChannel.IN_APP),
    val groupId: String? = null,
    val participantIds: List<String> = emptyList(),
) {
    companion object {
        const val MAX_TITLE = 120
        const val MAX_BODY = 1000
        const val MAX_RECIPIENTS = 500
    }
}

@Serializable
data class ComposeRecipientDto(
    val guardianName: String,
    val participantName: String,
    val text: String,
    /** SMS seçildiyse: velinin telefonu var mı ve kaç SMS tutar. */
    val hasPhone: Boolean,
    val smsSegments: Int,
)

@Serializable
data class ComposePreviewDto(
    val recipients: List<ComposeRecipientDto>,
    val smsCount: Int,
    /** Metinde geçen ama tanınmayan {…} ifadeleri (yazım hatası olabilir). */
    val unknownPlaceholders: List<String> = emptyList(),
)

@Serializable
data class ComposeResultDto(val notified: Int, val smsSent: Int, val smsSkippedNoPhone: Int, val smsFailed: Int = 0)
