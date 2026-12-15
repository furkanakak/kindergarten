package app.kres.app.ui.meetings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.kres.app.AppContainer
import app.kres.app.session.Access
import app.kres.app.ui.common.attempt
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Section
import app.kres.shared.i18n.MeetingText
import app.kres.shared.model.MeetingDto

/**
 * Çocuk ayrıntısındaki "Görüşmeler" geçmişi (personel): o çocuğun görüşmeleri, yeniden eskiye; dokununca görüşme
 * açılır. Kapsam sunucudadır: başka sınıfın öğretmenine liste boş gelir ve bölüm gizlenir.
 */
@Composable
fun ChildMeetingsSection(container: AppContainer, access: Access, participantId: String) {
    if (access.isGuardian || !access.showMeetings) return
    var meetings by remember(participantId) { mutableStateOf<List<MeetingDto>?>(null) }
    LaunchedEffect(participantId) {
        attempt { container.meetingsRepository.list(participantId = participantId) }.onSuccess { meetings = it }
    }
    val list = meetings ?: return
    Section(MeetingText.gorusmeler()) {
        if (list.isEmpty()) Note(MeetingText.bosPersonel())
        list.sortedByDescending { it.sortAt() }.forEach { m ->
            MeetingCard(m, access.timeZone, showChild = false, onOpen = { container.navigator.open(MeetingDetailRoute(m.id)) })
        }
    }
}
