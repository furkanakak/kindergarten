package app.kres.app.ui.meetings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import app.kres.app.AppContainer
import app.kres.app.session.Access
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.Note
import app.kres.app.ui.design.Section
import app.kres.shared.i18n.MeetingText
import app.kres.shared.model.MeetingDto
import app.kres.shared.model.MeetingStatus
import kotlinx.coroutines.launch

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

/** Velinin çocuk sayfasında en çok kaç geçmiş görüşme gösterilir (tümü Görüşmeler ekranında). */
private const val GUARDIAN_PAST_LIMIT = 2

/**
 * Velinin çocuk sayfasındaki "Görüşmeler" bölümü: o çocuk için açık randevuları, son görüşmeleri ve paylaşılan
 * özetleri gösterir; "Görüşme iste" aynı istek formunu bu çocukla açar. Menüdeki Görüşmeler ekranı da durur.
 */
@Composable
fun GuardianChildMeetingsSection(container: AppContainer, access: Access, participantId: String) {
    if (!access.isGuardian || !access.showMeetings) return
    val repo = container.meetingsRepository
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var meetings by remember(participantId) { mutableStateOf<List<MeetingDto>?>(null) }
    var formOpen by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(participantId, reload) {
        attempt { repo.list(participantId = participantId) }.onSuccess { meetings = it }
    }
    val list = meetings ?: return
    val zone = access.timeZone
    val open = list.filter { it.status.isOpen }.sortedBy { it.sortAt() }
    val past = list.filter { it.status == MeetingStatus.HELD }.sortedByDescending { it.sortAt() }.take(GUARDIAN_PAST_LIMIT)
    val shown = open.size + past.size

    Section(
        MeetingText.gorusmeler(),
        action = if (access.canRequestMeeting) ({
            KButton(MeetingText.gorusmeIste(), { error = null; formOpen = true }, kind = ButtonKind.Secondary, icon = KI.Plus, small = true)
        }) else null,
    ) {
        if (list.isEmpty()) Note(MeetingText.bosVeli())
        open.forEach { m -> MeetingCard(m, zone, showChild = false, onOpen = { container.navigator.open(MeetingDetailRoute(m.id)) }) }
        past.forEach { m ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MeetingCard(m, zone, showChild = false, onOpen = { container.navigator.open(MeetingDetailRoute(m.id)) })
                m.summary?.let { SummaryCard(it) }
            }
        }
        if (list.size > shown) KButton(MeetingText.gorusmeler(), { container.navigator.open(MeetingsRoute) }, kind = ButtonKind.Text, small = true)
    }

    KSheet(formOpen, { formOpen = false }, title = MeetingText.gorusmeIste()) {
        key(formOpen) {
            error?.let { Note(it) }
            RequestForm(access, zone, busy, onSend = { req ->
                busy = true
                scope.launch {
                    attempt { repo.request(participantId, req) }
                        .onSuccess { formOpen = false; reload++ }
                        .onFailure { error = it.userMessage() }
                    busy = false
                }
            })
        }
    }
}
