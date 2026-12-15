package app.kres.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KField
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.Note
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText

/**
 * Telefona gelen 6 haneli doğrulama kodu: açıklama, kod alanı ve "Kod gönder" düğmesi.
 * Davet kabulünde ve numara değiştirmede kullanılır. Kod 10 dakika geçerlidir; bir dakika sonra yenisi istenebilir.
 */
@Composable
fun PhoneCodeInput(
    explanation: String?,
    code: String,
    onCodeChange: (String) -> Unit,
    sentTo: String?,
    busy: Boolean,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    /** Kodun nereye gittiğini anlatan not (e-posta için ayrı metin). */
    sentNote: (String) -> String = { AppText.authKodGonderildi(it) },
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!explanation.isNullOrBlank()) {
            Text(explanation, style = MaterialTheme.typography.bodyMedium, color = LocalSekerBulut.current.ink)
        }
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KField(
                value = code,
                onValueChange = onCodeChange,
                label = AppText.authDogrulamaKodu(),
                icon = KI.Lock,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.weight(1f),
            )
            KButton(
                if (sentTo == null) AppText.authKodGonder() else AppText.authKoduYenidenGonder(),
                onSend,
                kind = ButtonKind.Secondary,
                icon = KI.Send,
                enabled = !busy,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        sentTo?.let { Note(sentNote(it)) }
    }
}
