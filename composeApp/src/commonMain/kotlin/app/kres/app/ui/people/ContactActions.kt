package app.kres.app.ui.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kres.app.data.repository.MessagesRepository
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.PhoneDialer
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.dialableNumber
import app.kres.app.ui.common.rememberPhoneDialer
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.Tile
import app.kres.shared.i18n.AppText
import app.kres.shared.model.GuardianChildDto
import app.kres.shared.model.ThreadDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/*
 * Kişiye ulaşma (personel tarafı): "Ara" cihazın arama ekranını açar, "Mesaj gönder" uygulama içindeki konuşmayı
 * açar (yoksa sunucu açar, varsa var olanı getirir). Veliyle konuşma çocuk içindir: velinin birden çok çocuğu varsa
 * önce hangi çocuk için yazıldığı sorulur. Personelle konuşma birebirdir (POST /api/threads/direct).
 */

/** Velinin birden çok çocuğu varken "hangi çocuk için?" seçimi. */
data class GuardianChoice(val guardianId: String, val guardianName: String, val children: List<GuardianChildDto>)

class ContactController(
    private val scope: CoroutineScope,
    private val messages: MessagesRepository,
    private val dialer: PhoneDialer,
    private val onOpenThread: (ThreadDto) -> Unit,
) {
    /** Ekranın kısa bildirimi (numara kopyalandı, konuşma açılamadı). */
    var message by mutableStateOf<String?>(null)
        private set

    /** Konuşma açılıyor: düğmeler bu sırada ikinci kez basılmasın. */
    var opening by mutableStateOf(false)
        private set

    var choice by mutableStateOf<GuardianChoice?>(null)
        private set

    fun call(phone: String) {
        val number = dialableNumber(phone)
        if (number.isEmpty()) return
        dialer.dial(number) { message = AppText.v2peopleNumaraKopyalandi(phone) }
    }

    /** Veliye yaz: tek çocuk varsa doğrudan o çocuğun konuşması, birden çoksa önce çocuk seçilir. */
    fun messageGuardian(guardianId: String, guardianName: String, children: List<GuardianChildDto>) {
        // Ayrılmış çocuk için yeni yazışma açılmaz.
        val current = children.filter { it.active }
        when (current.size) {
            0 -> Unit
            1 -> messageGuardianAbout(current.single().participantId, guardianId)
            else -> choice = GuardianChoice(guardianId, guardianName, current)
        }
    }

    fun messageGuardianAbout(participantId: String, guardianId: String) {
        choice = null
        open { messages.open(participantId, guardianId) }
    }

    fun messageStaff(userId: String) = open { messages.openDirect(userId) }

    fun dismissChoice() {
        choice = null
    }

    fun messageShown() {
        message = null
    }

    private fun open(block: suspend () -> ThreadDto) {
        if (opening) return
        opening = true
        // Gezinme ana iş parçacığında yapılmalı (gezinme yığınının yaşam döngüsü).
        scope.launch(Dispatchers.Main.immediate) {
            attempt { block() }
                .onSuccess { onOpenThread(it) }
                .onFailure { message = it.userMessage() }
            opening = false
        }
    }
}

@Composable
fun rememberContactController(messages: MessagesRepository, onOpenThread: (ThreadDto) -> Unit): ContactController {
    val scope = rememberCoroutineScope()
    val dialer = rememberPhoneDialer()
    val open by rememberUpdatedState(onOpenThread)
    return remember(messages, dialer) { ContactController(scope, messages, dialer) { open(it) } }
}

/**
 * "Ara" ve "Mesaj gönder" düğmeleri. Numara yoksa "Ara", yazışma yetkisi yoksa ([onMessage] null) "Mesaj gönder"
 * görünmez; ikisi de yoksa hiçbir şey çizilmez. [compact]: liste satırında yalnız simge (erişilebilirlik etiketiyle).
 */
@Composable
fun ContactButtons(
    name: String,
    phone: String?,
    onCall: (String) -> Unit,
    onMessage: (() -> Unit)?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    busy: Boolean = false,
) {
    val canCall = dialableNumber(phone).isNotEmpty()
    if (!canCall && onMessage == null) return
    val callLabel = AppText.v2peopleAraKisi(name)
    val messageLabel = AppText.v2peopleMesajGonderKisi(name)
    if (compact) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (canCall) KButton(null, { onCall(phone!!) }, kind = ButtonKind.Secondary, icon = KI.Phone, small = true, contentDescription = callLabel)
            if (onMessage != null) {
                KButton(null, onMessage, kind = ButtonKind.Secondary, icon = KI.Msg, small = true, enabled = !busy, contentDescription = messageLabel)
            }
        }
    } else {
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (canCall) {
                KButton(
                    AppText.v2peopleAra(), { onCall(phone!!) }, Modifier.weight(1f),
                    kind = ButtonKind.Secondary, icon = KI.Phone, fill = true, contentDescription = callLabel,
                )
            }
            if (onMessage != null) {
                KButton(
                    AppText.v2peopleMesajGonder(), onMessage, Modifier.weight(1f),
                    kind = ButtonKind.Secondary, icon = KI.Msg, fill = true, loading = busy, contentDescription = messageLabel,
                )
            }
        }
    }
}

/** Velinin birden çok çocuğu varsa: hangi çocuk için yazıldığı alt sayfada seçilir. */
@Composable
fun GuardianChoiceSheet(controller: ContactController) {
    val choice = controller.choice
    KSheet(visible = choice != null, onDismiss = controller::dismissChoice, title = AppText.v2peopleHangiCocukIcin()) {
        if (choice != null) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                choice.children.forEach { c ->
                    val name = "${c.firstName} ${c.lastName}"
                    Tile(
                        title = name,
                        subtitle = "${c.relation} · ${c.groupName}",
                        leading = { Avatar(name, c.photoUrl, size = 46) },
                        onClick = { controller.messageGuardianAbout(c.participantId, choice.guardianId) },
                    )
                }
            }
        }
        KButton(AppText.commonVazgec(), controller::dismissChoice, kind = ButtonKind.Neutral, fill = true)
    }
}
