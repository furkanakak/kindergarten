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
import app.kres.app.ui.design.ButtonKind
import app.kres.app.ui.design.KButton
import app.kres.app.ui.design.KConfirmDialog
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KSheet
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.ModuleTile
import app.kres.app.ui.design.Section
import app.kres.app.ui.design.Tile
import app.kres.app.ui.main.AddChildRoute
import app.kres.app.ui.main.ChildMedicationsRoute
import app.kres.app.ui.main.ChildVaccinationsRoute
import app.kres.app.ui.main.FeesAdminRoute
import app.kres.app.ui.main.LanguageRoute
import app.kres.app.ui.main.MealListRoute
import app.kres.app.ui.main.MessagesRoute
import app.kres.app.ui.main.NotificationsRoute
import app.kres.app.ui.main.OwnFeesRoute
import app.kres.app.ui.main.ParentsRoute
import app.kres.app.ui.main.PhoneChangeRoute
import app.kres.app.ui.main.PollsRoute
import app.kres.app.ui.main.PrivacyRoute
import app.kres.app.ui.main.StaffRoute
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText

/** Menüde bir modül: ikon, ad, açılacak ekran ve (bildirimler için) okunmamış sayısı. */
private data class Mod(val icon: KI, val label: String, val route: Any, val badge: Int = 0)

/**
 * Menü sekmesi (Şeker Bulut `menu`): başlıkta profil, altında gruplanmış modül kartları (3 sütun), hesap ayarları
 * satırları ve çıkış düğmesi. Öğeler erişime göre listelenir; boş grup gösterilmez.
 */
@Composable
fun MoreScreen(container: AppContainer, access: Access, onNavigate: (Any) -> Unit, onSignOut: () -> Unit) {
    val me = access.me
    val t = LocalSekerBulut.current
    var confirmSignOut by remember { mutableStateOf(false) }
    var editingPhoto by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val groups: List<Pair<String, List<Mod>>> = if (access.isGuardian) {
        listOf(
            AppText.moreGrupGunluk() to buildList {
                if (access.showMessages) add(Mod(KI.Msg, AppText.commonMesajlar(), MessagesRoute))
                add(Mod(KI.Bell, AppText.commonBildirimler(), NotificationsRoute, me.unreadNotifications))
                if (access.showPolls) add(Mod(KI.Poll, AppText.commonAnketler(), PollsRoute))
                if (access.showOwnFees) add(Mod(KI.Fee, AppText.commonAidat(), OwnFeesRoute))
                if (access.showMenu) add(Mod(KI.Meal, AppText.calendarYemekListesi(), MealListRoute))
            },
            AppText.moreGrupGuncelle() to buildList {
                if (access.showChildMedications) add(Mod(KI.Med, AppText.commonIlacTalimatlari(), ChildMedicationsRoute))
                if (access.showChildVaccinations) add(Mod(KI.Vac, AppText.commonAsiKarti(), ChildVaccinationsRoute))
                add(Mod(KI.Okay, AppText.commonKvkkVeGizlilik(), PrivacyRoute))
            },
        )
    } else {
        listOf(
            AppText.moreGrupOlustur() to buildList {
                if (access.showMessages) add(Mod(KI.Send, AppText.commonMesajlar(), MessagesRoute))
                if (access.showPolls) add(Mod(KI.Poll, AppText.commonAnketler(), PollsRoute))
                add(Mod(KI.Bell, AppText.commonBildirimler(), NotificationsRoute, me.unreadNotifications))
            },
            AppText.moreGrupSinif() to buildList {
                if (access.showMenu) add(Mod(KI.Meal, AppText.calendarYemekListesi(), MealListRoute))
                if (access.showParents) add(Mod(KI.Users, AppText.v2peopleVeliler(), ParentsRoute))
                if (access.showFeesAdmin && access.showClassroom) add(Mod(KI.Fee, AppText.commonAidatYonetimi(), FeesAdminRoute))
            },
            AppText.moreGrupYonetim() to buildList {
                if (access.showStaff) add(Mod(KI.User, AppText.commonPersonel(), StaffRoute))
                add(Mod(KI.Lock, AppText.commonKvkkVeGizlilik(), PrivacyRoute))
            },
        )
    }.filter { it.second.isNotEmpty() }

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
                groups.forEach { (title, mods) ->
                    Section(title) {
                        mods.chunked(3).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { m -> ModuleTile(m.icon, m.label, { onNavigate(m.route) }, Modifier.weight(1f), badge = m.badge) }
                                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Başka çocuğun (aynı ya da başka kurumdaki) davet kodu bu hesaba eklenir; personel de kendi çocuğunu ekleyebilir.
                    Tile(AppText.moreDavetKoduylaCocukEkle(), icon = KI.Child, onClick = { onNavigate(AddChildRoute) })
                    Tile(AppText.moreTelefonNumarami(), icon = KI.Phone, onClick = { onNavigate(PhoneChangeRoute) })
                    Tile(AppText.moreDil(), icon = KI.Gear, onClick = { onNavigate(LanguageRoute) })
                }
                KButton(AppText.commonCikisYap(), { confirmSignOut = true }, kind = ButtonKind.Neutral, icon = KI.Out, fill = true)
            }
        }
    }

    ProfilePhotoSheet(container, access, visible = editingPhoto, onDismiss = { editingPhoto = false }, onMessage = { message = it })

    KConfirmDialog(
        visible = confirmSignOut,
        title = AppText.commonCikisYap(),
        message = AppText.moreCikisOnay(),
        confirmText = AppText.commonCikisYap(),
        onConfirm = { confirmSignOut = false; onSignOut() },
        onDismiss = { confirmSignOut = false },
        danger = true,
        icon = KI.Out,
    )
}
