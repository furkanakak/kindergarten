package app.kres.app.ui.more

import app.kres.app.session.Access
import app.kres.app.ui.design.KI
import app.kres.app.ui.main.MyChildrenRoute
import app.kres.app.ui.main.AnnouncementsRoute
import app.kres.app.ui.main.ChildVaccinationsRoute
import app.kres.app.ui.main.ChildrenRoute
import app.kres.app.ui.main.EventsRoute
import app.kres.app.ui.main.FeesAdminRoute
import app.kres.app.ui.main.MealListRoute
import app.kres.app.ui.main.MessagesRoute
import app.kres.app.ui.main.OwnFeesRoute
import app.kres.app.ui.main.ParentsRoute
import app.kres.app.ui.main.PollsRoute
import app.kres.app.ui.main.ProfileRoute
import app.kres.app.ui.main.SettingsRoute
import app.kres.app.ui.main.StaffRoute
import app.kres.app.ui.meetings.MeetingsRoute
import app.kres.app.ui.meetings.showMeetings
import app.kres.app.ui.lessonplan.LessonPlanRoute
import app.kres.app.ui.lessonplan.showLessonPlan
import app.kres.shared.i18n.AppText
import app.kres.shared.i18n.HomeworkText
import app.kres.app.ui.homework.HomeworkRoute
import app.kres.app.ui.homework.showHomework
import app.kres.shared.i18n.MeetingText
import app.kres.shared.i18n.LessonPlanText

/** Menüdeki öğeler. Her modül tek bir grupta, bir kez durur (bkz. [menuGroupsFor]). */
enum class MenuItem {
    ANNOUNCEMENTS, MESSAGES, POLLS,
    MEAL_LIST, EVENTS, HOMEWORK, LESSON_PLAN,
    CHILDREN, PARENTS,
    VACCINATIONS, OWN_FEES, MEETINGS,
    FEES_ADMIN, STAFF,
    MY_CHILDREN, PROFILE, SETTINGS,
}

/** Menü grubu: başlık ve sırasıyla öğeleri. */
data class MenuGroup(val title: String, val items: List<MenuItem>)

/**
 * Menü grupları (onaylanan akış). Menü ana sayfanın kartlarını (devam, yemek, ilaç, teslim, yoklama) tekrar etmez;
 * bildirimler velide alt sekmededir, kurum tarafının (personel) bildirim alanı yok. Yönetim grubu yetkiye göre görünür; boş grup gösterilmez.
 *
 * Veli: İletişim · Planlama · <çocuk adı> · Hesap. Kurum: İletişim · Planlama · Kayıtlar · Yönetim · Hesap.
 */
fun menuGroupsFor(access: Access): List<MenuGroup> {
    val groups = if (access.isGuardian) {
        listOf(
            MenuGroup(AppText.akisIletisim(), buildList {
                if (access.showAnnouncements) add(MenuItem.ANNOUNCEMENTS)
                if (access.showMessagesEntry) add(MenuItem.MESSAGES)
                if (access.showPolls) add(MenuItem.POLLS)
            }),
            MenuGroup(AppText.akisPlanlama(), buildList {
                if (access.showEvents) add(MenuItem.EVENTS)
                if (access.showLessonPlan) add(MenuItem.LESSON_PLAN)
            }),
            MenuGroup(access.selectedChild?.firstName ?: AppText.akisCocuk(), buildList {
                if (access.showHomework) add(MenuItem.HOMEWORK)
                if (access.showChildVaccinations) add(MenuItem.VACCINATIONS)
                if (access.showOwnFees) add(MenuItem.OWN_FEES)
                if (access.showMeetings) add(MenuItem.MEETINGS)
            }),
            MenuGroup(AppText.akisHesap(), listOf(MenuItem.MY_CHILDREN, MenuItem.PROFILE, MenuItem.SETTINGS)),
        )
    } else {
        listOf(
            MenuGroup(AppText.akisIletisim(), buildList {
                if (access.showAnnouncements) add(MenuItem.ANNOUNCEMENTS)
                if (access.showMessagesEntry) add(MenuItem.MESSAGES)
                if (access.showPolls) add(MenuItem.POLLS)
                if (access.showMeetings) add(MenuItem.MEETINGS)
            }),
            MenuGroup(AppText.akisPlanlama(), buildList {
                if (access.showMenu) add(MenuItem.MEAL_LIST)
                if (access.showEvents) add(MenuItem.EVENTS)
                if (access.showHomework) add(MenuItem.HOMEWORK)
                if (access.showLessonPlan) add(MenuItem.LESSON_PLAN)
            }),
            MenuGroup(AppText.akisKayitlar(), buildList {
                if (access.canOpenChild && access.groups.isNotEmpty()) add(MenuItem.CHILDREN)
                if (access.showParents) add(MenuItem.PARENTS)
            }),
            MenuGroup(AppText.moreGrupYonetim(), buildList {
                if (access.showFeesAdmin) add(MenuItem.FEES_ADMIN)
                if (access.showStaff) add(MenuItem.STAFF)
            }),
            MenuGroup(AppText.akisHesap(), listOf(MenuItem.MY_CHILDREN, MenuItem.PROFILE, MenuItem.SETTINGS)),
        )
    }
    return groups.filter { it.items.isNotEmpty() }
}

