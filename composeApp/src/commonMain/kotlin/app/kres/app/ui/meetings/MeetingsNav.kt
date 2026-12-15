package app.kres.app.ui.meetings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import app.kres.app.AppContainer
import app.kres.app.session.Access
import app.kres.app.ui.common.attempt
import app.kres.shared.api.Api
import app.kres.shared.model.AccessRules
import kotlinx.serialization.Serializable

/** Görüşmeler: personelde "Görüşmelerim", velide seçili çocuğun görüşmeleri. */
@Serializable data object MeetingsRoute

/** Tek görüşme: ayrıntı, personelde kayıt (notlar, kararlar, takip maddeleri, özet). */
@Serializable data class MeetingDetailRoute(val meetingId: String)

/** Görüşmeler menüde görünsün mü: modül açık; veli için çocuğu olan veli, personelde müdür ve öğretmen. */
val Access.showMeetings: Boolean
    get() = can(Api.meetings) && (if (isGuardian) children.isNotEmpty() else role in AccessRules.CLASSROOM)

/** Personel görüşmeyi yönetebilir mi (onay, öneri, ret, kayıt). */
val Access.canManageMeetings: Boolean get() = can(Api.approveMeeting)

/** Veli görüşme isteyebilir mi. */
val Access.canRequestMeeting: Boolean get() = can(Api.requestMeeting) && children.isNotEmpty()

/** Kabuğa görüşme ekranlarını ekler (MainShell'de tek satır). */
fun NavGraphBuilder.meetingsGraph(container: AppContainer, access: Access, navController: NavHostController) {
    composable<MeetingsRoute> {
        MeetingsScreen(container, access, onBack = { navController.popBackStack() }, onOpen = { navController.navigate(MeetingDetailRoute(it)) })
    }
    composable<MeetingDetailRoute> { entry ->
        MeetingDetailScreen(container, access, entry.toRoute<MeetingDetailRoute>().meetingId, onBack = { navController.popBackStack() })
    }
}

/**
 * Menü rozeti: personelin yanıt bekleyen görüşme istekleri. Personelin bildirim kutusu yoktur; yeni istek burada
 * görünür. Menü her açıldığında tazelenir; hata olursa rozet gösterilmez.
 */
@Composable
fun rememberPendingMeetingCount(container: AppContainer, access: Access): Int {
    var count by remember { mutableIntStateOf(0) }
    val enabled = !access.isGuardian && access.showMeetings && access.can(Api.meetingPendingCount)
    LaunchedEffect(enabled) {
        if (enabled) attempt { container.meetingsRepository.pendingCount() }.onSuccess { count = it }
    }
    return if (enabled) count else 0
}
