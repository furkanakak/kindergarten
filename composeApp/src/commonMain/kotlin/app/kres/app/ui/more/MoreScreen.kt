package app.kres.app.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kres.app.AppContainer
import app.kres.app.session.Access
import app.kres.app.ui.common.Page
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.ModuleTile
import app.kres.app.ui.design.Section
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText

/**
 * Menü sekmesi (Şeker Bulut `menu`): başlıkta profil, altında gruplanmış modül kartları (3 sütun). Gruplar
 * [menuGroupsFor] ile kurulur: her öğe bir kez, ana sayfa kartlarının konuları tekrar edilmez. Dil, tema, KVKK ve
 * çıkış Hesap › Ayarlar'da; telefon ve profil fotoğrafı Hesap › Profil'de.
 */
@Composable
fun MoreScreen(container: AppContainer, access: Access, onNavigate: (Any) -> Unit) {
    val me = access.me
    val t = LocalSekerBulut.current
    var editingPhoto by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val groups = menuGroupsFor(access)
    val pendingMeetings = app.kres.app.ui.meetings.rememberPendingMeetingCount(container, access)

    Page(
        title = AppText.moreMenu(),
        subtitle = me.organization.name,
        message = message,
        onMessageShown = { message = null },
        header = {
            // Profil satırı (ref `profile` kısayolu): fotoğraf, ad, rol.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // Kendi fotoğrafını buradan koyar ya da değiştirir (başkasınınkini kimse değiştiremez).
                ProfileAvatarButton(access, onClick = { editingPhoto = true })
                Column {
                    Text(me.user.displayName, style = MaterialTheme.typography.titleSmall.copy(fontSize = 17.sp), color = t.ink)
                    Text(listOfNotNull(me.user.role.title, me.user.email).joinToString(" · "), style = KresType.tileSub, color = t.muted)
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
                    .padding(start = KresDims.screen, end = KresDims.screen, top = KresDims.screen, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(KresDims.gap),
            ) {
                groups.forEach { group ->
                    Section(group.title) {
                        group.items.chunked(3).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { item ->
                                    val badge = if (item == MenuItem.MEETINGS) pendingMeetings else 0
                                    ModuleTile(item.icon(), item.label(), { onNavigate(item.route()) }, Modifier.weight(1f), badge = badge)
                                }
                                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }

    ProfilePhotoSheet(container, access, visible = editingPhoto, onDismiss = { editingPhoto = false }, onMessage = { message = it })
}
