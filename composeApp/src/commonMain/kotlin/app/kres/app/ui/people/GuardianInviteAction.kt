package app.kres.app.ui.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kres.app.data.repository.PeopleRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KDialog
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.Note
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.api.Api
import app.kres.shared.i18n.GuardianInviteText
import app.kres.shared.model.GuardianSummaryDto
import app.kres.shared.model.InviteDto
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Veli profilinde "Davet linki gönder" (yalnızca daveti açabilen, yani müdür görür). Hesabı kapatılmış (sistemden
 * çıkarılmış) veliye yeni, tek kullanımlık ve süreli bir link açılır; sunucu önceki kullanılmamış linki iptal eder.
 * Link pencerede gösterilir: kopyalanır ya da WhatsApp ile paylaşılır. Hesabı açık velide düğme kapalıdır: velinin
 * şifresi sıfırlanır, yeni hesap açtırılmaz.
 */
@Composable
fun GuardianInviteAction(people: PeopleRepository, access: Access, guardian: GuardianSummaryDto) {
    if (!access.can(Api.guardianInvite)) return
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var invite by remember { mutableStateOf<InviteDto?>(null) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KButton(
            GuardianInviteText.davetLinkiGonder(),
            onClick = {
                busy = true
                error = null
                scope.launch {
                    attempt { people.inviteGuardian(guardian.userId) }
                        .onSuccess { invite = it }
                        .onFailure { error = it.userMessage() }
                    busy = false
                }
            },
            kind = ButtonKind.Secondary,
            icon = KI.Send,
            fill = true,
            enabled = !guardian.active,
            loading = busy,
        )
        Note(if (guardian.active) GuardianInviteText.hesabiEtkin() else GuardianInviteText.aciklama())
        error?.let { Note(it) }
    }
    InviteLinkDialog(invite, onDismiss = { invite = null })
}

@Composable
private fun InviteLinkDialog(invite: InviteDto?, onDismiss: () -> Unit) {
    val t = LocalSekerBulut.current
    val clipboard = LocalClipboardManager.current
    val uri = LocalUriHandler.current
    var copied by remember(invite?.code) { mutableStateOf(false) }
    KDialog(visible = invite != null, onDismiss = onDismiss, title = GuardianInviteText.linkHazir(), icon = KI.Send) {
        val dto = invite ?: return@KDialog
        val until = dto.expiresAt.toLocalDateTime(TimeZone.currentSystemDefault()).date
        val explain = dto.phone?.takeIf { dto.requiresPhoneCode }
            ?.let { GuardianInviteText.linkAciklama(Format.date(until), it) }
            ?: GuardianInviteText.linkAciklamaKodsuz(Format.date(until))
        Text(explain, style = MaterialTheme.typography.bodyMedium, color = t.muted, textAlign = TextAlign.Center)
        Text(dto.link, style = MaterialTheme.typography.bodyMedium, color = t.ink, textAlign = TextAlign.Center)
        Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            KButton(
                if (copied) GuardianInviteText.kopyalandi() else GuardianInviteText.kopyala(),
                onClick = {
                    clipboard.setText(AnnotatedString(dto.link))
                    copied = true
                },
                icon = if (copied) KI.Check else null,
                fill = true,
            )
            KButton(
                GuardianInviteText.whatsapp(),
                onClick = { runCatching { uri.openUri(whatsAppShareUrl(GuardianInviteText.paylasimMetni(dto.link))) } },
                kind = ButtonKind.Secondary,
                fill = true,
            )
        }
    }
}

/** WhatsApp paylaşım adresi: kişi seçimi WhatsApp'ta yapılır (numara adreste taşınmaz). */
internal fun whatsAppShareUrl(text: String): String = "https://wa.me/?text=" + percentEncode(text)

private fun percentEncode(text: String): String = buildString {
    text.encodeToByteArray().forEach { byte ->
        val c = byte.toInt() and 0xFF
        val ch = c.toChar()
        if (ch.isLetterOrDigit() && c < 0x80 || ch in "-._~") append(ch)
        else append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 0x0F])
    }
}
