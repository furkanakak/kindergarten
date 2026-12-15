package app.kres.app.ui.main

import kotlinx.serialization.Serializable

/*
 * Ekranların adresleri (tip güvenli navigasyon). Her ekran bir @Serializable nesne ya da sınıftır;
 * parametresi olan ekranlar parametreyi alan olarak taşır. Navigasyon kütüphanesi bunları adres
 * metnine kendisi çevirir: elle "fees/{periodId}" gibi metin yazılmaz.
 */

// ---- Alt sekmeler ----
/** Veli: ana sayfa (seçili çocuğun bugünü). */
@Serializable data object TodayRoute
/** Kurum: "Bugün" (sınıfın bugünü, kartlar). */
@Serializable data object StaffTodayRoute
/** Kurum: Yoklama sekmesi. */
@Serializable data object AttendanceRoute
@Serializable data object FeedRoute
@Serializable data object MoreRoute

// ---- Bugün kartlarından açılan konu sayfaları ----
/** Personelin sınıf konusu (yemek, ilaç, teslim): [section] bir [app.kres.app.session.ClassroomSection] adıdır. */
@Serializable data class ClassTopicRoute(val section: String)
/** Veli: devam (bugünkü yoklama, izin bildirimi, "bugün okulda"). */
@Serializable data object ChildAttendanceRoute
/** Veli: günlük rapor (yemek, uyku, ruh hâli). */
@Serializable data object ChildReportRoute
/** Veli: teslim ("bugün kim alacak?", teslim alabilecek kişiler, son teslimler). */
@Serializable data object ChildPickupRoute

/** Etkinlik takvimi; [eventId] verilirse o etkinlik işaretli açılır. */
@Serializable data class EventsRoute(val eventId: String? = null)
@Serializable data object AnnouncementsRoute
/** Personel: çocuk listesi (sınıfa göre). */
@Serializable data object ChildrenRoute
@Serializable data object ProfileRoute
@Serializable data object SettingsRoute
@Serializable data object ThemeRoute
/** Hesaptaki çocuklar ve kurumlar; davet koduyla çocuk ekleme buradan. */
@Serializable data object MyChildrenRoute
@Serializable data object FeesAdminRoute

// ---- "Daha" menüsünden açılan ekranlar ----
@Serializable data object PollsRoute
/** Yeni anket sayfası; anket listesinin ViewModel'ini paylaşır (bkz. PollCreateScreen). */
@Serializable data object PollCreateRoute
@Serializable data object MessagesRoute
@Serializable data object NotificationsRoute
@Serializable data object PrivacyRoute
/** Girişli hesapla davet kodu: başka bir çocuğu (aynı ya da başka kurumdan) hesaba ekler. */
@Serializable data object AddChildRoute
@Serializable data object PhoneChangeRoute
@Serializable data object EmailChangeRoute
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
/** [platform]: Platform Yönetimi konuşması; Mesajlar modülünden bağımsız uçlardan okunur ve cevaplanır. */
@Serializable data class ConversationRoute(val threadId: String, val title: String = "Mesajlar", val platform: Boolean = false)

/** Bir çocuğun aidat geçmişi (personel, aidat izni): bütün ayların borçları. */
@Serializable data class ChildFeesRoute(val participantId: String, val name: String)
