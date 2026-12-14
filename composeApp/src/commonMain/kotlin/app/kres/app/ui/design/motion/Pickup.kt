package app.kres.app.ui.design.motion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KresEase
import app.kres.app.ui.theme.LocalBrand

/**
 * "Evde" rozeti: yumuşak marka zemininde küçük ev ikonu. [visible] `true` olunca 0.4 boydan yaylanarak belirir
 * (450 ms). Ekran açılırken zaten evdeyse hareketsiz görünür ([AnimatedVisibility] ilk çizimde oynatmaz).
 *
 * Bağlanacağı yer: Teslim ekranında çocuk satırı (teslim edildi), öğretmen panosu teslim kartı.
 */
@Composable
fun HomeBadge(visible: Boolean, modifier: Modifier = Modifier, size: Dp = 30.dp, contentDescription: String? = null) {
    val brand = LocalBrand.current
    val reduce = rememberReduceMotion()
    val enter = if (reduce) EnterTransition.None else scaleIn(tween(MotionDurations.Medium, easing = KresEase), initialScale = 0.4f) + fadeIn(tween(MotionDurations.Short))
    val exit = if (reduce) ExitTransition.None else scaleOut(tween(MotionDurations.Short)) + fadeOut(tween(MotionDurations.Short))
    AnimatedVisibility(visible, modifier, enter = enter, exit = exit) {
        Box(Modifier.size(size).background(brand.soft, CircleShape), contentAlignment = Alignment.Center) {
            KIcon(KI.Home, size = size * 0.66f, color = brand.brand, contentDescription = contentDescription)
        }
    }
}
