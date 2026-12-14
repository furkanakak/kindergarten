package app.kres.app.ui.design

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kres.app.ui.theme.KresType
import app.kres.app.ui.theme.LocalBrand
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.SekerBulutTokens
import app.kres.app.ui.theme.mix
import androidx.compose.material3.MaterialTheme

/** Boş / hata / tamam çizimleri (artifact `ILL`, 200×160). */
enum class Illustration { Empty, Error, Done }

private val illCache = mutableMapOf<String, androidx.compose.ui.graphics.Path>()
private fun p(d: String) = illCache.getOrPut(d) { PathParser().parsePathString(d).toPath() }

@Composable
fun IllustrationArt(kind: Illustration, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    val brand = LocalBrand.current.brand
    val tr = rememberInfiniteTransition()
    val float by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(2250), RepeatMode.Reverse))
    Canvas(modifier.size(210.dp, 170.dp)) {
        val k = minOf(size.width / 200f, size.height / 160f)
        translate((size.width - 200f * k) / 2f, (size.height - 160f * k) / 2f) {
            withTransform({ scale(k, k, Offset.Zero) }) {
                when (kind) {
                    Illustration.Empty -> drawEmpty(t, brand, float)
                    Illustration.Error -> drawError(t, float)
                    Illustration.Done -> drawDone(t)
                }
            }
        }
    }
}

private fun DrawScope.line(d: String, color: Color, w: Float) =
    drawPath(p(d), color, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))

private fun DrawScope.drawEmpty(t: SekerBulutTokens, brand: Color, float: Float) {
    drawOval(t.ink.copy(alpha = 0.08f), Offset(30f, 137f), Size(140f, 18f))
    drawRoundRect(t.c4, Offset(40f, 52f), Size(120f, 84f), CornerRadius(24f))
    drawRoundRect(t.c4, Offset(72f, 38f), Size(44f, 22f), CornerRadius(8f))
    drawCircle(t.surface, 29f, Offset(100f, 94f))
    line("M86 94q6 5 11 0M104 94q6 5 11 0", t.ink, 3f)
    line("M95 107q5 3 10 0", t.ink, 3f)
    drawCircle(t.c2, 6f, Offset(141f, 68f))
    translate(0f, -4f * float) { line("M150 26h11l-11 11h11M170 10h7l-7 7h7", brand, 3f) }
    // Konfeti
    drawPath(p("M30 30l8-12 8 12z"), t.c2)
    drawCircle(t.c3, 6f, Offset(180f, 34f))
    drawCircle(t.ink, 3f, Offset(100f, 22f)); drawCircle(t.ink, 3f, Offset(112f, 22f)); drawCircle(t.ink, 3f, Offset(124f, 22f))
}

private fun DrawScope.drawError(t: SekerBulutTokens, float: Float) {
    drawLine(t.line, Offset(10f, 140f), Offset(190f, 140f), 4f, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
    drawRoundRect(t.c2, Offset(34f, 62f), Size(120f, 66f), CornerRadius(16f))
    drawRoundRect(t.surface, Offset(46f, 72f), Size(26f, 20f), CornerRadius(6f))
    drawRoundRect(t.surface, Offset(80f, 72f), Size(26f, 20f), CornerRadius(6f))
    drawRoundRect(t.surface, Offset(114f, 72f), Size(28f, 20f), CornerRadius(6f))
    drawCircle(t.ink, 12f, Offset(62f, 130f)); drawCircle(t.ink, 12f, Offset(126f, 130f))
    val eye = Color(0xFF222222)
    drawCircle(eye, 2.6f, Offset(118f, 104f)); drawCircle(eye, 2.6f, Offset(132f, 104f))
    line("M116 116q9-6 18 0", eye, 2.6f)
    translate(0f, -6f * float) {
        drawPath(p("M132 40a12 12 0 0 1 10-14 16 16 0 0 1 30-2 11 11 0 0 1 8 16z"), t.surface2)
        line("M156 44l-8 12h8l-6 12", t.danger, 3.5f)
    }
}

private fun DrawScope.drawDone(t: SekerBulutTokens) {
    drawCircle(mix(t.ok, 0.2f, t.surface), 52f, Offset(100f, 80f))
    drawCircle(t.ok, 36f, Offset(100f, 80f))
    line("M82 81l12 12 24-26", Color.White, 7f)
    line("M38 30l6 10M162 26l-6 10M30 110l10-2M170 112l-10-3", t.c2, 4f)
}

/** Boş / hata durumu (`.empty-in`): çizim, 21'lik başlık, soluk açıklama, isteğe bağlı düğme. */
@Composable
fun StateMessage(
    kind: Illustration,
    title: String,
    text: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val t = LocalSekerBulut.current
    Column(
        modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IllustrationArt(kind)
        Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontSize = 21.sp), color = t.ink, textAlign = TextAlign.Center)
        if (text != null) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = t.muted, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 300.dp))
        }
        action?.invoke()
    }
}

/** Yükleniyor (`.ld` + `.la`): zıplayan üç renkli top (marka, c1, c2) ve altında soluk yazı. */
@Composable
fun Loader(text: String? = null, modifier: Modifier = Modifier) {
    val t = LocalSekerBulut.current
    val brand = LocalBrand.current.brand
    val tr = rememberInfiniteTransition()
    val phase by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(1000, easing = LinearEasing)))
    Column(
        modifier.fillMaxWidth().padding(top = 46.dp, bottom = 30.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.height(90.dp), contentAlignment = Alignment.Center) {
            Row(Modifier.height(80.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                listOf(brand to 0f, t.c1 to 0.15f, t.c2 to 0.3f).forEach { (c, delay) ->
                    val q = ((phase - delay) % 1f + 1f) % 1f
                    val (y, sx, sy) = bounce(q)
                    Box(
                        Modifier
                            .size(22.dp)
                            .graphicsLayer {
                                translationY = -y * density
                                scaleX = sx; scaleY = sy
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                            }
                            .background(c, CircleShape),
                    )
                }
            }
        }
        if (text != null) Text(text, style = KresType.tileLabel.copy(fontSize = 15.sp), color = t.muted)
    }
}

/** `bnc`: 0/100 % yerde ezik, 15 % yükseliş, 50 % tepe (50), 85 % iniş. */
private fun bounce(q: Float): Triple<Float, Float, Float> {
    val keys = floatArrayOf(0f, 0.15f, 0.5f, 0.85f, 1f)
    val ys = floatArrayOf(0f, 10f, 50f, 6f, 0f)
    val sxs = floatArrayOf(1.3f, 0.85f, 1f, 0.9f, 1.3f)
    val sys = floatArrayOf(0.7f, 1.15f, 1f, 1.1f, 0.7f)
    for (i in 1 until keys.size) {
        if (q <= keys[i]) {
            val f = (q - keys[i - 1]) / (keys[i] - keys[i - 1])
            val e = f * f * (3 - 2 * f)
            fun l(a: FloatArray) = a[i - 1] + (a[i] - a[i - 1]) * e
            return Triple(l(ys), l(sxs), l(sys))
        }
    }
    return Triple(0f, 1.3f, 0.7f)
}
