package app.kres.app.ui.design.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kres.app.ui.design.KI
import app.kres.app.ui.design.KIcon
import app.kres.app.ui.design.KresEase
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import kotlin.math.roundToInt

/**
 * Değer yalnızca **değişince** oynatılan hareketler için: ilk çizimde (ekran açılırken) hareket yok, kayıt zaten
 * işaretliyse olduğu gibi görünür. [onChange] yeni değerle çağrılır.
 */
@Composable
internal fun <T> OnChange(value: T, onChange: suspend (T) -> Unit) {
    val last = remember { arrayOf<Any?>(value) }
    LaunchedEffect(value) {
        if (last[0] == value) return@LaunchedEffect
        last[0] = value
        onChange(value)
    }
}

/**
 * Yoklama "geldi" / aidat "ödendi" tiki: yeşil yuvarlak içinde beyaz tik. [checked] `true` olunca 0'dan yaylanarak
 * büyür ve hafifçe döner (450 ms); `false` olunca küçülüp kaybolur. Ekran açılırken zaten işaretliyse hareket yok.
 *
 * Bağlanacağı yer: Yoklama satırı (geldi işaretlenince), Aidat rozeti (Bekliyor → Ödendi), İlaç satırı.
 */
@Composable
fun TickPop(
    checked: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    color: Color? = null,
    contentDescription: String? = null,
) {
    val t = LocalSekerBulut.current
    val reduce = rememberReduceMotion()
    val pop = remember { Animatable(if (checked) 1f else 0f) }
    OnChange(checked) { on ->
        if (reduce) pop.snapTo(if (on) 1f else 0f)
        else if (on) { pop.snapTo(0f); pop.animateTo(1f, tween(MotionDurations.Medium, easing = KresEase)) }
        else pop.animateTo(0f, tween(MotionDurations.Short))
    }
    val sem = if (contentDescription != null && checked) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
    Box(
        modifier
            .size(size)
            .then(sem)
            .graphicsLayer {
                val p = pop.value
                scaleX = p; scaleY = p
                alpha = p.coerceIn(0f, 1f)
                rotationZ = -12f * (1f - p.coerceIn(0f, 1f))
            }
            .background(color ?: t.ok, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        KIcon(KI.Check, size = size * 0.64f, tint = Color.White)
    }
}

/**
 * Sayaç: değer değişince eskisinden yenisine sayarak gider (450 ms, yavaşlayarak). İlk çizimde doğrudan hedefi
 * gösterir; hareket azaltılmışsa her zaman anında.
 */
@Composable
fun rememberCountUp(target: Int, durationMillis: Int = MotionDurations.Medium): State<Int> {
    val reduce = rememberReduceMotion()
    val shown = remember { mutableIntStateOf(target) }
    LaunchedEffect(target, reduce) {
        val from = shown.intValue
        if (reduce || from == target) { shown.intValue = target; return@LaunchedEffect }
        val a = Animatable(from.toFloat())
        a.animateTo(target.toFloat(), tween(durationMillis, easing = androidx.compose.animation.core.FastOutSlowInEasing)) {
            shown.intValue = value.roundToInt()
        }
        shown.intValue = target
    }
    return shown
}

/**
 * Sayarak artan yazı, ör. `CountUpText(present, total) { n, all -> "$n/$all geldi" }`. Ekran okuyucu her ara
 * değeri değil, yalnızca son metni okur (anlam ağacında hedef değer).
 *
 * Bağlanacağı yer: Yoklama özet kartı ("12/13 geldi"), pano kartlarındaki sayılar.
 */
@Composable
fun CountUpText(
    value: Int,
    total: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    format: (shown: Int, total: Int) -> String,
) {
    val shown by rememberCountUp(value)
    val final = format(value, total)
    Text(format(shown, total), modifier.semantics { contentDescription = final }, style = style, color = color, maxLines = maxLines)
}

/**
 * Bir kez sekme: [trigger] `false`→`true` olunca öğe yukarı zıplar, hafifçe ezilip yerine oturur (600 ms).
 * Bağlanacağı yer: Yoklama sayaç kartı, herkes geldiğinde (`present == total`).
 */
fun Modifier.bounceOnce(trigger: Boolean): Modifier = composed {
    val reduce = rememberReduceMotion()
    val hop = remember { Animatable(0f) }
    OnChange(trigger) { on ->
        if (on && !reduce) {
            hop.snapTo(0f)
            hop.animateTo(1f, tween(MotionDurations.Long, easing = LinearEasing))
        }
    }
    graphicsLayer {
        val (dy, sx, sy) = bounceCurve(hop.value)
        translationY = dy * 10.dp.toPx()
        scaleX = sx; scaleY = sy
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
    }
}

/** Sekmenin eğrisi: (yukarı kayma 0..-1, yatay ölçek, dikey ölçek); 0 ve 1'de durgun. */
internal fun bounceCurve(q: Float): Triple<Float, Float, Float> = when {
    q <= 0f || q >= 1f -> Triple(0f, 1f, 1f)
    q < 0.15f -> { val e = q / 0.15f; Triple(0f, 1f + 0.08f * e, 1f - 0.08f * e) }
    q < 0.5f -> { val e = (q - 0.15f) / 0.35f; Triple(-e, 1.08f - 0.14f * e, 0.92f + 0.14f * e) }
    q < 0.8f -> { val e = (q - 0.5f) / 0.3f; Triple(-(1f - e), 0.94f + 0.1f * e, 1.06f - 0.1f * e) }
    else -> { val e = (q - 0.8f) / 0.2f; Triple(0f, 1.04f - 0.04f * e, 0.96f + 0.04f * e) }
}

/**
 * Herkes geldiğinde sayaç kartının köşesinde beliren küçük bulut: [show] `true` olunca aşağıdan yukarı sekerek
 * gelir (600 ms), sonra durur. Ekran açılırken zaten herkes gelmişse sessizce görünür.
 */
@Composable
fun CloudHop(show: Boolean, modifier: Modifier = Modifier, size: Dp = 44.dp, color: Color? = null) {
    val reduce = rememberReduceMotion()
    val c = color ?: LocalBrand.current.brand
    val a = remember { Animatable(if (show) 1f else 0f) }
    OnChange(show) { on ->
        when {
            reduce -> a.snapTo(if (on) 1f else 0f)
            on -> {
                a.snapTo(0f)
                a.animateTo(1f, keyframes { durationMillis = MotionDurations.Long; 1.25f at 300 using KresEase; 0.9f at 450; 1f at 600 })
            }
            else -> a.animateTo(0f, tween(MotionDurations.Short))
        }
    }
    Canvas(modifier.size(size, size * 0.6f)) {
        val p = a.value
        if (p <= 0f) return@Canvas
        val k = this.size.width / CloudW
        val lift = (1f - p.coerceAtMost(1f)) * this.size.height * 0.8f - (p - 1f).coerceAtLeast(0f) * this.size.height
        translate(0f, lift) {
            scale(p.coerceIn(0f, 1.2f), p.coerceIn(0f, 1.2f), Offset(this.size.width / 2, this.size.height)) {
                scale(k, k, Offset.Zero) { drawPath(motionCloudPath, c.copy(alpha = c.alpha * p.coerceIn(0f, 1f))) }
            }
        }
    }
}
