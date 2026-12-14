package app.kres.app.ui.more

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Badge
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Phone
import app.kres.app.ui.main.AddChildRoute
import app.kres.app.ui.main.PhoneChangeRoute
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.kres.app.session.Access
import app.kres.app.ui.common.Avatar
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.SectionCard
import app.kres.app.ui.main.ChildMedicationsRoute
import app.kres.app.ui.main.ChildVaccinationsRoute
import app.kres.app.ui.main.FeesAdminRoute
import app.kres.app.ui.main.LanguageRoute
import app.kres.app.ui.main.MessagesRoute
import app.kres.app.ui.main.StaffRoute
import app.kres.app.ui.main.NotificationsRoute
import app.kres.app.ui.main.OwnFeesRoute
import app.kres.app.ui.main.PollsRoute
import app.kres.app.ui.main.PrivacyRoute

/** "Daha" sekmesi: profil, diğer modüller, KVKK ve çıkış. Öğeler erişime göre listelenir. */
@Composable
fun MoreScreen(access: Access, onNavigate: (Any) -> Unit, onSignOut: () -> Unit) {
    val me = access.me
    Page(title = AppText.moreDaha()) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).verticalScroll(rememberScrollState()).padding(16.dp)) {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(me.user.displayName, photoUrl = null, size = 48)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(me.user.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("${me.user.role.title} · ${me.organization.name}", style = MaterialTheme.typography.bodySmall)
                            me.user.email?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                SectionCard {
                    MenuItem(Icons.Filled.Notifications, AppText.commonBildirimler(), badge = me.unreadNotifications) { onNavigate(NotificationsRoute) }
                    if (access.showMessages) MenuItem(Icons.Filled.Email, AppText.commonMesajlar()) { onNavigate(MessagesRoute) }
                    if (access.showPolls) MenuItem(Icons.Filled.CheckCircle, AppText.commonAnketler()) { onNavigate(PollsRoute) }
                    if (access.showChildMedications) MenuItem(Icons.Filled.Favorite, AppText.commonIlacTalimatlari()) { onNavigate(ChildMedicationsRoute) }
                    if (access.showChildVaccinations) MenuItem(Icons.Filled.DateRange, AppText.commonAsiKarti()) { onNavigate(ChildVaccinationsRoute) }
                    if (access.showOwnFees) MenuItem(Icons.Filled.ShoppingCart, AppText.commonAidat()) { onNavigate(OwnFeesRoute) }
                    if (access.showFeesAdmin && access.showClassroom) MenuItem(Icons.Filled.ShoppingCart, AppText.commonAidatYonetimi()) { onNavigate(FeesAdminRoute) }
                    if (access.showStaff) MenuItem(Icons.Filled.Person, AppText.commonPersonel()) { onNavigate(StaffRoute) }
                    // Başka çocuğun (aynı ya da başka kurumdaki) davet kodu bu hesaba eklenir; personel de kendi çocuğunu ekleyebilir.
                    MenuItem(Icons.Filled.Add, AppText.moreDavetKoduylaCocukEkle()) { onNavigate(AddChildRoute) }
                    MenuItem(Icons.Filled.Phone, AppText.moreTelefonNumarami()) { onNavigate(PhoneChangeRoute) }
                    MenuItem(Icons.Filled.Lock, AppText.commonKvkkVeGizlilik()) { onNavigate(PrivacyRoute) }
                    MenuItem(Icons.Filled.Settings, AppText.moreDil()) { onNavigate(LanguageRoute) }
                }
                Spacer(Modifier.height(12.dp))
                SectionCard {
                    MenuItem(Icons.AutoMirrored.Filled.ExitToApp, AppText.commonCikisYap(), showArrow = false, onClick = onSignOut)
                }
            }
        }
    }
}

@Composable
private fun MenuItem(
    icon: ImageVector,
    title: String,
    badge: Int = 0,
    showArrow: Boolean = true,
    onClick: () -> Unit,
) {
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            if (badge > 0) Badge { Text("$badge") }
            if (showArrow) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
        HorizontalDivider()
    }
}
