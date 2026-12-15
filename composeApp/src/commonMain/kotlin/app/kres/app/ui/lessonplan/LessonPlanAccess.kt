package app.kres.app.ui.lessonplan

import app.kres.app.session.Access
import app.kres.shared.api.Api

/** Ders programı menüde görünür mü: modül açık ve veli için çocuk, personel için sınıf var. */
val Access.showLessonPlan: Boolean
    get() = can(Api.lessonPlan) && if (isGuardian) selectedChild != null else groups.isNotEmpty()
