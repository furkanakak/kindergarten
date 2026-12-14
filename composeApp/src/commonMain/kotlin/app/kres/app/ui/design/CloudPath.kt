package app.kres.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kres.app.ui.design.motion.MotionDurations
import app.kres.app.ui.design.motion.motionSpec
import app.kres.app.ui.design.motion.rememberReduceMotion
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix

/** Bulut yolunda bir durak: saat, ne olduğu, isteğe bağlı ayrıntı, ikon ve durağın modül rengi. */
data class PathStep(
    val time: String,
    val title: String,
    val detail: String? = null,
    val color: Color,
    val icon: KI = KI.Clock,
)

/**
 * "Bulut yolu" (artifact `tlCloud`): duraklar 320 genişliğinde bir alanda bir sola (70) bir sağa (250) dizilir, 60'ar
 * aralıkla. Aralarından kalın bulut rengi bir şerit kıvrılarak geçer; üstünde beyaz noktalar yürür. Her durak 52'lik
 * beyaz yuvarlak, modül renginde halka; [nowIndex] durağı belirgin halkalıdır ve hafifçe süzülür, sonrakiler soluktur.
 * Yazı, durak soldaysa sağına, sağdaysa soluna gelir.
 *
 * [animateFill] `true` ise şerit başlangıçtan [nowIndex] durağına kadar marka rengiyle dolar; [nowIndex] ilerleyince
 * (ör. veli tarafında çocuk teslim edilince son durak) dolgu yaylanarak yeni durağa uzar ve durağın soluk hâli
 * kalkar (600 ms). Varsayılan `false`: eski görünüm, dolgu yok.
 */
@Composable
fun CloudPath(steps: List<PathStep>, modifier: Modifier = Modifier, nowIndex: Int = steps.lastIndex, animateFill: Boolean = false) {
    if (steps.isEmpty()) return
    val t = LocalSekerBulut.current
    val brand = LocalBrand.current
    val n = steps.size
    val height = (60 * n + 40).dp
    val march = rememberInfiniteTransition()
    val dash by march.animateFloat(0f, -24f, infiniteRepeatable(tween(2400, easing = LinearEasing)))
    val bob by march.animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = androidx.compose.animation.core.FastOutSlowInEasing), RepeatMode.Reverse))
    val reduce = rememberReduceMotion()
    // Dolgu durak sırasıyla tutulur: yola yeni durak eklenince (n büyür) dolgu eski duraktan yenisine uzar.
    val fillStop = remember { Animatable(nowIndex.toFloat()) }
    LaunchedEffect(nowIndex, reduce) { fillStop.animateTo(nowIndex.toFloat(), motionSpec(reduce, MotionDurations.Long)) }
    val fillColor = mix(brand.brand, 0.45f, brand.cloudLine)
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 0.dp).height(height)) {
        val w = maxWidth + 8.dp
        Box(Modifier.offset(x = (-4).dp).width(w).height(height)) {
            Canvas(Modifier.fillMaxSize()) {
                val sx = size.width / 320f
                val u = 1.dp.toPx()
                fun pt(k: Int) = Pair((if (k % 2 == 1) 250f else 70f) * sx, (40f + 60f * k) * u)
                val path = Path().apply {
                    val (x, y) = pt(0)
                    moveTo(x, y)
                    for (k in 1 until n) {
                        val (x0, y0) = pt(k - 1)
                        val (x1, y1) = pt(k)
                        cubicTo(x0, y0 + 38 * u, x1, y1 - 38 * u, x1, y1)
                    }
                }
                drawPath(path, brand.cloudLine, style = Stroke(18 * u, cap = StrokeCap.Round))
                if (animateFill) {
                    val measure = PathMeasure().apply { setPath(path, false) }
                    val done = Path()
                    val f = if (n > 1) (fillStop.value / (n - 1)).coerceIn(0f, 1f) else 1f
                    measure.getSegment(0f, measure.length * f, done, true)
                    drawPath(done, fillColor, style = Stroke(18 * u, cap = StrokeCap.Round))
                }
                drawPath(
                    path,
                    t.surface,
                    style = Stroke(
                        3.5f * u,
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(1 * u, 11 * u), dash * u),
                    ),
                )
            }
            steps.forEachIndexed { k, step ->
                val left = k % 2 == 0
                val cx = (if (left) 70f else 250f) / 320f
                val cy = 40 + 60 * k
                val now = k == nowIndex
                val later = k > nowIndex
                val pop = remember { Animatable(0f) }
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(k * 70L)
                    pop.animateTo(1f, tween(550, easing = KresEase))
                }
                // Dolgu açıksa durağın soluk hâlinden çıkışı da yumuşak olur; kapalıysa eskisi gibi anında.
                val stopAlpha by animateFloatAsState(if (later) 0.55f else 1f, motionSpec(reduce || !animateFill, MotionDurations.Long))
                val ring = mix(step.color, 0.26f, t.surface)
                // Durak
                Box(
                    Modifier
                        .offset(x = w * cx - 26.dp, y = (cy - 26).dp)
                        .size(52.dp)
                        .graphicsLayer {
                            val p = pop.value
                            val s = if (p < 0.4f) 1f + 0.45f * (p / 0.4f) else 1.45f - 0.45f * ((p - 0.4f) / 0.6f)
                            scaleX = s; scaleY = s
                            rotationZ = if (p < 0.4f) -12f * (p / 0.4f) else -12f * (1f - (p - 0.4f) / 0.6f)
                            alpha = stopAlpha
                            translationY = if (now) -5.dp.toPx() * bob else 0f
                        }
                        .boxShadow(CircleShape, step.color, blur = if (now) 18.dp else 14.dp, offsetY = if (now) 10.dp else 8.dp, spread = if (now) (-6).dp else (-8).dp)
                        .clip(CircleShape)
                        .background(if (now) step.color else ring)
                        .padding(5.dp)
                        .clip(CircleShape)
                        .background(t.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    KIcon(step.icon, size = 26.dp, color = step.color)
                }
                // Yazı: 138 genişliğinde, durağın 64 yanında, dikeyde ortalı.
                val textX = if (left) w * cx + 64.dp - 26.dp else w * cx - 64.dp + 26.dp - 138.dp
                Column(
                    Modifier
                        .offset(x = textX, y = (cy - 40).dp)
                        .width(138.dp)
                        .height(80.dp)
                        .graphicsLayer { alpha = stopAlpha }
                        .semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                    horizontalAlignment = if (left) Alignment.Start else Alignment.End,
                ) {
                    val align = if (left) TextAlign.Start else TextAlign.End
                    Text(step.time, style = KresType.pathTime, color = mix(step.color, 0.7f, t.ink), textAlign = align)
                    Text(step.title, style = KresType.pathTitle, color = t.ink, textAlign = align, maxLines = 2)
                    step.detail?.let { Text(it, style = KresType.pathDetail, color = t.muted, textAlign = align, maxLines = 2) }
                }
            }
        }
    }
}
