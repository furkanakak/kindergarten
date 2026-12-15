package app.kres.app.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.shared.i18n.AppText

/** Kapatma düğmesinin test etiketi (alt sayfa ve ortadaki pencere). */
const val CloseButtonTag = "k_close"

/**
 * Alt sayfaların ve pencerelerin sağ üstündeki kapatma düğmesi: 48'lik dokunma alanında 36'lık yumuşak daire, içinde
 * çarpı ([KI.X]). Ekran okuyucu "Kapat" der. [KSheet] ve [KDialog] bunu kendisi koyar; ekranlar ayrıca eklemez.
 */
@Composable
fun KCloseButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    val label = AppText.dialogKapat()
    Box(
        modifier
            .size(48.dp)
            .pressScale(0.9f, onClick)
            .semantics { contentDescription = label }
            .testTag(CloseButtonTag),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(t.surface2), contentAlignment = Alignment.Center) {
            KIcon(KI.X, size = 20.dp, tint = t.ink)
        }
    }
}

/**
 * Boş bir yere dokununca odağı bırakır (yazı alanı odağı kaybeder, klavye kapanır). Dokunuşu bir alt öğe (düğme,
 * yazı alanı, liste satırı) kullanırsa çalışmaz; kaydırma ve sürükleme dokunuş sayılmaz. Uygulamanın kökünde
 * ([BackdropHost]) ve alt sayfa / pencere panellerinde bir kez kurulur; ekranların ayrıca bir şey yapması gerekmez.
 */
fun Modifier.clearFocusOnTap(): Modifier = composed {
    val focus = LocalFocusManager.current
    pointerInput(focus) { detectTapGestures(onTap = { focus.clearFocus() }) }
}
