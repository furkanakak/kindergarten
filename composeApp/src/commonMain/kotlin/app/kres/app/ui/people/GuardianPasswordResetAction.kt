package app.kres.app.ui.people

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import app.kres.app.data.repository.PasswordResetRepository
import app.kres.app.session.Access
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.userMessage
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KConfirmDialog
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.Note
import app.kres.shared.api.Api
import app.kres.shared.i18n.PasswordResetText
import app.kres.shared.model.GuardianSummaryDto
import kotlinx.coroutines.launch

/**
 * Veli profilinde "Şifre sıfırlama bağlantısı gönder" (yalnızca müdür görür). Bağlantı yalnızca velinin kayıtlı
 * e-postasına gider; sunucu bağlantıyı personele döndürmez (personel veli hesabını devralıp onay veremez). Ekran
 * yalnızca maskeli adresle "gönderildi" der. Hesabı kapalı velide düğme kapalıdır (yeniden kayıt davet linkiyle).
 */
@Composable
fun GuardianPasswordResetAction(resets: PasswordResetRepository, access: Access, guardian: GuardianSummaryDto) {
    if (!access.can(Api.guardianPasswordReset)) return
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    Card(spacing = 8.dp) {
        KButton(
            PasswordResetText.sifirlamaLinki(),
            onClick = { confirm = true },
            kind = ButtonKind.Secondary,
            icon = KI.Lock,
            fill = true,
            enabled = guardian.active,
        )
        Note(if (guardian.active) PasswordResetText.sifirlamaAciklama() else PasswordResetText.hesapKapali())
        result?.let { Note(it) }
    }
    KConfirmDialog(
        visible = confirm,
        title = PasswordResetText.onayBaslik(),
        message = PasswordResetText.onayMetni(guardian.displayName),
        confirmText = PasswordResetText.gonder(),
        icon = KI.Lock,
        busy = busy,
        onDismiss = { if (!busy) confirm = false },
        onConfirm = {
            busy = true
            scope.launch {
                result = attempt { resets.guardianPasswordReset(guardian.userId) }
                    .fold({ PasswordResetText.veliyeGonderildi(it.maskedEmail) }, { it.userMessage() })
                busy = false
                confirm = false
            }
        },
    )
}
