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
import app.kres.app.session.Access
import app.kres.app.ui.common.Page
import app.kres.app.ui.common.PageFab
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KTabs
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.moduleColor
import app.kres.shared.model.MediaDto

private enum class FeedPart(val title: String) { ANNOUNCEMENTS(AppText.feedDuyurular()), MEDIA(AppText.feedFotografVeVideo()) }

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
 * "Akış" sekmesi (Şeker Bulut `feed`): başlıkta sınıf adı, altında duyurular / fotoğraf ve video sekmeleri.
 * Kapalı modülün bölümü görünmez.
 */
@Composable
fun FeedScreen(container: AppContainer, access: Access, onOpenMedia: (MediaDto) -> Unit) {
    val parts = buildList {
        if (access.showAnnouncements) add(FeedPart.ANNOUNCEMENTS)
        if (access.showMedia) add(FeedPart.MEDIA)
    }
    var selected by rememberSaveable { mutableStateOf(0) }
    val part = parts[selected.coerceIn(parts.indices)]
    var message by remember { mutableStateOf<String?>(null) }
    var fab by remember { mutableStateOf<FeedFab?>(null) }

    Page(
        title = AppText.feedAkis(),
        subtitle = access.className(),
        headerColor = moduleColor(KI.Feed),
        message = message,
        onMessageShown = { message = null },
        header = if (parts.size > 1) {
            { KTabs(parts.map { it.title }, parts.indexOf(part), onSelect = { selected = it }) }
        } else {
            null
        },
        floatingActionButton = { fab?.let { PageFab(it.label, it.onClick) } },
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                when (part) {
                    FeedPart.ANNOUNCEMENTS -> AnnouncementsPart(container, access, padding, setFab = { fab = it }, showMessage = { message = it })
                    FeedPart.MEDIA -> MediaPart(container, access, padding, onOpenMedia, setFab = { fab = it }, showMessage = { message = it })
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
