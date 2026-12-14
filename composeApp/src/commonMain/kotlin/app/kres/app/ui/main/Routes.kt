package app.kres.app.ui.main

import kotlinx.serialization.Serializable

/*
 * Ekranların adresleri (tip güvenli navigasyon). Her ekran bir @Serializable nesne ya da sınıftır;
 * parametresi olan ekranlar parametreyi alan olarak taşır. Navigasyon kütüphanesi bunları adres
 * metnine kendisi çevirir: elle "fees/{periodId}" gibi metin yazılmaz.
 */

// ---- Alt sekmeler ----
@Serializable data object TodayRoute
@Serializable data object ClassroomRoute
@Serializable data object FeesAdminRoute
@Serializable data object FeedRoute
@Serializable data object CalendarRoute
@Serializable data object MoreRoute

// ---- "Daha" menüsünden açılan ekranlar ----
@Serializable data object PollsRoute
@Serializable data object MessagesRoute
@Serializable data object NotificationsRoute
@Serializable data object PrivacyRoute
/** Girişli hesapla davet kodu: başka bir çocuğu (aynı ya da başka kurumdan) hesaba ekler. */
@Serializable data object AddChildRoute
@Serializable data object PhoneChangeRoute
@Serializable data object LanguageRoute
@Serializable data object ChildMedicationsRoute
@Serializable data object ChildVaccinationsRoute
@Serializable data object OwnFeesRoute
@Serializable data object StaffRoute
/** Yemek listesi: Menü'den ve ana sayfanın menü kartından açılır. */
@Serializable data object MealListRoute
@Serializable data object ParentsRoute

/** Personelin ayrıntısı. Ad, ekran yüklenirken başlıkta görünsün diye taşınır. */
@Serializable data class StaffDetailRoute(val userId: String, val name: String)

/** Veli ayrıntısı (personel). */
@Serializable data class ParentDetailRoute(val userId: String, val name: String)

/** Çocuk ayrıntısı (personel): bilgiler ve velileri. */
@Serializable data class ChildDetailRoute(val participantId: String, val name: String)

/**
 * Fotoğraf / video görüntüleyici. Medya linkleri süreli ve imzalıdır; adres yalnızca bu ekran açıkken kullanılır,
 * hiçbir yerde saklanmaz.
 */
@Serializable data class MediaViewerRoute(
    val url: String,
    val isVideo: Boolean,
    val caption: String?,
    val taggedNames: String,
    val subtitle: String,
)

/** Bir konuşma. Başlık listeden taşınır; konuşma bildirimden açılırsa genel başlık kullanılır. */
@Serializable data class ConversationRoute(val threadId: String, val title: String = "Mesajlar")

/** Bir aidat döneminin borç listesi. */
@Serializable data class FeeChargesRoute(val periodId: String, val periodName: String)