/** Öğenin ikonu, adı ve açtığı ekran. */
internal fun MenuItem.icon(): KI = when (this) {
    MenuItem.ANNOUNCEMENTS -> KI.Ann
    MenuItem.MESSAGES -> KI.Msg
    MenuItem.POLLS -> KI.Poll
    MenuItem.MEAL_LIST -> KI.Meal
    MenuItem.EVENTS -> KI.Cal
    MenuItem.HOMEWORK -> KI.Form
    MenuItem.LESSON_PLAN -> KI.Book
    MenuItem.CHILDREN -> KI.Child
    MenuItem.PARENTS -> KI.Users
    MenuItem.VACCINATIONS -> KI.Vac
    MenuItem.MEETINGS -> KI.Users
    MenuItem.OWN_FEES, MenuItem.FEES_ADMIN -> KI.Fee
    MenuItem.STAFF -> KI.User
    MenuItem.MY_CHILDREN -> KI.Child
    MenuItem.PROFILE -> KI.User
    MenuItem.SETTINGS -> KI.Gear
}

internal fun MenuItem.label(): String = when (this) {
    MenuItem.ANNOUNCEMENTS -> AppText.feedDuyurular()
    MenuItem.MESSAGES -> AppText.commonMesajlar()
    MenuItem.POLLS -> AppText.commonAnketler()
    MenuItem.MEAL_LIST -> AppText.calendarYemekListesi()
    MenuItem.EVENTS -> AppText.akisEtkinlikTakvimi()
    MenuItem.HOMEWORK -> HomeworkText.odevler()
    MenuItem.LESSON_PLAN -> LessonPlanText.baslik()
    MenuItem.CHILDREN -> AppText.akisCocuklar()
    MenuItem.PARENTS -> AppText.v2peopleVeliler()
    MenuItem.VACCINATIONS -> AppText.commonAsiKarti()
    MenuItem.MEETINGS -> MeetingText.gorusmeler()
    MenuItem.OWN_FEES -> AppText.commonAidat()
    MenuItem.FEES_ADMIN -> AppText.akisAidatTakibi()
    MenuItem.STAFF -> AppText.commonPersonel()
    MenuItem.MY_CHILDREN -> AppText.akisCocuklarimVeKurumlarim()
    MenuItem.PROFILE -> AppText.akisProfil()
    MenuItem.SETTINGS -> AppText.akisAyarlar()
}

internal fun MenuItem.route(): Any = when (this) {
    MenuItem.ANNOUNCEMENTS -> AnnouncementsRoute
    MenuItem.MESSAGES -> MessagesRoute
    MenuItem.POLLS -> PollsRoute
    MenuItem.MEAL_LIST -> MealListRoute
    MenuItem.EVENTS -> EventsRoute()
    MenuItem.HOMEWORK -> HomeworkRoute
    MenuItem.LESSON_PLAN -> LessonPlanRoute()
    MenuItem.CHILDREN -> ChildrenRoute
    MenuItem.PARENTS -> ParentsRoute
    MenuItem.VACCINATIONS -> ChildVaccinationsRoute
    MenuItem.MEETINGS -> MeetingsRoute
    MenuItem.OWN_FEES -> OwnFeesRoute
    MenuItem.FEES_ADMIN -> FeesAdminRoute
    MenuItem.STAFF -> StaffRoute
    MenuItem.MY_CHILDREN -> MyChildrenRoute
    MenuItem.PROFILE -> ProfileRoute
    MenuItem.SETTINGS -> SettingsRoute
}
