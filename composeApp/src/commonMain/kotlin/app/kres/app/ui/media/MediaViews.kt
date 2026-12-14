package app.kres.app.ui.media

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.Page
import app.kres.app.ui.main.MediaViewerRoute
import app.kres.shared.model.MediaDto
import app.kres.shared.model.MediaKind
import coil3.compose.AsyncImage
import kotlinx.datetime.TimeZone

/** Kare küçük görsel. Videolar için sunucu küçük resim üretmediğinden koyu zemin ve oynat simgesi gösterilir. */
@Composable
fun MediaThumbnail(media: MediaDto, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.small)
            .background(Color(0xFF2B2B2B))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when (media.kind) {
            MediaKind.PHOTO -> AsyncImage(
                model = media.url,
                contentDescription = media.caption,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            MediaKind.VIDEO -> Box(
                Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = AppText.mediaVideo(), tint = Color.Black)
            }
        }
    }
}

/** Fotoğrafı ya da videoyu tam ekranda gösteren sayfa. */
@Composable
fun MediaViewerScreen(route: MediaViewerRoute, onBack: () -> Unit) {
    Page(title = route.caption ?: if (route.isVideo) AppText.mediaVideo() else AppText.mediaFotograf(), onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black), contentAlignment = Alignment.Center) {
                if (route.isVideo) {
                    VideoPlayer(route.url, Modifier.fillMaxSize())
                } else {
                    AsyncImage(
                        model = route.url,
                        contentDescription = route.caption,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(Modifier.padding(16.dp)) {
                if (route.taggedNames.isNotBlank()) {
                    Text(route.taggedNames, style = MaterialTheme.typography.bodyMedium)
                }
                Text(route.subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Akıştaki bir medyadan görüntüleyici adresi. */
fun MediaDto.toViewerRoute(zone: TimeZone) = MediaViewerRoute(
    url = url,
    isVideo = kind == MediaKind.VIDEO,
    caption = caption,
    taggedNames = taggedNames.joinToString(", "),
    subtitle = "$uploadedByName · ${Format.dateTime(createdAt, zone)}",
)
