package app.kres.app.ui.design.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kres.app.ui.design.KresEase
import app.kres.app.ui.theme.LocalSekerBulut
import app.kres.app.ui.theme.mix

/** Sıradaki öğenin gecikmesi: `index × step` (ms). Hem çizimde hem testte aynı hesap kullanılır. */
fun staggerDelay(index: Int, stepMillis: Int = MotionDurations.Stagger): Int = index.coerceAtLeast(0) * stepMillis

/**
 * Sırayla belirme: öğe ilk çizildiğinde [index] × 50 ms bekler, sonra 12 dp aşağıdan yaylanarak yukarı kayar ve
 * belirir (450 ms). Yalnızca bir kez oynar; sonraki yeniden çizimlerde hareket yok.
 *
 * Bağlanacağı yer: Veli günlük rapor ekranı (uyku, yemek, ruh hâli… satırları, sırasıyla 0, 1, 2…).
 */
fun Modifier.staggerIn(index: Int, stepMillis: Int = MotionDurations.Stagger): Modifier = composed {
    val reduce = rememberReduceMotion()
    val a = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) {
        a.animateTo(1f, motionSpec(reduce, MotionDurations.Medium, staggerDelay(index, stepMillis)))
    }
    graphicsLayer {
        val p = a.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * 12.dp.toPx()
    }
}

/**
 * Tabak çizimi: boş tabak; [full] `true` ise üstüne üç yemek parçası sırayla (90 ms arayla) yaylanarak konur.
 * Ekran açılırken de bir kez oynar (rapor okunurken "hepsini yedi" görünür olsun diye).
 *
 * Bağlanacağı yer: Günlük rapor › yemek satırı, porsiyon "hepsini yedi" ise.
 */
@Composable
fun FullPlate(full: Boolean, modifier: Modifier = Modifier, size: Dp = 44.dp, contentDescription: String? = null) {
    val t = LocalSekerBulut.current
    val reduce = rememberReduceMotion()
    val parts = remember { List(3) { Animatable(if (full && reduce) 1f else 0f) } }
    LaunchedEffect(full, reduce) {
        parts.forEachIndexed { i, a ->
            if (!full) a.snapTo(0f)
            else if (reduce) a.snapTo(1f)
            else {
                kotlinx.coroutines.delay(90L * i)
                a.animateTo(1f, tween(MotionDurations.Medium, easing = KresEase))
            }
        }
    }
    val sem = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
    Canvas(modifier.size(size).then(sem)) {
        val r = this.size.minDimension / 2
        val c = Offset(this.size.width / 2, this.size.height / 2)
        drawCircle(t.surface2, r, c)
        drawCircle(t.line, r * 0.72f, c, style = Stroke(r * 0.06f))
        val food = listOf(
            Triple(Offset(-0.22f, -0.12f), 0.26f, t.ok),
            Triple(Offset(0.2f, -0.08f), 0.24f, t.c2),
            Triple(Offset(0f, 0.22f), 0.25f, mix(t.danger, 0.7f, t.c2)),
        )
        food.forEachIndexed { i, (o, rr, col) ->
            val p = parts[i].value
            if (p > 0f) drawCircle(col, r * rr * p, Offset(c.x + o.x * r, c.y + o.y * r))
        }
    }
}
