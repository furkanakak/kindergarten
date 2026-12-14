package app.kres.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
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
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!explanation.isNullOrBlank()) Text(explanation, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = code,
                onValueChange = onCodeChange,
                label = { Text(AppText.authDogrulamaKodu()) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(onClick = onSend, enabled = !busy) {
                Text(if (sentTo == null) AppText.authKodGonder() else AppText.authKoduYenidenGonder())
            }
        }
        sentTo?.let {
            Text(AppText.authKodGonderildi(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
