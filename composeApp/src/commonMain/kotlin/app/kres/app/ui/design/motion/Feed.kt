package app.kres.app.ui.design.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kres.app.ui.design.KresEase
import app.kres.app.ui.theme.LocalBrand

/**
 * Yeni öğe girişi: [isNew] `true` ise öğe ilk çizildiğinde 24 dp yukarıdan, hafif küçük ve saydam başlayıp yaylanarak
 * yerine oturur (500 ms). Ekran açılırken var olan öğeler için `false` verilmelidir; yalnızca açıkken gelen (yenileme,
 * canlı akış) öğeler oynar.
 *
 * Bağlanacağı yer: Duyurular ve Galeri listelerinin başına eklenen yeni öğe (ör. `isNew = item.id !in ilkYüklenenler`).
 */
fun Modifier.springInFromTop(isNew: Boolean): Modifier = composed {
    val reduce = rememberReduceMotion()
    val a = remember { Animatable(if (isNew && !reduce) 0f else 1f) }
    LaunchedEffect(Unit) { if (a.value < 1f) a.animateTo(1f, tween(500, easing = KresEase)) }
    graphicsLayer {
        val p = a.value
        translationY = (1f - p) * -24.dp.toPx()
        alpha = p.coerceIn(0f, 1f)
        val s = 0.96f + 0.04f * p
        scaleX = s; scaleY = s
    }
}

/**
 * Okunmamış noktası: [pulse] `true` iken çizildiğinde bir kez dışa doğru halka yayar (600 ms), sonra sabit kalır.
 * Sürekli yanıp sönmez.
 *
 * Bağlanacağı yer: Duyuru/fotoğraf kartındaki okunmamış noktası (yeni gelen öğede `pulse = true`), bildirim zili.
 */
@Composable
fun PulseDot(modifier: Modifier = Modifier, pulse: Boolean = true, size: Dp = 10.dp, color: Color? = null) {
    val c = color ?: LocalBrand.current.brand
    val reduce = rememberReduceMotion()
    // Yalnızca ilk çizimdeki değer sayılır: sonradan `false` olması başlamış nabzı kesmez.
    val doPulse = remember { pulse }
    val ring = remember { Animatable(if (doPulse && !reduce) 0f else 1f) }
    LaunchedEffect(reduce) {
        if (doPulse && !reduce) ring.animateTo(1f, tween(MotionDurations.Long)) else ring.snapTo(1f)
    }
    // Halka noktanın 2.4 katına kadar yayılır; kutu buna göre büyük, nokta ortada.
    Canvas(modifier.size(size * 2.4f)) {
        val r = size.toPx() / 2
        val p = ring.value
        if (p < 1f) drawCircle(c.copy(alpha = 0.45f * (1f - p)), r * (1f + 1.4f * p))
        val pop = if (p < 1f) 1f + 0.25f * kotlin.math.sin(p * kotlin.math.PI.toFloat()) else 1f
        drawCircle(c, r * pop)
    }
}

/**
 * Açıkken gelen öğeleri ayırır: ilk yüklenen liste "eski" sayılır; sonra listenin **başına** eklenenler (yeni duyuru,
 * yenilemeyle gelen fotoğraf) yenidir. Sona eklenenler (eski sayfalar) ve tamamen değişen liste (süzgeç) yeni sayılmaz.
 */
@Stable
class Arrivals internal constructor() {
    private var base: MutableSet<String>? = null

    internal fun update(ids: List<String>?) {
        if (ids == null) return
        val known = base ?: run { base = ids.toMutableSet(); return }
        val firstKnown = ids.indexOfFirst { it in known }
        ids.forEachIndexed { i, id ->
            if (id in known) return@forEachIndexed
            val prepended = if (firstKnown == -1) known.isEmpty() else i < firstKnown
            if (!prepended) known += id
        }
    }

    fun isNew(id: String): Boolean = base?.let { id !in it } ?: false

    fun seen(id: String) {
        base?.add(id)
    }
}

/** [Arrivals]'ı izlenen listeyle günceller; [ids] `null` iken (ilk yükleme sürerken) hiçbir şey yeni sayılmaz. */
@Composable
fun rememberArrivals(ids: List<String>?): Arrivals {
    val a = remember { Arrivals() }
    a.update(ids)
    return a
}

/** Öğe ilk kez çizilirken yeni miydi; çizildikten sonra görülmüş sayılır (kaydırıp geri gelince yeniden oynamaz). */
@Composable
fun Arrivals.rememberIsNew(id: String): Boolean {
    val fresh = remember(id) { isNew(id) }
    SideEffect { seen(id) }
    return fresh
}
