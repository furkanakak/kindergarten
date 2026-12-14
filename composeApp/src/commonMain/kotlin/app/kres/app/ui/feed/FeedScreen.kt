package app.kres.app.ui.feed

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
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
import app.kres.shared.model.MediaDto

private enum class FeedPart(val title: String) { ANNOUNCEMENTS(AppText.feedDuyurular()), MEDIA(AppText.feedFotografVeVideo()) }

/** "Akış" sekmesi: duyurular ve etkinlik fotoğrafları / videoları. Kapalı modülün bölümü görünmez. */
@OptIn(ExperimentalMaterial3Api::class) // SecondaryTabRow
@Composable
fun FeedScreen(container: AppContainer, access: Access, onOpenMedia: (MediaDto) -> Unit) {
    val parts = buildList {
        if (access.showAnnouncements) add(FeedPart.ANNOUNCEMENTS)
        if (access.showMedia) add(FeedPart.MEDIA)
    }
    var selected by rememberSaveable { mutableStateOf(0) }
    val part = parts[selected.coerceIn(parts.indices)]
    var message by remember { mutableStateOf<String?>(null) }

    Page(title = AppText.feedAkis(), message = message, onMessageShown = { message = null }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            // Sekmeler ve içerik aynı genişlikte; fotoğraf ızgarası geniş ekranda daha çok sütun alsın diye 960dp.
            if (parts.size > 1) {
                SecondaryTabRow(selectedTabIndex = parts.indexOf(part), modifier = Modifier.widthIn(max = 960.dp)) {
                    parts.forEachIndexed { index, p ->
                        Tab(selected = p == part, onClick = { selected = index }, text = { Text(p.title) })
                    }
                }
            }
            Column(Modifier.weight(1f).widthIn(max = 960.dp)) {
                when (part) {
                    FeedPart.ANNOUNCEMENTS -> AnnouncementsPart(container, access, showMessage = { message = it })
                    FeedPart.MEDIA -> MediaPart(container, access, onOpenMedia, showMessage = { message = it })
                }
            }
        }
    }
}
