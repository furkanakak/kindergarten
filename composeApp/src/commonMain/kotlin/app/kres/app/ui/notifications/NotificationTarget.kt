package app.kres.app.ui.notifications

import app.kres.app.session.Access
import app.kres.app.ui.main.ChildMedicationsRoute
import app.kres.app.ui.main.ConversationRoute
import app.kres.app.ui.main.OwnFeesRoute
import app.kres.app.ui.main.PollsRoute
import app.kres.app.ui.homework.HomeworkDetailRoute
import app.kres.app.ui.homework.showHomework
import app.kres.shared.model.NotificationDto
import app.kres.shared.model.NotificationType
import app.kres.shared.i18n.AppText

/**
 * Bildirime dokununca açılacak ekran; yoksa `null` (bildirim yalnızca okundu işaretlenir).
 * Tür adları ve veri anahtarları sözleşmeden gelir ([NotificationType]). Sekme ekranları (Gönderi, Takvim, Sınıf)
 * buradan açılmaz: geri yığınını karıştırmamak için kullanıcı alttaki sekmeyle geçer.
 */
fun notificationRoute(item: NotificationDto, access: Access): Any? = when (NotificationType.fromWire(item.type)) {
    NotificationType.MESSAGE -> item.data["threadId"]?.takeIf { access.showMessages }?.let { ConversationRoute(it) }
    NotificationType.PLATFORM_MESSAGE -> item.data["threadId"]?.takeIf { access.showPlatformMessages }?.let { ConversationRoute(it, AppText.messagesPlatformBaslik(), platform = true) }
    NotificationType.POLL -> PollsRoute.takeIf { access.showPolls }
    NotificationType.MEDICATION_GIVEN -> ChildMedicationsRoute.takeIf { access.showChildMedications }
    NotificationType.FEE_REMINDER -> OwnFeesRoute.takeIf { access.showOwnFees }
    NotificationType.HOMEWORK -> item.data["homeworkId"]?.takeIf { access.showHomework }?.let { HomeworkDetailRoute(it, item.body) }
    NotificationType.MEETING -> item.data["meetingId"]?.let { app.kres.app.ui.meetings.MeetingDetailRoute(it) }
    NotificationType.LESSON_PLAN -> app.kres.app.ui.lessonplan.LessonPlanRoute(item.data["weekStart"]).takeIf { access.can(app.kres.shared.api.Api.lessonPlan) }
    else -> null
}
