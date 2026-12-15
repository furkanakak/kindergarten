package app.kres.app.ui.media

import app.kres.shared.i18n.AppText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kres.app.ui.common.Format
import app.kres.app.ui.common.Page
import app.kres.app.ui.design.Card
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KresDims
import app.kres.app.ui.design.boxShadow
import app.kres.app.ui.design.moduleColor
import app.kres.app.ui.design.pressScale
import app.kres.app.ui.main.MediaViewerRoute
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.model.MediaDto
import app.kres.shared.model.MediaKind
import coil3.compose.AsyncImage
import kotlinx.datetime.TimeZone

/**
 * Kare küçük görsel (`.thumb`): 20 köşe, açık zemin. Videoda varsa yüklenen küçük resim, sol altta küçük oynat
 * işareti (`.mini`) görünür.
 */
@Composable
fun MediaThumbnail(media: MediaDto, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    Box(
        modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(KresDims.tile))
            .background(t.surface2)
            .pressScale(0.96f, onClick),
        contentAlignment = Alignment.Center,
    ) {
        val image = if (media.kind == MediaKind.PHOTO) media.url else media.thumbnailUrl
        if (image != null) {
            AsyncImage(
                model = image,
                contentDescription = media.caption,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            KIcon(if (media.kind == MediaKind.VIDEO) KI.Video else KI.Gal, size = 34.dp)
        }
        if (media.kind == MediaKind.VIDEO) {
            Box(
                Modifier.align(Alignment.BottomStart).padding(6.dp).size(26.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                KIcon(KI.Tri, size = 14.dp, tint = Color.White, contentDescription = AppText.mediaVideo())
            }
        }
    }
}

/** Görselin ortasındaki büyük oynat düğmesi (`.play`): 66'lık yarı saydam beyaz daire, gölgeli. */
@Composable
fun BoxScope.PlayBadge(size: Dp = 66.dp) {
    Box(
        Modifier
            .align(Alignment.Center)
            .size(size)
            .boxShadow(CircleShape, Color(0x40000000), blur = 20.dp, offsetY = 8.dp)
            .background(Color.White.copy(alpha = 0.92f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        KIcon(KI.Tri, size = size * 0.45f, tint = Color(0xFF222222), contentDescription = AppText.mediaVideo(), modifier = Modifier.padding(start = 4.dp))
    }
}

/** Fotoğrafı ya da videoyu gösteren sayfa: büyük görsel kartı, altında etiketlenen çocuklar. */
@Composable
fun MediaViewerScreen(route: MediaViewerRoute, onBack: () -> Unit) {
    val t = LocalSekerBulut.current
    Page(
        title = route.caption ?: if (route.isVideo) AppText.mediaVideo() else AppText.mediaFotograf(),
        subtitle = route.subtitle,
        headerColor = moduleColor(KI.Feed),
        onBack = onBack,
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = KresDims.screen,
                        end = KresDims.screen,
                        top = padding.calculateTopPadding() + KresDims.screen,
                        bottom = padding.calculateBottomPadding() + 40.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(KresDims.gap),
            ) {
                // `.media`: büyük görsel, kart köşesinde, koyu zeminde sığdırılmış.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(if (route.isVideo) 3f / 4f else 4f / 5f)
                        .clip(RoundedCornerShape(KresDims.card))
                        .background(Color.Black),
                    contentAlignment = Alignment.Center,
                ) {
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
                if (route.taggedNames.isNotBlank()) {
                    Card {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            KIcon(KI.Child, size = 32.dp)
                            Text(route.taggedNames, style = MaterialTheme.typography.bodyLarge, color = t.ink, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/** Gönderideki bir medyadan görüntüleyici adresi. */
fun MediaDto.toViewerRoute(zone: TimeZone) = MediaViewerRoute(
    url = url,
    isVideo = kind == MediaKind.VIDEO,
    caption = caption,
    taggedNames = taggedNames.joinToString(", "),
    subtitle = "$uploadedByName · ${Format.dateTime(createdAt, zone)}",
)
