package app.kres.app.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kres.app.AppContainer
import app.kres.app.session.Access
import app.kres.app.ui.common.attempt
import app.kres.app.ui.common.userMessage
import app.kres.shared.i18n.AppText
import app.kres.shared.model.PendingInviteDto
import kotlinx.coroutines.launch

/**
 * Kurum, bu kurumda bağlı veliye bir çocuk daha (kardeş) eklediyse veli burada onaylar ya da reddeder. Link ve SMS kodu
 * gerekmez: veli kurumda zaten bağlıdır. Onaylanınca oturum yenilenir ve çocuk seçicide görünür.
 */
@Composable
fun PendingChildInvites(container: AppContainer, access: Access) {
    if (!access.isGuardian) return
    var pending by remember { mutableStateOf<List<PendingInviteDto>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // Çocuk listesi değişince (onay, kurum geçişi) yeniden yüklenir.
    LaunchedEffect(access.me.user.id, access.children.size) {
        attempt { container.authRepository.pendingInvites() }.onSuccess { pending = it }
    }
    fun act(block: suspend () -> Unit) {
        busy = true
        error = null
        scope.launch {
            attempt { block() }
                .onSuccess { pending = attempt { container.authRepository.pendingInvites() }.getOrDefault(emptyList()) }
                .onFailure { error = it.userMessage() }
            busy = false
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        pending.forEach { invite ->
            val names = invite.children.joinToString(", ") { it.firstName }
            val relations = invite.children.map { it.relation.lowercase() }.distinct().joinToString(", ")
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(AppText.mainCocukEklensinMi(names), style = MaterialTheme.typography.titleMedium)
                    Text(AppText.mainCocukEklemeAciklama(relations), style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = !busy, onClick = { act { container.session.acceptInvite(invite.code, null) } }) { Text(AppText.mainOnayla()) }
                        OutlinedButton(enabled = !busy, onClick = { act { container.authRepository.declineInvite(invite.code) } }) {
                            Text(AppText.mainReddet())
                        }
                    }
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
