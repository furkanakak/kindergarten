package app.kres.app.ui.feed

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kres.app.AppContainer
import androidx.compose.ui.semantics.Role
import app.kres.app.ui.design.KChip
import app.kres.app.ui.design.ChipRow
import app.kres.app.session.Access
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.PageFab
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.design.motion.CloudRefreshBox
import app.kres.app.ui.design.topInset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kres.shared.model.MediaDto


/** Bölümün sayfaya verdiği "ekle" düğmesi (sağ alttaki yuvarlak marka düğmesi). */
internal class FeedFab(val label: String, val onClick: () -> Unit)

/** Bölüm listelerinin iç boşluğu: başlığın altından başlar, alttaki düğmenin arkasında kalmaz. */
internal fun feedListPadding(padding: PaddingValues) = PaddingValues(
    start = KresDims.screen,
    end = KresDims.screen,
    top = padding.calculateTopPadding() + KresDims.screen,
    bottom = padding.calculateBottomPadding() + 96.dp,
)

/**
 * "Gönderi" sekmesi (Şeker Bulut `feed`): fotoğraflı ve videolu gönderiler. Başlıkta "Gönderiler / Albümler"
 * çipleri; albümler aya göre gruplanır. Duyurular kendi sayfasındadır (Menü › Duyurular, bkz. [AnnouncementsScreen]).
 */
@Composable
fun FeedScreen(container: AppContainer, access: Access, onOpenMedia: (MediaDto) -> Unit) {
    var albums by rememberSaveable { mutableStateOf(false) }
    var album by rememberSaveable { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var fab by remember { mutableStateOf<FeedFab?>(null) }
    // MediaPart ile aynı ViewModel (aynı sahip, aynı tür): yenileme sayfanın dışından çekilir, başlık kaydırması bozulmaz.
    val media = viewModel { MediaFeedViewModel(container.mediaRepository, container.classroomRepository) }
    val mediaState by media.state.collectAsStateWithLifecycle()

    CloudRefreshBox(mediaState.pullRefreshing, onRefresh = media::pullRefresh, indicatorTop = topInset(), contentDescription = AppText.feedYukleniyor()) {
        Page(
            title = AppText.feedAkis(),
            subtitle = access.className(),
            headerColor = moduleColor(KI.Feed),
            message = message,
            onMessageShown = { message = null },
            header = {
                ChipRow {
                    KChip(AppText.akisGonderiler(), selected = !albums, onClick = { albums = false; album = null }, role = Role.RadioButton)
                    KChip(AppText.akisAlbumler(), selected = albums, onClick = { albums = true; album = null }, role = Role.RadioButton)
                }
            },
            floatingActionButton = { fab?.let { PageFab(it.label, it.onClick) } },
        ) { padding ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                    MediaPart(
                        container, access, padding, onOpenMedia, setFab = { fab = it }, showMessage = { message = it },
                        albums = albums, album = album, onAlbum = { album = it },
                    )
                }
            }
        }
    }
}

/** Duyurular sayfası (Menü › Duyurular). Yayın izni olan personelde "+ Duyuru yap" düğmesi. */
@Composable
fun AnnouncementsScreen(container: AppContainer, access: Access, onBack: () -> Unit) {
    var message by remember { mutableStateOf<String?>(null) }
    var fab by remember { mutableStateOf<FeedFab?>(null) }
    // AnnouncementsPart ile aynı ViewModel; yenileme sayfanın dışından çekilir.
    val announcements = viewModel { AnnouncementsViewModel(container.communityRepository) }
    val annState by announcements.state.collectAsStateWithLifecycle()
    CloudRefreshBox(annState.refreshing, onRefresh = announcements::refresh, indicatorTop = topInset(), contentDescription = AppText.feedYukleniyor()) {
        Page(
            title = AppText.feedDuyurular(),
            subtitle = access.className(),
            onBack = onBack,
            headerColor = moduleColor(KI.Ann),
            message = message,
            onMessageShown = { message = null },
            floatingActionButton = { fab?.let { PageFab(AppText.akisDuyuruYap(), it.onClick) } },
        ) { padding ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                    AnnouncementsPart(container, access, padding, setFab = { fab = it }, showMessage = { message = it })
                }
            }
        }
    }
}

/** Başlığın üstündeki küçük satır: velide çocuğun sınıfı, tek sınıflı personelde o sınıf; yoksa kurum adı. */
private fun Access.className(): String {
    val childGroup = selectedChild?.groupId?.let { id -> groups.firstOrNull { it.id == id }?.name }
    return childGroup ?: groups.singleOrNull()?.name ?: me.organization.name
}
