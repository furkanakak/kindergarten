package app.kres.app.ui.design.motion

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kres.app.ui.theme.LocalBrand

/** Bulutu [width] genişliğinde, sol üstü (0,0) olacak biçimde çizer. */
internal fun DrawScope.drawMotionCloud(width: Float, color: Color) {
    val k = width / CloudW
    scale(k, k, Offset.Zero) { drawPath(motionCloudPath, color) }
}

/**
 * Boş ekran bulutu: yavaşça sağa sola süzülür (4 sn gidiş-dönüş, ±8 dp, hafif yukarı aşağı). Yalnızca boş liste
 * ekranlarında kullanılır; hareket azaltılmışsa durur.
 *
 * Bağlanacağı yer: `StateMessage(Illustration.Empty, …)` / `EmptyState` üstünde ya da yanında.
 */
@Composable
fun DriftingCloud(modifier: Modifier = Modifier, width: Dp = 96.dp, color: Color? = null) {
    val c = color ?: LocalBrand.current.soft
    val reduce = rememberReduceMotion()
    // Değer yalnızca çizimde okunur: süzülürken yeniden oluşturma yok.
    val driftState = if (reduce) null else {
        rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = FastOutSlowInEasing), RepeatMode.Reverse))
    }
    Canvas(modifier.size(width + 16.dp, width * (CloudH / CloudW) + 6.dp)) {
        val drift = driftState?.value ?: 0.5f
        val dx = (drift - 0.5f) * 16.dp.toPx()
        val dy = kotlin.math.sin(drift * kotlin.math.PI.toFloat()) * -3.dp.toPx()
        translate(8.dp.toPx() + dx, 3.dp.toPx() + dy) { drawMotionCloud(width.toPx(), c) }
    }
}

/**
 * Çekip yenile göstergesi: çektikçe küçük bulut yukarıdan iner ([state] `distanceFraction` ile), bırakınca yenileme
 * sürerken yağmur damlası gibi döner. Hareket azaltılmışsa döndürmez, yalnızca görünür.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
    color: Color? = null,
    contentDescription: String? = null,
) {
    val brand = LocalBrand.current
    val c = color ?: brand.brand
    val reduce = rememberReduceMotion()
    val spinState = if (isRefreshing && !reduce) {
        rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)))
    } else null
    val sem = if (contentDescription != null && isRefreshing) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
    Box(
        modifier
            .size(44.dp)
            .then(sem)
            .graphicsLayer {
                val f = if (isRefreshing) 1f else state.distanceFraction.coerceIn(0f, 1.3f)
                translationY = -size.height + f * (size.height + 12.dp.toPx())
                alpha = (f * 1.6f).coerceIn(0f, 1f)
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // Beyaz zemin üstünde marka renkli bulut; dönerken merkezden döner.
            val spin = spinState?.value ?: 0f
            drawCircle(brand.tokens.surface, size.minDimension / 2)
            val w = size.width * 0.62f
            val h = w * CloudH / CloudW
            rotate(spin + (if (!isRefreshing && !reduce) state.distanceFraction * 180f else 0f)) {
                translate((size.width - w) / 2, (size.height - h) / 2) { drawMotionCloud(w, c) }
            }
        }
    }
}

/**
 * Çekip yenile kabı ([pullToRefresh] + [CloudRefreshIndicator]). Bulutlu başlıklı sayfada **sayfanın dışına** sarılır
 * (`CloudRefreshBox(...) { Page(...) }`): böylece aşağı çekişte önce liste başa döner, sonra başlık açılır, en son
 * yenileme çekilir; başlığın iç içe kaydırması bozulmaz. Göstergeyi [indicatorTop] kadar aşağıda (durum çubuğunun
 * altında) gösterir. Fareyle kullanılan masaüstünde kapalıdır (tekerlek adımları yenileme çekmez).
 *
 * Bağlanacağı yer: Bugün (veli/personel), Duyurular, Gönderi.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    indicatorTop: Dp = 0.dp,
    contentDescription: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberPullToRefreshState()
    Box(modifier.pullToRefresh(isRefreshing, state, enabled = platformPullToRefresh, onRefresh = onRefresh)) {
        content()
        if (platformPullToRefresh) {
            CloudRefreshIndicator(state, isRefreshing, Modifier.align(Alignment.TopCenter).padding(top = indicatorTop), contentDescription = contentDescription)
        }
    }
}
